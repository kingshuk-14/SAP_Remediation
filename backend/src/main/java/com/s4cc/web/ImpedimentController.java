package com.s4cc.web;

import com.s4cc.domain.ImpStatus;
import com.s4cc.domain.Impediment;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.ImpedimentRepository;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/impediments")
public class ImpedimentController {

    private final ImpedimentRepository repo;

    public ImpedimentController(ImpedimentRepository repo) {
        this.repo = repo;
    }

    @GetMapping
    public List<ApiDtos.ImpedimentDto> list(@RequestParam(required = false) String severity,
                                            @RequestParam(required = false) String status,
                                            @RequestParam(required = false) String module) {
        return repo.findAll().stream()
                .filter(i -> severity == null || severity.isBlank() || severity.equals("all")
                        || i.getSeverity().name().equalsIgnoreCase(severity))
                .filter(i -> status == null || status.isBlank() || status.equals("all")
                        || i.getStatus().name().equalsIgnoreCase(status))
                .filter(i -> module == null || module.isBlank() || module.equals("all")
                        || i.getModule().getCode().equalsIgnoreCase(module))
                .sorted(Comparator
                        .comparingInt((Impediment i) -> i.getStatus() == ImpStatus.RESOLVED ? 1 : 0)
                        .thenComparingInt(i -> switch (i.getSeverity()) {
                            case CRITICAL -> 0;
                            case HIGH -> 1;
                            default -> 2;
                        })
                        .thenComparing(Comparator.comparingInt(Impediment::getAgeDays).reversed()))
                .map(this::dto)
                .toList();
    }

    /** open → mitigating → resolved → open */
    @PostMapping("/{id}/cycle")
    public ApiDtos.ImpedimentDto cycle(@PathVariable String id) {
        Impediment i = repo.findById(id).orElseThrow(() -> new NoSuchElementException("Impediment not found: " + id));
        i.setStatus(switch (i.getStatus()) {
            case OPEN -> ImpStatus.MITIGATING;
            case MITIGATING -> ImpStatus.RESOLVED;
            case RESOLVED -> ImpStatus.OPEN;
        });
        repo.save(i);
        return dto(i);
    }

    private ApiDtos.ImpedimentDto dto(Impediment i) {
        return new ApiDtos.ImpedimentDto(i.getId(), i.getSeverity().name(), i.getTitle(), i.getDetail(),
                i.getModule().getCode(), i.getOwner(), i.getInitials(), i.getStatus().name(), i.getAgeDays());
    }
}
