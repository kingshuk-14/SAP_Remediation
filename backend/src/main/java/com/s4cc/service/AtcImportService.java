package com.s4cc.service;

import com.s4cc.domain.*;
import com.s4cc.dto.WorkDtos;
import com.s4cc.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

/**
 * Adapter for real SAP exports. Accepts the Custom Code Migration app / ATC result layouts by resolving
 * column names through aliases, keeps finding-level detail (line, check, note, quick-fix flag) and
 * computes a delta against what is already on file, so a re-check run proves what actually closed.
 *
 * Nothing is inferred that the export does not state: a quick fix is credited only when the export says so.
 */
@Service
public class AtcImportService {

    /** canonical field -> accepted header spellings (normalised: lowercase, alphanumerics only). */
    private static final Map<String, List<String>> ALIASES = new LinkedHashMap<>();

    static {
        ALIASES.put("object", List.of("object", "objectname", "program", "programname", "report", "reportname",
                "devobject", "developmentobject", "objname", "name", "include", "classname"));
        ALIASES.put("objectType", List.of("objecttype", "objtype", "type", "objectkind"));
        ALIASES.put("module", List.of("module", "component", "applicationarea", "applicationcomponent", "apparea",
                "area", "packagearea"));
        ALIASES.put("checkId", List.of("checkid", "check", "checkname", "testid", "test", "atccheck", "checktitle"));
        ALIASES.put("checkText", List.of("message", "messagetext", "finding", "findingtext", "text", "description",
                "checkmessage", "longtext", "shorttext", "comment"));
        ALIASES.put("priority", List.of("priority", "severity", "prio", "rank", "criticality", "prioritylevel"));
        ALIASES.put("line", List.of("line", "linenumber", "lineno", "linenr", "lnum", "sourceline", "startline"));
        ALIASES.put("noteNo", List.of("note", "sapnote", "noteno", "notenumber", "simplificationnote", "notes"));
        ALIASES.put("ref", List.of("simplificationitem", "simplificationitemid", "simplification", "si",
                "reference", "simplificationitemname"));
        ALIASES.put("quickFix", List.of("quickfix", "quickfixavailable", "hasquickfix", "fixavailable", "autofix",
                "automaticfix", "quickfixable"));
        ALIASES.put("pkg", List.of("package", "devclass", "packagename", "developmentpackage"));
    }

    private static final Set<String> SAMPLE_SOURCES = Set.of("Sample", "SAMPLE");

    private final AtcFindingRepository findingRepo;
    private final ImportBatchRepository batchRepo;
    private final CustomObjectRepository objectRepo;
    private final ProgramMetaRepository metaRepo;
    private final AuditService audit;

    public AtcImportService(AtcFindingRepository findingRepo, ImportBatchRepository batchRepo,
                            CustomObjectRepository objectRepo, ProgramMetaRepository metaRepo, AuditService audit) {
        this.findingRepo = findingRepo;
        this.batchRepo = batchRepo;
        this.objectRepo = objectRepo;
        this.metaRepo = metaRepo;
        this.audit = audit;
    }

    @Transactional
    public WorkDtos.AtcImportResult importAtc(MultipartFile file, String mode, String actor) throws IOException {
        String fileName = Optional.ofNullable(file.getOriginalFilename()).orElse("atc-export.csv");
        List<List<String>> rows = TabularReader.read(file);
        if (rows.isEmpty()) throw new IllegalArgumentException("The file has no rows.");

        int headerIdx = findHeaderRow(rows);
        List<String> warnings = new ArrayList<>();
        Map<String, Integer> cols;
        List<List<String>> body;
        if (headerIdx >= 0) {
            cols = mapColumns(rows.get(headerIdx));
            body = rows.subList(headerIdx + 1, rows.size());
        } else {
            throw new IllegalArgumentException("No header row detected. Expected at least an object/program "
                    + "column and a check/message column. First row was: " + String.join(" | ", rows.get(0)));
        }
        if (!cols.containsKey("object") && !cols.containsKey("checkText")) {
            throw new IllegalArgumentException("The export has no object or message column. Detected columns: "
                    + rows.get(headerIdx));
        }

        String at = Instant.now().toString();
        String batchId = "B-" + UUID.randomUUID().toString().substring(0, 8);

        // First real import replaces the seeded demo so totals are never sample + production.
        boolean purged = purgeSampleIfPresent(warnings);
        if (purged) {
            warnings.add("Seeded sample findings and objects were removed: this import is now the only dataset.");
        }

        List<AtcFinding> all = findingRepo.findAll();
        Map<String, AtcFinding> byKey = new HashMap<>();
        for (AtcFinding f : all) byKey.put(keyOf(f.getObjectName(), f.getLine(), f.getCheckId(), f.getCheckText()), f);

        int inserted = 0, updated = 0, reopened = 0, quickFixes = 0, skipped = 0;
        Set<String> matched = new HashSet<>();
        Set<String> newObjects = new LinkedHashSet<>();
        Set<String> names = new HashSet<>();

        for (List<String> r : body) {
            String obj = cell(r, cols.get("object"));
            String checkText = cell(r, cols.get("checkText"));
            if (obj.isBlank() && checkText.isBlank()) {
                skipped++;
                continue;
            }
            if (obj.isBlank()) {
                skipped++;
                warnings.add("Row without an object was skipped: " + truncate(checkText, 60));
                continue;
            }
            String checkId = cell(r, cols.get("checkId"));
            int line = parseInt(cell(r, cols.get("line")));
            String key = keyOf(obj, line, checkId, checkText);

            ModuleCode module = ModuleCode.parse(cell(r, cols.get("module")), obj);
            int priority = normalisePriority(cell(r, cols.get("priority")));
            String note = digitsOnly(cell(r, cols.get("noteNo")));
            String ref = cell(r, cols.get("ref"));
            boolean quickFix = truthy(cell(r, cols.get("quickFix")));
            if (quickFix) quickFixes++;

            AtcFinding f = byKey.get(key);
            if (f == null) {
                f = new AtcFinding("W-" + UUID.randomUUID().toString().substring(0, 10), obj, module,
                        checkText.isBlank() ? "ATC finding (no message)" : truncate(checkText, 380),
                        truncate(checkText.isBlank() ? checkId : checkText, 90),
                        ref.isBlank() ? "ATC finding " + checkId : ref,
                        ref.isBlank() ? (note.isBlank() ? checkId : "SAP Note " + note) : ref,
                        priority, quickFix, fileName);
                f.setCheckId(checkId.isBlank() ? null : checkId);
                f.setNoteNo(note.isBlank() ? null : note);
                f.setObjectType(nullIfBlank(cell(r, cols.get("objectType"))));
                f.setPkg(nullIfBlank(cell(r, cols.get("pkg"))));
                f.setLine(line);
                f.setQuickFix(quickFix);
                f.setFirstSeen(batchId);
                f.setLastSeen(batchId);
                f.setDecision(Decision.UNDECIDED);
                f.setVerification(VerificationStatus.PENDING);
                findingRepo.save(f);
                byKey.put(key, f);
                inserted++;
                newObjects.add(obj.toUpperCase(Locale.ROOT));
            } else {
                boolean wasClosed = f.isClosed();
                f.setLastSeen(batchId);
                f.setPriority(priority);
                f.setQuickFix(quickFix);
                if (quickFix) f.setAutoFix(true);
                if (f.getNoteNo() == null && !note.isBlank()) f.setNoteNo(note);
                if (f.getCheckId() == null && !checkId.isBlank()) f.setCheckId(checkId);
                if (f.getPkg() == null) f.setPkg(nullIfBlank(cell(r, cols.get("pkg"))));
                if (f.getObjectType() == null) f.setObjectType(nullIfBlank(cell(r, cols.get("objectType"))));
                if (f.getLine() == 0 && line != 0) f.setLine(line);
                if (wasClosed) {
                    f.setClosed(false);
                    f.setClosedAt(null);
                    reopened++;
                }
                findingRepo.save(f);
                updated++;
            }
            matched.add(f.getId());
            names.add(obj.toUpperCase(Locale.ROOT));
        }

        // Anything on file that the new export no longer reports is closed — that is the only proof of closure.
        int closed = 0;
        List<String> closedSamples = new ArrayList<>();
        for (AtcFinding f : all) {
            if (f.isClosed() || matched.contains(f.getId())) continue;
            f.setClosed(true);
            f.setClosedAt(at);
            findingRepo.save(f);
            closed++;
            if (closedSamples.size() < 10) {
                closedSamples.add(f.getObjectName() + " · " + truncate(f.getCheckText(), 60));
            }
        }

        // Verified but still reported = the claim and the evidence disagree. Surface it, never hide it.
        int markedDoneNotClosed = 0;
        for (AtcFinding f : findingRepo.findAll()) {
            if (f.isClosed()) continue;
            if (f.getVerification() == VerificationStatus.DONE
                    && (f.getDecision() == Decision.FIX || f.getDecision() == Decision.REPLACE)) {
                markedDoneNotClosed++;
                f.setVerification(VerificationStatus.FAILED);
                findingRepo.save(f);
                audit.record(actor, "VERIFICATION_CONTRADICTED", "FINDING", f.getId(), "verification",
                        "DONE", "FAILED", "Still reported by ATC import " + batchId);
            }
        }

        ensureObjects(names, newObjects);

        ProgramMeta meta = metaRepo.findById(1L).orElseGet(() -> {
            ProgramMeta m = new ProgramMeta();
            m.setId(1L);
            return m;
        });
        meta.setDataset("ZCC_IMPORT");
        meta.setSourceLabel("IMPORTED ATC");
        metaRepo.save(meta);

        String noteText = inserted + " new, " + updated + " re-seen, " + closed + " closed, "
                + markedDoneNotClosed + " contradicted";
        batchRepo.save(new ImportBatch(batchId, "ATC", fileName, actor, at, body.size(), inserted, updated,
                reopened, closed, markedDoneNotClosed, truncate(noteText, 380)));
        audit.record(actor, "ATC_IMPORT", "BATCH", batchId, "file", null, fileName, noteText);

        String modeLabel = (reopened + closed) > 0 || !all.isEmpty() ? "RECHECK" : "INITIAL";
        if ("recheck".equalsIgnoreCase(mode)) modeLabel = "RECHECK";
        if (skipped > 0) warnings.add(skipped + " row(s) skipped (no object name).");

        return new WorkDtos.AtcImportResult(batchId, modeLabel, fileName, actor, at, body.size(), inserted,
                updated, reopened, closed, inserted, markedDoneNotClosed, quickFixes, warnings, closedSamples);
    }

    private boolean purgeSampleIfPresent(List<String> warnings) {
        List<AtcFinding> all = findingRepo.findAll();
        if (all.isEmpty()) return false;
        boolean allSample = all.stream().allMatch(f -> f.getSource() != null && SAMPLE_SOURCES.contains(f.getSource()));
        if (!allSample) return false;
        findingRepo.deleteAllInBatch();
        boolean objectsSample = objectRepo.findAll().stream()
                .allMatch(o -> o.getId() != null && o.getId().startsWith("OBJ-"));
        if (objectsSample) objectRepo.deleteAllInBatch();
        return true;
    }

    private void ensureObjects(Set<String> names, Set<String> fresh) {
        Set<String> existing = new HashSet<>();
        objectRepo.findAll().forEach(o -> existing.add(o.getName().toUpperCase(Locale.ROOT)));
        int seq = 1;
        for (String name : names) {
            if (existing.contains(name)) continue;
            String id = "OBJ-I" + String.format("%04d", seq++);
            while (objectRepo.existsById(id)) id = "OBJ-I" + String.format("%04d", seq++);
            objectRepo.save(new CustomObject(id, name, ModuleCode.parse(null, name), "PROG",
                    ObjStatus.NOT_STARTED, "Imported object — awaiting triage"));
        }
    }

    // ---------- header resolution ----------

    static int findHeaderRow(List<List<String>> rows) {
        int bestIdx = -1, bestScore = 0;
        for (int i = 0; i < Math.min(rows.size(), 12); i++) {
            Map<String, Integer> cols = mapColumns(rows.get(i));
            int score = cols.size();
            if (cols.containsKey("object")) score += 2;
            if (cols.containsKey("checkText")) score += 1;
            if (score > bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        return bestScore >= 3 ? bestIdx : -1;
    }

    static Map<String, Integer> mapColumns(List<String> header) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String norm = normalise(header.get(i));
            if (norm.isEmpty()) continue;
            for (Map.Entry<String, List<String>> e : ALIASES.entrySet()) {
                if (out.containsKey(e.getKey())) continue;
                for (String alias : e.getValue()) {
                    if (norm.equals(alias) || (alias.length() > 3 && norm.contains(alias))) {
                        out.put(e.getKey(), i);
                        break;
                    }
                }
            }
        }
        return out;
    }

    static String keyOf(String object, int line, String checkId, String checkText) {
        return normalise(object) + "|" + line + "|" + normalise(checkId) + "|"
                + normalise(truncate(checkText == null ? "" : checkText, 90));
    }

    static String normalise(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) b.append(c);
        }
        return b.toString();
    }

    static int normalisePriority(String value) {
        String v = value == null ? "" : value.toUpperCase(Locale.ROOT).trim();
        if (v.isEmpty()) return 3;
        String token = v.replaceAll("[^A-Z0-9 ]", " ");
        if (token.matches(".*\\b(P?1|CRIT|CRITICAL|ERROR|HIGH|SEV1)\\b.*")) return 1;
        if (token.matches(".*\\b(P?2|WARN|WARNING|MEDIUM|MED|SEV2)\\b.*")) return 2;
        return 3;
    }

    static int parseInt(String value) {
        if (value == null) return 0;
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.isEmpty() || digits.length() > 9) return 0;
        return Integer.parseInt(digits);
    }

    static String digitsOnly(String value) {
        if (value == null) return "";
        String digits = value.replaceAll("[^0-9]", "");
        return digits.length() > 12 ? digits.substring(0, 12) : digits;
    }

    static boolean truthy(String value) {
        if (value == null) return false;
        String v = value.trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) return false;
        return v.equals("x") || v.equals("y") || v.equals("yes") || v.equals("true") || v.equals("1")
                || v.equals("ja") || v.equals("available") || v.equals("quick fix") || v.equals("quickfix");
    }

    private static String nullIfBlank(String s) {
        return s == null || s.isBlank() ? null : truncate(s, 80);
    }

    private static String cell(List<String> row, Integer idx) {
        if (idx == null || idx < 0 || idx >= row.size() || row.get(idx) == null) return "";
        return row.get(idx).trim();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
