package com.example.qadashboard.model;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface TestResultRepository extends JpaRepository<TestResult, Long> {

    List<TestResult> findByRun(TestRun run);

    @Query("select r from TestResult r join fetch r.run where r.run in :runs")
    List<TestResult> findByRunIn(Collection<TestRun> runs);

    @Modifying
    @Query("delete from TestResult r where r.run = :run")
    void deleteByRun(TestRun run);
}
