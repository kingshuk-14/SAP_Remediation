package com.s4cc.repo;

import com.s4cc.domain.AuditEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditEventRepository extends JpaRepository<AuditEvent, String> {
    List<AuditEvent> findAllByOrderByAtDescIdDesc(Pageable pageable);
    List<AuditEvent> findByEntityIdOrderByAtDescIdDesc(String entityId);
    List<AuditEvent> findByActionOrderByAtDescIdDesc(String action, Pageable pageable);
    long countByAction(String action);
}
