package com.example.qadashboard.collector;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.example.qadashboard.model.Category;
import com.example.qadashboard.model.Status;

/**
 * Cross-checks test results against Jira.
 *
 * <pre>
 * NEW     fails, no issue matches               -> file a bug
 * REOPEN  fails, every matching issue is Done   -> reopen the bug
 * KNOWN   fails, an open issue matches          -> already tracked
 * FIXED   passes, an open issue still matches   -> verify, then close the bug
 * </pre>
 * Flaky tests are worked out from history in DashboardService, not here.
 */
@Service
public class TriageService {

    public record Triaged(CaseResult result, Category category, List<JiraIssue> issues) {}

    public List<Triaged> triage(List<CaseResult> cases, List<JiraIssue> issues) {
        List<Triaged> out = new ArrayList<>(cases.size());
        for (CaseResult c : cases) {
            List<JiraIssue> matches = issues.stream().filter(i -> match(c, i)).toList();
            out.add(new Triaged(c, categorize(c.status(), matches), matches));
        }
        return out;
    }

    public static Category categorize(Status status, List<JiraIssue> matches) {
        boolean anyOpen = matches.stream().anyMatch(i -> !i.done());
        return switch (status) {
            case SKIP -> Category.SKIP;
            case PASS -> anyOpen ? Category.FIXED : Category.PASS;
            case FAIL -> matches.isEmpty() ? Category.NEW : anyOpen ? Category.KNOWN : Category.REOPEN;
        };
    }

    /**
     * An issue tracks a test when the test names the issue key itself (tag, annotation, display name),
     * or the issue summary contains the full test id, or the short name as a whole word: "CartTest.addItem"
     * for JUnit, the test title for Playwright, "Get user › Status code is 200" for Bruno and Postman.
     */
    public static boolean match(CaseResult test, JiraIssue issue) {
        if (test.jiraKeys().contains(issue.key())) return true;
        boolean apiTest = "BRUNO".equals(test.framework()) || "POSTMAN".equals(test.framework());
        return match(test.testId(), issue.summary(), apiTest);
    }

    public static boolean match(String testId, String summary) {
        return match(testId, summary, false);
    }

    static boolean match(String testId, String summary, boolean apiTest) {
        if (summary == null || testId == null || testId.isBlank()) return false;
        if (summary.contains(testId)) return true;
        String shortName = apiTest ? apiShortName(testId) : shortName(testId);
        if (shortName == null || shortName.length() < 4) return false;
        Pattern whole = Pattern.compile("(?<![\\w.])" + Pattern.quote(shortName) + "(?![\\w])");
        return whole.matcher(summary).find();
    }

    /**
     * API assertion names ("Status code is 200") repeat across requests, so keep the request:
     * "Shop API › Users › Get user › Status code is 200" -> "Get user › Status code is 200";
     * Bruno's "orders/Create order › res.status eq 201" -> "Create order › res.status eq 201".
     */
    static String apiShortName(String testId) {
        int last = testId.lastIndexOf(" › ");
        if (last < 0) return testId;
        int prev = testId.lastIndexOf(" › ", last - 1);
        String request = testId.substring(prev < 0 ? 0 : prev + 3, last);
        return request.substring(request.lastIndexOf('/') + 1) + testId.substring(last);
    }

    /** "com.shop.CartTest.addItem" -> "CartTest.addItem"; "cart.spec.ts › Cart › adds item" -> "adds item". */
    static String shortName(String testId) {
        int arrow = testId.lastIndexOf(" › ");
        if (arrow >= 0) {
            String title = testId.substring(arrow + 3);
            // drop the Playwright project suffix: "adds item [chromium]"
            return title.replaceFirst("\\s*\\[[^\\]]+]$", "");
        }
        // JUnit names may carry parameters: "addItem(int)[1]" -> match on what precedes them
        String plain = testId.replaceFirst("[(\\[].*$", "");
        int last = plain.lastIndexOf('.');
        if (last <= 0) return null;
        int prev = plain.lastIndexOf('.', last - 1);
        return plain.substring(prev + 1);
    }
}
