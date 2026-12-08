package com.example.qadashboard.collector;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.example.qadashboard.config.AppProperties;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.report.ReportParsersTest;

class ClientsTest {

    private static final String JENKINS_ARTIFACTS = "(?i).*(bruno|newman|postman).*\\.json";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    @Test
    void jenkinsReadsLastCompletedBuildAndItsTestReport() {
        var cfg = new AppProperties.Jenkins("https://ci.example.com/", "qa/job/nightly", "bot", "secret", JENKINS_ARTIFACTS);
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://ci.example.com/job/qa/job/nightly/lastCompletedBuild/api/json?tree=number%2Curl")))
                .andExpect(header("Authorization", "Basic Ym90OnNlY3JldA=="))
                .andRespond(withSuccess("{\"number\":412,\"url\":\"https://ci.example.com/job/qa/job/nightly/412/\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://ci.example.com/job/qa/job/nightly/412/testReport/api/json")))
                .andRespond(withSuccess("""
                        {"suites":[{"cases":[
                          {"className":"com.shop.CartTest","name":"addItem","status":"PASSED","duration":0.5},
                          {"className":"com.shop.CartTest","name":"removeItem","status":"REGRESSION","duration":0.1,"errorDetails":"expected 0"},
                          {"className":"cart.spec.ts","name":"Cart › adds an item","status":"FIXED","duration":3.2},
                          {"className":"com.shop.CartTest","name":"later","status":"SKIPPED","duration":0}
                        ]}]}""", MediaType.APPLICATION_JSON));

        BuildResults build = new JenkinsClient(cfg, builder).latestBuild().orElseThrow();

        assertThat(build.number()).isEqualTo(412);
        assertThat(build.cases()).extracting(CaseResult::testId)
                .containsExactly("com.shop.CartTest.addItem", "com.shop.CartTest.removeItem", "cart.spec.ts › Cart › adds an item", "com.shop.CartTest.later");
        assertThat(build.cases()).extracting(CaseResult::status).containsExactly(Status.PASS, Status.FAIL, Status.PASS, Status.SKIP);
        assertThat(build.cases().get(1).message()).isEqualTo("expected 0");
        assertThat(build.cases().get(2).framework()).isEqualTo("PLAYWRIGHT");
        server.verify();
    }

    @Test
    void jenkinsBuildWithoutTestReportHasNoCases() {
        var cfg = new AppProperties.Jenkins("https://ci.example.com", "nightly", "", "", JENKINS_ARTIFACTS);
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/job/nightly/lastCompletedBuild/")))
                .andRespond(withSuccess("{\"number\":7,\"url\":\"u\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/job/nightly/7/testReport/")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        assertThat(new JenkinsClient(cfg, builder).latestBuild().orElseThrow().cases()).isEmpty();
    }

    @Test
    void jenkinsReadsArchivedBrunoAndPostmanReports() throws IOException {
        var cfg = new AppProperties.Jenkins("https://ci.example.com", "nightly", "", "", JENKINS_ARTIFACTS);
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/job/nightly/lastCompletedBuild/")))
                .andRespond(withSuccess("""
                        {"number":9,"url":"u","artifacts":[
                          {"relativePath":"api/bruno-results.json"},
                          {"relativePath":"api/my newman-results.json"},
                          {"relativePath":"app/package.json"}
                        ]}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/job/nightly/9/testReport/")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(requestTo("https://ci.example.com/job/nightly/9/artifact/api/bruno-results.json"))
                .andRespond(withSuccess(ReportParsersTest.resource("bruno-results.json"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://ci.example.com/job/nightly/9/artifact/api/my%20newman-results.json"))
                .andRespond(withSuccess(ReportParsersTest.resource("newman-results.json"), MediaType.APPLICATION_JSON));

        BuildResults build = new JenkinsClient(cfg, builder).latestBuild().orElseThrow();

        assertThat(build.cases()).hasSize(8);
        assertThat(build.cases()).extracting(CaseResult::framework).containsOnly("BRUNO", "POSTMAN");
        server.verify();
    }

    @Test
    void jenkinsJobPaths() {
        assertThat(JenkinsClient.jobUrl("https://ci", "a/b")).isEqualTo("https://ci/job/a/job/b");
        assertThat(JenkinsClient.jobUrl("https://ci/", "a/job/b")).isEqualTo("https://ci/job/a/job/b");
        assertThat(JenkinsClient.jobUrl("https://ci", "job/my job")).isEqualTo("https://ci/job/my%20job");
    }

    @Test
    void githubReadsLatestRunAndReportArtifacts() throws IOException {
        var cfg = new AppProperties.GitHub("https://api.github.com", "acme/shop", "nightly.yml", "main", "ghp_x",
                "(?i).*(test|report|surefire|playwright).*");
        server.expect(requestTo("https://api.github.com/repos/acme/shop/actions/workflows/nightly.yml/runs?status=completed&per_page=1&branch=main"))
                .andExpect(header("Authorization", "Bearer ghp_x"))
                .andRespond(withSuccess("{\"workflow_runs\":[{\"id\":99,\"run_number\":58,\"html_url\":\"https://github.com/acme/shop/actions/runs/99\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/repos/acme/shop/actions/runs/99/artifacts?per_page=100"))
                .andRespond(withSuccess("""
                        {"artifacts":[
                          {"name":"surefire-reports","expired":false,"size_in_bytes":1000,"archive_download_url":"https://api.github.com/a/1/zip"},
                          {"name":"playwright-report","expired":false,"size_in_bytes":1000,"archive_download_url":"https://api.github.com/a/2/zip"},
                          {"name":"app-jar","expired":false,"size_in_bytes":1000,"archive_download_url":"https://api.github.com/a/3/zip"},
                          {"name":"test-old","expired":true,"size_in_bytes":1000,"archive_download_url":"https://api.github.com/a/4/zip"}
                        ]}""", MediaType.APPLICATION_JSON));

        byte[] surefire = zip("TEST-com.shop.CartTest.xml", ReportParsersTest.resource("TEST-com.shop.CartTest.xml"));
        byte[] playwright = zip("results.json", ReportParsersTest.resource("playwright-results.json"));
        List<String> downloaded = new java.util.ArrayList<>();
        GitHubActionsClient client = new GitHubActionsClient(cfg, builder) {
            @Override
            protected byte[] download(String url) {
                downloaded.add(url);
                return url.endsWith("/1/zip") ? surefire : playwright;
            }
        };

        BuildResults build = client.latestBuild().orElseThrow();

        assertThat(downloaded).containsExactly("https://api.github.com/a/1/zip", "https://api.github.com/a/2/zip");
        assertThat(build.number()).isEqualTo(58);
        assertThat(build.url()).isEqualTo("https://github.com/acme/shop/actions/runs/99");
        assertThat(build.cases()).hasSize(9);
        assertThat(build.cases()).extracting(CaseResult::framework).contains("JUNIT", "PLAYWRIGHT");
        server.verify();
    }

    @Test
    void jiraSearchFollowsNextPageTokenAndReadsStatusCategory() {
        var cfg = new AppProperties.Jira("https://acme.atlassian.net/", "qa@acme.com", "tok", "QA", "nightly", "");
        server.expect(requestTo("https://acme.atlassian.net/rest/api/3/search/jql"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"jql\":\"project = QA\",\"fields\":[\"summary\",\"status\"],\"maxResults\":100}"))
                .andRespond(withSuccess("""
                        {"issues":[{"key":"QA-1","fields":{"summary":"CartTest.addItem","status":{"name":"Open","statusCategory":{"key":"new"}}}}],
                         "nextPageToken":"abc","isLast":false}""", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://acme.atlassian.net/rest/api/3/search/jql"))
                .andExpect(content().json("{\"nextPageToken\":\"abc\"}"))
                .andRespond(withSuccess("""
                        {"issues":[{"key":"QA-2","fields":{"summary":"x","status":{"name":"Closed","statusCategory":{"key":"done"}}}}],
                         "isLast":true}""", MediaType.APPLICATION_JSON));

        List<JiraIssue> issues = new JiraClient(cfg, builder).search("project = QA");

        assertThat(issues).containsExactly(
                new JiraIssue("QA-1", "CartTest.addItem", "Open", false),
                new JiraIssue("QA-2", "x", "Closed", true));
        server.verify();
    }

    @Test
    void jiraCreatesLabelledBugWithAdfDescription() {
        var cfg = new AppProperties.Jira("https://acme.atlassian.net", "qa@acme.com", "tok", "QA", "nightly", "");
        server.expect(requestTo("https://acme.atlassian.net/rest/api/3/issue"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"fields":{"project":{"key":"QA"},"issuetype":{"name":"Bug"},"labels":["nightly"],
                         "summary":"[Nightly] com.shop.CartTest.addItem failing",
                         "description":{"type":"doc","version":1,"content":[
                           {"type":"paragraph","content":[{"type":"text","text":"Test failed."}]},
                           {"type":"codeBlock","content":[{"type":"text","text":"boom"}]}]}}}"""))
                .andRespond(withSuccess("{\"id\":\"1\",\"key\":\"QA-77\"}", MediaType.APPLICATION_JSON));

        JiraIssue bug = new JiraClient(cfg, builder).createBug("[Nightly] com.shop.CartTest.addItem failing", "Test failed.\n---\nboom");

        assertThat(bug.key()).isEqualTo("QA-77");
        assertThat(bug.done()).isFalse();
    }

    @Test
    void defaultJqlCoversOpenBugsAndLabelledOnes() {
        var cfg = new AppProperties.Jira("u", "", "", "SHOP", "nightly", "");
        assertThat(cfg.effectiveJql()).isEqualTo(
                "project = \"SHOP\" AND issuetype = Bug AND (statusCategory != Done OR labels = \"nightly\") ORDER BY updated DESC");
        assertThat(new AppProperties.Jira("u", "", "", "SHOP", "nightly", "labels = qa").effectiveJql()).isEqualTo("labels = qa");
    }

    private static byte[] zip(String name, byte[] bytes) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(buf)) {
            z.putNextEntry(new ZipEntry(name));
            z.write(bytes);
            z.closeEntry();
        }
        return buf.toByteArray();
    }
}
