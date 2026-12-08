package com.example.qadashboard.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.qadashboard.model.Category;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.model.TestResult;
import com.example.qadashboard.model.TestRun;

class FlakyDetectionTest {

    @Test
    void twoFlipsMakeATestFlakyAndSkipsAreIgnored() {
        // oldest -> newest
        String[] a = {"P", "F", "P", "P"};      // 2 flips: flaky
        String[] b = {"P", "P", "F", "F"};      // 1 flip: broke, not flaky
        String[] c = {"P", "S", "P", "F"};      // skip ignored: 1 flip
        String[] d = {"F", "P", "S", "F"};      // 2 flips across a skip: flaky

        List<TestRun> runsOldestFirst = new ArrayList<>();
        List<TestResult> rows = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            TestRun run = new TestRun("demo", i, null, Instant.EPOCH.plusSeconds(i));
            ReflectionTestUtils.setField(run, "id", (long) i);
            runsOldestFirst.add(run);
            rows.add(row(run, "a", a[i]));
            rows.add(row(run, "b", b[i]));
            rows.add(row(run, "c", c[i]));
            rows.add(row(run, "d", d[i]));
        }

        List<SummaryDto.FlakyTest> flaky = DashboardService.flaky(runsOldestFirst.reversed(), rows);

        assertThat(flaky).extracting(SummaryDto.FlakyTest::testId).containsExactlyInAnyOrder("a", "d");
        SummaryDto.FlakyTest d0 = flaky.stream().filter(f -> f.testId().equals("d")).findFirst().orElseThrow();
        assertThat(d0.recent()).isEqualTo("FPSF");
        assertThat(d0.failures()).isEqualTo(2);
        assertThat(d0.runs()).isEqualTo(3);
        assertThat(d0.lastStatus()).isEqualTo("FAIL");
    }

    private static TestResult row(TestRun run, String id, String s) {
        Status st = switch (s) { case "P" -> Status.PASS; case "F" -> Status.FAIL; default -> Status.SKIP; };
        return new TestResult(run, id, st, Category.PASS, null, 0, 1L, "JUNIT", "");
    }
}
