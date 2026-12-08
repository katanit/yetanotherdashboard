package com.example.qadashboard.model;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One test's outcome in one run, with the Jira issues that matched it at the time. */
@Entity
@Table(name = "test_result", indexes = {@Index(columnList = "run_id"), @Index(columnList = "testId")})
public class TestResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id")
    private TestRun run;

    @Column(nullable = false, length = 1000)
    private String testId;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Category category;

    @Column(length = 4000)
    private String message;

    /** Consecutive runs this test has failed, this one included; 0 when it passed. */
    private int age;

    private Long durationMs;

    /** "JUNIT", "PLAYWRIGHT", "BRUNO" or "POSTMAN". */
    @Column(length = 12)
    private String framework;

    /** Matching Jira issues as "KEY|Status;KEY|Status". */
    @Column(length = 2000)
    private String jira = "";

    protected TestResult() {}

    public TestResult(TestRun run, String testId, Status status, Category category, String message,
                      int age, Long durationMs, String framework, String jira) {
        this.run = run;
        this.testId = cut(testId, 1000);
        this.status = status;
        this.category = category;
        this.message = cut(message, 4000);
        this.age = age;
        this.durationMs = durationMs;
        this.framework = framework;
        this.jira = jira == null ? "" : cut(jira, 2000);
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    public record JiraRef(String key, String status) {}

    public List<JiraRef> jiraRefs() {
        List<JiraRef> refs = new ArrayList<>();
        if (jira == null || jira.isBlank()) return refs;
        for (String part : jira.split(";")) {
            int bar = part.indexOf('|');
            refs.add(bar < 0 ? new JiraRef(part, "") : new JiraRef(part.substring(0, bar), part.substring(bar + 1)));
        }
        return refs;
    }

    public void addJira(String key, String status) {
        String ref = key + "|" + status;
        jira = jira == null || jira.isBlank() ? ref : jira + ";" + ref;
    }

    public void setCategory(Category category) { this.category = category; }

    public Long getId() { return id; }
    public TestRun getRun() { return run; }
    public String getTestId() { return testId; }
    public Status getStatus() { return status; }
    public Category getCategory() { return category; }
    public String getMessage() { return message; }
    public int getAge() { return age; }
    public Long getDurationMs() { return durationMs; }
    public String getFramework() { return framework; }
    public String getJira() { return jira; }
}
