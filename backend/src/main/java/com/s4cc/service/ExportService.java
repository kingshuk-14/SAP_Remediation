package com.s4cc.service;

import com.s4cc.domain.*;
import com.s4cc.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class ExportService {

    private final ArtifactRepository artifactRepo;
    private final CustomObjectRepository objectRepo;
    private final AtcFindingRepository findingRepo;
    private final ImpedimentRepository impedimentRepo;
    private final ProgramMetaRepository metaRepo;
    private final DashboardService dashboardService;

    public ExportService(ArtifactRepository artifactRepo, CustomObjectRepository objectRepo,
                         AtcFindingRepository findingRepo, ImpedimentRepository impedimentRepo,
                         ProgramMetaRepository metaRepo, DashboardService dashboardService) {
        this.artifactRepo = artifactRepo;
        this.objectRepo = objectRepo;
        this.findingRepo = findingRepo;
        this.impedimentRepo = impedimentRepo;
        this.metaRepo = metaRepo;
        this.dashboardService = dashboardService;
    }

    @Transactional
    public byte[] packageZip() throws IOException {
        List<Artifact> approved = artifactRepo.findByApprovedTrueOrderByNameAsc();
        if (approved.isEmpty()) {
            throw new IllegalStateException("Package is empty. Approve at least one remediated file in the workbench.");
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            for (Artifact a : approved) {
                String path = "src/" + a.getModule().getCode() + "/" + a.getName();
                zos.putNextEntry(new ZipEntry(path));
                zos.write(safe(a.getRemediatedSource()).getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
            add(zos, "manifest.json", manifestJson(approved));
            add(zos, "remediation-notes.csv", notesCsv(approved));
            add(zos, "progress-report.csv", progressCsv());
            add(zos, "README.md", runbook(approved));
        }
        ProgramMeta meta = meta();
        meta.setExportedAt(Instant.now());
        metaRepo.save(meta);
        return bos.toByteArray();
    }

    private void add(ZipOutputStream zos, String name, String body) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(body.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    public String packageName() {
        return "ZCC_W1_REMEDIATION_" + DateTimeFormatter.ofPattern("yyyyMMdd")
                .withZone(ZoneOffset.UTC).format(Instant.now()) + ".zip";
    }

    public Map<String, Object> manifest() {
        List<Artifact> approved = artifactRepo.findByApprovedTrueOrderByNameAsc();
        return manifestMap(approved);
    }

    private String manifestJson(List<Artifact> approved) throws IOException {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .writerWithDefaultPrettyPrinter().writeValueAsString(manifestMap(approved));
    }

    private Map<String, Object> manifestMap(List<Artifact> approved) {
        List<Map<String, Object>> artifacts = new ArrayList<>();
        Set<String> modules = new LinkedHashSet<>();
        double hours = 0;
        int notes = 0;
        for (Artifact a : approved) {
            modules.add(a.getModule().getCode());
            hours += a.getHours();
            notes += a.getPreparedNotes().size();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", "src/" + a.getModule().getCode() + "/" + a.getName());
            m.put("object", a.getObjectName());
            m.put("module", a.getModule().getCode());
            m.put("approvedAt", a.getApprovedAt() == null ? null : a.getApprovedAt().toString());
            m.put("approvedBy", a.getApprovedBy());
            m.put("hoursSaved", a.getHours());
            m.put("references", references(a));
            artifacts.add(m);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("artifacts", artifacts.size());
        summary.put("modules", modules);
        summary.put("hoursSaved", hours);
        summary.put("notesApplied", notes);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("package", packageName());
        root.put("generatedAt", Instant.now().toString());
        root.put("dataset", meta().getDataset());
        root.put("phase", "Phase 1 — standalone / manual import & export");
        root.put("target", meta().getTarget());
        root.put("importMode", "abapGit or manual transport of copies");
        root.put("summary", summary);
        root.put("artifacts", artifacts);
        return root;
    }

    private List<String> references(Artifact a) {
        return a.getPreparedNotes().stream().map(RemediationNote::getReference).distinct().toList();
    }

    public String notesCsv(List<Artifact> approved) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("File", "Module", "Note", "Reference", "Type", "Detail"));
        for (Artifact a : approved) {
            for (RemediationNote n : a.getPreparedNotes()) {
                rows.add(List.of(a.getName(), a.getModule().getCode(), safe(n.getTitle()), safe(n.getReference()),
                        n.getType() == null ? "AUTO" : n.getType().name(), safe(n.getDetail())));
            }
        }
        return toCsv(rows);
    }

    public String progressCsv() {
        var d = dashboardService.dashboard();
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("S/4HANA ABAP Remediation — Progress & Impediment Report"));
        rows.add(List.of("Generated", Instant.now().toString(), "Dataset", d.dataset(), "Target", d.target()));
        rows.add(List.of());
        rows.add(List.of("PROGRAM SUMMARY"));
        rows.add(List.of("Metric", "Value"));
        rows.add(List.of("Custom objects (Z/Y)", String.valueOf(d.summary().objects())));
        rows.add(List.of("ATC findings", String.valueOf(d.summary().findings())));
        rows.add(List.of("  Priority 1", String.valueOf(d.summary().p1())));
        rows.add(List.of("  Priority 2", String.valueOf(d.summary().p2())));
        rows.add(List.of("  Priority 3", String.valueOf(d.summary().p3())));
        rows.add(List.of("Auto-remediated findings", String.valueOf(d.summary().auto())));
        rows.add(List.of("Auto-remediated %", d.summary().autoPct() + "%"));
        rows.add(List.of("Manual effort saved (hours, est.)", String.valueOf(d.summary().hours())));
        rows.add(List.of("Ready for export (objects)", String.valueOf(d.summary().ready())));
        rows.add(List.of("Approved artifacts", String.valueOf(d.summary().approved())));
        rows.add(List.of("Active impediments", String.valueOf(d.summary().activeImpediments())));
        rows.add(List.of("Overall completion %", d.summary().completion() + "%"));
        rows.add(List.of());
        rows.add(List.of("MODULE SUMMARY"));
        rows.add(List.of("Module", "Objects", "Ready for export", "Remediated", "In progress", "Blocked", "Not started", "Completion %"));
        for (var m : d.modules()) {
            rows.add(List.of(m.code(), String.valueOf(m.total()), String.valueOf(m.ready()),
                    String.valueOf(m.remediated()), String.valueOf(m.inProgress()), String.valueOf(m.blocked()),
                    String.valueOf(m.idle()), m.pct() + "%"));
        }
        rows.add(List.of());
        rows.add(List.of("OPEN IMPEDIMENTS"));
        rows.add(List.of("Severity", "Impediment", "Module", "Owner", "Status", "Age (days)", "Detail"));
        impedimentRepo.findAll().stream()
                .filter(i -> i.getStatus() != ImpStatus.RESOLVED)
                .forEach(i -> rows.add(List.of(i.getSeverity().name(), i.getTitle(),
                        i.getModule().getCode(), i.getOwner(), i.getStatus().name(),
                        String.valueOf(i.getAgeDays()), safe(i.getDetail()))));
        return toCsv(rows);
    }

    public String impedimentsCsv() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Severity", "ID", "Impediment", "Module", "Owner", "Status", "Age (days)", "Detail"));
        impedimentRepo.findAllByOrderBySeverityAscAgeDaysDesc().forEach(i -> rows.add(List.of(
                i.getSeverity().name(), i.getId(), i.getTitle(), i.getModule().getCode(), i.getOwner(),
                i.getStatus().name(), String.valueOf(i.getAgeDays()), safe(i.getDetail()))));
        return toCsv(rows);
    }

    public String findingsCsv() {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("Object", "Module", "Finding", "Priority", "Simplification item", "Reference",
                "Auto-fix candidate", "Source"));
        findingRepo.findAll().forEach(f -> rows.add(List.of(f.getObjectName(), f.getModule().getCode(),
                f.getCheckText(), "P" + f.getPriority(), safe(f.getSi()), safe(f.getRef()),
                f.isAutoFix() ? "Yes" : "No", safe(f.getSource()))));
        return toCsv(rows);
    }

    public String runbook(List<Artifact> approved) {
        return """
                # Manual import runbook — S/4HANA remediation package

                Generated: %s
                Dataset: %s
                Target: %s
                Artifacts: %d
                Mode: Phase 1 — standalone, manual import / export. No live SAP connection was used.

                ## 1. Unpack and review
                Open manifest.json and confirm every artifact's object, module and references. Each entry
                carries the approver and timestamp recorded in the command center.

                ## 2. Import into a development client
                Use abapGit, or create a transport of copies and attach the /src files to the objects.

                ## 3. Re-run ATC
                Use the S/4HANA check variant. Confirm the original findings cleared and no new Clean Core
                violations were introduced.

                ## 4. Test and sign off
                Unit test with the functional owner named on each remediation note, then release through
                your normal transport path.
                """.formatted(Instant.now(), meta().getDataset(), meta().getTarget(), approved.size());
    }

    private ProgramMeta meta() {
        return metaRepo.findById(1L).orElseGet(() -> {
            ProgramMeta m = new ProgramMeta();
            m.setId(1L);
            return m;
        });
    }

    static String safe(String v) {
        return v == null ? "" : v;
    }

    static String csv(String v) {
        String s = safe(v);
        return s.matches(".*[\",;\\n].*") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    static String toCsv(List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(csv(row.get(i)));
            }
            sb.append("\r\n");
        }
        return sb.toString();
    }
}
