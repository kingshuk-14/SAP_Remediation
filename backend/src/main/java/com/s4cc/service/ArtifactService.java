package com.s4cc.service;

import com.s4cc.domain.Artifact;
import com.s4cc.domain.RemediationNote;
import com.s4cc.domain.RemediationRun;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.ArtifactRepository;
import com.s4cc.repo.RemediationRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

@Service
public class ArtifactService {

    private final ArtifactRepository artifactRepo;
    private final RemediationRunRepository runRepo;

    public ArtifactService(ArtifactRepository artifactRepo, RemediationRunRepository runRepo) {
        this.artifactRepo = artifactRepo;
        this.runRepo = runRepo;
    }

    @Transactional(readOnly = true)
    public List<ApiDtos.ArtifactSummary> list() {
        return artifactRepo.findAllByOrderByNameAsc().stream().map(a -> summary(a, latestNotes(a))).toList();
    }

    @Transactional(readOnly = true)
    public ApiDtos.ArtifactDto get(String id) {
        Artifact a = find(id);
        var run = runRepo.findFirstByArtifactIdOrderByCreatedAtDesc(id);
        List<RemediationNote> notes = run.map(RemediationRun::getNotes).orElse(a.getPreparedNotes());
        String s4 = a.isApproved() && a.getRemediatedSource() != null
                ? a.getRemediatedSource()
                : run.map(RemediationRun::getCode).orElse(null);
        return new ApiDtos.ArtifactDto(summary(a, notes), a.getEccSource(), s4,
                notes.stream().map(n -> new ApiDtos.NoteDto(n.getTitle(), n.getReference(), n.getDetail(),
                        n.getType() == null ? "AUTO" : n.getType().name(), n.getTags() == null ? "" : n.getTags())).toList(),
                run.isPresent(), run.map(r -> r.getCreatedAt().toString()).orElse(null));
    }

    @Transactional
    public ApiDtos.ArtifactSummary updateSource(String id, String source) {
        Artifact a = find(id);
        a.setEccSource(source);
        // Editing the source invalidates a previous approval and any run against the old text.
        if (a.isApproved()) {
            a.setApproved(false);
            a.setApprovedAt(null);
            a.setApprovedBy(null);
        }
        artifactRepo.save(a);
        runRepo.deleteByArtifactId(id);
        return summary(a, a.getPreparedNotes());
    }

    @Transactional
    public ApiDtos.ArtifactSummary approve(String id) {
        Artifact a = find(id);
        var run = runRepo.findFirstByArtifactIdOrderByCreatedAtDesc(id)
                .orElseThrow(() -> new IllegalStateException("Run the remediation simulation before approving."));
        a.setRemediatedSource(run.getCode());
        a.setApproved(true);
        a.setApprovedAt(Instant.now());
        a.setApprovedBy("Solution architect");
        artifactRepo.save(a);
        return summary(a, run.getNotes());
    }

    @Transactional
    public ApiDtos.ArtifactSummary unapprove(String id) {
        Artifact a = find(id);
        a.setApproved(false);
        a.setApprovedAt(null);
        a.setApprovedBy(null);
        artifactRepo.save(a);
        return summary(a, latestNotes(a));
    }

    @Transactional(readOnly = true)
    public String download(String id) {
        Artifact a = find(id);
        if (a.getRemediatedSource() == null) {
            var run = runRepo.findFirstByArtifactIdOrderByCreatedAtDesc(id)
                    .orElseThrow(() -> new IllegalStateException("Nothing to download. Run the simulation first."));
            return run.getCode();
        }
        return a.getRemediatedSource();
    }

    private List<RemediationNote> latestNotes(Artifact a) {
        return runRepo.findFirstByArtifactIdOrderByCreatedAtDesc(a.getId())
                .map(RemediationRun::getNotes).orElse(a.getPreparedNotes());
    }

    private Artifact find(String id) {
        return artifactRepo.findById(id).orElseThrow(() -> new NoSuchElementException("Artifact not found: " + id));
    }

    private ApiDtos.ArtifactSummary summary(Artifact a, List<RemediationNote> notes) {
        int lines = a.getEccSource() == null ? 0 : a.getEccSource().split("\n", -1).length;
        return new ApiDtos.ArtifactSummary(a.getId(), a.getName(), a.getObjectName(), a.getModule().getCode(),
                a.getHours(), lines, a.isSample(), a.isUploaded(), a.isApproved(),
                a.getApprovedAt() == null ? null : a.getApprovedAt().toString(),
                notes == null ? 0 : new ArrayList<>(notes).size());
    }
}
