package com.s4cc.web;

import com.s4cc.llm.LlmSettings;
import com.s4cc.security.ActorResolver;
import com.s4cc.service.AiProposal;
import com.s4cc.service.AiRemediationService;
import com.s4cc.service.TextDiff;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiRemediationService service;
    private final ActorResolver actors;

    public AiController(AiRemediationService service, ActorResolver actors) {
        this.service = service;
        this.actors = actors;
    }

    /** Provider state for the UI. Never returns the key. */
    @GetMapping("/status")
    public Map<String, Object> status() {
        LlmSettings s = service.settings();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", s.provider());
        out.put("model", s.model());
        out.put("local", s.isLocal());
        out.put("configured", s.isConfigured());
        out.put("keyPresent", s.apiKey() != null && !s.apiKey().isBlank());
        out.put("timeoutSeconds", s.timeoutSeconds());
        out.put("simulated", !s.isConfigured());
        out.put("strategies", List.of("minimal", "modernize", "simplification", "clean-core", "explain"));
        return out;
    }

    @PostMapping("/propose")
    public Map<String, Object> propose(@RequestBody Map<String, String> body,
                                       @RequestHeader(value = "X-Actor", required = false) String actor,
                                       Authentication auth) {
        String id = body.get("artifactId");
        if (id == null || id.isBlank()) throw new IllegalArgumentException("artifactId is required");
        AiProposal p = service.propose(id, body.get("strategy"), body.get("instructions"),
                actors.resolve(actor, auth));
        return view(p, true);
    }

    @GetMapping("/proposals")
    public List<Map<String, Object>> proposals(@RequestParam(required = false) String artifactId) {
        return service.history(artifactId).stream().map(p -> view(p, false)).toList();
    }

    @GetMapping("/proposals/{id}")
    public Map<String, Object> proposal(@PathVariable String id) {
        return view(service.get(id), true);
    }

    @PostMapping("/proposals/{id}/accept")
    public Map<String, Object> accept(@PathVariable String id, @RequestBody(required = false) Map<String, String> body,
                                      @RequestHeader(value = "X-Actor", required = false) String actor,
                                      Authentication auth) {
        return view(service.decide(id, true, body == null ? null : body.get("note"),
                actors.resolve(actor, auth)), true);
    }

    @PostMapping("/proposals/{id}/reject")
    public Map<String, Object> reject(@PathVariable String id, @RequestBody(required = false) Map<String, String> body,
                                      @RequestHeader(value = "X-Actor", required = false) String actor,
                                      Authentication auth) {
        return view(service.decide(id, false, body == null ? null : body.get("note"),
                actors.resolve(actor, auth)), true);
    }

    private Map<String, Object> view(AiProposal p, boolean withDiff) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", p.getId());
        m.put("artifactId", p.getArtifactId());
        m.put("artifactName", p.getArtifactName());
        m.put("provider", p.getProvider());
        m.put("model", p.getModel());
        m.put("strategy", p.getStrategy());
        m.put("summary", p.getSummary());
        m.put("rationale", p.getRationale());
        m.put("warnings", p.getWarnings());
        m.put("status", p.getStatus());
        m.put("createdBy", p.getCreatedBy());
        m.put("createdAt", p.getCreatedAt());
        m.put("decidedBy", p.getDecidedBy());
        m.put("latencyMs", p.getLatencyMs());
        m.put("simulated", p.isSimulated());
        if (withDiff) {
            m.put("originalCode", p.getOriginalCode());
            m.put("proposedCode", p.getProposedCode());
            m.put("diff", TextDiff.diff(p.getOriginalCode(), p.getProposedCode()));
        }
        return m;
    }
}
