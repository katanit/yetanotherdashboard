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
     * for JUnit, the test title for Playwright.
     */
    public static boolean match(CaseResult test, JiraIssue issue) {
        if (test.jiraKeys().contains(issue.key())) return true;
        return match(test.testId(), issue.summary());
    }

    public static boolean match(String testId, String summary) {
        if (summary == null || testId == null || testId.isBlank()) return false;
        if (summary.contains(testId)) return true;
        String shortName = shortName(testId);
        if (shortName == null || shortName.length() < 4) return false;
        Pattern whole = Pattern.compile("(?<![\\w.])" + Pattern.quote(shortName) + "(?![\\w])");
        return whole.matcher(summary).find();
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
