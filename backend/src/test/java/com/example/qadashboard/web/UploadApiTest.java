package com.example.qadashboard.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import com.example.qadashboard.report.ReportParsersTest;

/** Pipelines push their reports; nothing is pulled from CI (QA_SOURCE=upload). */
@SpringBootTest(properties = {"qa.source=upload", "spring.datasource.url=jdbc:h2:mem:upload;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class UploadApiTest {

    @Autowired
    MockMvc mvc;

    private static MockMultipartFile report(String name) throws IOException {
        return new MockMultipartFile("files", name, "application/json", ReportParsersTest.resource(name));
    }

    @Test
    @Order(1)
    void firstUploadCreatesTheRun() throws Exception {
        mvc.perform(multipart("/api/upload").file(report("bruno-results.json"))
                        .param("build", "7").param("buildUrl", "https://ci.example.com/job/api/7/"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("collected")))
                .andExpect(jsonPath("$.buildNumber", is(7)));
    }

    @Test
    @Order(2)
    void uploadsWithTheSameBuildMergeAndReplaceRepeatedTests() throws Exception {
        mvc.perform(multipart("/api/upload").file(report("newman-results.json")).param("build", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("merged")));
        mvc.perform(multipart("/api/upload").file(report("bruno-results.json")).param("build", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("merged")));

        mvc.perform(get("/api/summary"))
                .andExpect(jsonPath("$.source", is("upload")))
                .andExpect(jsonPath("$.latest.buildNumber", is(7)))
                .andExpect(jsonPath("$.latest.buildUrl", is("https://ci.example.com/job/api/7/")))
                .andExpect(jsonPath("$.latest.total", is(8)))
                .andExpect(jsonPath("$.latest.failed", is(3)))
                .andExpect(jsonPath("$.failures[*].framework", hasItem("BRUNO")))
                .andExpect(jsonPath("$.failures[*].framework", hasItem("POSTMAN")));
    }

    @Test
    @Order(3)
    void uploadWithoutBuildNumberStartsTheNextRun() throws Exception {
        mvc.perform(multipart("/api/upload").file(report("TEST-com.shop.CartTest.xml")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("collected")))
                .andExpect(jsonPath("$.buildNumber", is(8)));
    }

    @Test
    @Order(4)
    void rejectsFilesThatAreNotReports() throws Exception {
        mvc.perform(multipart("/api/upload").file(new MockMultipartFile("files", "package.json", "application/json", "{\"name\":\"x\"}".getBytes())))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Order(5)
    void rejectsBuildUrlsThatAreNotHttp() throws Exception {
        mvc.perform(multipart("/api/upload").file(report("bruno-results.json")).param("buildUrl", "javascript:alert(1)"))
                .andExpect(status().isBadRequest());
    }
}
