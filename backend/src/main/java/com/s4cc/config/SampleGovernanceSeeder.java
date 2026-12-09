package com.s4cc.config;

import com.s4cc.domain.*;
import com.s4cc.repo.AtcFindingRepository;
import com.s4cc.repo.AuditEventRepository;
import com.s4cc.repo.ImportBatchRepository;
import com.s4cc.repo.ObjectUsageRepository;
import com.s4cc.service.AuditService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Gives the seeded demo a believable governance state: usage counters from a SCMON-style export and a
 * first week of decisions. It only ever runs on the sample dataset, and it is skipped the moment a real
 * import has replaced it.
 */
@Component
@Order(2)
public class SampleGovernanceSeeder implements ApplicationRunner {

    private static final List<String> OWNERS = List.of("A. Krishnan", "R. Menon", "M. Weber", "S. Iyer",
            "P. Nair", "J. Fischer");

    private final AtcFindingRepository findingRepo;
    private final ObjectUsageRepository usageRepo;
    private final ImportBatchRepository batchRepo;
    private final AuditEventRepository auditRepo;
    private final AuditService audit;

    public SampleGovernanceSeeder(AtcFindingRepository findingRepo, ObjectUsageRepository usageRepo,
                                  ImportBatchRepository batchRepo, AuditEventRepository auditRepo,
                                  AuditService audit) {
        this.findingRepo = findingRepo;
        this.usageRepo = usageRepo;
        this.batchRepo = batchRepo;
        this.auditRepo = auditRepo;
        this.audit = audit;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed();
    }

    @Transactional
    public void seed() {
        List<AtcFinding> all = findingRepo.findAll();
        if (all.isEmpty()) return;
        boolean allSample = all.stream().allMatch(f -> "Sample".equals(f.getSource()));
        if (!allSample) return;
        if (usageRepo.count() > 0) return;

        String at = Instant.now().toString();

        // Usage: deterministic split across the objects that actually carry findings.
        List<String> objects = all.stream().map(AtcFinding::getObjectName).distinct().sorted().toList();
        int i = 0;
        for (String obj : objects) {
            long calls;
            int bucket = i % 10;
            if (bucket == 0) calls = 0;
            else if (bucket <= 2) calls = 3 + (i * 7L) % 40;
            else if (bucket <= 6) calls = 120 + (i * 31L) % 800;
            else calls = 1500 + (i * 97L) % 9000;
            usageRepo.save(new ObjectUsage(obj, calls, calls == 0 ? null : "2026-1" + (1 + i % 2) + "-14",
                    "SCMON", at));
            i++;
        }

        // Decisions: unused -> retire candidate, quick fix -> fix, rest a mix. Verified where a re-check ran.
        int n = 0;
        for (AtcFinding f : all) {
            ObjectUsage u = usageRepo.findById(f.getObjectName()).orElse(null);
            boolean unused = u != null && u.getCalls() == 0;
            boolean quick = f.isQuickFix() || f.isAutoFix();
            if (f.isAutoFix()) f.setQuickFix(true);
            if (unused && n % 3 == 0) {
                f.setDecision(Decision.RETIRE);
                f.setDeletionTransport("ECC" + String.format("K9%02d", 1 + n % 9));
                f.setVerification(VerificationStatus.NOT_REQUIRED);
                f.setVerifiedAt(at);
            } else if (quick && n % 2 == 0) {
                f.setDecision(Decision.FIX);
                f.setVerification(n % 6 == 0 ? VerificationStatus.DONE : VerificationStatus.PENDING);
                if (f.getVerification() == VerificationStatus.DONE) {
                    f.setVerifiedAt(at);
                    f.setEvidence("Sample re-check run — ATC W1 report, finding no longer returned");
                }
            } else if (n % 7 == 0) {
                f.setDecision(Decision.KEEP);
                f.setVerification(VerificationStatus.NOT_REQUIRED);
            } else if (n % 5 == 0) {
                f.setDecision(Decision.REPLACE);
                f.setVerification(VerificationStatus.IN_PROGRESS);
            }
            if (f.getDecision() != Decision.UNDECIDED) {
                f.setOwner(OWNERS.get(n % OWNERS.size()));
            }
            findingRepo.save(f);
            n++;
        }

        if (!batchRepo.existsById("B-SAMPLE1")) batchRepo.save(new ImportBatch("B-SAMPLE1", "ATC", "atc_readiness_2025_sample.xlsx", "S. Iyer", at,
                all.size(), all.size(), 0, 0, 0, 0, "Sample readiness export — 8 modules"));
        if (!batchRepo.existsById("B-SAMPLE2")) batchRepo.save(new ImportBatch("B-SAMPLE2", "USAGE", "scmon_susg_12m_sample.csv", "S. Iyer", at,
                objects.size(), objects.size(), objects.size(), 0, 0, 0,
                "SCMON + SUSG, 12 months of production usage"));
        audit.record("system", "ATC_IMPORT", "BATCH", "B-SAMPLE1", "file", null,
                "atc_readiness_2025_sample.xlsx", "Sample dataset seeded");
        audit.record("system", "USAGE_IMPORT", "BATCH", "B-SAMPLE2", "file", null,
                "scmon_susg_12m_sample.csv", "Sample dataset seeded");
    }
}
