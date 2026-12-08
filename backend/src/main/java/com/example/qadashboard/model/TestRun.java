package com.example.qadashboard.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/** One nightly build as collected from CI, with its triage counts. */
@Entity
@Table(name = "test_run", uniqueConstraints = @UniqueConstraint(columnNames = {"source", "buildNumber"}))
public class TestRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** "jenkins", "github", "upload" or "demo". */
    @Column(nullable = false, length = 20)
    private String source;
    private long buildNumber;
    @Column(length = 1000)
    private String buildUrl;
    private Instant collectedAt;

    private int total;
    private int passed;
    private int failed;
    private int skipped;
    private int newCount;
    private int knownCount;
    private int reopenCount;
    private int fixedCount;

    protected TestRun() {}

    public TestRun(String source, long buildNumber, String buildUrl, Instant collectedAt) {
        this.source = source;
        this.buildNumber = buildNumber;
        this.buildUrl = buildUrl;
        this.collectedAt = collectedAt;
    }

    public void count(Status status, Category category) {
        total++;
        switch (status) {
            case PASS -> passed++;
            case FAIL -> failed++;
            case SKIP -> skipped++;
        }
        switch (category) {
            case NEW -> newCount++;
            case KNOWN -> knownCount++;
            case REOPEN -> reopenCount++;
            case FIXED -> fixedCount++;
            default -> { }
        }
    }

    public void resetCounts() {
        total = passed = failed = skipped = newCount = knownCount = reopenCount = fixedCount = 0;
    }

    public void setBuildUrl(String buildUrl) { this.buildUrl = buildUrl; }

    /** Passed share of the tests that ran (skipped tests left out); null when nothing ran. */
    public Double passRate() {
        int ran = passed + failed;
        return ran == 0 ? null : passed * 100.0 / ran;
    }

    public Long getId() { return id; }
    public String getSource() { return source; }
    public long getBuildNumber() { return buildNumber; }
    public String getBuildUrl() { return buildUrl; }
    public Instant getCollectedAt() { return collectedAt; }
    public int getTotal() { return total; }
    public int getPassed() { return passed; }
    public int getFailed() { return failed; }
    public int getSkipped() { return skipped; }
    public int getNewCount() { return newCount; }
    public int getKnownCount() { return knownCount; }
    public int getReopenCount() { return reopenCount; }
    public int getFixedCount() { return fixedCount; }
}
