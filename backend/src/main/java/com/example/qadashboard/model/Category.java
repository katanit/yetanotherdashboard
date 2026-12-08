package com.example.qadashboard.model;

/** Triage outcome of one test in one run; see TriageService for the rules. */
public enum Category {
    /** Fails, and no Jira issue matches it: file a bug. */
    NEW,
    /** Fails, and every matching issue is closed: reopen the bug. */
    REOPEN,
    /** Fails, and an open issue matches it: already tracked. */
    KNOWN,
    /** Passes, but an open issue still matches it: verify, then close the bug. */
    FIXED,
    PASS,
    SKIP
}
