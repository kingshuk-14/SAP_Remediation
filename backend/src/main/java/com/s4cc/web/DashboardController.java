package com.s4cc.web;

import com.s4cc.dto.ApiDtos;
import com.s4cc.service.DashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public ApiDtos.Dashboard dashboard() {
        return dashboardService.dashboard();
    }

    @GetMapping("/meta")
    public ApiDtos.Meta meta() {
        return dashboardService.meta();
    }
}
