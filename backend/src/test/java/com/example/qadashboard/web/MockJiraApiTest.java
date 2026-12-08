package com.example.qadashboard.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.example.qadashboard.report.ReportParsersTest;

/** Triage against JIRA_MOCK_FILE: file a bug, close it to see Reopen?, reopen it and pass to see Close?. */
@SpringBootTest(properties = {"qa.source=upload", "qa.create-bugs=true", "spring.datasource.url=jdbc:h2:mem:mockjira;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MockJiraApiTest {

    private static final String GET_ORDER = "orders/Get order › res.status eq 200";
    private static final Path MOCK_FILE = createMockFile();

    @Autowired
    MockMvc mvc;

    private static Path createMockFile() {
        try {
            Path dir = Files.createTempDirectory("mock-jira");
            dir.toFile().deleteOnExit();
            return dir.resolve("issues.json");
        } catch (IOException e) {
            throw new IllegalStateException(String.valueOf(e), e);
        }
    }

    @DynamicPropertySource
    static void mockJira(DynamicPropertyRegistry registry) {
        registry.add("qa.jira.mock-file", MOCK_FILE::toString);
    }

    private void upload(String name, byte[] report) throws Exception {
        mvc.perform(multipart("/api/upload").file(new MockMultipartFile("files", name, "application/json", report)))
                .andExpect(status().isOk());
    }

    private static void setStatus(String status) throws IOException {
        Files.writeString(MOCK_FILE, Files.readString(MOCK_FILE).replaceAll("\"status\"\\s*:\\s*\"[^\"]*\"", "\"status\": \"" + status + "\""));
    }

    @Test
    @Order(1)
    void newFailureIsFiledIntoTheMockFile() throws Exception {
        upload("bruno-results.json", ReportParsersTest.resource("bruno-results.json"));

        mvc.perform(get("/api/summary"))
                .andExpect(jsonPath("$.failures[?(@.testId == '" + GET_ORDER + "')].category", hasItem("KNOWN")))
                .andExpect(jsonPath("$.failures[?(@.testId == '" + GET_ORDER + "')].jira[0].url", hasItem("/mock-jira/browse/QA-1")));
        mvc.perform(get("/mock-jira/browse/QA-1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("[Nightly] " + GET_ORDER + " failing")));
        mvc.perform(get("/mock-jira/browse/QA-404")).andExpect(status().isNotFound());
    }

    @Test
    @Order(2)
    void failingAgainAfterTheBugIsDoneIsReopen() throws Exception {
        setStatus("Done");
        upload("bruno-results.json", ReportParsersTest.resource("bruno-results.json"));

        mvc.perform(get("/api/summary"))
                .andExpect(jsonPath("$.failures[?(@.testId == '" + GET_ORDER + "')].category", hasItem("REOPEN")));
    }

    @Test
    @Order(3)
    void passingWhileTheBugIsOpenIsCloseCandidate() throws Exception {
        setStatus("In Progress");
        String passing = """
                {"summary":{},"results":[{"suitename":"orders/Get order","runDuration":0.1,
                  "assertionResults":[{"lhsExpr":"res.status","rhsExpr":"eq 200","status":"pass"}],"testResults":[]}]}""";
        upload("bruno-results.json", passing.getBytes(StandardCharsets.UTF_8));

        mvc.perform(get("/api/summary"))
                .andExpect(jsonPath("$.closeCandidates[*].testId", hasItem(GET_ORDER)));
    }
}
