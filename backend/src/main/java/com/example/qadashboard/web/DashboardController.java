package com.example.qadashboard.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

import com.example.qadashboard.collector.CollectorService;

@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboard;
    private final CollectorService collector;

    public DashboardController(DashboardService dashboard, CollectorService collector) {
        this.dashboard = dashboard;
        this.collector = collector;
    }

    /** days is the number of most recent runs to chart; with one nightly run a day it equals days. */
    @GetMapping("/summary")
    public SummaryDto summary(@RequestParam(defaultValue = "30") int days) {
        return dashboard.summary(days);
    }

    @PostMapping("/refresh")
    public CollectorService.Outcome refresh(@RequestParam(defaultValue = "false") boolean force) {
        return collector.collect(force);
    }

    public record ErrorDto(String error) {}

    /** Jenkins, GitHub or Jira unreachable or refusing: report it to the UI instead of a bare 500. */
    @ExceptionHandler({RestClientException.class, IllegalStateException.class})
    public ResponseEntity<ErrorDto> upstream(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorDto(e.getMessage()));
    }
}
