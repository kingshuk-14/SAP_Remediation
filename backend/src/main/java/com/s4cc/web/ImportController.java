package com.s4cc.web;

import com.s4cc.dto.ApiDtos;
import com.s4cc.dto.WorkDtos;
import com.s4cc.config.SampleGovernanceSeeder;
import com.s4cc.repo.ImportBatchRepository;
import com.s4cc.repo.ObjectUsageRepository;
import com.s4cc.service.AtcImportService;
import com.s4cc.service.ImportService;
import com.s4cc.service.SampleDataService;
import com.s4cc.service.ScopingService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api")
public class ImportController {

    private final AtcImportService atcImportService;
    private final ScopingService scopingService;
    private final ImportService importService;
    private final ImportBatchRepository batchRepo;
    private final SampleDataService sampleDataService;
    private final ObjectUsageRepository usageRepo;
    private final SampleGovernanceSeeder seeder;

    public ImportController(AtcImportService atcImportService, ScopingService scopingService,
                            ImportService importService, ImportBatchRepository batchRepo,
                            SampleDataService sampleDataService, ObjectUsageRepository usageRepo,
                            SampleGovernanceSeeder seeder) {
        this.atcImportService = atcImportService;
        this.scopingService = scopingService;
        this.importService = importService;
        this.batchRepo = batchRepo;
        this.sampleDataService = sampleDataService;
        this.usageRepo = usageRepo;
        this.seeder = seeder;
    }

    /** mode=initial|recheck only changes the label; the delta is always computed against what is on file. */
    @PostMapping(value = "/import/atc", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public WorkDtos.AtcImportResult importAtc(@RequestPart("file") MultipartFile file,
                                              @RequestParam(required = false, defaultValue = "initial") String mode,
                                              @RequestHeader(value = "X-Actor", required = false) String actor)
            throws IOException {
        if (file.isEmpty()) throw new IllegalArgumentException("The uploaded file is empty");
        return atcImportService.importAtc(file, mode, actor);
    }

    @PostMapping(value = "/import/usage", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public WorkDtos.UsageImportResult importUsage(@RequestPart("file") MultipartFile file,
                                                  @RequestHeader(value = "X-Actor", required = false) String actor)
            throws IOException {
        if (file.isEmpty()) throw new IllegalArgumentException("The uploaded file is empty");
        return scopingService.importUsage(file, actor);
    }

    @PostMapping(value = "/import/source", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiDtos.SourceImportResult importSources(@RequestPart("files") List<MultipartFile> files) throws IOException {
        if (files == null || files.isEmpty()) throw new IllegalArgumentException("Select at least one source file");
        return importService.importSources(files);
    }

    @GetMapping("/import/batches")
    public List<WorkDtos.BatchRow> batches() {
        return batchRepo.findAllByOrderByAtDesc().stream()
                .map(b -> new WorkDtos.BatchRow(b.getId(), b.getKind(), b.getFileName(), b.getActor(), b.getAt(),
                        b.getRows(), b.getInserted(), b.getUpdated(), b.getReopened(), b.getClosed(),
                        b.getMarkedDoneNotClosed(), b.getNote()))
                .toList();
    }

    @PostMapping("/sample/reset")
    public ApiDtos.Message reset() {
        usageRepo.deleteAllInBatch();
        batchRepo.deleteAllInBatch();
        sampleDataService.reset();
        seeder.seed();
        return new ApiDtos.Message("Sample dataset reloaded");
    }
}
