package com.example.qadashboard.collector;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.model.Category;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.model.TestResult;
import com.example.qadashboard.model.TestResultRepository;
import com.example.qadashboard.model.TestRun;
import com.example.qadashboard.model.TestRunRepository;

/** Nightly job: read the latest build, read Jira, triage, optionally file bugs, save. */
@Service
public class CollectorService {

    private static final Logger log = LoggerFactory.getLogger(CollectorService.class);
    /** Never file more than this many bugs in one night: a broken environment fails everything at once. */
    static final int MAX_BUGS_PER_RUN = 10;

    public record Outcome(String status, Long buildNumber, String message) {}

    private final BuildSource builds;
    private final IssueTracker jira;
    private final TriageService triage;
    private final TestRunRepository runs;
    private final TestResultRepository results;
    private final AppProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    public CollectorService(BuildSource builds, IssueTracker jira, TriageService triage, TestRunRepository runs,
                            TestResultRepository results, AppProperties props, TransactionTemplate tx,
                            Optional<Clock> clock) {
        this.builds = builds;
        this.jira = jira;
        this.triage = triage;
        this.runs = runs;
        this.results = results;
        this.props = props;
        this.tx = tx;
        this.clock = clock.orElse(Clock.systemUTC());
    }

    @Scheduled(cron = "${qa.cron}", zone = "${qa.zone}")
    public void nightly() {
        try {
            Outcome o = collect(false);
            log.info("Nightly collection: {} {}", o.status(), o.message());
        } catch (Exception e) {
            log.error("Nightly collection failed", e);
        }
    }

    /** Collects the latest build. Without force, a build that is already stored is skipped. */
    public synchronized Outcome collect(boolean force) {
        Optional<BuildResults> latest = builds.latestBuild();
        if (latest.isEmpty()) return new Outcome("empty", null, "No completed build found");
        BuildResults build = latest.get();
        Optional<TestRun> existing = runs.findBySourceAndBuildNumber(builds.name(), build.number());
        if (existing.isPresent() && !force) {
            return new Outcome("skipped", build.number(), "Build " + build.number() + " is already stored");
        }
        if (build.cases().isEmpty()) {
            return new Outcome("empty", build.number(), "Build " + build.number() + " has no test results");
        }
        List<JiraIssue> issues = issuesFor(build.cases());
        store(build, issues, Instant.now(clock), existing.orElse(null), props.createBugs());
        return new Outcome("collected", build.number(), build.cases().size() + " tests, " + issues.size() + " Jira issues");
    }

    /** The configured search, plus any issue a test names by key that the search didn't return. */
    List<JiraIssue> issuesFor(List<CaseResult> cases) {
        Map<String, JiraIssue> byKey = new LinkedHashMap<>();
        jira.search(props.jira().effectiveJql()).forEach(i -> byKey.put(i.key(), i));
        Set<String> named = new LinkedHashSet<>();
        cases.forEach(c -> named.addAll(c.jiraKeys()));
        named.removeAll(byKey.keySet());
        if (!named.isEmpty()) jira.findByKeys(named).forEach(i -> byKey.put(i.key(), i));
        return List.copyOf(byKey.values());
    }

    /** Triage and save one build. Also used by demo mode to seed history. */
    public TestRun store(BuildResults build, List<JiraIssue> issues, Instant collectedAt, TestRun replace, boolean fileBugs) {
        List<TriageService.Triaged> triaged = triage.triage(build.cases(), issues);
        Map<String, Integer> previousAge = previousAges(replace);

        return tx.execute(status -> {
            if (replace != null) {
                results.deleteByRun(replace);
                runs.delete(replace);
                runs.flush();
            }
            TestRun run = new TestRun(builds.name(), build.number(), build.url(), collectedAt);
            List<TestResult> rows = new ArrayList<>(triaged.size());
            int filed = 0;
            for (TriageService.Triaged t : triaged) {
                CaseResult c = t.result();
                int age = c.status() == Status.FAIL ? previousAge.getOrDefault(c.testId(), 0) + 1 : 0;
                TestResult row = new TestResult(run, c.testId(), c.status(), t.category(), c.message(), age,
                        c.durationMs(), c.framework(), null);
                t.issues().forEach(i -> row.addJira(i.key(), i.status()));

                if (fileBugs && t.category() == Category.NEW) {
                    if (filed < MAX_BUGS_PER_RUN) {
                        JiraIssue bug = fileBug(c, build);
                        if (bug != null) {
                            row.addJira(bug.key(), bug.status());
                            row.setCategory(Category.KNOWN);
                            filed++;
                        }
                    } else if (filed == MAX_BUGS_PER_RUN) {
                        log.warn("More than {} new failures in build {}: not filing the rest", MAX_BUGS_PER_RUN, build.number());
                        filed++;
                    }
                }
                run.count(c.status(), row.getCategory());
                rows.add(row);
            }
            runs.save(run);
            results.saveAll(rows);
            return run;
        });
    }

    private JiraIssue fileBug(CaseResult c, BuildResults build) {
        String summary = "[Nightly] " + c.testId() + " failing";
        String description = "Test " + c.testId() + " failed in nightly build " + build.number() + "."
                + (build.url() == null ? "" : "\nBuild: " + build.url())
                + "\nFiled by the QA dashboard. It will be matched to this test on the next run."
                + "\n---\n" + (c.message() == null ? "(no error message)" : c.message());
        try {
            return jira.createBug(summary, description);
        } catch (Exception e) {
            log.warn("Could not file a bug for {}: {}", c.testId(), e.getMessage());
            return null;
        }
    }

    /** Failure streaks from the most recent stored run (not the one being replaced). */
    private Map<String, Integer> previousAges(TestRun replacing) {
        Map<String, Integer> ages = new HashMap<>();
        runs.findAllByOrderByCollectedAtDesc(PageRequest.of(0, 2)).stream()
                .filter(r -> replacing == null || !r.getId().equals(replacing.getId()))
                .findFirst()
                .ifPresent(prev -> results.findByRun(prev).forEach(r -> ages.put(r.getTestId(), r.getAge())));
        return ages;
    }
}
