package com.s4cc.service;

import com.s4cc.domain.AtcFinding;
import com.s4cc.domain.Decision;
import com.s4cc.domain.VerificationStatus;
import com.s4cc.repo.AtcFindingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Records programme decisions. Every mutation is audited; none of them touch the ATC evidence itself. */
@Service
public class DecisionService {

    private final AtcFindingRepository repo;
    private final AuditService audit;

    public DecisionService(AtcFindingRepository repo, AuditService audit) {
        this.repo = repo;
        this.audit = audit;
    }

    @Transactional
    public AtcFinding setDecision(String id, String decisionRaw, String deletionTransport, String note, String actor) {
        AtcFinding f = load(id);
        Decision decision = Decision.parse(decisionRaw);
        if (decision == Decision.RETIRE && (deletionTransport == null || deletionTransport.isBlank())) {
            throw new IllegalArgumentException(
                    "A retirement needs the deletion transport number — without it nothing can be deleted in ECC.");
        }
        Decision before = f.getDecision();
        f.setDecision(decision);
        if (deletionTransport != null && !deletionTransport.isBlank()) {
            f.setDeletionTransport(deletionTransport.trim());
        }
        if (decision == Decision.KEEP || decision == Decision.RETIRE) {
            f.setVerification(VerificationStatus.NOT_REQUIRED);
            f.setVerifiedAt(Instant.now().toString());
        } else if (before != decision && f.getVerification() == VerificationStatus.NOT_REQUIRED) {
            f.setVerification(VerificationStatus.PENDING);
            f.setVerifiedAt(null);
        }
        repo.save(f);
        audit.record(actor, "DECISION_SET", "FINDING", id, "decision", before.name(), decision.name(),
                join(f.getObjectName(), note, deletionTransport));
        return f;
    }

    @Transactional
    public AtcFinding setOwner(String id, String owner, String note, String actor) {
        if (owner == null || owner.isBlank()) throw new IllegalArgumentException("Owner must not be empty");
        AtcFinding f = load(id);
        String before = f.getOwner();
        f.setOwner(owner.trim());
        repo.save(f);
        audit.record(actor, "OWNER_SET", "FINDING", id, "owner", before, owner.trim(), note);
        return f;
    }

    @Transactional
    public AtcFinding setVerification(String id, String statusRaw, String evidence, String actor) {
        AtcFinding f = load(id);
        VerificationStatus status = VerificationStatus.parse(statusRaw);
        if (status == VerificationStatus.DONE && (evidence == null || evidence.isBlank())) {
            throw new IllegalArgumentException("Verification needs evidence — the re-check run, transport or "
                    + "test reference that proves the finding is gone.");
        }
        VerificationStatus before = f.getVerification();
        f.setVerification(status);
        if (status == VerificationStatus.DONE || status == VerificationStatus.FAILED) {
            f.setVerifiedAt(Instant.now().toString());
            if (evidence != null && !evidence.isBlank()) f.setEvidence(evidence.trim());
        }
        repo.save(f);
        audit.record(actor, "VERIFICATION_SET", "FINDING", id, "verification", before.name(), status.name(),
                evidence);
        return f;
    }

    private AtcFinding load(String id) {
        return repo.findById(id).orElseThrow(() -> new IllegalArgumentException("Finding not found: " + id));
    }

    private static String join(String object, String note, String transport) {
        StringBuilder b = new StringBuilder(object == null ? "" : object);
        if (transport != null && !transport.isBlank()) b.append(" · transport ").append(transport);
        if (note != null && !note.isBlank()) b.append(" · ").append(note);
        return b.toString();
    }
}
