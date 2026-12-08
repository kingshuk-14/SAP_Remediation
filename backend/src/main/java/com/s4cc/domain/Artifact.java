package com.s4cc.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "artifact")
public class Artifact {

    @Id
    private String id;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, length = 64)
    private String objectName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ModuleCode module;

    @Column(columnDefinition = "TEXT")
    private String eccSource;

    @Column(columnDefinition = "TEXT")
    private String remediatedSource;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "artifact_note", joinColumns = @JoinColumn(name = "artifact_id"))
    private List<RemediationNote> preparedNotes = new ArrayList<>();

    /** Notes produced by the last remediation run; null until the run happens. */
    @Column(columnDefinition = "TEXT")
    private String lastRunNotesJson;

    @Column(columnDefinition = "TEXT")
    private String lastRunCode;

    private Instant lastRunAt;

    private double hours;

    private boolean sample;

    private boolean uploaded;

    private boolean approved;

    private Instant approvedAt;

    @Column(length = 80)
    private String approvedBy;

    public Artifact() {
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getObjectName() { return objectName; }
    public void setObjectName(String objectName) { this.objectName = objectName; }
    public ModuleCode getModule() { return module; }
    public void setModule(ModuleCode module) { this.module = module; }
    public String getEccSource() { return eccSource; }
    public void setEccSource(String eccSource) { this.eccSource = eccSource; }
    public String getRemediatedSource() { return remediatedSource; }
    public void setRemediatedSource(String remediatedSource) { this.remediatedSource = remediatedSource; }
    public List<RemediationNote> getPreparedNotes() { return preparedNotes; }
    public void setPreparedNotes(List<RemediationNote> preparedNotes) { this.preparedNotes = preparedNotes; }
    public String getLastRunNotesJson() { return lastRunNotesJson; }
    public void setLastRunNotesJson(String v) { this.lastRunNotesJson = v; }
    public String getLastRunCode() { return lastRunCode; }
    public void setLastRunCode(String v) { this.lastRunCode = v; }
    public Instant getLastRunAt() { return lastRunAt; }
    public void setLastRunAt(Instant v) { this.lastRunAt = v; }
    public double getHours() { return hours; }
    public void setHours(double hours) { this.hours = hours; }
    public boolean isSample() { return sample; }
    public void setSample(boolean sample) { this.sample = sample; }
    public boolean isUploaded() { return uploaded; }
    public void setUploaded(boolean uploaded) { this.uploaded = uploaded; }
    public boolean isApproved() { return approved; }
    public void setApproved(boolean approved) { this.approved = approved; }
    public Instant getApprovedAt() { return approvedAt; }
    public void setApprovedAt(Instant approvedAt) { this.approvedAt = approvedAt; }
    public String getApprovedBy() { return approvedBy; }
    public void setApprovedBy(String approvedBy) { this.approvedBy = approvedBy; }
}
