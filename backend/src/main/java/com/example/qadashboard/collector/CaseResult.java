package com.example.qadashboard.collector;

import java.util.Set;

import com.example.qadashboard.model.Status;

/**
 * One test case from a CI report.
 *
 * testId is "com.shop.CartTest.addItem" for JUnit tests and "cart.spec.ts › Cart › adds an item" for
 * Playwright tests. jiraKeys holds keys the test names itself (a Playwright tag such as @QA-123, an
 * annotation, or a key in a JUnit @DisplayName); those issues always match it.
 */
public record CaseResult(String testId, Status status, String message, Long durationMs,
                         String framework, Set<String> jiraKeys) {

    public CaseResult {
        jiraKeys = jiraKeys == null ? Set.of() : Set.copyOf(jiraKeys);
    }

    /**
     * Builds a result from a JUnit-style case (a JUnit XML file or Jenkins' testReport API).
     * Playwright's junit reporter uses the spec file as class name; those get a Playwright-style id.
     */
    public static CaseResult junit(String className, String name, Status status, String message, Long durationMs, Set<String> keys) {
        String cls = className == null ? "" : className;
        if (cls.endsWith(".ts") || cls.endsWith(".js") || cls.contains(".spec.") || cls.contains(".test.")) {
            return new CaseResult(cls + " › " + name, status, message, durationMs, "PLAYWRIGHT", keys);
        }
        String id = cls.isBlank() ? name : cls + "." + name;
        return new CaseResult(id, status, message, durationMs, "JUNIT", keys);
    }
}
