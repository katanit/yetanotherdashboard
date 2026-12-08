package com.example.qadashboard.model;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TestRunRepository extends JpaRepository<TestRun, Long> {
    Optional<TestRun> findBySourceAndBuildNumber(String source, long buildNumber);
    List<TestRun> findAllByOrderByCollectedAtDesc(Pageable page);
    Optional<TestRun> findFirstByOrderByCollectedAtDesc();
    Optional<TestRun> findFirstBySourceOrderByBuildNumberDesc(String source);
}
