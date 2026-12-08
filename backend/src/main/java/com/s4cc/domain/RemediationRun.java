package com.s4cc.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** One execution of the rule pack against an artifact's ECC source. */
@Entity
@Table(name = "remediation_run")
public class RemediationRun {

    @Id
    private String id;

    @Column(nullable = false)
    private String artifactId;

    @Column(columnDefinition = "TEXT")
    private String code;

    private Instant createdAt;

    private boolean usedPrepared;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "run_note", joinColumns = @JoinColumn(name = "run_id"))
    private List<RemediationNote> notes = new ArrayList<>();

    public RemediationRun() {
    }

    public RemediationRun(String id, String artifactId, String code, Instant createdAt, boolean usedPrepared,
                          List<RemediationNote> notes) {
        this.id = id;
        this.artifactId = artifactId;
        this.code = code;
        this.createdAt = createdAt;
        this.usedPrepared = usedPrepared;
        this.notes = notes;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getArtifactId() { return artifactId; }
    public void setArtifactId(String artifactId) { this.artifactId = artifactId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public boolean isUsedPrepared() { return usedPrepared; }
    public void setUsedPrepared(boolean usedPrepared) { this.usedPrepared = usedPrepared; }
    public List<RemediationNote> getNotes() { return notes; }
    public void setNotes(List<RemediationNote> notes) { this.notes = notes; }
}
