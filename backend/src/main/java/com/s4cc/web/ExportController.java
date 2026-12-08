package com.s4cc.web;

import com.s4cc.repo.ArtifactRepository;
import com.s4cc.service.ExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/export")
public class ExportController {

    private final ExportService exportService;
    private final ArtifactRepository artifactRepo;

    public ExportController(ExportService exportService, ArtifactRepository artifactRepo) {
        this.exportService = exportService;
        this.artifactRepo = artifactRepo;
    }

    @GetMapping("/package")
    public ResponseEntity<byte[]> packageZip() throws IOException {
        byte[] body = exportService.packageZip();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + exportService.packageName() + "\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(body);
    }

    @GetMapping("/manifest")
    public Map<String, Object> manifest() {
        return exportService.manifest();
    }

    @GetMapping(value = "/progress.csv", produces = "text/csv")
    public ResponseEntity<String> progress() {
        return csv("S4HANA_PROGRESS_IMPEDIMENT_REPORT.csv", exportService.progressCsv());
    }

    @GetMapping(value = "/impediments.csv", produces = "text/csv")
    public ResponseEntity<String> impediments() {
        return csv("S4HANA_IMPEDIMENT_REGISTER.csv", exportService.impedimentsCsv());
    }

    @GetMapping(value = "/findings.csv", produces = "text/csv")
    public ResponseEntity<String> findings() {
        return csv("S4HANA_ATC_FINDINGS.csv", exportService.findingsCsv());
    }

    @GetMapping(value = "/runbook.md", produces = MediaType.TEXT_MARKDOWN_VALUE)
    public ResponseEntity<String> runbook() {
        return csv("S4HANA_MANUAL_IMPORT_RUNBOOK.md",
                exportService.runbook(artifactRepo.findByApprovedTrueOrderByNameAsc()));
    }

    private ResponseEntity<String> csv(String name, String body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(body);
    }
}
