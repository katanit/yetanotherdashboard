package com.example.qadashboard.collector;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import com.example.qadashboard.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;

/** Jira Cloud REST v3: enhanced search (/search/jql with nextPageToken) and bug creation. */
public class JiraClient implements IssueTracker {

    private static final Logger log = LoggerFactory.getLogger(JiraClient.class);
    private static final int MAX_ISSUES = 5000;
    private static final int MAX_KEY_LOOKUPS = 200;

    private final AppProperties.Jira cfg;
    private final RestClient http;

    public JiraClient(AppProperties.Jira cfg, RestClient.Builder builder) {
        if (cfg.url().isBlank()) throw new IllegalStateException("JIRA_URL is not set");
        this.cfg = cfg;
        RestClient.Builder b = builder.clone()
                .baseUrl(browse(cfg.url()))
                .defaultHeader("Accept", "application/json");
        if (!cfg.email().isBlank()) {
            String basic = Base64.getEncoder().encodeToString((cfg.email() + ":" + cfg.apiToken()).getBytes(StandardCharsets.UTF_8));
            b.defaultHeader("Authorization", "Basic " + basic);
        } else if (!cfg.apiToken().isBlank()) {
            b.defaultHeader("Authorization", "Bearer " + cfg.apiToken()); // Data Center personal access token
        }
        this.http = b.build();
    }

    @Override
    public String browseUrl() { return browse(cfg.url()); }

    private static String browse(String url) { return url.replaceAll("/+$", ""); }

    @Override
    public List<JiraIssue> search(String jql) {
        List<JiraIssue> out = new ArrayList<>();
        String token = null;
        do {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("jql", jql);
            body.put("fields", List.of("summary", "status"));
            body.put("maxResults", 100);
            if (token != null) body.put("nextPageToken", token);
            JsonNode page = http.post().uri("/rest/api/3/search/jql").body(body).retrieve().body(JsonNode.class);
            if (page == null) break;
            for (JsonNode i : page.path("issues")) out.add(toIssue(i));
            token = page.path("isLast").asBoolean(true) ? null : page.path("nextPageToken").asText(null);
        } while (token != null && out.size() < MAX_ISSUES);
        return out;
    }

    @Override
    public List<JiraIssue> findByKeys(Collection<String> keys) {
        List<JiraIssue> out = new ArrayList<>();
        // One GET per key: a "key in (...)" search fails as a whole when a single key doesn't exist.
        keys.stream().limit(MAX_KEY_LOOKUPS).forEach(key -> {
            try {
                JsonNode i = http.get().uri("/rest/api/3/issue/{key}?fields=summary,status", key).retrieve().body(JsonNode.class);
                if (i != null) out.add(toIssue(i));
            } catch (HttpClientErrorException.NotFound | HttpClientErrorException.Forbidden e) {
                log.info("Jira issue {} named by a test was not found", key);
            }
        });
        return out;
    }

    @Override
    public JiraIssue createBug(String summary, String description) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("project", Map.of("key", cfg.project()));
        fields.put("issuetype", Map.of("name", "Bug"));
        fields.put("summary", summary);
        fields.put("labels", List.of(cfg.label()));
        fields.put("description", adf(description));
        JsonNode created = http.post().uri("/rest/api/3/issue").body(Map.of("fields", fields)).retrieve().body(JsonNode.class);
        String key = created == null ? null : created.path("key").asText(null);
        if (key == null) throw new IllegalStateException("Jira did not return a key for the new bug");
        return new JiraIssue(key, summary, "To Do", false);
    }

    /** Atlassian Document Format: one paragraph per line, the error in a code block. */
    static Map<String, Object> adf(String text) {
        List<Map<String, Object>> content = new ArrayList<>();
        String[] parts = text.split("\n---\n", 2);
        for (String line : parts[0].split("\n")) {
            if (line.isBlank()) continue;
            content.add(Map.of("type", "paragraph", "content", List.of(Map.of("type", "text", "text", line))));
        }
        if (parts.length > 1 && !parts[1].isBlank()) {
            String code = parts[1].length() > 30000 ? parts[1].substring(0, 30000) : parts[1];
            content.add(Map.of("type", "codeBlock", "content", List.of(Map.of("type", "text", "text", code))));
        }
        return Map.of("type", "doc", "version", 1, "content", content);
    }

    static JiraIssue toIssue(JsonNode i) {
        JsonNode status = i.path("fields").path("status");
        return new JiraIssue(i.path("key").asText(), i.path("fields").path("summary").asText(""),
                status.path("name").asText(""), "done".equals(status.path("statusCategory").path("key").asText()));
    }
}
