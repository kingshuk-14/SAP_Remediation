package com.s4cc.web;

import com.s4cc.dto.TransformDtos;
import com.s4cc.service.CodeRemediationService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Instant;

@RestController
@RequestMapping("/api")
public class RemediationController {

    private final CodeRemediationService service;

    public RemediationController(CodeRemediationService service) {
        this.service = service;
    }

    @PostMapping("/artifacts/{id}/transform")
    public TransformDtos.ResultDto transform(@PathVariable String id,
                                             @RequestBody(required = false) java.util.Map<String, String> body,
                                             @RequestHeader(value = "X-Actor", required = false) String actor) {
        String source = body == null ? null : body.get("source");
        return service.transform(id, source, actor);
    }

    @GetMapping("/artifacts/{id}/transform")
    public TransformDtos.ResultDto lastRun(@PathVariable String id) {
        TransformDtos.ResultDto dto = service.lastRun(id);
        if (dto == null) throw new IllegalStateException("No transformation has been run for this artifact.");
        return dto;
    }

    @GetMapping("/artifacts/{id}/transform/download")
    public ResponseEntity<String> download(@PathVariable String id) {
        String code = service.download(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"remediated-" + id + ".abap\"")
                .contentType(MediaType.valueOf("text/plain;charset=UTF-8"))
                .body(code);
    }

    @PostMapping("/remediation/batch")
    public TransformDtos.BatchSummary batch(@RequestHeader(value = "X-Actor", required = false) String actor) {
        return service.transformAll(actor);
    }

    @GetMapping("/remediation/package")
    public ResponseEntity<byte[]> pack() throws IOException {
        byte[] body = service.packageZip();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"remediated-sources-"
                        + Instant.now().toString().replace(':', '-') + ".zip\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(body);
    }
}
