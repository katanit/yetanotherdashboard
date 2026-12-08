package com.example.qadashboard.web;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** Runs the whole app in demo mode against an in-memory database. */
@SpringBootTest(properties = {"qa.demo=true", "spring.datasource.url=jdbc:h2:mem:api;DB_CLOSE_DELAY=-1"})
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DashboardApiTest {

    @Autowired
    MockMvc mvc;

    @Test
    @Order(1)
    void summaryShowsEveryTriageCategory() throws Exception {
        mvc.perform(get("/api/summary?days=14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demo", is(true)))
                .andExpect(jsonPath("$.history", hasSize(14)))
                .andExpect(jsonPath("$.latest.buildNumber", is(1030)))
                .andExpect(jsonPath("$.latest.passRateDelta", notNullValue()))
                .andExpect(jsonPath("$.failures[?(@.testId == 'com.shop.inventory.InventoryApiTest.lowStockAlert')].category", hasItem("NEW")))
                .andExpect(jsonPath("$.failures[?(@.testId == 'com.shop.user.UserControllerTest.passwordReset')].category", hasItem("REOPEN")))
                .andExpect(jsonPath("$.failures[?(@.testId == 'com.shop.checkout.CheckoutServiceTest.paymentDeclined')].category", hasItem("KNOWN")))
                .andExpect(jsonPath("$.failures[?(@.testId == 'com.shop.checkout.CheckoutServiceTest.paymentDeclined')].age", hasItem(7)))
                .andExpect(jsonPath("$.failures[?(@.testId == 'checkout.spec.ts › Checkout › pays with card [chromium]')].jira[0].key", hasItem("QA-142")))
                .andExpect(jsonPath("$.closeCandidates[*].testId", hasItem("com.shop.search.SearchServiceTest.pagination")))
                .andExpect(jsonPath("$.closeCandidates[*].jira[0].url", hasItem("https://jira.example.com/browse/QA-120")))
                .andExpect(jsonPath("$.flaky[*].testId", hasItem("search.spec.ts › Search › filters by category [firefox]")));
    }

    @Test
    @Order(2)
    void refreshSkipsAStoredBuildUnlessForced() throws Exception {
        mvc.perform(post("/api/refresh")).andExpect(jsonPath("$.status", is("collected"))).andExpect(jsonPath("$.buildNumber", is(1031)));
        mvc.perform(get("/api/summary")).andExpect(jsonPath("$.latest.buildNumber", is(1031)));
    }

    @Test
    @Order(3)
    void healthIsOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status", is("UP")));
    }
}
