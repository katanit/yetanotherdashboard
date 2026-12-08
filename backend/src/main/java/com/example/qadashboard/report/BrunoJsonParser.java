package com.example.qadashboard.report;

import java.util.ArrayList;
import java.util.List;

import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.model.Status;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Reads the Bruno CLI JSON report ({@code bru run --env ci --reporter-json bruno-results.json}): an object
 * {summary, results}, or an array of such objects when the collection ran several iterations.
 *
 * Test id: "folder/Request › assertion or test name", the request being its .bru path without extension.
 * A request with no assertions or tests becomes one case named after the request.
 */
public final class BrunoJsonParser {

    private static final String[] TEST_ARRAYS = {"assertionResults", "preRequestTestResults", "testResults", "postResponseTestResults"};

    private BrunoJsonParser() {}

    /** True when the JSON is a Bruno run report. */
    public static boolean accepts(JsonNode root) {
        if (root == null) return false;
        JsonNode first = root.isArray() ? root.path(0) : root;
        return first.has("summary") && first.path("results").isArray()
                && (first.path("results").isEmpty() || first.path("results").path(0).has("assertionResults")
                    || first.path("results").path(0).has("testResults"));
    }

    public static List<CaseResult> parse(JsonNode root) {
        if (!accepts(root)) throw new ReportParseException("Not a Bruno JSON report: no 'summary' and 'results'", null);
        List<CaseResult> out = new ArrayList<>();
        if (root.isArray()) {
            for (JsonNode iteration : root) iteration.path("results").forEach(r -> request(r, out));
        } else {
            root.path("results").forEach(r -> request(r, out));
        }
        return out;
    }

    private static void request(JsonNode r, List<CaseResult> out) {
        String requestId = requestId(r);
        boolean skipped = r.path("skipped").asBoolean(false) || "skipped".equals(r.path("status").asText(""));
        String requestError = text(r.path("error"));
        Long requestMs = null;
        if (r.has("runDuration")) requestMs = Math.round(r.path("runDuration").asDouble() * 1000);
        else if (r.path("response").has("responseTime")) requestMs = r.path("response").path("responseTime").asLong();

        List<JsonNode> items = new ArrayList<>();
        for (String array : TEST_ARRAYS) r.path(array).forEach(items::add);

        if (items.isEmpty() || skipped) {
            Status status = skipped ? Status.SKIP : requestError != null ? Status.FAIL : Status.PASS;
            out.add(new CaseResult(requestId, status, status == Status.FAIL ? requestError : null, requestMs, "BRUNO", JiraKeys.in(requestId)));
            return;
        }
        Long eachMs = requestMs == null ? null : requestMs / items.size();
        for (JsonNode t : items) {
            String name = t.has("description") ? t.path("description").asText("")
                    : (t.path("lhsExpr").asText("") + " " + t.path("rhsExpr").asText("")).strip();
            Status status = switch (t.path("status").asText("")) {
                case "fail", "error" -> Status.FAIL;
                case "skipped", "skip" -> Status.SKIP;
                default -> Status.PASS;
            };
            String message = status == Status.FAIL ? text(t.path("error")) : null;
            String id = requestId + " › " + name;
            out.add(new CaseResult(id, status, message, eachMs, "BRUNO", JiraKeys.in(id)));
        }
    }

    private static String requestId(JsonNode r) {
        String path = r.path("suitename").asText("");
        if (path.isBlank()) path = r.path("test").path("filename").asText(r.path("path").asText(""));
        if (path.isBlank()) path = r.path("name").asText("request");
        return path.replace('\\', '/').replaceFirst("\\.bru$", "");
    }

    private static String text(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) return null;
        String s = n.isTextual() ? n.asText() : n.path("message").asText(n.toString());
        return s.isBlank() ? null : s;
    }
}
