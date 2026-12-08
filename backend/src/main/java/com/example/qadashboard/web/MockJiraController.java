package com.example.qadashboard.web;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import com.example.qadashboard.collector.IssueTracker;
import com.example.qadashboard.collector.MockJira;
import com.fasterxml.jackson.databind.JsonNode;

/** The "browse" page for issues in JIRA_MOCK_FILE; answers 404 unless the mock is on. */
@RestController
public class MockJiraController {

    private final IssueTracker jira;

    public MockJiraController(IssueTracker jira) {
        this.jira = jira;
    }

    @GetMapping(path = MockJira.BROWSE_PATH + "/browse/{key}", produces = "text/html;charset=UTF-8")
    public ResponseEntity<String> browse(@PathVariable String key) {
        if (!(jira instanceof MockJira mock)) return ResponseEntity.notFound().build();
        return mock.find(key).map(n -> ResponseEntity.ok(page(n, mock))).orElse(ResponseEntity.notFound().build());
    }

    private static String page(JsonNode n, MockJira mock) {
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><link rel=\"icon\" href=\"data:,\"><title>" + esc(n.path("key").asText()) + "</title>"
                + "<style>body{font:15px/1.5 system-ui,sans-serif;max-width:48rem;margin:2rem auto;padding:0 1rem}"
                + "pre{white-space:pre-wrap;background:#f4f4f5;padding:1rem;border-radius:6px}.muted{color:#666}</style></head><body>"
                + "<p class=\"muted\">Mock Jira · edit " + esc(mock.file().toAbsolutePath().toString()) + " to change it</p>"
                + "<h1>" + esc(n.path("key").asText()) + ": " + esc(n.path("summary").asText()) + "</h1>"
                + "<p><strong>Status:</strong> " + esc(n.path("status").asText("To Do")) + "</p>"
                + (n.hasNonNull("description") ? "<pre>" + esc(n.path("description").asText()) + "</pre>" : "")
                + "</body></html>";
    }

    private static String esc(String s) {
        return HtmlUtils.htmlEscape(s, "UTF-8");
    }
}
