package com.s4cc.domain;

import jakarta.persistence.*;

/**
 * Append-only audit record. There is deliberately no update or delete path: the service only inserts,
 * and no controller exposes a mutating route for this table.
 */
@Entity
@Table(name = "audit_event", indexes = {
        @Index(name = "idx_audit_entity", columnList = "entity_id"),
        @Index(name = "idx_audit_time", columnList = "occurred_at")})
public class AuditEvent {

    @Id
    @Column(length = 40)
    private String id;

    @Column(name = "occurred_at", nullable = false, length = 32)
    private String at;

    @Column(nullable = false, length = 80)
    private String actor;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 40)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 80)
    private String entityId;

    @Column(length = 60)
    private String field;

    @Column(name = "prev_value", length = 400)
    private String prevValue;

    @Column(name = "new_value", length = 400)
    private String newValue;

    @Column(length = 400)
    private String detail;

    public AuditEvent() {
    }

    public AuditEvent(String id, String at, String actor, String action, String entityType, String entityId,
                      String field, String prevValue, String newValue, String detail) {
        this.id = id;
        this.at = at;
        this.actor = actor;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.field = field;
        this.prevValue = prevValue;
        this.newValue = newValue;
        this.detail = detail;
    }

    public String getId() { return id; }
    public String getAt() { return at; }
    public String getActor() { return actor; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public String getField() { return field; }
    public String getPrevValue() { return prevValue; }
    public String getNewValue() { return newValue; }
    public String getDetail() { return detail; }
}
