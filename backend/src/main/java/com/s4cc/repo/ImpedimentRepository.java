package com.s4cc.repo;

import com.s4cc.domain.Impediment;
import com.s4cc.domain.ImpStatus;
import com.s4cc.domain.Severity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ImpedimentRepository extends JpaRepository<Impediment, String> {
    List<Impediment> findAllByOrderBySeverityAscAgeDaysDesc();
    List<Impediment> findByStatusNot(ImpStatus status);
    List<Impediment> findBySeverity(Severity severity);
    long countByStatusNot(ImpStatus status);
    long countByStatusNotAndSeverity(ImpStatus status, Severity severity);
}
