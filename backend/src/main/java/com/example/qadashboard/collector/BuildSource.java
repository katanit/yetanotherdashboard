package com.example.qadashboard.collector;

import java.util.Optional;

/** Reads the latest completed nightly build from a CI system. */
public interface BuildSource {
    /** Short name stored on each run: "jenkins", "github" or "demo". */
    String name();

    Optional<BuildResults> latestBuild();
}
