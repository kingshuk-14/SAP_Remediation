package com.s4cc.web;

import com.s4cc.domain.AtcFinding;
import com.s4cc.domain.Decision;
import com.s4cc.domain.VerificationStatus;
import com.s4cc.dto.WorkDtos;
import com.s4cc.repo.AtcFindingRepository;
import com.s4cc.repo.ImportBatchRepository;
import com.s4cc.repo.ObjectUsageRepository;
import com.s4cc.service.AuditService;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api")
public class GovernanceController {

    private final AtcFindingRepository findingRepo;
    private final ObjectUsageRepository usageRepo;
    private final ImportBatchRepository batchRepo;
    private final AuditService audit;

    public GovernanceController(AtcFindingRepository findingRepo, ObjectUsageRepository usageRepo,
                                ImportBatchRepository batchRepo, AuditService audit) {
        this.findingRepo = findingRepo;
        this.usageRepo = usageRepo;
        this.batchRepo = batchRepo;
        this.audit = audit;
    }

    /** Decision and verification roll-up used by the overview page. */
    @GetMapping("/scope")
    public WorkDtos.Scope scope() {
        List<AtcFinding> all = findingRepo.findAll();
        int open = 0, closed = 0, undecided = 0, fix = 0, retire = 0, replace = 0, keep = 0;
        int verified = 0, pending = 0, inProgress = 0, failed = 0, quickFix = 0;
        for (AtcFinding f : all) {
            if (f.isClosed()) closed++;
            else open++;
            switch (f.getDecision()) {
                case FIX -> fix++;
                case RETIRE -> retire++;
                case REPLACE -> replace++;
                case KEEP -> keep++;
                default -> undecided++;
            }
            switch (f.getVerification()) {
                case DONE -> verified++;
                case IN_PROGRESS -> inProgress++;
                case FAILED -> failed++;
                case NOT_REQUIRED -> { /* counted under its decision */ }
                default -> pending++;
            }
            if (f.isQuickFix()) quickFix++;
        }
        int hot = 0, warm = 0, cold = 0, unused = 0, unknown = 0;
        long unusedObjects = usageRepo.findAll().stream().filter(u -> u.getCalls() == 0).count();
        for (com.s4cc.domain.ObjectUsage u : usageRepo.findAll()) {
            switch (u.getBand()) {
                case HOT -> hot++;
                case WARM -> warm++;
                case COLD -> cold++;
                case UNUSED -> unused++;
                default -> unknown++;
            }
        }
        List<WorkDtos.BatchRow> batches = batchRepo.findAllByOrderByAtDesc().stream()
                .map(b -> new WorkDtos.BatchRow(b.getId(), b.getKind(), b.getFileName(), b.getActor(), b.getAt(),
                        b.getRows(), b.getInserted(), b.getUpdated(), b.getReopened(), b.getClosed(),
                        b.getMarkedDoneNotClosed(), b.getNote()))
                .toList();
        return new WorkDtos.Scope(all.size(), open, closed, undecided, fix, retire, replace, keep, verified,
                pending, inProgress, failed, quickFix, hot, warm, cold, unused, unknown, unusedObjects, batches);
    }

    @GetMapping("/audit")
    public List<WorkDtos.AuditRow> audit(@RequestParam(required = false) String entityId,
                                         @RequestParam(required = false) String action,
                                         @RequestParam(required = false, defaultValue = "200") int limit) {
        List<com.s4cc.domain.AuditEvent> events;
        if (entityId != null && !entityId.isBlank()) events = audit.forEntity(entityId);
        else if (action != null && !action.isBlank()) events = audit.byAction(action, limit);
        else events = audit.recent(limit);
        List<WorkDtos.AuditRow> out = new ArrayList<>();
        for (com.s4cc.domain.AuditEvent a : events) {
            out.add(new WorkDtos.AuditRow(a.getId(), a.getAt(), a.getActor(), a.getAction(), a.getEntityType(),
                    a.getEntityId(), a.getField(), a.getPrevValue(), a.getNewValue(), a.getDetail()));
        }
        return out;
    }

    @GetMapping("/audit/actions")
    public List<String> actions() {
        return List.of("ATC_IMPORT", "USAGE_IMPORT", "DECISION_SET", "OWNER_SET", "VERIFICATION_SET",
                "VERIFICATION_CONTRADICTED", "ARTIFACT_APPROVED", "ARTIFACT_UNAPPROVED");
    }
}
