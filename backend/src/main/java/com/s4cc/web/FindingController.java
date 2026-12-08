package com.s4cc.web;

import com.s4cc.domain.AtcFinding;
import com.s4cc.domain.ModuleCode;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.AtcFindingRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/findings")
public class FindingController {

    private final AtcFindingRepository repo;

    public FindingController(AtcFindingRepository repo) {
        this.repo = repo;
    }

    @GetMapping
    public List<ApiDtos.FindingDto> findings(@RequestParam(required = false) String q,
                                             @RequestParam(required = false, name = "pri") String priority,
                                             @RequestParam(required = false) String module) {
        List<AtcFinding> base = (q == null || q.isBlank()) ? repo.findAll() : repo.search(q.trim());
        return base.stream()
                .filter(f -> priority == null || priority.isBlank() || priority.equals("all")
                        || String.valueOf(f.getPriority()).equals(priority))
                .filter(f -> module == null || module.isBlank() || module.equals("all")
                        || f.getModule().getCode().equalsIgnoreCase(module))
                .sorted((a, b) -> Integer.compare(a.getPriority(), b.getPriority()))
                .map(f -> new ApiDtos.FindingDto(f.getId(), f.getObjectName(), f.getModule().getCode(),
                        f.getCheckText(), f.getShortText(), f.getSi(), f.getRef(), f.getPriority(),
                        f.isAutoFix(), f.getSource()))
                .toList();
    }

    @GetMapping("/modules")
    public List<ApiDtos.ModuleRow> modules() {
        return List.of();
    }
}
