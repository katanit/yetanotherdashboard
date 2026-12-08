package com.example.qadashboard.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Everything under "qa.*". Each value is fed from an environment variable in application.yml. */
@ConfigurationProperties(prefix = "qa")
public record AppProperties(
        @DefaultValue("false") boolean demo,
        /** Where the nightly results come from: "github", "jenkins", or "upload" (pushed by pipelines only). */
        @DefaultValue("github") String source,
        @DefaultValue("0 0 7 * * *") String cron,
        @DefaultValue("UTC") String zone,
        @DefaultValue("false") boolean createBugs,
        @DefaultValue("10") int flakyWindow,
        @DefaultValue Dashboard dashboard,
        @DefaultValue Jenkins jenkins,
        @DefaultValue GitHub github,
        @DefaultValue Jira jira) {

    public record Dashboard(@DefaultValue("qa") String user, @DefaultValue("") String password) {}

    /**
     * job is the full path; jobs inside folders are written "folder/job/name" or "folder/name".
     * Archived build artifacts whose path matches artifactPattern are read as reports (Bruno, Postman JSON).
     */
    public record Jenkins(@DefaultValue("") String url, @DefaultValue("") String job,
                          @DefaultValue("") String user, @DefaultValue("") String token,
                          @DefaultValue("(?i).*(bruno|newman|postman).*\\.json") String artifactPattern) {}

    /**
     * repo is "owner/name"; workflow is the workflow file name (nightly.yml) or id.
     * Test reports are read from the run's artifacts whose name matches artifactPattern.
     */
    public record GitHub(@DefaultValue("https://api.github.com") String apiUrl,
                         @DefaultValue("") String repo,
                         @DefaultValue("") String workflow,
                         @DefaultValue("") String branch,
                         @DefaultValue("") String token,
                         @DefaultValue("(?i).*(test|report|surefire|failsafe|junit|playwright|bruno|newman|postman).*") String artifactPattern) {}

    /** mockFile, when set, replaces Jira with a JSON file of issues (see MockJira). */
    public record Jira(@DefaultValue("") String url, @DefaultValue("") String email,
                       @DefaultValue("") String apiToken, @DefaultValue("QA") String project,
                       @DefaultValue("nightly") String label, @DefaultValue("") String jql,
                       @DefaultValue("") String mockFile) {

        /** The default search: every bug in the project that is open, or carries the nightly label. */
        public String effectiveJql() {
            if (!jql.isBlank()) return jql;
            return "project = \"" + project + "\" AND issuetype = Bug AND (statusCategory != Done OR labels = \""
                    + label + "\") ORDER BY updated DESC";
        }
    }
}
