package com.example.qadashboard.config;

import java.util.Collection;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.example.qadashboard.collector.BuildSource;
import com.example.qadashboard.collector.GitHubActionsClient;
import com.example.qadashboard.collector.IssueTracker;
import com.example.qadashboard.collector.JenkinsClient;
import com.example.qadashboard.collector.JiraClient;
import com.example.qadashboard.collector.JiraIssue;
import com.example.qadashboard.demo.DemoData;

/** Picks the CI reader and the issue tracker from QA_DEMO, QA_SOURCE and JIRA_URL. */
@Configuration
public class SourcesConfig {

    private static final Logger log = LoggerFactory.getLogger(SourcesConfig.class);

    @Bean
    BuildSource buildSource(AppProperties props, RestClient.Builder builder, DemoData demo) {
        if (props.demo()) return demo.buildSource();
        return switch (props.source().toLowerCase()) {
            case "github", "github-actions" -> new GitHubActionsClient(props.github(), builder);
            case "jenkins" -> new JenkinsClient(props.jenkins(), builder);
            default -> throw new IllegalStateException("QA_SOURCE must be jenkins or github, not " + props.source());
        };
    }

    @Bean
    IssueTracker issueTracker(AppProperties props, RestClient.Builder builder, DemoData demo) {
        if (props.demo()) return demo.jira();
        if (props.jira().url().isBlank()) {
            log.warn("JIRA_URL is not set: every failing test will show as New");
            return new IssueTracker() {
                public List<JiraIssue> search(String jql) { return List.of(); }
                public List<JiraIssue> findByKeys(Collection<String> keys) { return List.of(); }
                public JiraIssue createBug(String summary, String description) {
                    throw new IllegalStateException("JIRA_URL is not set");
                }
                public String browseUrl() { return ""; }
            };
        }
        return new JiraClient(props.jira(), builder);
    }
}
