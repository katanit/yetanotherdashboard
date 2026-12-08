package com.example.qadashboard.web;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.qadashboard.collector.BuildSource;
import com.example.qadashboard.collector.IssueTracker;
import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.model.Category;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.model.TestResult;
import com.example.qadashboard.model.TestResultRepository;
import com.example.qadashboard.model.TestRun;
import com.example.qadashboard.model.TestRunRepository;

@Service
public class DashboardService {

    private static final List<Category> FAILURE_ORDER = List.of(Category.NEW, Category.REOPEN, Category.KNOWN);

    private final TestRunRepository runs;
    private final TestResultRepository results;
    private final AppProperties props;
    private final IssueTracker jira;
    private final BuildSource source;

    public DashboardService(TestRunRepository runs, TestResultRepository results, AppProperties props,
                            IssueTracker jira, BuildSource source) {
        this.runs = runs;
        this.results = results;
        this.props = props;
        this.jira = jira;
        this.source = source;
    }

    @Transactional(readOnly = true)
    public SummaryDto summary(int runCount) {
        int n = Math.max(1, Math.min(runCount, 365));
        int window = Math.max(2, props.flakyWindow());
        List<TestRun> recent = runs.findAllByOrderByCollectedAtDesc(PageRequest.of(0, Math.max(n, window)));
        if (recent.isEmpty()) {
            return new SummaryDto(Instant.now(), props.demo(), source.name(), window, null, List.of(), List.of(), List.of(), List.of());
        }

        TestRun latest = recent.get(0);
        TestRun previous = recent.size() > 1 ? recent.get(1) : null;
        Double rate = latest.passRate();
        Double delta = rate != null && previous != null && previous.passRate() != null ? rate - previous.passRate() : null;

        List<TestRun> windowRuns = recent.subList(0, Math.min(window, recent.size()));
        List<TestResult> windowResults = results.findByRunIn(windowRuns);
        List<SummaryDto.FlakyTest> flaky = flaky(windowRuns, windowResults);
        var flakyIds = flaky.stream().map(SummaryDto.FlakyTest::testId).collect(java.util.stream.Collectors.toSet());

        List<TestResult> latestResults = windowResults.stream().filter(r -> r.getRun().getId().equals(latest.getId())).toList();
        List<SummaryDto.Failure> failures = latestResults.stream()
                .filter(r -> r.getStatus() == Status.FAIL)
                .sorted(Comparator.comparingInt((TestResult r) -> FAILURE_ORDER.indexOf(r.getCategory()))
                        .thenComparing(TestResult::getAge, Comparator.reverseOrder())
                        .thenComparing(TestResult::getTestId))
                .map(r -> new SummaryDto.Failure(r.getTestId(), r.getFramework(), r.getCategory().name(), r.getMessage(),
                        r.getAge(), r.getDurationMs(), flakyIds.contains(r.getTestId()), links(r)))
                .toList();
        List<SummaryDto.CloseCandidate> close = latestResults.stream()
                .filter(r -> r.getCategory() == Category.FIXED)
                .sorted(Comparator.comparing(TestResult::getTestId))
                .map(r -> new SummaryDto.CloseCandidate(r.getTestId(), r.getFramework(), links(r)))
                .toList();

        List<SummaryDto.HistoryPoint> history = new ArrayList<>();
        for (TestRun r : recent.subList(0, Math.min(n, recent.size())).reversed()) {
            history.add(new SummaryDto.HistoryPoint(r.getBuildNumber(), r.getCollectedAt(), r.passRate(), r.getFailed(),
                    r.getNewCount(), r.getKnownCount(), r.getReopenCount(), r.getFixedCount()));
        }

        return new SummaryDto(Instant.now(), props.demo(), source.name(), window,
                new SummaryDto.Latest(latest.getBuildNumber(), latest.getBuildUrl(), latest.getCollectedAt(), latest.getTotal(),
                        latest.getPassed(), latest.getFailed(), latest.getSkipped(), rate, delta, latest.getNewCount(),
                        latest.getKnownCount(), latest.getReopenCount(), latest.getFixedCount()),
                history, failures, close, flaky);
    }

    /**
     * A test is flaky when its outcome switched between pass and fail at least twice within the window
     * (runs where it was skipped or absent are ignored).
     */
    static List<SummaryDto.FlakyTest> flaky(List<TestRun> windowNewestFirst, List<TestResult> rows) {
        List<TestRun> ordered = windowNewestFirst.reversed();
        Map<Long, Integer> index = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++) index.put(ordered.get(i).getId(), i);

        Map<String, Status[]> byTest = new LinkedHashMap<>();
        Map<String, String> framework = new HashMap<>();
        for (TestResult r : rows) {
            Integer i = index.get(r.getRun().getId());
            if (i == null) continue;
            byTest.computeIfAbsent(r.getTestId(), k -> new Status[ordered.size()])[i] = r.getStatus();
            framework.put(r.getTestId(), r.getFramework());
        }

        List<SummaryDto.FlakyTest> out = new ArrayList<>();
        byTest.forEach((testId, seq) -> {
            int flips = 0, fails = 0, ran = 0;
            Status prev = null, last = null;
            StringBuilder recent = new StringBuilder();
            for (Status s : seq) {
                recent.append(s == null ? '-' : s.name().charAt(0));
                if (s == null || s == Status.SKIP) continue;
                ran++;
                if (s == Status.FAIL) fails++;
                if (prev != null && prev != s) flips++;
                prev = s;
                last = s;
            }
            if (flips >= 2) out.add(new SummaryDto.FlakyTest(testId, framework.get(testId), flips, fails, ran, last.name(), recent.toString()));
        });
        out.sort(Comparator.comparingInt(SummaryDto.FlakyTest::flips).reversed().thenComparing(SummaryDto.FlakyTest::testId));
        return out;
    }

    private List<SummaryDto.JiraLink> links(TestResult r) {
        String base = jira.browseUrl();
        return r.jiraRefs().stream()
                .map(j -> new SummaryDto.JiraLink(j.key(), j.status(), base.isBlank() ? null : base + "/browse/" + j.key()))
                .toList();
    }
}
