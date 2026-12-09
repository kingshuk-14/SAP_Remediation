package com.s4cc.service;

import com.s4cc.domain.AuditEvent;
import com.s4cc.repo.AuditEventRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Append-only audit trail. This class exposes no update or delete operation on purpose: the compliance
 * story is only credible if the log cannot be rewritten through the application.
 */
@Service
public class AuditService {

    private final AuditEventRepository repo;

    public AuditService(AuditEventRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public void record(String actor, String action, String entityType, String entityId, String field,
                       String before, String after, String detail) {
        repo.save(new AuditEvent(UUID.randomUUID().toString(), Instant.now().toString(), safe(actor), action,
                entityType, entityId, field, truncate(before, 400), truncate(after, 400), truncate(detail, 400)));
    }

    public List<AuditEvent> recent(int limit) {
        return repo.findAllByOrderByAtDescIdDesc(PageRequest.of(0, Math.max(1, Math.min(limit, 500))));
    }

    public List<AuditEvent> forEntity(String entityId) {
        return repo.findByEntityIdOrderByAtDescIdDesc(entityId);
    }

    public List<AuditEvent> byAction(String action, int limit) {
        return repo.findByActionOrderByAtDescIdDesc(action, PageRequest.of(0, Math.max(1, Math.min(limit, 500))));
    }

    public long count(String action) {
        return repo.countByAction(action);
    }

    private static String safe(String actor) {
        return actor == null || actor.isBlank() ? "unattributed" : actor.trim();
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
