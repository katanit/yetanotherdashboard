package com.example.qadashboard.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"qa.demo=true", "qa.dashboard.password=s3cret",
        "spring.datasource.url=jdbc:h2:mem:sec;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
class SecurityTest {

    @Autowired
    MockMvc mvc;

    @Test
    void apiNeedsTheDashboardPassword() throws Exception {
        mvc.perform(get("/api/summary")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/summary").with(httpBasic("qa", "wrong"))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/summary").with(httpBasic("qa", "s3cret"))).andExpect(status().isOk());
    }

    @Test
    void uploadNeedsTheDashboardPassword() throws Exception {
        MockMultipartFile report = new MockMultipartFile("files", "TEST-x.xml", "application/xml",
                "<testsuite><testcase classname=\"x.XTest\" name=\"a\"/></testsuite>".getBytes());
        mvc.perform(multipart("/api/upload").file(report)).andExpect(status().isUnauthorized());
        mvc.perform(multipart("/api/upload").file(report).with(httpBasic("qa", "s3cret"))).andExpect(status().isOk());
    }

    @Test
    void healthStaysOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
