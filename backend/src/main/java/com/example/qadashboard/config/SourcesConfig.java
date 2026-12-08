package com.example.qadashboard.config;

import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

import com.example.qadashboard.collector.BuildResults;
import com.example.qadashboard.collector.BuildSource;
import com.example.qadashboard.collector.CollectorService;
import com.example.qadashboard.collector.GitHubActionsClient;
import com.example.qadashboard.collector.IssueTracker;
import com.example.qadashboard.collector.JenkinsClient;
import com.example.qadashboard.collector.JiraClient;
import com.example.qadashboard.collector.JiraIssue;
import com.example.qadashboard.collector.MockJira;
import com.example.qadashboard.demo.DemoData;

/**
 * Picks the CI reader and the issue tracker from QA_DEMO, QA_SOURCE, JIRA_MOCK_FILE and JIRA_URL.
 * QA_SOURCE=upload reads nothing on schedule: pipelines push their results to /api/upload.
 */
@Configuration
public class SourcesConfig {

    private static final Logger log = LoggerFactory.getLogger(SourcesConfig.class);

    @Bean
    BuildSource buildSource(AppProperties props, RestClient.Builder builder, DemoData demo) {
        if (props.demo()) return demo.buildSource();
        return switch (props.source().toLowerCase()) {
            case "github", "github-actions" -> new GitHubActionsClient(props.github(), builder);
            case "jenkins" -> new JenkinsClient(props.jenkins(), builder);
            case "upload" -> new BuildSource() {
                public String name() { return CollectorService.UPLOAD_SOURCE; }
                public Optional<BuildResults> latestBuild() { return Optional.empty(); }
            };
            default -> throw new IllegalStateException("QA_SOURCE must be github, jenkins or upload, not " + props.source());
        };
    }

    @Bean
    IssueTracker issueTracker(AppProperties props, RestClient.Builder builder, DemoData demo) {
        if (props.demo()) return demo.jira();
        if (!props.jira().mockFile().isBlank()) {
            MockJira mock = new MockJira(Path.of(props.jira().mockFile()), props.jira().project());
            log.info("Using mock Jira from {}", mock.file().toAbsolutePath());
            return mock;
        }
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
