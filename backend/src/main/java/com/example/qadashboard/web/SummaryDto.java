package com.example.qadashboard.web;

import java.time.Instant;
import java.util.List;

/** Everything the dashboard page shows, in one response. */
public record SummaryDto(
        Instant generatedAt,
        boolean demo,
        String source,
        int flakyWindow,
        Latest latest,
        List<HistoryPoint> history,
        List<Failure> failures,
        List<CloseCandidate> closeCandidates,
        List<FlakyTest> flaky) {

    public record Latest(long buildNumber, String buildUrl, Instant collectedAt, int total, int passed, int failed,
                         int skipped, Double passRate, Double passRateDelta, int newCount, int knownCount,
                         int reopenCount, int fixedCount) {}

    public record HistoryPoint(long buildNumber, Instant collectedAt, Double passRate, int failed, int newCount,
                               int knownCount, int reopenCount, int fixedCount) {}

    public record JiraLink(String key, String status, String url) {}

    public record Failure(String testId, String framework, String category, String message, int age, Long durationMs,
                          boolean flaky, List<JiraLink> jira) {}

    public record CloseCandidate(String testId, String framework, List<JiraLink> jira) {}

    /** recent: oldest-to-newest outcomes in the window, P (pass), F (fail), S (skip), - (not run). */
    public record FlakyTest(String testId, String framework, int flips, int failures, int runs, String lastStatus, String recent) {}
}
