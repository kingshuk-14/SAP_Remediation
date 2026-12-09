package com.s4cc.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.s4cc.domain.Artifact;
import com.s4cc.llm.LlmClient;
import com.s4cc.llm.LlmException;
import com.s4cc.llm.LlmRequest;
import com.s4cc.llm.LlmSettings;
import com.s4cc.repo.ArtifactRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Turns a model answer into a reviewable proposal. The model is asked for strict JSON and the
 * answer is parsed defensively; a malformed answer becomes an error, never a silent code change.
 */
@Service
public class AiRemediationService {

    private final AiProposalRepository proposals;
    private final ArtifactRepository artifacts;
    private final LlmClient llm;
    private final LlmSettings settings;
    private final AuditService audit;
    private final ObjectMapper mapper = new ObjectMapper();

    public AiRemediationService(AiProposalRepository proposals, ArtifactRepository artifacts, LlmClient llm,
                                LlmSettings settings, AuditService audit) {
        this.proposals = proposals;
        this.artifacts = artifacts;
        this.llm = llm;
        this.settings = settings;
        this.audit = audit;
    }

    public LlmSettings settings() {
        return settings;
    }

    @Transactional
    public AiProposal propose(String artifactId, String strategy, String extraInstructions, String actor) {
        Artifact a = artifacts.findById(artifactId)
                .orElseThrow(() -> new NoSuchElementException("Artifact not found: " + artifactId));
        if (a.getEccSource() == null || a.getEccSource().isBlank()) {
            throw new IllegalArgumentException("This artifact has no source. Upload an ABAP file first.");
        }

        String strat = strategy == null || strategy.isBlank() ? "minimal" : strategy.toLowerCase();
        LlmRequest req = new LlmRequest(systemPrompt(), userPrompt(a, strat, extraInstructions),
                settings.temperature(), settings.maxTokens());

        long t0 = System.currentTimeMillis();
        String answer;
        try {
            answer = llm.complete(req);
        } catch (LlmException e) {
            throw new IllegalStateException("Model call failed: " + e.getMessage(), e);
        }
        long ms = System.currentTimeMillis() - t0;

        JsonNode parsed = parse(answer);
        String code = parsed.path("code").asText("");
        if (code.isBlank()) {
            throw new IllegalStateException("The model returned no code. Raw answer: "
                    + answer.substring(0, Math.min(400, answer.length())));
        }

        AiProposal p = new AiProposal();
        p.setId("AI-" + UUID.randomUUID().toString().substring(0, 8));
        p.setArtifactId(a.getId());
        p.setArtifactName(a.getName());
        p.setProvider(settings.provider());
        p.setModel(settings.model());
        p.setStrategy(strat);
        p.setSummary(truncate(parsed.path("summary").asText(""), 900));
        p.setRationale(truncate(parsed.path("rationale").asText(""), 2000));
        p.setWarnings(truncate(joinWarnings(parsed), 1200));
        p.setOriginalCode(a.getEccSource());
        p.setProposedCode(code);
        p.setStatus("PENDING");
        p.setCreatedBy(actor == null || actor.isBlank() ? "unknown" : actor);
        p.setCreatedAt(Instant.now().toString());
        p.setLatencyMs(ms);
        p.setSimulated("mock".equalsIgnoreCase(llm.name()));
        proposals.save(p);

        audit.record(actor, "AI_PROPOSAL_CREATED", "ARTIFACT", a.getId(), "proposal", null, p.getId(),
                settings.describe() + " · " + strat + " · " + ms + " ms");
        return p;
    }

    @Transactional
    public AiProposal decide(String id, boolean accept, String note, String actor) {
        AiProposal p = proposals.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Proposal not found: " + id));
        if (!"PENDING".equals(p.getStatus())) {
            throw new IllegalStateException("Proposal is already " + p.getStatus().toLowerCase());
        }
        Artifact a = artifacts.findById(p.getArtifactId())
                .orElseThrow(() -> new NoSuchElementException("Artifact no longer exists"));

        p.setStatus(accept ? "ACCEPTED" : "REJECTED");
        p.setDecidedBy(actor == null || actor.isBlank() ? "unknown" : actor);
        p.setDecidedAt(Instant.now().toString());
        proposals.save(p);

        if (accept) {
            a.setRemediatedSource(p.getProposedCode());
            a.setApproved(false);
            a.setApprovedAt(null);
            a.setApprovedBy(null);
            artifacts.save(a);
        }
        audit.record(actor, accept ? "AI_PROPOSAL_ACCEPTED" : "AI_PROPOSAL_REJECTED", "ARTIFACT",
                a.getId(), "proposal", "PENDING", p.getStatus(), id + (note == null ? "" : " · " + note));
        return p;
    }

    public List<AiProposal> history(String artifactId) {
        return artifactId == null || artifactId.isBlank()
                ? proposals.findAllByOrderByCreatedAtDesc()
                : proposals.findByArtifactIdOrderByCreatedAtDesc(artifactId);
    }

    public AiProposal get(String id) {
        return proposals.findById(id).orElseThrow(() -> new NoSuchElementException("Proposal not found: " + id));
    }

    // ---------- prompting ----------

    private String systemPrompt() {
        return """
                You are an SAP ABAP remediation engineer. You rewrite classic ECC ABAP so it runs on
                S/4HANA and modern ABAP (7.40+), and you never invent behaviour.

                Hard rules:
                1. Output ONLY a JSON object, no prose, no markdown fences:
                   {"summary": string, "confidence": "high"|"medium"|"low", "rationale": string,
                    "code": string, "warnings": [string]}
                2. "code" must be the COMPLETE rewritten source file, not a fragment or a diff.
                3. Preserve every statement you are not certain about, byte for byte.
                4. Never replace KONV with PRCD_ELEMENTS unless the field list still resolves; if you
                   cannot verify it, leave the statement and record the doubt in warnings.
                5. Never rename or drop a variable, parameter, or SELECT list column.
                6. If a change needs surrounding flow you cannot see (BDC sequences, dynpro, header
                   lines), leave the code unchanged and explain in warnings.
                7. Do not add comments claiming the code is tested. You cannot run a compiler.
                """;
    }

    private String userPrompt(Artifact a, String strategy, String extra) {
        String goal = switch (strategy) {
            case "modernize" -> "Modernise syntax to ABAP 7.40+ (constructor expressions, inline "
                    + "declarations, string templates) while keeping behaviour identical.";
            case "simplification" -> "Fix S/4HANA simplification breakages only (removed tables, changed "
                    + "field lengths, obsolete transactions). Change nothing stylistic.";
            case "clean-core" -> "Reduce the dependency on SAP internals: prefer released APIs and public "
                    + "types, and mark anything that cannot be made clean-core compliant.";
            case "explain" -> "Do not change the code. Return it unchanged and explain what breaks in "
                    + "S/4HANA and why.";
            default -> "Apply the smallest set of changes that makes this object run on S/4HANA. Prefer "
                    + "fewer, safer edits over a rewrite.";
        };
        return "Object: " + a.getObjectName() + " (" + a.getName() + ", module " + a.getModule().getCode() + ")\n"
                + "Strategy: " + strategy + "\n"
                + "Goal: " + goal + "\n"
                + (extra == null || extra.isBlank() ? "" : "Additional instruction: " + extra + "\n")
                + "\nSource:\n```abap\n" + a.getEccSource() + "\n```\n";
    }

    /** Models wrap JSON in fences or add prose; recover the object or fail loudly. */
    static JsonNode parse(String answer) {
        String t = answer.trim();
        int start = t.indexOf('{');
        int end = t.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalStateException("The model did not return JSON. Raw answer: "
                    + t.substring(0, Math.min(300, t.length())));
        }
        String json = t.substring(start, end + 1);
        try {
            JsonNode node = new ObjectMapper().readTree(json);
            if (!node.has("code") || node.path("code").asText().isBlank()) {
                throw new IllegalStateException("The model JSON has no code field.");
            }
            return node;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("The model returned invalid JSON: " + e.getOriginalMessage());
        }
    }

    private static String joinWarnings(JsonNode node) {
        List<String> out = new ArrayList<>();
        node.path("warnings").forEach(w -> out.add("• " + w.asText()));
        return String.join("\n", out);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
