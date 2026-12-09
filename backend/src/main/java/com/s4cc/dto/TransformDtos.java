package com.s4cc.dto;

import java.util.List;

/** Wire format for code transformation runs. */
public final class TransformDtos {

    private TransformDtos() {
    }

    public record ChangeDto(int line, String ruleId, String ruleTitle, String safety, String before, String after,
                            String rationale, String noteRef) {
    }

    public record RuleDto(String id, String title, String safety, String category, String rationale, String noteRef) {
    }

    public record ResultDto(String artifactId, String name, String objectName, String module, String code,
                            List<ChangeDto> changes, List<RuleDto> rulesApplied, int autoApplied, int reviewRequired,
                            int guidanceEmitted, int residualItems, boolean stable, List<String> rejected,
                            String ranAt, int linesBefore, int linesAfter, boolean approved) {
    }

    public record BatchRow(String artifactId, String name, int auto, int review, int guidance, boolean stable,
                           boolean hasRun, String lastRunAt) {
    }

    public record BatchSummary(int artifacts, int auto, int review, int guidance, int unstable,
                               List<BatchRow> rows) {
    }
}
