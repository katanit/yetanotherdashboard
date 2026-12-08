package com.example.qadashboard.collector;

import java.util.List;

/** The latest completed nightly build and every test case in it. */
public record BuildResults(long number, String url, List<CaseResult> cases) {}
