package com.s4cc.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "atc_finding", indexes = {@Index(name = "idx_find_module", columnList = "module"),
        @Index(name = "idx_find_priority", columnList = "priority")})
public class AtcFinding {

    @Id
    private String id;

    @Column(nullable = false, length = 64)
    private String objectName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ModuleCode module;

    @Column(nullable = false, length = 400)
    private String checkText;

    @Column(length = 120)
    private String shortText;

    @Column(length = 300)
    private String si;

    @Column(length = 120)
    private String ref;

    /** 1 = critical, 2 = high, 3 = medium. */
    @Column(nullable = false)
    private int priority;

    private boolean autoFix;

    @Column(length = 80)
    private String source;

    public AtcFinding() {
    }

    public AtcFinding(String id, String objectName, ModuleCode module, String checkText, String shortText,
                      String si, String ref, int priority, boolean autoFix, String source) {
        this.id = id;
        this.objectName = objectName;
        this.module = module;
        this.checkText = checkText;
        this.shortText = shortText;
        this.si = si;
        this.ref = ref;
        this.priority = priority;
        this.autoFix = autoFix;
        this.source = source;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getObjectName() { return objectName; }
    public void setObjectName(String objectName) { this.objectName = objectName; }
    public ModuleCode getModule() { return module; }
    public void setModule(ModuleCode module) { this.module = module; }
    public String getCheckText() { return checkText; }
    public void setCheckText(String checkText) { this.checkText = checkText; }
    public String getShortText() { return shortText; }
    public void setShortText(String shortText) { this.shortText = shortText; }
    public String getSi() { return si; }
    public void setSi(String si) { this.si = si; }
    public String getRef() { return ref; }
    public void setRef(String ref) { this.ref = ref; }
    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }
    public boolean isAutoFix() { return autoFix; }
    public void setAutoFix(boolean autoFix) { this.autoFix = autoFix; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
}
