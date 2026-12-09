package com.s4cc.service;

import jakarta.persistence.*;

/** A model answer kept as a proposal. Nothing here is applied until a human accepts it. */
@Entity
@Table(name = "ai_proposal")
public class AiProposal {

    @Id
    @Column(length = 40)
    private String id;

    @Column(name = "artifact_id", nullable = false, length = 40)
    private String artifactId;

    @Column(nullable = false, length = 60)
    private String artifactName;

    @Column(length = 40)
    private String model;

    @Column(length = 40)
    private String provider;

    @Column(length = 40)
    private String strategy;

    @Column(columnDefinition = "TEXT")
    private String summary;

    @Column(columnDefinition = "TEXT")
    private String rationale;

    @Column(columnDefinition = "TEXT")
    private String warnings;

    @Column(columnDefinition = "TEXT")
    private String originalCode;

    @Column(columnDefinition = "TEXT")
    private String proposedCode;

    @Column(length = 20)
    private String status;

    @Column(nullable = false, length = 80)
    private String createdBy;

    @Column(name = "created_at", length = 32)
    private String createdAt;

    @Column(name = "decided_by", length = 80)
    private String decidedBy;

    @Column(name = "decided_at", length = 32)
    private String decidedAt;

    @Column(name = "latency_ms")
    private long latencyMs;

    private boolean simulated;

    public AiProposal() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getArtifactId() { return artifactId; }
    public void setArtifactId(String artifactId) { this.artifactId = artifactId; }
    public String getArtifactName() { return artifactName; }
    public void setArtifactName(String artifactName) { this.artifactName = artifactName; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getStrategy() { return strategy; }
    public void setStrategy(String strategy) { this.strategy = strategy; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getRationale() { return rationale; }
    public void setRationale(String rationale) { this.rationale = rationale; }
    public String getWarnings() { return warnings; }
    public void setWarnings(String warnings) { this.warnings = warnings; }
    public String getOriginalCode() { return originalCode; }
    public void setOriginalCode(String originalCode) { this.originalCode = originalCode; }
    public String getProposedCode() { return proposedCode; }
    public void setProposedCode(String proposedCode) { this.proposedCode = proposedCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    public String getDecidedBy() { return decidedBy; }
    public void setDecidedBy(String decidedBy) { this.decidedBy = decidedBy; }
    public String getDecidedAt() { return decidedAt; }
    public void setDecidedAt(String decidedAt) { this.decidedAt = decidedAt; }
    public long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    public boolean isSimulated() { return simulated; }
    public void setSimulated(boolean simulated) { this.simulated = simulated; }
}
