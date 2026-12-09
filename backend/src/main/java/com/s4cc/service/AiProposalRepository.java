package com.s4cc.service;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AiProposalRepository extends JpaRepository<AiProposal, String> {
    List<AiProposal> findAllByOrderByCreatedAtDesc();
    List<AiProposal> findByArtifactIdOrderByCreatedAtDesc(String artifactId);
}
