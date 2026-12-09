package com.s4cc.config;

import com.s4cc.service.SampleDataService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Seeds the deterministic sample programme the first time the database is empty. */
@Component
@Order(1)
public class DataInitializer implements ApplicationRunner {

    private final SampleDataService sampleDataService;

    public DataInitializer(SampleDataService sampleDataService) {
        this.sampleDataService = sampleDataService;
    }

    @Override
    public void run(ApplicationArguments args) {
        sampleDataService.ensureSeeded();
    }
}
