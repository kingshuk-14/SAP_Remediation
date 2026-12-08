package com.s4cc.service;

import com.s4cc.domain.*;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.AtcFindingRepository;
import com.s4cc.repo.ArtifactRepository;
import com.s4cc.repo.CustomObjectRepository;
import com.s4cc.repo.ProgramMetaRepository;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Manual ingest: ATC exports (CSV/XLSX) and legacy ABAP sources (.abap/.txt/.zip). */
@Service
public class ImportService {

    private final AtcFindingRepository findingRepo;
    private final ArtifactRepository artifactRepo;
    private final CustomObjectRepository objectRepo;
    private final ProgramMetaRepository metaRepo;

    public ImportService(AtcFindingRepository findingRepo, ArtifactRepository artifactRepo,
                         CustomObjectRepository objectRepo, ProgramMetaRepository metaRepo) {
        this.findingRepo = findingRepo;
        this.artifactRepo = artifactRepo;
        this.objectRepo = objectRepo;
        this.metaRepo = metaRepo;
    }

    @Transactional
    public ApiDtos.ImportResult importAtc(MultipartFile file) throws IOException {
        String name = Optional.ofNullable(file.getOriginalFilename()).orElse("upload.csv");
        List<List<String>> rows = name.toLowerCase(Locale.ROOT).endsWith(".xlsx")
                ? readXlsx(file.getInputStream())
                : parseCsv(new String(file.getBytes(), StandardCharsets.UTF_8));

        List<ApiDtos.ImportResult> holder = new ArrayList<>();
        List<AtcFinding> parsed = mapRows(rows, name);

        if (parsed.isEmpty()) {
            throw new IllegalArgumentException("No findings rows found. Check the header row.");
        }
        // Replace the pure sample set so counts stay honest.
        if (findingRepo.existsBySource("Sample")
                && findingRepo.findAll().stream().allMatch(f -> "Sample".equals(f.getSource()))) {
            findingRepo.deleteAllInBatch();
        }
        findingRepo.saveAll(parsed);

        ProgramMeta meta = meta();
        meta.setDataset("ZCC_IMPORT");
        meta.setSourceLabel("IMPORTED ATC");
        metaRepo.save(meta);

        Set<String> objects = new HashSet<>();
        Set<String> modules = new HashSet<>();
        parsed.forEach(f -> {
            objects.add(f.getObjectName());
            modules.add(f.getModule().getCode());
        });
        return new ApiDtos.ImportResult(name, rows.size(), parsed.size(), objects.size(), modules.size(),
                List.of());
    }

    @Transactional
    public ApiDtos.SourceImportResult importSources(List<MultipartFile> files) throws IOException {
        int added = 0, skipped = 0;
        List<String> names = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (MultipartFile file : files) {
            String name = Optional.ofNullable(file.getOriginalFilename()).orElse("upload.abap");
            if (name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                try (ZipInputStream zis = new ZipInputStream(file.getInputStream())) {
                    ZipEntry entry;
                    while ((entry = zis.getNextEntry()) != null) {
                        String entryName = entry.getName();
                        if (entry.isDirectory() || entryName.contains("__MACOSX")
                                || !(entryName.toLowerCase(Locale.ROOT).endsWith(".abap")
                                || entryName.toLowerCase(Locale.ROOT).endsWith(".txt"))) {
                            continue;
                        }
                        String text = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                        if (text.isBlank()) {
                            skipped++;
                            continue;
                        }
                        if (addArtifact(entryName, text)) {
                            added++;
                            names.add(entryName);
                        } else {
                            skipped++;
                        }
                    }
                }
            } else if (name.toLowerCase(Locale.ROOT).endsWith(".abap") || name.toLowerCase(Locale.ROOT).endsWith(".txt")) {
                String text = new String(file.getBytes(), StandardCharsets.UTF_8);
                if (addArtifact(name, text)) {
                    added++;
                    names.add(name);
                } else {
                    skipped++;
                }
            } else {
                skipped++;
                warnings.add("Unsupported file type: " + name);
            }
        }
        return new ApiDtos.SourceImportResult(added, skipped, names, warnings);
    }

    private boolean addArtifact(String path, String text) {
        String base = path.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        if (slash >= 0) base = base.substring(slash + 1);
        if (!base.toLowerCase(Locale.ROOT).endsWith(".abap") && !base.toLowerCase(Locale.ROOT).endsWith(".txt")) {
            base = base + ".abap";
        }
        String candidate = base;
        int n = 2;
        while (artifactRepo.existsByName(candidate)) {
            String stem = base.replaceAll("\\.(abap|txt)$", "");
            candidate = stem + "_" + n++ + ".abap";
        }
        String object = candidate.replaceAll("\\.(abap|txt)$", "");
        Artifact a = new Artifact();
        a.setId("UP-" + UUID.randomUUID().toString().substring(0, 8));
        a.setName(candidate);
        a.setObjectName(object);
        a.setModule(ModuleCode.parse(null, object));
        a.setEccSource(text);
        a.setSample(false);
        a.setUploaded(true);
        a.setHours(Math.min(12, Math.max(2, Math.round(text.split("\n", -1).length / 40.0))));
        artifactRepo.save(a);
        return true;
    }

    // ---------- parsing ----------

    List<List<String>> parseCsv(String raw) {
        String text = raw.replace("\uFEFF", "");
        int nl = text.indexOf('\n');
        String first = nl >= 0 ? text.substring(0, nl) : text;
        char delim = ',';
        int best = -1;
        for (char c : new char[]{',', ';', '\t'}) {
            int count = 0;
            for (int i = 0; i < first.length(); i++) if (first.charAt(i) == c) count++;
            if (count > best) {
                best = count;
                delim = c;
            }
        }
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == delim) {
                row.add(field.toString());
                field.setLength(0);
            } else if (ch == '\n') {
                row.add(field.toString());
                field.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else if (ch != '\r') {
                field.append(ch);
            }
        }
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            rows.add(row);
        }
        rows.removeIf(r -> r.stream().allMatch(c -> c == null || c.isBlank()));
        return rows;
    }

    List<List<String>> readXlsx(InputStream in) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            for (Row r : sheet) {
                int last = Math.max(r.getLastCellNum(), 0);
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < last; c++) {
                    Cell cell = r.getCell(c, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
                    cells.add(cell == null ? "" : fmt.formatCellValue(cell));
                }
                rows.add(cells);
            }
        }
        rows.removeIf(r -> r.stream().allMatch(String::isBlank));
        return rows;
    }

    List<AtcFinding> mapRows(List<List<String>> rows, String sourceName) {
        if (rows.isEmpty()) return List.of();
        List<String> head = rows.get(0).stream().map(h -> h == null ? "" : h.toLowerCase(Locale.ROOT).trim()).toList();
        int object = indexOf(head, "object", "program", "report", "name");
        int module = indexOf(head, "module", "component", "area", "application");
        int check = indexOf(head, "check", "finding", "message", "text", "description");
        int pri = indexOf(head, "priority", "severity", "prio", "rank");
        int ref = indexOf(head, "simplification", "note", "reference", "sap note");
        boolean hasHeader = object >= 0 || check >= 0 || pri >= 0;
        List<List<String>> body = hasHeader ? rows.subList(1, rows.size()) : rows;
        int oIdx = object >= 0 ? object : 0;
        int mIdx = module;
        int cIdx = check >= 0 ? check : 2;
        int pIdx = pri;
        int rIdx = ref >= 0 ? ref : 4;

        List<AtcFinding> out = new ArrayList<>();
        int seq = 0;
        for (List<String> r : body) {
            String objName = cell(r, oIdx);
            String checkText = cell(r, cIdx);
            if (objName.isBlank() && checkText.isBlank()) continue;
            String refRaw = cell(r, rIdx);
            ModuleCode mod = ModuleCode.parse(cell(r, mIdx), objName);
            int priority = normalisePriority(cell(r, pIdx));
            boolean auto = hasAutoRule(checkText + " " + refRaw) && priority < 3;
            String refValue = refRaw.isBlank() ? "Imported ATC export" : refRaw;
            out.add(new AtcFinding("I-" + UUID.randomUUID().toString().substring(0, 10), 
                    objName.isBlank() ? "UNKNOWN_OBJECT" : objName, mod,
                    checkText.isBlank() ? "ATC finding (no description)" : checkText,
                    truncate(checkText, 46),
                    "Imported ATC finding — " + refValue, refValue, priority, auto, sourceName));
            seq++;
        }
        return out;
    }

    private static boolean hasAutoRule(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        return t.contains("konv") || t.contains("matnr") || t.contains("material number length")
                || t.contains("mb11") || t.contains("order by") || t.contains("hardcoded")
                || t.contains("hard-coded") || t.contains("hard coded");
    }

    static int normalisePriority(String value) {
        String v = value == null ? "" : value.toUpperCase(Locale.ROOT);
        if (v.matches(".*\\b(P?1|CRIT(ICAL)?|HIGH)\\b.*")) return 1;
        if (v.matches(".*\\b(P?2|MEDIUM|MED)\\b.*")) return 2;
        return 3;
    }

    private static int indexOf(List<String> head, String... keys) {
        for (int i = 0; i < head.size(); i++) {
            for (String k : keys) {
                if (head.get(i).contains(k)) return i;
            }
        }
        return -1;
    }

    private static String cell(List<String> row, int idx) {
        if (idx < 0 || idx >= row.size() || row.get(idx) == null) return "";
        return row.get(idx).trim();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    private ProgramMeta meta() {
        return metaRepo.findById(1L).orElseGet(() -> {
            ProgramMeta m = new ProgramMeta();
            m.setId(1L);
            return m;
        });
    }

    public long objectCount() {
        return objectRepo.count();
    }
}
