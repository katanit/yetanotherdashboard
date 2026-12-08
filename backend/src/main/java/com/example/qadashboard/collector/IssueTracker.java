package com.example.qadashboard.collector;

import java.util.Collection;
import java.util.List;

/** The Jira operations the collector needs; JiraClient in production, DemoJira in demo mode. */
public interface IssueTracker {
    List<JiraIssue> search(String jql);

    /** Fetches issues by key, for keys that tests name directly but the main search didn't return. */
    List<JiraIssue> findByKeys(Collection<String> keys);

    /** Files a bug and returns it. */
    JiraIssue createBug(String summary, String description);

    /** Base URL for "browse" links in the UI, without a trailing slash. */
    String browseUrl();
}
