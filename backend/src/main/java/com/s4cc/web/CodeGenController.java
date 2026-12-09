package com.s4cc.web;

import com.s4cc.security.ActorResolver;
import com.s4cc.service.CodeGenService;
import com.s4cc.service.SpecExtractionService;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class CodeGenController {

    private final CodeGenService service;
    private final SpecExtractionService specs;
    private final ActorResolver actors;

    public CodeGenController(CodeGenService service, SpecExtractionService specs, ActorResolver actors) {
        this.service = service;
        this.specs = specs;
        this.actors = actors;
    }

    @GetMapping("/mcp/status")
    public Map<String, Object> status() {
        return service.status();
    }

    @PostMapping("/mcp/refresh")
    public Map<String, Object> refresh() {
        service.refresh();
        return service.status();
    }

    @GetMapping("/mcp/tools")
    public List<?> tools() {
        return service.tools();
    }

    @PostMapping("/mcp/call")
    public Map<String, Object> call(@RequestBody Map<String, Object> body) {
        String tool = String.valueOf(body.get("tool"));
        @SuppressWarnings("unchecked")
        Map<String, Object> args = body.get("arguments") instanceof Map ? (Map<String, Object>) body.get("arguments") : Map.of();
        return Map.of("tool", tool, "result", service.callTool(tool, args));
    }

    /**
     * Extracts the text of uploaded FS/TS documents and returns it for review. Extraction is a
     * separate step on purpose: the user sees (and can correct) what the model will actually read,
     * instead of a file being silently summarised into the prompt.
     */
    @PostMapping(value = "/generate/spec", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SpecExtractionService.Extraction uploadSpec(@RequestParam("files") List<MultipartFile> files) {
        return specs.extract(files);
    }

    @PostMapping("/generate")
    public CodeGenService.Result generate(@RequestBody CodeGenService.Request body,
                                          @RequestHeader(value = "X-Actor", required = false) String actor,
                                          Authentication auth) {
        return service.generate(body, actors.resolve(actor, auth));
    }
}
