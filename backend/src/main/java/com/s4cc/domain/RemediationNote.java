package com.s4cc.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** A simplification note attached to a remediation run. Stored with the artifact. */
@Embeddable
public class RemediationNote {

    @Column(length = 200)
    private String title;

    @Column(name = "note_ref", length = 160)
    private String reference;

    @Column(length = 600)
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(length = 8)
    private NoteType type;

    /** Comma separated display tags, e.g. "P1,Auto-fix,Table". */
    @Column(length = 120)
    private String tags;

    public RemediationNote() {
    }

    public RemediationNote(String title, String reference, String detail, NoteType type, String tags) {
        this.title = title;
        this.reference = reference;
        this.detail = detail;
        this.type = type;
        this.tags = tags;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getReference() { return reference; }
    public void setReference(String reference) { this.reference = reference; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public NoteType getType() { return type; }
    public void setType(NoteType type) { this.type = type; }
    public String getTags() { return tags; }
    public void setTags(String tags) { this.tags = tags; }
}
