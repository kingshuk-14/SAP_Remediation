package com.s4cc.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Singleton row (id = 1) holding programme-level metadata. */
@Entity
@Table(name = "program_meta")
public class ProgramMeta {

    @Id
    private Long id = 1L;

    private String dataset = "ZCC_DEMO_W1";

    private String sourceLabel = "SAMPLE DATASET";

    private String target = "S/4HANA 2023 FPS02";

    private String mode = "MANUAL IMPORT / EXPORT";

    @Column(name = "exported_at")
    private Instant exportedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getDataset() { return dataset; }
    public void setDataset(String dataset) { this.dataset = dataset; }
    public String getSourceLabel() { return sourceLabel; }
    public void setSourceLabel(String sourceLabel) { this.sourceLabel = sourceLabel; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
    public Instant getExportedAt() { return exportedAt; }
    public void setExportedAt(Instant exportedAt) { this.exportedAt = exportedAt; }
}
