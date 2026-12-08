package com.example.qadashboard.report;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.model.Status;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Reads Playwright's "json" reporter output
 * (reporter: [['json', { outputFile: 'test-results/results.json' }]]).
 *
 * Test id: "file › describe › title [project]". Jira keys are read from tags (@QA-123), annotations
 * ({ type: 'issue', description: 'QA-123' }) and titles. A test that passed on retry ("flaky") counts as
 * passed here; the dashboard's own flaky detection works across nights instead.
 */
public final class PlaywrightJsonParser {

    private static final Pattern ANSI = Pattern.compile("\u001B\\[[;\\d]*m");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PlaywrightJsonParser() {}

    public static List<CaseResult> parse(byte[] json) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (Exception e) {
            throw new ReportParseException("Not a readable Playwright JSON report: " + e.getMessage(), e);
        }
        return parse(root);
    }

    /** True when the JSON is a Playwright json reporter file. */
    public static boolean accepts(JsonNode root) {
        return root != null && root.path("suites").isArray() && (root.has("config") || root.has("stats"));
    }

    public static List<CaseResult> parse(JsonNode root) {
        if (root == null || !root.has("suites")) throw new ReportParseException("Playwright JSON report has no 'suites'", null);
        List<CaseResult> out = new ArrayList<>();
        for (JsonNode suite : root.path("suites")) walk(suite, List.of(), out);
        return out;
    }

    private static void walk(JsonNode suite, List<String> path, List<CaseResult> out) {
        List<String> here = new ArrayList<>(path);
        String title = suite.path("title").asText("");
        if (!title.isBlank()) here.add(title);

        for (JsonNode spec : suite.path("specs")) {
            String specTitle = spec.path("title").asText("");
            StringBuilder tags = new StringBuilder();
            for (JsonNode t : spec.path("tags")) tags.append(' ').append(t.asText());

            for (JsonNode test : spec.path("tests")) {
                Set<String> keys = new LinkedHashSet<>(JiraKeys.in(specTitle, tags.toString()));
                for (JsonNode a : test.path("annotations")) keys.addAll(JiraKeys.in(a.path("description").asText("")));

                long duration = 0;
                String message = null;
                for (JsonNode r : test.path("results")) {
                    duration += r.path("duration").asLong(0);
                    String m = r.path("error").path("message").asText("");
                    if (!m.isBlank()) message = ANSI.matcher(m).replaceAll("");
                }
                Status status = switch (test.path("status").asText("")) {
                    case "expected", "flaky" -> Status.PASS;
                    case "skipped" -> Status.SKIP;
                    default -> Status.FAIL; // "unexpected"
                };
                if (status != Status.FAIL) message = null;

                List<String> id = new ArrayList<>(here);
                id.add(specTitle);
                String project = test.path("projectName").asText("");
                String testId = String.join(" › ", id) + (project.isBlank() ? "" : " [" + project + "]");
                out.add(new CaseResult(testId, status, message, duration, "PLAYWRIGHT", keys));
            }
        }
        for (JsonNode child : suite.path("suites")) walk(child, here, out);
    }
}
