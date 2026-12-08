package com.example.qadashboard.report;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.model.Status;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Reads the Postman CLI (newman) "json" reporter output
 * ({@code newman run collection.json -r cli,json --reporter-json-export newman-results.json}).
 *
 * Test id: "Collection › Folder › Request › test name". A request with no tests becomes one case named
 * after the request, failed only when the request itself errored (for example connection refused).
 */
public final class NewmanJsonParser {

    private NewmanJsonParser() {}

    /** True when the JSON is a newman run report. */
    public static boolean accepts(JsonNode root) {
        return root != null && root.has("collection") && root.path("run").has("executions");
    }

    public static List<CaseResult> parse(JsonNode root) {
        if (!accepts(root)) throw new ReportParseException("Not a newman JSON report: no 'run.executions'", null);
        String collection = root.path("collection").path("info").path("name").asText("Postman");
        Map<String, List<String>> folders = new HashMap<>();
        collectFolders(root.path("collection").path("item"), List.of(), folders);

        List<CaseResult> out = new ArrayList<>();
        for (JsonNode ex : root.path("run").path("executions")) {
            JsonNode item = ex.path("item");
            String request = item.path("name").asText("request");
            List<String> path = new ArrayList<>();
            path.add(collection);
            path.addAll(folders.getOrDefault(item.path("id").asText(""), List.of()));
            path.add(request);
            String requestId = String.join(" › ", path);
            Long duration = ex.path("response").has("responseTime") ? ex.path("response").path("responseTime").asLong() : null;
            String requestError = ex.path("requestError").path("message").asText(null);

            JsonNode assertions = ex.path("assertions");
            if (assertions.isEmpty()) {
                Status status = requestError == null ? Status.PASS : Status.FAIL;
                out.add(new CaseResult(requestId, status, requestError, duration, "POSTMAN", JiraKeys.in(requestId)));
                continue;
            }
            for (JsonNode a : assertions) {
                String name = a.path("assertion").asText("test");
                Status status = Status.PASS;
                String message = null;
                if (a.path("skipped").asBoolean(false)) {
                    status = Status.SKIP;
                } else if (a.hasNonNull("error")) {
                    status = Status.FAIL;
                    JsonNode err = a.path("error");
                    message = err.path("name").asText("AssertionError") + ": " + err.path("message").asText("");
                } else if (requestError != null) {
                    status = Status.FAIL;
                    message = requestError;
                }
                String id = requestId + " › " + name;
                out.add(new CaseResult(id, status, message, duration, "POSTMAN", JiraKeys.in(id)));
            }
        }
        return out;
    }

    private static void collectFolders(JsonNode items, List<String> path, Map<String, List<String>> out) {
        for (JsonNode it : items) {
            if (it.has("item")) {
                List<String> here = new ArrayList<>(path);
                here.add(it.path("name").asText(""));
                collectFolders(it.path("item"), here, out);
            } else if (it.has("id")) {
                out.put(it.path("id").asText(), path);
            }
        }
    }
}
