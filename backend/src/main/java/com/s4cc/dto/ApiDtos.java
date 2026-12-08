package com.s4cc.dto;

import java.util.List;

/** Wire format for the React client. Kept deliberately flat and explicit. */
public final class ApiDtos {

    private ApiDtos() {
    }

    public record ModuleRow(String code, String name, String color, int total, int ready, int remediated,
                            int inProgress, int blocked, int idle, double pct) {
    }

    public record Stage(String label, int value, String unit, double pct) {
    }

    public record Summary(int objects, int findings, int p1, int p2, int p3, int auto, double autoPct,
                          int hours, int ready, int approved, int remediated, int blocked, int inProgress,
                          int activeImpediments, int critical, int high, int medium, double completion) {
    }

    public record Readiness(double scopePct, int approved, int review, int blocked, int hours) {
    }

    public record TopItem(String label, int count, String ref, int auto, int pct) {
    }

    public record NextAction(String num, String title, String sub, String act) {
    }

    /** Findings per module split by priority — feeds the stacked column chart. */
    public record ModuleFindings(String code, String name, int total, int p1, int p2, int p3, int auto) {
    }

    public record Dashboard(String dataset, String sourceLabel, String target, String mode, String generatedAt,
                            Summary summary, List<ModuleRow> modules, List<Stage> pipeline,
                            Readiness readiness, List<TopItem> topItems, List<NextAction> nextActions,
                            List<ModuleFindings> findingsByModule) {
    }

    public record NoteDto(String title, String ref, String detail, String type, String tags) {
    }

    public record DiffLine(String type, String text, int line) {
    }

    public record FindingDto(String id, String object, String module, String check, String shortText, String si,
                             String ref, int priority, boolean auto, String source) {
    }

    public record RemediationResult(String artifactId, String code, List<NoteDto> notes, List<DiffLine> diff,
                                    List<FindingDto> findings, boolean usedPrepared, int linesChanged,
                                    int rulesApplied, double hours) {
    }

    public record ImpedimentDto(String id, String severity, String title, String detail, String module, String owner,
                                String initials, String status, int age) {
    }

    public record ArtifactSummary(String id, String name, String object, String module, double hours, int lines,
                                  boolean sample, boolean uploaded, boolean approved, String approvedAt, int noteCount) {
    }

    public record ArtifactDto(ArtifactSummary summary, String ecc, String s4, List<NoteDto> notes,
                              boolean hasRun, String lastRunAt) {
    }

    public record ImportResult(String name, int rows, int findings, int objects, int modules, List<String> warnings) {
    }

    public record SourceImportResult(int added, int skipped, List<String> files, List<String> warnings) {
    }

    public record Meta(String dataset, String sourceLabel, String target, String mode, int objects, int findings,
                       int artifacts, int approved, String exportedAt, String generatedAt) {
    }

    public record Message(String message) {
    }
}
