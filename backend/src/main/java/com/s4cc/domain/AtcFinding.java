package com.s4cc.domain;

import jakarta.persistence.*;

/**
 * One finding = one work item. The S/4HANA migration fields (check, note, quick-fix availability) are
 * immutable evidence from ATC; decision / owner / verification are the programme's own records.
 */
@Entity
@Table(name = "atc_finding", indexes = {@Index(name = "idx_find_module", columnList = "module"),
        @Index(name = "idx_find_priority", columnList = "priority"),
        @Index(name = "idx_find_decision", columnList = "decision"),
        @Index(name = "idx_find_object", columnList = "object_name")})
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

    /** True only when ATC itself advertises a deterministic quick fix. Never inferred from the message. */
    private boolean autoFix;

    @Column(length = 80)
    private String source;

    // ---------- ATC evidence ----------

    @Column(name = "check_id", length = 90)
    private String checkId;

    @Column(name = "note_no", length = 40)
    private String noteNo;

    @Column(name = "object_type", length = 24)
    private String objectType;

    @Column(name = "pkg", length = 90)
    private String pkg;

    @Column(name = "line_no")
    private int line;

    private boolean quickFix;

    @Column(name = "first_seen", length = 40)
    private String firstSeen;

    @Column(name = "last_seen", length = 40)
    private String lastSeen;

    private boolean closed;

    @Column(name = "closed_at", length = 32)
    private String closedAt;

    // ---------- Programme record ----------

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private Decision decision = Decision.UNDECIDED;

    @Column(length = 80)
    private String owner;

    @Column(name = "deletion_transport", length = 40)
    private String deletionTransport;

    @Enumerated(EnumType.STRING)
    @Column(length = 16)
    private VerificationStatus verification = VerificationStatus.PENDING;

    @Column(name = "verified_at", length = 32)
    private String verifiedAt;

    @Column(length = 300)
    private String evidence;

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
    public String getCheckId() { return checkId; }
    public void setCheckId(String checkId) { this.checkId = checkId; }
    public String getNoteNo() { return noteNo; }
    public void setNoteNo(String noteNo) { this.noteNo = noteNo; }
    public String getObjectType() { return objectType; }
    public void setObjectType(String objectType) { this.objectType = objectType; }
    public String getPkg() { return pkg; }
    public void setPkg(String pkg) { this.pkg = pkg; }
    public int getLine() { return line; }
    public void setLine(int line) { this.line = line; }
    public boolean isQuickFix() { return quickFix; }
    public void setQuickFix(boolean quickFix) { this.quickFix = quickFix; }
    public String getFirstSeen() { return firstSeen; }
    public void setFirstSeen(String firstSeen) { this.firstSeen = firstSeen; }
    public String getLastSeen() { return lastSeen; }
    public void setLastSeen(String lastSeen) { this.lastSeen = lastSeen; }
    public boolean isClosed() { return closed; }
    public void setClosed(boolean closed) { this.closed = closed; }
    public String getClosedAt() { return closedAt; }
    public void setClosedAt(String closedAt) { this.closedAt = closedAt; }
    public Decision getDecision() { return decision == null ? Decision.UNDECIDED : decision; }
    public void setDecision(Decision decision) { this.decision = decision; }
    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }
    public String getDeletionTransport() { return deletionTransport; }
    public void setDeletionTransport(String deletionTransport) { this.deletionTransport = deletionTransport; }
    public VerificationStatus getVerification() {
        return verification == null ? VerificationStatus.PENDING : verification;
    }
    public void setVerification(VerificationStatus verification) { this.verification = verification; }
    public String getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(String verifiedAt) { this.verifiedAt = verifiedAt; }
    public String getEvidence() { return evidence; }
    public void setEvidence(String evidence) { this.evidence = evidence; }
}
