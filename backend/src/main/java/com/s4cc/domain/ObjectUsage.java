package com.s4cc.domain;

import jakarta.persistence.*;

/** Usage counters per custom object, imported from SCMON / SUSG exports. Drives scoping suggestions only. */
@Entity
@Table(name = "object_usage")
public class ObjectUsage {

    @Id
    @Column(name = "object_name", length = 120)
    private String objectName;

    private long calls;

    @Column(name = "last_used", length = 32)
    private String lastUsed;

    @Column(length = 40)
    private String source;

    @Column(name = "updated_at", length = 32)
    private String updatedAt;

    public ObjectUsage() {
    }

    public ObjectUsage(String objectName, long calls, String lastUsed, String source, String updatedAt) {
        this.objectName = objectName;
        this.calls = calls;
        this.lastUsed = lastUsed;
        this.source = source;
        this.updatedAt = updatedAt;
    }

    public String getObjectName() { return objectName; }
    public void setObjectName(String objectName) { this.objectName = objectName; }
    public long getCalls() { return calls; }
    public void setCalls(long calls) { this.calls = calls; }
    public String getLastUsed() { return lastUsed; }
    public void setLastUsed(String lastUsed) { this.lastUsed = lastUsed; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }

    @Transient
    public UsageBand getBand() { return UsageBand.of(calls); }
}
