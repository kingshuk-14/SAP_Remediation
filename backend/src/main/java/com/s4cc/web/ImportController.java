package com.s4cc.web;

import com.s4cc.dto.ApiDtos;
import com.s4cc.service.ImportService;
import com.s4cc.service.SampleDataService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api")
public class ImportController {

    private final ImportService importService;
    private final SampleDataService sampleDataService;

    public ImportController(ImportService importService, SampleDataService sampleDataService) {
        this.importService = importService;
        this.sampleDataService = sampleDataService;
    }

    @PostMapping(value = "/import/atc", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiDtos.ImportResult importAtc(@RequestPart("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) throw new IllegalArgumentException("The uploaded file is empty");
        return importService.importAtc(file);
    }

    @PostMapping(value = "/import/source", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiDtos.SourceImportResult importSources(@RequestPart("files") List<MultipartFile> files) throws IOException {
        if (files == null || files.isEmpty()) throw new IllegalArgumentException("Select at least one source file");
        return importService.importSources(files);
    }

    @PostMapping("/sample/reset")
    public ApiDtos.Message reset() {
        sampleDataService.reset();
        return new ApiDtos.Message("Sample dataset reloaded");
    }
}
