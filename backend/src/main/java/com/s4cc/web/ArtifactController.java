package com.s4cc.web;

import com.s4cc.domain.Artifact;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.ArtifactRepository;
import com.s4cc.service.ArtifactService;
import com.s4cc.service.RemediationService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/artifacts")
public class ArtifactController {

    private final ArtifactRepository repo;
    private final ArtifactService artifactService;
    private final RemediationService remediationService;

    public ArtifactController(ArtifactRepository repo, ArtifactService artifactService,
                             RemediationService remediationService) {
        this.repo = repo;
        this.artifactService = artifactService;
        this.remediationService = remediationService;
    }

    @GetMapping
    public List<ApiDtos.ArtifactSummary> list() {
        return artifactService.list();
    }

    @GetMapping("/{id}")
    public ApiDtos.ArtifactDto get(@PathVariable String id) {
        return artifactService.get(id);
    }

    @PutMapping("/{id}/source")
    public ApiDtos.ArtifactSummary updateSource(@PathVariable String id, @RequestBody Map<String, String> body) {
        String source = body.getOrDefault("source", "");
        if (source.isBlank()) throw new IllegalArgumentException("Source must not be empty");
        return artifactService.updateSource(id, source);
    }

    @PostMapping("/{id}/remediate")
    public ApiDtos.RemediationResult remediate(@PathVariable String id,
                                               @RequestBody(required = false) Map<String, String> body) {
        Artifact a = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Artifact not found: " + id));
        String source = body != null && body.get("source") != null ? body.get("source") : a.getEccSource();
        return remediationService.remediate(a, source);
    }

    @PostMapping("/{id}/approve")
    public ApiDtos.ArtifactSummary approve(@PathVariable String id) {
        return artifactService.approve(id);
    }

    @DeleteMapping("/{id}/approve")
    public ApiDtos.ArtifactSummary unapprove(@PathVariable String id) {
        return artifactService.unapprove(id);
    }

    @GetMapping(value = "/{id}/download", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> download(@PathVariable String id) {
        Artifact a = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Artifact not found: " + id));
        String body = artifactService.download(id);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + a.getName() + "\"")
                .contentType(MediaType.valueOf("text/plain;charset=UTF-8"))
                .body(body);
    }
}
