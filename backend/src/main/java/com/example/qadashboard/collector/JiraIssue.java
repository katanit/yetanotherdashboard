package com.example.qadashboard.collector;

/** done is true when Jira's status category is "Done" (whatever the workflow calls the status). */
public record JiraIssue(String key, String summary, String status, boolean done) {}
