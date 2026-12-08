package com.s4cc.service;

import com.s4cc.domain.*;
import com.s4cc.dto.ApiDtos;
import com.s4cc.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final CustomObjectRepository objectRepo;
    private final AtcFindingRepository findingRepo;
    private final ImpedimentRepository impedimentRepo;
    private final ArtifactRepository artifactRepo;
    private final ProgramMetaRepository metaRepo;

    public DashboardService(CustomObjectRepository objectRepo, AtcFindingRepository findingRepo,
                            ImpedimentRepository impedimentRepo, ArtifactRepository artifactRepo,
                            ProgramMetaRepository metaRepo) {
        this.objectRepo = objectRepo;
        this.findingRepo = findingRepo;
        this.impedimentRepo = impedimentRepo;
        this.artifactRepo = artifactRepo;
        this.metaRepo = metaRepo;
    }

    public ApiDtos.Dashboard dashboard() {
        List<CustomObject> objects = objectRepo.findAll();
        List<AtcFinding> findings = findingRepo.findAll();
        ProgramMeta meta = metaRepo.findById(1L).orElseGet(ProgramMeta::new);
        List<Artifact> approved = artifactRepo.findByApprovedTrueOrderByNameAsc();

        Map<ModuleCode, Long> approvedByModule = approved.stream()
                .collect(Collectors.groupingBy(Artifact::getModule, Collectors.counting()));

        List<ApiDtos.ModuleRow> modules = new ArrayList<>();
        int totalReady = 0, totalRemediated = 0, totalInProgress = 0, totalBlocked = 0;
        for (ModuleCode m : ModuleCode.values()) {
            List<CustomObject> objs = objects.stream().filter(o -> o.getModule() == m).toList();
            int total = objs.size();
            int ready = count(objs, ObjStatus.READY);
            int remediated = count(objs, ObjStatus.REMEDIATED);
            int inProgress = count(objs, ObjStatus.IN_PROGRESS);
            int blocked = count(objs, ObjStatus.BLOCKED);
            int idle = count(objs, ObjStatus.NOT_STARTED);
            int moved = Math.min(remediated, approvedByModule.getOrDefault(m, 0L).intValue());
            ready += moved;
            remediated -= moved;
            totalReady += ready;
            totalRemediated += remediated;
            totalInProgress += inProgress;
            totalBlocked += blocked;
            double pct = total == 0 ? 0 : (ready + remediated) * 100.0 / total;
            modules.add(new ApiDtos.ModuleRow(m.getCode(), m.getLabel(), m.getColor(), total, ready, remediated,
                    inProgress, blocked, idle, round1(pct)));
        }

        int p1 = (int) findings.stream().filter(f -> f.getPriority() == 1).count();
        int p2 = (int) findings.stream().filter(f -> f.getPriority() == 2).count();
        int p3 = (int) findings.stream().filter(f -> f.getPriority() == 3).count();
        int auto = (int) findings.stream().filter(AtcFinding::isAutoFix).count();
        double autoPct = findings.isEmpty() ? 0 : round1(auto * 100.0 / findings.size());
        int hours = (int) Math.round(auto * 2.4 + approved.stream().mapToDouble(Artifact::getHours).sum());

        List<Impediment> imps = impedimentRepo.findAll();
        int active = (int) imps.stream().filter(i -> i.getStatus() != ImpStatus.RESOLVED).count();
        int critical = (int) imps.stream().filter(i -> i.getStatus() != ImpStatus.RESOLVED && i.getSeverity() == Severity.CRITICAL).count();
        int high = (int) imps.stream().filter(i -> i.getStatus() != ImpStatus.RESOLVED && i.getSeverity() == Severity.HIGH).count();
        int medium = (int) imps.stream().filter(i -> i.getStatus() != ImpStatus.RESOLVED && i.getSeverity() == Severity.MEDIUM).count();
        double completion = objects.isEmpty() ? 0 : round1((totalReady + totalRemediated) * 100.0 / objects.size());

        ApiDtos.Summary summary = new ApiDtos.Summary(objects.size(), findings.size(), p1, p2, p3, auto, autoPct,
                hours, totalReady, approved.size(), totalRemediated, totalBlocked, totalInProgress, active,
                critical, high, medium, completion);

        boolean exported = meta.getExportedAt() != null;
        List<ApiDtos.Stage> pipeline = List.of(
                new ApiDtos.Stage("Scope", objects.size(), "objects", 100),
                new ApiDtos.Stage("ATC findings", findings.size(), "findings", 100),
                new ApiDtos.Stage("Triaged", findings.size(), "classified", 100),
                new ApiDtos.Stage("Auto-fixed", auto, "findings", findings.isEmpty() ? 0 : round1(auto * 100.0 / findings.size())),
                new ApiDtos.Stage("Ready export", totalReady, "objects",
                        objects.isEmpty() ? 0 : round1(totalReady * 100.0 / objects.size())),
                new ApiDtos.Stage("Exported", exported ? approved.size() : 0, "artifacts", exported ? 100 : 0)
        );

        ApiDtos.Readiness readiness = new ApiDtos.Readiness(
                objects.isEmpty() ? 0 : round1(totalReady * 100.0 / objects.size()),
                approved.size(), totalRemediated, totalBlocked, hours);

        Map<String, List<AtcFinding>> grouped = findings.stream()
                .collect(Collectors.groupingBy(f -> f.getShortText() == null ? f.getCheckText() : f.getShortText()));
        int max = grouped.values().stream().mapToInt(List::size).max().orElse(1);
        List<ApiDtos.TopItem> top = grouped.entrySet().stream()
                .sorted((a, b) -> b.getValue().size() - a.getValue().size())
                .limit(5)
                .map(e -> {
                    List<AtcFinding> list = e.getValue();
                    int autoCount = (int) list.stream().filter(AtcFinding::isAutoFix).count();
                    return new ApiDtos.TopItem(e.getKey(), list.size(), list.get(0).getRef(),
                            autoCount, (int) Math.round(list.size() * 100.0 / max));
                }).toList();

        int pendingArtifacts = (int) artifactRepo.findAll().stream().filter(a -> !a.isApproved()).count();
        int approvedCount = approved.size();
        List<ApiDtos.NextAction> next = List.of(
                new ApiDtos.NextAction("01", "Resolve " + critical + " critical impediment" + (critical == 1 ? "" : "s"),
                        "Risk register · owner assignment and sign-off required", "blockers"),
                new ApiDtos.NextAction("02", "Approve " + pendingArtifacts + " workbench file" + (pendingArtifacts == 1 ? "" : "s"),
                        totalRemediated + " objects remediated · review pending", "workbench"),
                new ApiDtos.NextAction("03", "Export " + approvedCount + " approved artifact" + (approvedCount == 1 ? "" : "s"),
                        "Manual package · abapGit ready", "export"),
                new ApiDtos.NextAction("04", "Import next ATC batch",
                        "CSV / XLSX · parsed on the server, never sent to SAP", "import")
        );

        List<ApiDtos.ModuleFindings> findingsByModule = new ArrayList<>();
        for (ModuleCode mc : ModuleCode.values()) {
            List<AtcFinding> mine = findings.stream().filter(f -> f.getModule() == mc).toList();
            findingsByModule.add(new ApiDtos.ModuleFindings(mc.getCode(), mc.getLabel(), mine.size(),
                    (int) mine.stream().filter(f -> f.getPriority() == 1).count(),
                    (int) mine.stream().filter(f -> f.getPriority() == 2).count(),
                    (int) mine.stream().filter(f -> f.getPriority() == 3).count(),
                    (int) mine.stream().filter(AtcFinding::isAutoFix).count()));
        }

        return new ApiDtos.Dashboard(meta.getDataset(), meta.getSourceLabel(), meta.getTarget(), meta.getMode(),
                Instant.now().toString(), summary, modules, pipeline, readiness, top, next, findingsByModule);
    }

    public ApiDtos.Meta meta() {
        ProgramMeta m = metaRepo.findById(1L).orElseGet(ProgramMeta::new);
        return new ApiDtos.Meta(m.getDataset(), m.getSourceLabel(), m.getTarget(), m.getMode(),
                (int) objectRepo.count(), (int) findingRepo.count(), (int) artifactRepo.count(),
                (int) artifactRepo.countByApprovedTrue(),
                m.getExportedAt() == null ? null : m.getExportedAt().toString(), Instant.now().toString());
    }

    private static int count(List<CustomObject> objs, ObjStatus status) {
        return (int) objs.stream().filter(o -> o.getStatus() == status).count();
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
