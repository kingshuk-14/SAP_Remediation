package com.s4cc.service;

import com.s4cc.abap.Rule;
import com.s4cc.abap.RuleRegistry;
import com.s4cc.abap.Safety;
import com.s4cc.abap.Transformer;
import com.s4cc.domain.Artifact;
import com.s4cc.domain.NoteType;
import com.s4cc.domain.RemediationNote;
import com.s4cc.domain.RemediationRun;
import com.s4cc.dto.TransformDtos;
import com.s4cc.repo.ArtifactRepository;
import com.s4cc.repo.RemediationRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Runs the rule pack, stores the result and builds the delivery bundle. */
@Service
public class CodeRemediationService {

    private final ArtifactRepository artifactRepo;
    private final RemediationRunRepository runRepo;
    private final AuditService audit;

    public CodeRemediationService(ArtifactRepository artifactRepo, RemediationRunRepository runRepo,
                                  AuditService audit) {
        this.artifactRepo = artifactRepo;
        this.runRepo = runRepo;
        this.audit = audit;
    }

    @Transactional
    public TransformDtos.ResultDto transform(String artifactId, String sourceOverride, String actor) {
        Artifact a = artifactRepo.findById(artifactId)
                .orElseThrow(() -> new NoSuchElementException("Artifact not found: " + artifactId));
        String source = sourceOverride != null && !sourceOverride.isBlank() ? sourceOverride : a.getEccSource();
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("No source to transform. Upload an ABAP file first.");
        }

        Transformer.Output out = Transformer.transform(source);
        List<RemediationNote> notes = toNotes(out);

        RemediationRun run = new RemediationRun("RUN-" + UUID.randomUUID().toString().substring(0, 8), a.getId(),
                out.getCode(), Instant.now(), false, notes);
        runRepo.save(run);

        a.setLastRunCode(out.getCode());
        a.setLastRunAt(run.getCreatedAt());
        a.setLastRunNotesJson(String.join("\n", out.getRejected()));
        artifactRepo.save(a);

        audit.record(actor, "CODE_TRANSFORM", "ARTIFACT", a.getId(), "rules",
                null, out.getAutoCount() + " AUTO · " + out.getReviewCount() + " REVIEW",
                "run " + run.getId() + (out.isStable() ? " (stable)" : " (UNSTABLE — second pass rewrote again)"));

        return toDto(a, out, run.getCreatedAt().toString());
    }

    @Transactional
    public TransformDtos.BatchSummary transformAll(String actor) {
        List<TransformDtos.BatchRow> rows = new ArrayList<>();
        int auto = 0, review = 0, guidance = 0, unstable = 0;
        for (Artifact a : artifactRepo.findAllByOrderByNameAsc()) {
            if (a.getEccSource() == null || a.getEccSource().isBlank()) {
                rows.add(new TransformDtos.BatchRow(a.getId(), a.getName(), 0, 0, 0, true, false, null));
                continue;
            }
            Transformer.Output out = Transformer.transform(a.getEccSource());
            List<RemediationNote> notes = toNotes(out);
            RemediationRun run = new RemediationRun("RUN-" + UUID.randomUUID().toString().substring(0, 8),
                    a.getId(), out.getCode(), Instant.now(), false, notes);
            runRepo.save(run);
            a.setLastRunCode(out.getCode());
            a.setLastRunAt(run.getCreatedAt());
            artifactRepo.save(a);
            auto += out.getAutoCount();
            review += out.getReviewCount();
            guidance += out.getGuidanceCount();
            if (!out.isStable()) unstable++;
            rows.add(new TransformDtos.BatchRow(a.getId(), a.getName(), out.getAutoCount(), out.getReviewCount(),
                    out.getGuidanceCount(), out.isStable(), true, run.getCreatedAt().toString()));
        }
        audit.record(actor, "CODE_TRANSFORM_BATCH", "PROGRAM", "ALL", "artifacts", null,
                rows.size() + " artifacts", auto + " AUTO · " + review + " REVIEW · " + guidance + " GUIDANCE");
        return new TransformDtos.BatchSummary(rows.size(), auto, review, guidance, unstable, rows);
    }

    @Transactional(readOnly = true)
    public TransformDtos.ResultDto lastRun(String artifactId) {
        Artifact a = artifactRepo.findById(artifactId)
                .orElseThrow(() -> new NoSuchElementException("Artifact not found: " + artifactId));
        var run = runRepo.findFirstByArtifactIdOrderByCreatedAtDesc(artifactId);
        if (run.isEmpty()) return null;
        // Recompute from the stored source so the reported counts and the code always agree.
        Transformer.Output out = Transformer.transform(a.getEccSource());
        return toDto(a, out, run.get().getCreatedAt().toString());
    }

    @Transactional(readOnly = true)
    public String download(String artifactId) {
        Artifact a = artifactRepo.findById(artifactId)
                .orElseThrow(() -> new NoSuchElementException("Artifact not found: " + artifactId));
        var run = runRepo.findFirstByArtifactIdOrderByCreatedAtDesc(artifactId);
        if (run.isEmpty()) {
            throw new IllegalStateException("Run the transformation before downloading.");
        }
        return run.get().getCode();
    }

    /** ZIP: remediated sources, a changelog and the outstanding review list. */
    @Transactional(readOnly = true)
    public byte[] packageZip() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        StringBuilder changelog = new StringBuilder("# Code transformation changelog\n\n");
        changelog.append("Generated ").append(Instant.now()).append("\n\n");
        StringBuilder review = new StringBuilder("# Requires review before activation\n\n");
        StringBuilder manifest = new StringBuilder("{\n  \"generated\": \"").append(Instant.now()).append("\",\n"
                + "  \"engine\": \"statement-level rule pack\",\n  \"artifacts\": [");

        int files = 0, auto = 0, rev = 0;
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            List<Artifact> artifacts = artifactRepo.findAllByOrderByNameAsc();
            for (Artifact a : artifacts) {
                if (a.getEccSource() == null || a.getEccSource().isBlank()) continue;
                Transformer.Output out = Transformer.transform(a.getEccSource());
                String path = "remediated/" + a.getModule().getCode() + "/" + a.getName();
                zip.putNextEntry(new ZipEntry(path));
                zip.write(out.getCode().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();

                changelog.append("\n## ").append(a.getName()).append("\n\n");
                changelog.append("- module: ").append(a.getModule().getCode()).append("\n");
                changelog.append("- AUTO: ").append(out.getAutoCount())
                        .append(" · REVIEW: ").append(out.getReviewCount())
                        .append(" · GUIDANCE: ").append(out.getGuidanceCount()).append("\n");
                changelog.append("- fixed point: ").append(out.isStable() ? "yes" : "**NO — engine instability**")
                        .append("\n\n");
                if (!out.getChanges().isEmpty()) {
                    changelog.append("| line | rule | safety | before → after |\n|---|---|---|---|\n");
                    for (Transformer.Change c : out.getChanges()) {
                        changelog.append("| ").append(c.getLine()).append(" | ").append(c.getRuleId())
                                .append(" | ").append(c.getSafety()).append(" | `")
                                .append(c.getBefore().replace("|", "\\|")).append("` → `")
                                .append(c.getAfter().replace("|", "\\|")).append("` |\n");
                    }
                    changelog.append("\n");
                }
                for (Transformer.Change c : out.getChanges()) {
                    if (c.getSafety() == Safety.AUTO) continue;
                    review.append("- **").append(a.getName()).append("** line ").append(c.getLine())
                            .append(" — ").append(c.getRuleId()).append(": ").append(c.getRationale())
                            .append(" _(").append(c.getNoteRef()).append(")_\n");
                }
                for (String r : out.getRejected()) {
                    review.append("- **").append(a.getName()).append("** ").append(r).append("\n");
                }

                if (files > 0) manifest.append(",");
                manifest.append("\n    {\"name\": \"").append(a.getName()).append("\", \"module\": \"")
                        .append(a.getModule().getCode()).append("\", \"file\": \"").append(path)
                        .append("\", \"auto\": ").append(out.getAutoCount())
                        .append(", \"review\": ").append(out.getReviewCount())
                        .append(", \"guidance\": ").append(out.getGuidanceCount())
                        .append(", \"stable\": ").append(out.isStable()).append("}");
                files++;
                auto += out.getAutoCount();
                rev += out.getReviewCount();
            }
            manifest.append("\n  ],\n  \"totals\": {\"files\": ").append(files).append(", \"auto\": ").append(auto)
                    .append(", \"review\": ").append(rev).append("}\n}\n");

            review.append("\n## Nothing here is compiled\n\nThese files were rewritten by a rule pack, not by the ABAP "
                    + "compiler. Run ATC with the S/4HANA readiness variant after activating, then import the result "
                    + "as a re-check so closure is proven by absence rather than by intention.\n");

            put(zip, "CHANGELOG.md", changelog.toString());
            put(zip, "REVIEW-REQUIRED.md", review.toString());
            put(zip, "manifest.json", manifest.toString());
            put(zip, "README.md", readme(files, auto, rev));
        }
        return bos.toByteArray();
    }

    private static void put(ZipOutputStream zip, String name, String body) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(body.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String readme(int files, int auto, int rev) {
        return "# Remediated ABAP source package\n\n"
                + files + " file(s) · " + auto + " automatic rewrites · " + rev + " items needing review.\n\n"
                + "## How to use this\n\n"
                + "1. Read `CHANGELOG.md` — every rewrite is listed with the line, the rule and the SAP reference.\n"
                + "2. Read `REVIEW-REQUIRED.md` — these are **not** finished. Each one needs a developer decision.\n"
                + "3. Activate in a development client and fix what the compiler rejects.\n"
                + "4. Run ATC with the S/4HANA readiness variant, export the result, import it as a re-check.\n\n"
                + "## What was guaranteed, and what was not\n\n"
                + "Guaranteed: no statement was rewritten without a rule that could account for every word it "
                + "removed, and no statement outside a rule's match was touched.\n\n"
                + "Not guaranteed: that the result compiles or that behaviour is preserved. Nothing in this "
                + "pipeline has access to an ABAP compiler. Treat this package as a reviewed starting point for a "
                + "developer, never as a deployable change.\n";
    }

    private static List<RemediationNote> toNotes(Transformer.Output out) {
        List<RemediationNote> notes = new ArrayList<>();
        for (Transformer.Change c : out.getChanges()) {
            NoteType type = switch (c.getSafety()) {
                case AUTO -> NoteType.AUTO;
                case REVIEW -> NoteType.REVIEW;
                default -> NoteType.GUIDANCE;
            };
            notes.add(new RemediationNote(c.getRuleTitle(), c.getNoteRef(), c.getRationale(), type,
                    "line " + c.getLine() + "," + c.getRuleId()));
        }
        return notes;
    }

    private static TransformDtos.ResultDto toDto(Artifact a, Transformer.Output out, String ranAt) {
        List<TransformDtos.ChangeDto> changes = out.getChanges().stream()
                .map(c -> new TransformDtos.ChangeDto(c.getLine(), c.getRuleId(), c.getRuleTitle(),
                        c.getSafety().name(), c.getBefore(), c.getAfter(), c.getRationale(), c.getNoteRef()))
                .toList();
        List<TransformDtos.RuleDto> rules = out.getChanges().stream()
                .map(Transformer.Change::getRuleId).distinct()
                .map(RuleRegistry::byId)
                .filter(r -> r != null)
                .map(r -> new TransformDtos.RuleDto(r.getId(), r.getTitle(), r.getSafety().name(), r.getCategory(),
                        r.getRationale(), r.getNoteRef()))
                .toList();
        int linesBefore = a.getEccSource() == null ? 0 : a.getEccSource().split("\n", -1).length;
        int linesAfter = out.getCode().split("\n", -1).length;
        return new TransformDtos.ResultDto(a.getId(), a.getName(), a.getObjectName(), a.getModule().getCode(),
                out.getCode(), changes, rules, out.getAutoCount(), out.getReviewCount(), out.getGuidanceCount(),
                out.getResidualReviewItems(), out.isStable(), out.getRejected(), ranAt, linesBefore, linesAfter,
                a.isApproved());
    }
}
