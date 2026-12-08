package com.s4cc.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "impediment")
public class Impediment {

    @Id
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Severity severity;

    @Column(nullable = false, length = 160)
    private String title;

    @Column(length = 600)
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ModuleCode module;

    @Column(length = 80)
    private String owner;

    @Column(length = 4)
    private String initials;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private ImpStatus status;

    private int ageDays;

    public Impediment() {
    }

    public Impediment(String id, Severity severity, String title, String detail, ModuleCode module,
                      String owner, String initials, ImpStatus status, int ageDays) {
        this.id = id;
        this.severity = severity;
        this.title = title;
        this.detail = detail;
        this.module = module;
        this.owner = owner;
        this.initials = initials;
        this.status = status;
        this.ageDays = ageDays;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public Severity getSeverity() { return severity; }
    public void setSeverity(Severity severity) { this.severity = severity; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public ModuleCode getModule() { return module; }
    public void setModule(ModuleCode module) { this.module = module; }
    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }
    public String getInitials() { return initials; }
    public void setInitials(String initials) { this.initials = initials; }
    public ImpStatus getStatus() { return status; }
    public void setStatus(ImpStatus status) { this.status = status; }
    public int getAgeDays() { return ageDays; }
    public void setAgeDays(int ageDays) { this.ageDays = ageDays; }
}
