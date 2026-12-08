package com.example.qadashboard.collector;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.report.JiraKeys;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Reads the job's last completed build and its JUnit test report through the Jenkins JSON API.
 * Spring Boot (Surefire) and Playwright (junit reporter) results both arrive here once the pipeline
 * publishes them with the junit step.
 */
public class JenkinsClient implements BuildSource {

    private final RestClient http;
    private final String jobUrl;

    public JenkinsClient(AppProperties.Jenkins cfg, RestClient.Builder builder) {
        if (cfg.url().isBlank() || cfg.job().isBlank()) {
            throw new IllegalStateException("QA_SOURCE=jenkins needs JENKINS_URL and JENKINS_JOB");
        }
        this.jobUrl = jobUrl(cfg.url(), cfg.job());
        RestClient.Builder b = builder.clone();
        if (!cfg.user().isBlank()) {
            String basic = Base64.getEncoder().encodeToString((cfg.user() + ":" + cfg.token()).getBytes(StandardCharsets.UTF_8));
            b.defaultHeader("Authorization", "Basic " + basic);
        }
        this.http = b.build();
    }

    @Override
    public String name() { return "jenkins"; }

    @Override
    public Optional<BuildResults> latestBuild() {
        JsonNode build = http.get().uri(jobUrl + "/lastCompletedBuild/api/json?tree={tree}", "number,url")
                .retrieve().body(JsonNode.class);
        if (build == null || !build.has("number")) return Optional.empty();
        long number = build.path("number").asLong();

        List<CaseResult> cases = new ArrayList<>();
        try {
            JsonNode report = http.get()
                    .uri(jobUrl + "/" + number + "/testReport/api/json?tree={tree}",
                            "suites[cases[className,name,status,errorDetails,errorStackTrace,duration]]")
                    .retrieve().body(JsonNode.class);
            if (report != null) {
                for (JsonNode suite : report.path("suites")) {
                    for (JsonNode c : suite.path("cases")) cases.add(toCase(c));
                }
            }
        } catch (HttpClientErrorException.NotFound e) {
            // The build published no test report.
        }
        return Optional.of(new BuildResults(number, build.path("url").asText(jobUrl + "/" + number + "/"), cases));
    }

    static CaseResult toCase(JsonNode c) {
        Status status = switch (c.path("status").asText("")) {
            case "PASSED", "FIXED" -> Status.PASS;
            case "SKIPPED" -> Status.SKIP;
            default -> Status.FAIL; // FAILED, REGRESSION
        };
        String message = null;
        if (status == Status.FAIL) {
            String details = c.path("errorDetails").asText("");
            String trace = c.path("errorStackTrace").asText("");
            message = details.isBlank() ? trace : trace.isBlank() || trace.startsWith(details) ? (trace.isBlank() ? details : trace) : details + "\n" + trace;
        }
        String name = c.path("name").asText("");
        return CaseResult.junit(c.path("className").asText(""), name, status, message,
                Math.round(c.path("duration").asDouble(0) * 1000), JiraKeys.in(name));
    }

    /** "qa/nightly", "qa/job/nightly" and "nightly" all become ".../job/qa/job/nightly" style URLs. */
    static String jobUrl(String base, String job) {
        StringBuilder sb = new StringBuilder(base.replaceAll("/+$", ""));
        String path = job.replaceAll("^/+|/+$", "");
        if (path.startsWith("job/")) path = path.substring(4);
        for (String part : path.split("/job/|/")) {
            sb.append("/job/").append(URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }
}
