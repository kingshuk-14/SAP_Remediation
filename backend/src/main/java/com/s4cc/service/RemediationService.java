package com.s4cc.service;

import com.s4cc.domain.*;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.AtcFindingRepository;
import com.s4cc.repo.RemediationRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic rule pack. Prepared artifacts return their curated output; edited or uploaded
 * sources go through the regex rules below. Nothing is ever claimed as "resolved".
 */
@Service
public class RemediationService {

    private final RemediationRunRepository runRepo;
    private final AtcFindingRepository findingRepo;

    public RemediationService(RemediationRunRepository runRepo, AtcFindingRepository findingRepo) {
        this.runRepo = runRepo;
        this.findingRepo = findingRepo;
    }

    @Transactional
    public ApiDtos.RemediationResult remediate(Artifact artifact, String source) {
        String ecc = source == null ? artifact.getEccSource() : source;
        boolean prepared = artifact.isSample() && artifact.getRemediatedSource() != null
                && ecc.equals(artifact.getEccSource());

        String code;
        List<RemediationNote> notes;
        if (prepared) {
            code = artifact.getRemediatedSource();
            notes = new ArrayList<>(artifact.getPreparedNotes());
        } else {
            RuleResult result = applyRules(ecc);
            code = result.code();
            notes = result.notes();
        }

        List<ApiDtos.DiffLine> diff = diff(ecc, code);
        String runId = UUID.randomUUID().toString();
        runRepo.save(new RemediationRun(runId, artifact.getId(), code, Instant.now(), prepared, notes));

        List<ApiDtos.FindingDto> findings = findingRepo
                .search(artifact.getObjectName()).stream()
                .map(this::toFinding)
                .toList();

        int linesChanged = (int) diff.stream().filter(d -> !"same".equals(d.type())).count();
        return new ApiDtos.RemediationResult(artifact.getId(), code, notes.stream().map(this::toNote).toList(),
                diff, findings, prepared, linesChanged, notes.size(), artifact.getHours());
    }

    record RuleResult(String code, List<RemediationNote> notes) {
    }

    RuleResult applyRules(String src) {
        String out = src;
        List<RemediationNote> notes = new ArrayList<>();

        if (Pattern.compile("\\bkonv\\b", Pattern.CASE_INSENSITIVE).matcher(out).find()) {
            out = out.replaceAll("(?i)\\bkonv\\b", "prcd_elements");
            notes.add(new RemediationNote("KONV replaced by PRCD_ELEMENTS", "SAP Note 2267308 · SD pricing data model",
                    "Obsolete pricing table access rewritten to PRCD_ELEMENTS. Verify field names against the target release.",
                    NoteType.AUTO, "P1,Auto-fix,Table"));
        }
        if (out.matches("(?s).*CALL TRANSACTION 'MB11'.*")) {
            out = out.replace("CALL TRANSACTION 'MB11'", "CALL TRANSACTION 'MIGO'");
            notes.add(new RemediationNote("Obsolete transaction MB11 replaced", "Simplification List · MM-IM",
                    "Dialog transaction pointed at MIGO. Validate the screen flow and default parameters manually.",
                    NoteType.AUTO, "P2,Auto-fix"));
        }
        if (Pattern.compile("TYPE c LENGTH 18", Pattern.CASE_INSENSITIVE).matcher(out).find()
                || Pattern.compile("\\(\\s*18\\s*\\)\\s*TYPE c", Pattern.CASE_INSENSITIVE).matcher(out).find()) {
            out = out.replaceAll("(?i)TYPE c LENGTH 18", "TYPE matnr");
            out = out.replaceAll("(?i)\\(\\s*18\\s*\\)\\s*TYPE c", "TYPE matnr");
            notes.add(new RemediationNote("Material number length extended to 40", "Simplification List · Cross-topic",
                    "Hard-coded 18-character field replaced with the MATNR data type.", NoteType.AUTO, "P1,Auto-fix"));
        }
        Matcher lenCheck = Pattern.compile("(strlen\\s*\\(\\s*\\w*matnr\\w*\\s*\\)\\s*<>\\s*)18",
                Pattern.CASE_INSENSITIVE).matcher(out);
        if (lenCheck.find()) {
            out = lenCheck.replaceAll("$1 40");
            notes.add(new RemediationNote("Hard-coded material length check", "Simplification List · Cross-topic",
                    "Length comparison adjusted to 40 characters; prefer an initial-value check.", NoteType.AUTO,
                    "P1,Auto-fix"));
        }
        if (Pattern.compile("\\b(vbuk|vbup)\\b", Pattern.CASE_INSENSITIVE).matcher(out).find()) {
            notes.add(new RemediationNote("VBUK / VBUP status tables removed", "Simplification List · SD status tables",
                    "Table access flagged. VBUK is no longer filled — read status fields from VBAK / VBAP / LIKP and obtain functional sign-off.",
                    NoteType.REVIEW, "P1,Manual review"));
        }
        if (Pattern.compile("\\bselect\\b", Pattern.CASE_INSENSITIVE).matcher(out).find()
                && !Pattern.compile("\\border by\\b", Pattern.CASE_INSENSITIVE).matcher(out).find()) {
            notes.add(new RemediationNote("SELECT without ORDER BY", "ATC check · SELECT_ORDER",
                    "Result order is not deterministic. Add ORDER BY on the primary key before the loop.",
                    NoteType.REVIEW, "P3,Manual review"));
        }
        if (Pattern.compile("HEADER LINE", Pattern.CASE_INSENSITIVE).matcher(out).find()) {
            notes.add(new RemediationNote("Obsolete internal table HEADER LINE", "ABAP release 7.40+",
                    "Remove the implicit header line and use a work area or field symbol in the LOOP.",
                    NoteType.REVIEW, "Manual review"));
        }
        if (out.equals(src)) {
            notes.add(new RemediationNote("No deterministic rule matched", "Manual assessment required",
                    "The rule pack could not transform this file automatically. Review the ATC findings and adapt the code by hand.",
                    NoteType.REVIEW, "Manual review"));
        }
        return new RuleResult(out, notes);
    }

    /** Longest-common-subsequence line diff; line numbers are for the new side only. */
    List<ApiDtos.DiffLine> diff(String a, String b) {
        String[] A = a.split("\n", -1);
        String[] B = b.split("\n", -1);
        int n = A.length, m = B.length;
        int[][] dp = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                dp[i][j] = A[i].equals(B[j]) ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
            }
        }
        List<ApiDtos.DiffLine> out = new ArrayList<>();
        int i = 0, j = 0, line = 0;
        while (i < n && j < m) {
            if (A[i].equals(B[j])) {
                line++;
                out.add(new ApiDtos.DiffLine("same", A[i], line));
                i++;
                j++;
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                out.add(new ApiDtos.DiffLine("del", A[i], 0));
                i++;
            } else {
                line++;
                out.add(new ApiDtos.DiffLine("add", B[j], line));
                j++;
            }
        }
        while (i < n) {
            out.add(new ApiDtos.DiffLine("del", A[i++], 0));
        }
        while (j < m) {
            line++;
            out.add(new ApiDtos.DiffLine("add", B[j++], line));
        }
        return out;
    }

    ApiDtos.NoteDto toNote(RemediationNote n) {
        return new ApiDtos.NoteDto(n.getTitle(), n.getReference(), n.getDetail(),
                n.getType() == null ? "AUTO" : n.getType().name(),
                n.getTags() == null ? "" : n.getTags());
    }

    private ApiDtos.FindingDto toFinding(AtcFinding f) {
        return new ApiDtos.FindingDto(f.getId(), f.getObjectName(), f.getModule().getCode(), f.getCheckText(),
                f.getShortText(), f.getSi(), f.getRef(), f.getPriority(), f.isAutoFix(), f.getSource());
    }
}
