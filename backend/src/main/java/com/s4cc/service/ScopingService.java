package com.s4cc.service;

import com.s4cc.domain.AtcFinding;
import com.s4cc.domain.ImportBatch;
import com.s4cc.domain.ObjectUsage;
import com.s4cc.domain.UsageBand;
import com.s4cc.dto.WorkDtos;
import com.s4cc.repo.AtcFindingRepository;
import com.s4cc.repo.ImportBatchRepository;
import com.s4cc.repo.ObjectUsageRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.*;

/**
 * Imports SCMON / SUSG usage counters. Usage only ever *suggests* retirement — it never sets a decision,
 * because retiring an object that looks unused is a business call, not a counter comparison.
 */
@Service
public class ScopingService {

    private static final Map<String, List<String>> ALIASES = new LinkedHashMap<>();

    static {
        ALIASES.put("object", List.of("object", "objectname", "program", "programname", "report", "name",
                "developobject", "entrypoint", "mainprogram"));
        ALIASES.put("calls", List.of("calls", "callcount", "numberofcalls", "count", "executions", "hits",
                "usagecount", "counter", "callfrequency"));
        ALIASES.put("lastUsed", List.of("lastused", "lastusage", "lastcall", "lastexecuted", "lastusedon", "date"));
        ALIASES.put("source", List.of("source", "sourcesystem", "monitor", "tool"));
    }

    private final ObjectUsageRepository usageRepo;
    private final AtcFindingRepository findingRepo;
    private final ImportBatchRepository batchRepo;
    private final AuditService audit;

    public ScopingService(ObjectUsageRepository usageRepo, AtcFindingRepository findingRepo,
                          ImportBatchRepository batchRepo, AuditService audit) {
        this.usageRepo = usageRepo;
        this.findingRepo = findingRepo;
        this.batchRepo = batchRepo;
        this.audit = audit;
    }

    @Transactional
    public WorkDtos.UsageImportResult importUsage(MultipartFile file, String actor) throws IOException {
        String fileName = Optional.ofNullable(file.getOriginalFilename()).orElse("usage.csv");
        List<List<String>> rows = TabularReader.read(file);
        if (rows.isEmpty()) throw new IllegalArgumentException("The file has no rows.");

        int headerIdx = -1;
        int bestScore = 0;
        for (int i = 0; i < Math.min(rows.size(), 12); i++) {
            Map<String, Integer> c = mapColumns(rows.get(i));
            int score = c.size() + (c.containsKey("object") ? 2 : 0) + (c.containsKey("calls") ? 1 : 0);
            if (score > bestScore) {
                bestScore = score;
                headerIdx = i;
            }
        }
        if (headerIdx < 0 || bestScore < 3) {
            throw new IllegalArgumentException("No usage header found. Expected an object/program column and a "
                    + "call-count column. First row was: " + String.join(" | ", rows.get(0)));
        }
        Map<String, Integer> cols = mapColumns(rows.get(headerIdx));
        if (!cols.containsKey("object") || !cols.containsKey("calls")) {
            throw new IllegalArgumentException("Usage export needs both an object column and a call-count column. "
                    + "Detected: " + rows.get(headerIdx));
        }

        Set<String> known = new HashSet<>();
        for (AtcFinding f : findingRepo.findAll()) known.add(f.getObjectName().toUpperCase(Locale.ROOT));

        int at2 = 0, matched = 0, unmatched = 0, hot = 0, warm = 0, cold = 0, unused = 0;
        List<String> warnings = new ArrayList<>();
        String at = Instant.now().toString();
        String batchId = "B-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, ObjectUsage> touched = new LinkedHashMap<>();

        List<List<String>> body = rows.subList(headerIdx + 1, rows.size());
        for (List<String> r : body) {
            String obj = cell(r, cols.get("object"));
            if (obj.isBlank()) continue;
            String callsRaw = cell(r, cols.get("calls"));
            long calls = parseCalls(callsRaw);
            if (calls < 0) {
                warnings.add("Unreadable call count for " + obj + " (‘" + callsRaw + "’) — treated as 0.");
                calls = 0;
            }
            String key = obj.toUpperCase(Locale.ROOT);
            ObjectUsage u = touched.getOrDefault(key,
                    new ObjectUsage(obj.trim(), 0, null, nullIfBlank(cell(r, cols.get("source"))), at));
            // Multiple rows for one object (per-call-site exports) are summed.
            u.setCalls(u.getCalls() + calls);
            String last = cell(r, cols.get("lastUsed"));
            if (!last.isBlank()) u.setLastUsed(truncate(last, 30));
            touched.put(key, u);
            at2++;
            if (known.contains(key)) matched++;
            else unmatched++;
        }

        for (Map.Entry<String, ObjectUsage> e : touched.entrySet()) {
            usageRepo.save(e.getValue());
            switch (UsageBand.of(e.getValue().getCalls())) {
                case HOT -> hot++;
                case WARM -> warm++;
                case COLD -> cold++;
                default -> unused++;
            }
        }
        if (unmatched > 0) {
            warnings.add(unmatched + " usage row(s) did not match any imported ATC object — they are stored and "
                    + "will match once the object appears in an ATC import.");
        }

        String noteText = at2 + " rows, " + matched + " matched, " + hot + " hot / " + warm + " warm / "
                + cold + " cold / " + unused + " unused";
        batchRepo.save(new ImportBatch(batchId, "USAGE", fileName, actor, at, at2, touched.size(), matched, 0,
                0, 0, truncate(noteText, 380)));
        audit.record(actor, "USAGE_IMPORT", "BATCH", batchId, "file", null, fileName, noteText);

        return new WorkDtos.UsageImportResult(batchId, fileName, actor, at, at2, matched, unmatched, hot, warm,
                cold, unused, warnings);
    }

    private static Map<String, Integer> mapColumns(List<String> header) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String norm = AtcImportService.normalise(header.get(i));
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

    private static long parseCalls(String raw) {
        if (raw == null || raw.isBlank()) return 0;
        String cleaned = raw.trim().replace(" ", "");
        // Accept 1.284 / 1,284 (thousands separators) as well as plain digits.
        if (cleaned.matches("\\d{1,3}([.,]\\d{3})+")) cleaned = cleaned.replaceAll("[.,]", "");
        cleaned = cleaned.replaceAll("[^0-9]", "");
        if (cleaned.isEmpty()) return -1;
        try {
            return Long.parseLong(cleaned);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String cell(List<String> row, Integer idx) {
        if (idx == null || idx < 0 || idx >= row.size() || row.get(idx) == null) return "";
        return row.get(idx).trim();
    }

    private static String nullIfBlank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
