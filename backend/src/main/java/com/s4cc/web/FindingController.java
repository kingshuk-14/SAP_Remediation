package com.s4cc.web;

import com.s4cc.domain.*;
import com.s4cc.dto.WorkDtos;
import com.s4cc.repo.AtcFindingRepository;
import com.s4cc.repo.ObjectUsageRepository;
import com.s4cc.service.AuditService;
import com.s4cc.service.DecisionService;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/findings")
public class FindingController {

    private final AtcFindingRepository repo;
    private final ObjectUsageRepository usageRepo;
    private final DecisionService decisionService;
    private final AuditService audit;

    public FindingController(AtcFindingRepository repo, ObjectUsageRepository usageRepo,
                             DecisionService decisionService, AuditService audit) {
        this.repo = repo;
        this.usageRepo = usageRepo;
        this.decisionService = decisionService;
        this.audit = audit;
    }

    @GetMapping
    public List<WorkDtos.WorkItem> list(@RequestParam(required = false) String q,
                                        @RequestParam(required = false, name = "pri") String priority,
                                        @RequestParam(required = false) String module,
                                        @RequestParam(required = false) String decision,
                                        @RequestParam(required = false) String band,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(required = false, defaultValue = "400") int limit) {
        Map<String, ObjectUsage> usage = usageMap();
        boolean includeClosed = "closed".equalsIgnoreCase(status) || "all".equalsIgnoreCase(status);
        return repo.findAll().stream()
                .filter(f -> includeClosed || !f.isClosed())
                .filter(f -> priority == null || priority.isBlank() || priority.equals("all")
                        || String.valueOf(f.getPriority()).equals(priority))
                .filter(f -> module == null || module.isBlank() || module.equals("all")
                        || f.getModule().getCode().equalsIgnoreCase(module))
                .filter(f -> decision == null || decision.isBlank() || decision.equals("all")
                        || f.getDecision().name().equalsIgnoreCase(decision))
                .filter(f -> {
                    if (band == null || band.isBlank() || band.equals("all")) return true;
                    UsageBand b = UsageBand.of(callsOf(usage, f.getObjectName()));
                    return b.name().equalsIgnoreCase(band);
                })
                .filter(f -> {
                    if (q == null || q.isBlank()) return true;
                    String term = q.toLowerCase(Locale.ROOT);
                    return f.getObjectName().toLowerCase(Locale.ROOT).contains(term)
                            || f.getCheckText().toLowerCase(Locale.ROOT).contains(term)
                            || (f.getNoteNo() != null && f.getNoteNo().contains(term))
                            || (f.getOwner() != null && f.getOwner().toLowerCase(Locale.ROOT).contains(term));
                })
                .sorted(Comparator.comparingInt(AtcFinding::getPriority)
                        .thenComparing(AtcFinding::getObjectName))
                .limit(Math.max(1, Math.min(limit, 2000)))
                .map(f -> toItem(f, usage))
                .collect(Collectors.toList());
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable String id) {
        AtcFinding f = repo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Finding not found: " + id));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("item", toItem(f, usageMap()));
        out.put("audit", audit.forEntity(id).stream().map(a -> new WorkDtos.AuditRow(a.getId(), a.getAt(),
                a.getActor(), a.getAction(), a.getEntityType(), a.getEntityId(), a.getField(), a.getPrevValue(),
                a.getNewValue(), a.getDetail())).toList());
        return out;
    }

    @PutMapping("/{id}/decision")
    public WorkDtos.WorkItem setDecision(@PathVariable String id,
                                         @RequestBody WorkDtos.DecisionRequest body,
                                         @RequestHeader(value = "X-Actor", required = false) String actor) {
        decisionService.setDecision(id, body.decision(), body.deletionTransport(), body.note(), actor);
        return toItem(repo.findById(id).orElseThrow(), usageMap());
    }

    @PutMapping("/{id}/owner")
    public WorkDtos.WorkItem setOwner(@PathVariable String id,
                                      @RequestBody WorkDtos.OwnerRequest body,
                                      @RequestHeader(value = "X-Actor", required = false) String actor) {
        decisionService.setOwner(id, body.owner(), body.note(), actor);
        return toItem(repo.findById(id).orElseThrow(), usageMap());
    }

    @PutMapping("/{id}/verification")
    public WorkDtos.WorkItem setVerification(@PathVariable String id,
                                             @RequestBody WorkDtos.VerificationRequest body,
                                             @RequestHeader(value = "X-Actor", required = false) String actor) {
        decisionService.setVerification(id, body.status(), body.evidence(), actor);
        return toItem(repo.findById(id).orElseThrow(), usageMap());
    }

    private Map<String, ObjectUsage> usageMap() {
        Map<String, ObjectUsage> map = new HashMap<>();
        usageRepo.findAll().forEach(u -> map.put(u.getObjectName().toUpperCase(Locale.ROOT), u));
        return map;
    }

    private static Long callsOf(Map<String, ObjectUsage> usage, String object) {
        ObjectUsage u = usage.get(object.toUpperCase(Locale.ROOT));
        return u == null ? null : u.getCalls();
    }

    static WorkDtos.WorkItem toItem(AtcFinding f, Map<String, ObjectUsage> usage) {
        ObjectUsage u = usage.get(f.getObjectName().toUpperCase(Locale.ROOT));
        Long calls = u == null ? null : u.getCalls();
        return new WorkDtos.WorkItem(f.getId(), f.getObjectName(), f.getObjectType(), f.getModule().getCode(),
                f.getModule().getLabel(), f.getCheckText(), f.getCheckId(), f.getShortText(), f.getSi(),
                f.getNoteNo(), f.getPriority(), f.isQuickFix(), f.getPkg(), f.getLine(), f.getSource(),
                f.getDecision().name(), f.getOwner(), f.getDeletionTransport(), f.getVerification().name(),
                f.getVerifiedAt(), f.getEvidence(), calls == null ? -1 : calls,
                UsageBand.of(calls).name(), u == null ? null : u.getLastUsed(), f.isClosed(), f.getClosedAt(),
                f.getFirstSeen(), f.getLastSeen());
    }
}
