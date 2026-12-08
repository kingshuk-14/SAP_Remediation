package com.s4cc.repo;

import com.s4cc.domain.RemediationRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RemediationRunRepository extends JpaRepository<RemediationRun, String> {
    List<RemediationRun> findByArtifactIdOrderByCreatedAtDesc(String artifactId);
    Optional<RemediationRun> findFirstByArtifactIdOrderByCreatedAtDesc(String artifactId);
    void deleteByArtifactId(String artifactId);
}
