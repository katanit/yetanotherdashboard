package com.example.qadashboard.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.multipart.MultipartFile;

import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.collector.CollectorService;
import com.example.qadashboard.report.Reports;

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

    /**
     * Takes report files from a pipeline: JUnit XML, Playwright, Bruno or newman JSON, or a zip of them.
     * Uploads with the same build number are merged into one run; buildUrl, if given, becomes the run's link.
     */
    @PostMapping(path = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> upload(@RequestParam("files") List<MultipartFile> files,
                                    @RequestParam(required = false) Long build,
                                    @RequestParam(required = false) String buildUrl) throws IOException {
        if (buildUrl != null && !buildUrl.isBlank() && !buildUrl.matches("(?i)https?://\\S{1,990}")) {
            return ResponseEntity.badRequest().body(new ErrorDto("buildUrl must be an http(s) URL"));
        }
        if (build != null && build < 0) return ResponseEntity.badRequest().body(new ErrorDto("build must not be negative"));
        List<CaseResult> cases = new ArrayList<>();
        for (MultipartFile f : files) {
            String name = f.getOriginalFilename() == null ? "" : f.getOriginalFilename();
            cases.addAll(name.toLowerCase().endsWith(".zip") ? Reports.fromZip(f.getBytes()) : Reports.fromFile(name, f.getBytes()));
        }
        if (cases.isEmpty()) {
            return ResponseEntity.badRequest().body(new ErrorDto(
                    "No test results found. Send JUnit XML, Playwright, Bruno or newman JSON files, or a zip of them."));
        }
        return ResponseEntity.ok(collector.upload(build, buildUrl == null || buildUrl.isBlank() ? null : buildUrl, cases));
    }

    public record ErrorDto(String error) {}

    @ExceptionHandler(IOException.class)
    public ResponseEntity<ErrorDto> unreadableUpload(IOException e) {
        return ResponseEntity.badRequest().body(new ErrorDto("Could not read the upload: " + e.getMessage()));
    }

    /** Jenkins, GitHub or Jira unreachable or refusing: report it to the UI instead of a bare 500. */
    @ExceptionHandler({RestClientException.class, IllegalStateException.class})
    public ResponseEntity<ErrorDto> upstream(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ErrorDto(e.getMessage()));
    }
}
