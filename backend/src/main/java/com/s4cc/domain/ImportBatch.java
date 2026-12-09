package com.s4cc.domain;

import jakarta.persistence.*;

/** One import run of an ATC / usage export, kept so re-check deltas can be compared run over run. */
@Entity
@Table(name = "import_batch")
public class ImportBatch {

    @Id
    @Column(length = 40)
    private String id;

    @Column(nullable = false, length = 20)
    private String kind;

    @Column(name = "file_name", length = 200)
    private String fileName;

    @Column(nullable = false, length = 80)
    private String actor;

    @Column(name = "occurred_at", nullable = false, length = 32)
    private String at;

    @Column(name = "row_count")
    private int rows;

    private int inserted;
    private int updated;
    private int reopened;
    private int closed;

    @Column(name = "marked_done_not_closed")
    private int markedDoneNotClosed;

    @Column(length = 400)
    private String note;

    public ImportBatch() {
    }

    public ImportBatch(String id, String kind, String fileName, String actor, String at, int rows, int inserted,
                       int updated, int reopened, int closed, int markedDoneNotClosed, String note) {
        this.id = id;
        this.kind = kind;
        this.fileName = fileName;
        this.actor = actor;
        this.at = at;
        this.rows = rows;
        this.inserted = inserted;
        this.updated = updated;
        this.reopened = reopened;
        this.closed = closed;
        this.markedDoneNotClosed = markedDoneNotClosed;
        this.note = note;
    }

    public String getId() { return id; }
    public String getKind() { return kind; }
    public String getFileName() { return fileName; }
    public String getActor() { return actor; }
    public String getAt() { return at; }
    public int getRows() { return rows; }
    public int getInserted() { return inserted; }
    public int getUpdated() { return updated; }
    public int getReopened() { return reopened; }
    public int getClosed() { return closed; }
    public int getMarkedDoneNotClosed() { return markedDoneNotClosed; }
    public String getNote() { return note; }
}
