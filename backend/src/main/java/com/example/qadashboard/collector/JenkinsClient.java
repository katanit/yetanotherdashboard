package com.example.qadashboard.collector;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.report.JiraKeys;
import com.example.qadashboard.report.Reports;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Reads the job's last completed build through the Jenkins JSON API: its JUnit test report (Spring Boot,
 * Playwright junit reporter, published with the junit step) and the archived artifacts matching the
 * artifact pattern (Bruno and Postman JSON reports, kept with archiveArtifacts).
 */
public class JenkinsClient implements BuildSource {

    private static final Logger log = LoggerFactory.getLogger(JenkinsClient.class);
    static final int MAX_ARTIFACTS = 50;
    static final long MAX_ARTIFACT_BYTES = 50L * 1024 * 1024;

    private final RestClient http;
    private final String jobUrl;
    private final Pattern artifactPattern;

    public JenkinsClient(AppProperties.Jenkins cfg, RestClient.Builder builder) {
        if (cfg.url().isBlank() || cfg.job().isBlank()) {
            throw new IllegalStateException("QA_SOURCE=jenkins needs JENKINS_URL and JENKINS_JOB");
        }
        this.jobUrl = jobUrl(cfg.url(), cfg.job());
        this.artifactPattern = Pattern.compile(cfg.artifactPattern());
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
        JsonNode build = http.get().uri(jobUrl + "/lastCompletedBuild/api/json?tree={tree}", "number,url,artifacts[relativePath]")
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
        cases.addAll(archivedReports(number, build.path("artifacts")));
        return Optional.of(new BuildResults(number, build.path("url").asText(jobUrl + "/" + number + "/"), cases));
    }

    private List<CaseResult> archivedReports(long number, JsonNode artifacts) {
        List<CaseResult> out = new ArrayList<>();
        int read = 0;
        for (JsonNode a : artifacts) {
            String path = a.path("relativePath").asText("");
            if (!artifactPattern.matcher(path).matches()) continue;
            if (++read > MAX_ARTIFACTS) {
                log.warn("Build {} archives more than {} report files: reading the first {}", number, MAX_ARTIFACTS, MAX_ARTIFACTS);
                break;
            }
            try {
                URI uri = URI.create(jobUrl + "/" + number + "/artifact/" + encodePath(path));
                byte[] bytes = http.get().uri(uri).exchange((req, res) -> {
                    if (!res.getStatusCode().is2xxSuccessful()) throw new IOException("answered " + res.getStatusCode());
                    return readCapped(res.getBody());
                });
                out.addAll(Reports.fromFile(path, bytes));
            } catch (RestClientException e) {
                log.warn("Could not read artifact {} of build {}: {}", path, number, e.getMessage());
            }
        }
        return out;
    }

    private static byte[] readCapped(InputStream in) throws IOException {
        byte[] bytes = in.readNBytes((int) MAX_ARTIFACT_BYTES + 1);
        if (bytes.length > MAX_ARTIFACT_BYTES) throw new IOException("larger than " + MAX_ARTIFACT_BYTES + " bytes");
        return bytes;
    }

    private static String encodePath(String path) {
        List<String> parts = new ArrayList<>();
        for (String p : path.split("/")) parts.add(URLEncoder.encode(p, StandardCharsets.UTF_8).replace("+", "%20"));
        return String.join("/", parts);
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
