package com.s4cc.repo;

import com.s4cc.domain.ImportBatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ImportBatchRepository extends JpaRepository<ImportBatch, String> {
    List<ImportBatch> findAllByOrderByAtDesc();
    List<ImportBatch> findByKindOrderByAtDesc(String kind);
}
