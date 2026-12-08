package com.s4cc.repo;

import com.s4cc.domain.Artifact;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ArtifactRepository extends JpaRepository<Artifact, String> {
    List<Artifact> findAllByOrderByNameAsc();
    List<Artifact> findByApprovedTrueOrderByNameAsc();
    long countByApprovedTrue();
    Optional<Artifact> findByObjectName(String objectName);
    boolean existsByName(String name);
}
