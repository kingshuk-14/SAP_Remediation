package com.s4cc.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.s4cc.domain.Artifact;
import com.s4cc.domain.ModuleCode;
import com.s4cc.llm.LlmClient;
import com.s4cc.llm.LlmException;
import com.s4cc.llm.LlmRequest;
import com.s4cc.llm.LlmSettings;
import com.s4cc.mcp.McpRegistry;
import com.s4cc.mcp.McpTool;
import com.s4cc.repo.ArtifactRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Generates a NEW ABAP object from a requirement — typed text, an uploaded functional /
 * technical specification, or both.
 *
 * Two axes decide what the model is allowed to write:
 *   - target platform: SAP ECC (classic model still valid) or S/4HANA (clean core, released APIs);
 *   - syntax level: 7.40+ modern ABAP or plain statements that survive an older release.
 *
 * When MCP servers are connected their reference tools are called first and the retrieved text is
 * injected into the prompt as grounding, so the answer comes from the project's knowledge base.
 */
@Service
public class CodeGenService {

    private final LlmClient llm;
    private final LlmSettings settings;
    private final McpRegistry mcp;
    private final ArtifactRepository artifacts;
    private final AuditService audit;

    /** How much of an uploaded specification is passed to the model. */
    private static final int MAX_SPEC_IN_PROMPT = 24_000;

    public CodeGenService(LlmClient llm, LlmSettings settings, McpRegistry mcp,
                          ArtifactRepository artifacts, AuditService audit) {
        this.llm = llm;
        this.settings = settings;
        this.mcp = mcp;
        this.artifacts = artifacts;
        this.audit = audit;
    }

    public record Request(String requirement, String specification, List<String> specSources,
                          String objectName, String module, String packageName,
                          String targetPlatform, String targetRelease, boolean useModernSyntax,
                          boolean includeHeader, boolean includeUnitTest, boolean useMcp,
                          boolean cleanCore) {
    }

    public record Result(String artifactId, String objectName, String module, String code, String summary,
                         String checklist, String warnings, List<Map<String, Object>> mcpSources,
                         String model, boolean simulated, long latencyMs, String savedAs,
                         String platform, List<String> specSources) {
    }

    @Transactional
    public Result generate(Request r, String actor) {
        String requirement = blank(r.requirement()) ? "" : r.requirement().trim();
        String specification = blank(r.specification()) ? "" : r.specification().trim();
        if (requirement.isEmpty() && specification.isEmpty()) {
            throw new IllegalArgumentException(
                    "Describe the requirement or attach a functional / technical specification.");
        }

        Platform platform = Platform.of(r.targetPlatform());
        String objectName = normaliseName(r.objectName(), r.module());
        String module = blank(r.module()) ? "MM" : r.module().toUpperCase();
        List<String> specSources = r.specSources() == null ? List.of() : r.specSources();

        // Grounding is searched with the requirement text, not the whole specification — a 20-page FS
        // would drown the query and the reference tools match on intent, not on document prose.
        String searchQuery = requirement.isEmpty()
                ? firstLines(specification, 600)
                : requirement + " " + firstLines(specification, 300);

        List<Map<String, Object>> sources = List.of();
        StringBuilder grounding = new StringBuilder();
        if (r.useMcp()) {
            sources = mcp.gather(searchQuery, 2);
            for (Map<String, Object> s : sources) {
                grounding.append("\n### Reference from ").append(s.get("tool")).append(" (MCP: ")
                        .append(s.get("server")).append(")\n").append(s.get("result")).append('\n');
            }
        }

        String prompt = userPrompt(r, platform, objectName, module, specification, requirement, grounding.toString());
        long t0 = System.currentTimeMillis();
        String answer;
        try {
            answer = llm.complete(new LlmRequest(systemPrompt(platform, r.cleanCore(), r.useModernSyntax()),
                    prompt, settings.temperature(), Math.max(settings.maxTokens(), 4000)));
        } catch (LlmException e) {
            throw new IllegalStateException("Model call failed: " + e.getMessage(), e);
        }
        long ms = System.currentTimeMillis() - t0;

        JsonNode json = AiRemediationService.parse(answer);
        String code = json.path("code").asText("");
        if (code.isBlank()) throw new IllegalStateException("The model returned no code.");

        Artifact a = new Artifact();
        a.setId("GEN-" + UUID.randomUUID().toString().substring(0, 8));
        a.setName(objectName + ".abap");
        a.setObjectName(objectName);
        a.setModule(ModuleCode.parse(module, objectName));
        a.setEccSource(code);
        a.setSample(false);
        a.setUploaded(true);
        a.setHours(2);
        artifacts.save(a);

        String sourceList = sources.isEmpty() ? "no MCP grounding"
                : sources.stream().map(s -> s.get("tool") + "@" + s.get("server")).reduce((x, y) -> x + ", " + y).orElse("");
        String specList = specSources.isEmpty() ? "typed requirement" : "spec " + String.join(", ", specSources);
        audit.record(actor, "CODE_GENERATED", "ARTIFACT", a.getId(), "object", null, objectName,
                module + " · " + platform.label() + " · " + specList + " · " + settings.describe()
                        + " · " + sourceList + " · " + ms + " ms");

        return new Result(a.getId(), objectName, module, code,
                json.path("summary").asText(""), joinList(json, "checklist"), joinList(json, "warnings"),
                sources, settings.model(), "mock".equalsIgnoreCase(llm.name()), ms, a.getName(),
                platform.label(), specSources);
    }

    /* ------------------------------------------------------------------ prompts */

    private String systemPrompt(Platform platform, boolean cleanCore, boolean modern) {
        StringBuilder b = new StringBuilder();
        b.append("""
                You are a senior SAP ABAP developer writing a NEW object from a specification.
                Return ONLY a JSON object, no prose and no markdown fences:
                {"summary": string, "code": string, "checklist": [string], "warnings": [string]}

                General rules:
                1. "code" is the complete source file including REPORT/TYPE/CLASS declarations, ready to paste into SE38/SE24.
                2. Prefix object names with Z or Y. Use includes or local classes only when the requirement needs them.
                3. Do not invent standard SAP tables, CDS views, BAPIs or function modules. If you are not certain
                   an object exists, do not use it — name the uncertainty in "warnings" instead.
                4. Never claim the code compiles, activates or was tested. Put open questions in "warnings".
                5. "checklist" is what a developer must verify before transport (5 items max).
                6. Authority checks are not optional in a productive object: add an AUTHORITY-CHECK or state in
                   "warnings" that the caller must supply one.
                """);

        if (platform == Platform.ECC) {
            b.append("""
                    Target platform: SAP ECC 6.0 (SAP_BASIS 7.40 and above).
                    - Classic ABAP is fully valid here. Compatibility tables (KONV, BSEG, VBUK, VBUP, MSEG) are the
                      real data model on ECC and MUST be used when the specification refers to them.
                    - Do not use S/4HANA-only released APIs, ACDOCA, or ABAP Cloud restrictions. They do not exist on ECC.
                    - Never modify an SAP standard object. Extend through BAdIs, enhancement spots, user exits or
                      a Z report/class. Name the extension point you rely on.
                    """);
        } else {
            b.append("""
                    Target platform: SAP S/4HANA (latest release, on-premise or private cloud edition).
                    - Clean core is mandatory: the object must be an extension, never a modification, and must not
                      read compatibility views that S/4HANA has replaced.
                    - Forbidden reads: KONV (use PRCD_ELEMENTS or the pricing API), BSEG (use ACDOCA), VBUK/VBUP
                      (use VBAK/VBAP status fields or the delivery API), MSEG for goods movements (use the
                      material document API or MIGO-equivalent BAdIs).
                    - Prefer released CDS views (I_* / C_* consumption views), released APIs and BAdIs.
                      If a released object is required but you are unsure of its exact name, say so in "warnings"
                      instead of guessing an API name.
                    """);
        }

        if (modern) {
            b.append("""
                    Syntax: ABAP 7.40+ is available and expected.
                    - Use inline declarations (DATA(...), FIELD-SYMBOL(<...>)), string templates, constructor
                      expressions (VALUE/REDUCE/FOR/COND/SWITCH), and modern ABAP SQL with comma-separated field
                      lists and @-escapes.
                    - Never use MOVE, COMPUTE, HEADER LINE, TABLES, or WRITE lists. OCCURS is not allowed.
                    """);
        } else {
            b.append("""
                    Syntax: keep to statements that run on a 7.40 kernel without newer additions.
                    - Avoid inline declarations, REDUCE/FOR, and ABAP SQL with comma-separated field lists.
                    - Still never use MOVE, COMPUTE, HEADER LINE or WRITE lists — they are obsolete, not merely old.
                    """);
        }

        if (cleanCore) {
            b.append("""
                    Clean-core rules (apply to every object):
                    - No modification of SAP standard objects and no implicit enhancement inside SAP code.
                    - Extend only at released extension points; communicate through APIs, BAdIs or events.
                    - Do not copy SAP standard logic into Z code to avoid a dependency — state the dependency instead.
                    """);
        }

        b.append("""
                If the specification is ambiguous or contradicts itself, implement the reading that is safest for
                data integrity and list the ambiguity in "warnings". Do not silently invent business rules.
                """);
        return b.toString();
    }

    private String userPrompt(Request r, Platform platform, String objectName, String module,
                              String specification, String requirement, String grounding) {
        StringBuilder b = new StringBuilder();
        b.append("Object to create: ").append(objectName).append('\n');
        b.append("Module: ").append(module).append('\n');
        if (!blank(r.packageName())) b.append("Package: ").append(r.packageName()).append('\n');
        b.append("Target platform: ").append(platform.label()).append('\n');
        b.append("Target release: ").append(blank(r.targetRelease())
                ? platform.defaultRelease() : r.targetRelease()).append('\n');
        b.append("Modern syntax required: ").append(r.useModernSyntax() ? "yes" : "no").append('\n');
        b.append("Include program header comment: ").append(r.includeHeader() ? "yes" : "no").append('\n');
        b.append("Include a local test class stub: ").append(r.includeUnitTest() ? "yes" : "no").append('\n');

        if (!specification.isEmpty()) {
            b.append("\nSpecification (authoritative — extracted from the uploaded FS/TS):\n");
            b.append(specification.length() > MAX_SPEC_IN_PROMPT
                    ? specification.substring(0, MAX_SPEC_IN_PROMPT) + "\n[specification truncated]\n"
                    : specification);
            b.append('\n');
        }
        if (!requirement.isEmpty()) {
            b.append(specification.isEmpty()
                    ? "\nRequirement:\n"
                    : "\nAdditional notes from the requester (clarifications; the specification above wins on conflict):\n");
            b.append(requirement).append('\n');
        }
        if (!grounding.isBlank()) {
            b.append("\nGrounding — use this reference material, it overrides your memory:\n").append(grounding);
        }
        return b.toString();
    }

    /* ------------------------------------------------------------------ helpers */

    private enum Platform {
        ECC("SAP ECC 6.0", "SAP ECC 6.0 EHP8 (SAP_BASIS 7.50)"),
        S4("S/4HANA", "S/4HANA 2023 FPS02");

        private final String label;
        private final String defaultRelease;

        Platform(String label, String defaultRelease) {
            this.label = label;
            this.defaultRelease = defaultRelease;
        }

        String label() { return label; }
        String defaultRelease() { return defaultRelease; }

        static Platform of(String v) {
            return "ECC".equalsIgnoreCase(v) || "SAP_ECC".equalsIgnoreCase(v) ? ECC : S4;
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String firstLines(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String normaliseName(String name, String module) {
        String n = name == null ? "" : name.trim().toUpperCase().replaceAll("[^A-Z0-9_]", "_");
        if (n.isEmpty()) {
            String mod = module == null || module.isBlank() ? "MM" : module.toUpperCase();
            n = "Z" + mod + "_GENERATED_" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        }
        if (!n.startsWith("Z") && !n.startsWith("Y")) n = "Z" + n;
        if (n.length() > 30) n = n.substring(0, 30);
        return n;
    }

    private static String joinList(JsonNode json, String field) {
        List<String> parts = new ArrayList<>();
        json.path(field).forEach(n -> parts.add("• " + n.asText()));
        return String.join("\n", parts);
    }

    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mcp", mcp.status());
        m.put("llm", Map.of("provider", settings.provider(), "model", settings.model(),
                "simulated", !settings.isConfigured(), "local", settings.isLocal()));
        m.put("tools", mcp.tools().stream().map(t -> Map.of("name", t.name(), "server", t.server(),
                "description", t.description() == null ? "" : t.description())).toList());
        return m;
    }

    public List<McpTool> tools() {
        return mcp.tools();
    }

    public String callTool(String tool, Map<String, Object> args) {
        return mcp.call(tool, args);
    }

    public void refresh() {
        mcp.refresh();
    }
}
