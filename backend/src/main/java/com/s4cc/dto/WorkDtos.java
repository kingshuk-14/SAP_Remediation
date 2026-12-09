package com.s4cc.dto;

import java.util.List;

/** Wire format for the remediation governance features: work items, scoping, audit and import batches. */
public final class WorkDtos {

    private WorkDtos() {
    }

    /** One ATC finding plus everything the programme knows about it. */
    public record WorkItem(String id, String object, String objectType, String module, String moduleName,
                           String check, String checkId, String shortText, String si, String noteNo,
                           int priority, boolean quickFix, String pkg, int line, String source,
                           String decision, String owner, String deletionTransport, String verification,
                           String verifiedAt, String evidence, long usageCalls, String usageBand, String lastUsed,
                           boolean closed, String closedAt, String firstSeen, String lastSeen) {
    }

    public record AtcImportResult(String batchId, String mode, String fileName, String actor, String at, int rows,
                                  int inserted, int updated, int reopened, int closed, int newFindings,
                                  int markedDoneNotClosed, int quickFixAvailable, List<String> warnings,
                                  List<String> closedSamples) {
    }

    public record UsageImportResult(String batchId, String fileName, String actor, String at, int rows, int matched,
                                    int unmatched, int hot, int warm, int cold, int unused, List<String> warnings) {
    }

    public record BatchRow(String id, String kind, String fileName, String actor, String at, int rows, int inserted,
                           int updated, int reopened, int closed, int markedDoneNotClosed, String note) {
    }

    public record AuditRow(String id, String at, String actor, String action, String entityType, String entityId,
                           String field, String before, String after, String detail) {
    }

    public record Scope(int total, int open, int closed, int undecided, int fix, int retire, int replace, int keep,
                        int verified, int pending, int inProgress, int failed, int quickFixAvailable,
                        int hot, int warm, int cold, int unused, int unknown, long unusedObjects,
                        List<BatchRow> batches) {
    }

    public record DecisionRequest(String decision, String deletionTransport, String note) {
    }

    public record OwnerRequest(String owner, String note) {
    }

    public record VerificationRequest(String status, String evidence) {
    }
}
