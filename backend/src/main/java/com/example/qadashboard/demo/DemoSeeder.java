package com.example.qadashboard.demo;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.example.qadashboard.collector.CollectorService;
import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.model.TestRunRepository;

/** In demo mode, fills an empty database with 30 nights of fake history. */
@Component
public class DemoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);

    private final AppProperties props;
    private final TestRunRepository runs;
    private final CollectorService collector;
    private final DemoData demo;

    public DemoSeeder(AppProperties props, TestRunRepository runs, CollectorService collector, DemoData demo) {
        this.props = props;
        this.runs = runs;
        this.collector = collector;
        this.demo = demo;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.demo() || runs.count() > 0) return;
        ZoneId zone = ZoneId.of(props.zone());
        LocalDate today = LocalDate.now(zone);
        for (int night = 1; night <= DemoData.SEEDED_NIGHTS; night++) {
            LocalDate day = today.minusDays(DemoData.SEEDED_NIGHTS - night);
            collector.store(DemoData.build(night), demo.issues(), day.atTime(LocalTime.of(7, 0)).atZone(zone).toInstant(), null, false);
        }
        log.info("Demo mode: seeded {} nights of fake results", DemoData.SEEDED_NIGHTS);
    }
}
