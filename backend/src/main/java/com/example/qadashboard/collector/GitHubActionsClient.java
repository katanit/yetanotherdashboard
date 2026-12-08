package com.example.qadashboard.collector;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;

import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.report.Reports;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Reads the latest completed run of the nightly workflow and the test reports in its artifacts.
 * The workflow must upload its reports with actions/upload-artifact, for example
 * backend/target/surefire-reports/*.xml and Playwright's results.json (see README).
 */
public class GitHubActionsClient implements BuildSource {

    private static final Logger log = LoggerFactory.getLogger(GitHubActionsClient.class);
    private static final long MAX_ARTIFACT_BYTES = 100L * 1024 * 1024;

    private final AppProperties.GitHub cfg;
    private final RestClient api;
    private final Pattern artifactPattern;
    private final HttpClient downloads = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public GitHubActionsClient(AppProperties.GitHub cfg, RestClient.Builder builder) {
        if (cfg.repo().isBlank() || !cfg.repo().contains("/") || cfg.workflow().isBlank()) {
            throw new IllegalStateException("QA_SOURCE=github needs GITHUB_REPO (owner/name) and GITHUB_WORKFLOW (e.g. nightly.yml)");
        }
        this.cfg = cfg;
        this.artifactPattern = Pattern.compile(cfg.artifactPattern());
        RestClient.Builder b = builder.clone()
                .baseUrl(cfg.apiUrl())
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28");
        if (!cfg.token().isBlank()) b.defaultHeader("Authorization", "Bearer " + cfg.token());
        this.api = b.build();
    }

    @Override
    public String name() { return "github"; }

    @Override
    public Optional<BuildResults> latestBuild() {
        String owner = cfg.repo().substring(0, cfg.repo().indexOf('/'));
        String repo = cfg.repo().substring(cfg.repo().indexOf('/') + 1);
        String query = "status=completed&per_page=1" + (cfg.branch().isBlank() ? "" : "&branch={branch}");
        JsonNode runs = api.get()
                .uri("/repos/{owner}/{repo}/actions/workflows/{workflow}/runs?" + query, owner, repo, cfg.workflow(), cfg.branch())
                .retrieve().body(JsonNode.class);
        if (runs == null || runs.path("workflow_runs").isEmpty()) return Optional.empty();
        JsonNode run = runs.path("workflow_runs").get(0);

        JsonNode artifacts = api.get()
                .uri("/repos/{owner}/{repo}/actions/runs/{id}/artifacts?per_page=100", owner, repo, run.path("id").asLong())
                .retrieve().body(JsonNode.class);
        List<CaseResult> cases = new ArrayList<>();
        if (artifacts != null) {
            for (JsonNode a : artifacts.path("artifacts")) {
                String name = a.path("name").asText("");
                if (a.path("expired").asBoolean(false) || !artifactPattern.matcher(name).matches()) continue;
                if (a.path("size_in_bytes").asLong(0) > MAX_ARTIFACT_BYTES) {
                    log.warn("Skipping artifact {}: larger than {} bytes", name, MAX_ARTIFACT_BYTES);
                    continue;
                }
                try {
                    cases.addAll(Reports.fromZip(download(a.path("archive_download_url").asText())));
                } catch (IOException e) {
                    log.warn("Could not read artifact {}: {}", name, e.getMessage());
                }
            }
        }
        return Optional.of(new BuildResults(run.path("run_number").asLong(), run.path("html_url").asText(null), cases));
    }

    /**
     * The API answers 302 to a short-lived storage URL. Follow it by hand so the GitHub token is not
     * sent to the storage host (which also rejects requests that carry it).
     */
    protected byte[] download(String archiveUrl) throws IOException {
        try {
            HttpRequest.Builder first = HttpRequest.newBuilder(URI.create(archiveUrl)).timeout(Duration.ofMinutes(2))
                    .header("Accept", "application/vnd.github+json");
            if (!cfg.token().isBlank()) first.header("Authorization", "Bearer " + cfg.token());
            HttpResponse<byte[]> res = downloads.send(first.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() / 100 == 3) {
                String location = res.headers().firstValue("Location").orElseThrow(() -> new IOException("Redirect without Location"));
                res = downloads.send(HttpRequest.newBuilder(URI.create(location)).timeout(Duration.ofMinutes(5)).build(),
                        HttpResponse.BodyHandlers.ofByteArray());
            }
            if (res.statusCode() != 200) throw new IOException("Artifact download answered " + res.statusCode());
            return res.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
    }
}
