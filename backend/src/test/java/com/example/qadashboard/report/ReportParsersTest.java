package com.example.qadashboard.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.model.Status;

public class ReportParsersTest {

    public static byte[] resource(String name) throws IOException {
        try (InputStream in = ReportParsersTest.class.getResourceAsStream("/reports/" + name)) {
            return in.readAllBytes();
        }
    }

    @Test
    void readsSurefireXml() throws IOException {
        List<CaseResult> cases = JUnitXmlParser.parse(resource("TEST-com.shop.CartTest.xml"));
        assertThat(cases).extracting(CaseResult::testId).containsExactly(
                "com.shop.CartTest.addItem", "com.shop.CartTest.removeItem", "com.shop.CartTest.applyCoupon",
                "com.shop.CartTest.QA-321 coupon expires", "com.shop.CartTest.retried");
        assertThat(cases).extracting(CaseResult::status).containsExactly(Status.PASS, Status.FAIL, Status.SKIP, Status.FAIL, Status.PASS);
        assertThat(cases.get(1).message()).contains("expected: <0> but was: <1>");
        assertThat(cases.get(0).durationMs()).isEqualTo(1234L);
        assertThat(cases.get(3).jiraKeys()).containsExactly("QA-321");
        assertThat(cases).allMatch(c -> c.framework().equals("JUNIT"));
    }

    @Test
    void readsPlaywrightJunitReporterAsPlaywright() {
        String xml = """
                <testsuites><testsuite name="cart.spec.ts">
                  <testcase classname="cart.spec.ts" name="Cart › adds an item" time="2.5"/>
                </testsuite></testsuites>""";
        CaseResult c = JUnitXmlParser.parse(xml.getBytes(StandardCharsets.UTF_8)).get(0);
        assertThat(c.testId()).isEqualTo("cart.spec.ts › Cart › adds an item");
        assertThat(c.framework()).isEqualTo("PLAYWRIGHT");
    }

    @Test
    void refusesDoctypes() {
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><testsuite><testcase name=\"&e;\"/></testsuite>";
        assertThatThrownBy(() -> JUnitXmlParser.parse(xxe.getBytes(StandardCharsets.UTF_8))).isInstanceOf(ReportParseException.class);
    }

    @Test
    void readsPlaywrightJson() throws IOException {
        List<CaseResult> cases = PlaywrightJsonParser.parse(resource("playwright-results.json"));
        assertThat(cases).extracting(CaseResult::testId).containsExactly(
                "checkout.spec.ts › Checkout › pays with card [chromium]",
                "checkout.spec.ts › Checkout › pays with invoice [chromium]",
                "checkout.spec.ts › Checkout › Guest › checks out as guest [firefox]",
                "login.spec.ts › signs in QA-7 [chromium]");
        assertThat(cases).extracting(CaseResult::status).containsExactly(Status.FAIL, Status.PASS, Status.SKIP, Status.PASS);
        assertThat(cases.get(0).message()).isEqualTo("TimeoutError: locator.click: Timeout 15000ms exceeded.");
        assertThat(cases.get(0).durationMs()).isEqualTo(30500L);
        assertThat(cases.get(0).jiraKeys()).containsExactlyInAnyOrder("QA-142", "QA-150");
        assertThat(cases.get(3).jiraKeys()).containsExactly("QA-7");
    }

    @Test
    void readsBrunoJson() throws IOException {
        List<CaseResult> cases = Reports.fromFile("bruno-results.json", resource("bruno-results.json"));
        assertThat(cases).extracting(CaseResult::testId).containsExactly(
                "orders/Create order › res.status eq 201",
                "orders/Create order › Order id is returned QA-210",
                "orders/Get order › res.status eq 200",
                "orders/Delete order");
        assertThat(cases).extracting(CaseResult::status).containsExactly(Status.PASS, Status.PASS, Status.FAIL, Status.SKIP);
        assertThat(cases.get(2).message()).isEqualTo("expected 500 to equal 200");
        assertThat(cases.get(0).durationMs()).isEqualTo(100L);
        assertThat(cases.get(1).jiraKeys()).containsExactly("QA-210");
        assertThat(cases).allMatch(c -> c.framework().equals("BRUNO"));
    }

    @Test
    void readsBrunoIterationArray() throws IOException {
        String json = "[{\"iterationIndex\":0,\"summary\":{},\"results\":[{\"suitename\":\"ping\",\"assertionResults\":[],\"testResults\":[]}]},"
                + "{\"iterationIndex\":1,\"summary\":{},\"results\":[{\"suitename\":\"ping\",\"error\":\"socket hang up\",\"assertionResults\":[],\"testResults\":[]}]}]";
        List<CaseResult> cases = Reports.fromFile("bruno.json", json.getBytes(StandardCharsets.UTF_8));
        assertThat(cases).extracting(CaseResult::status).containsExactly(Status.PASS, Status.FAIL);
        assertThat(cases.get(1).message()).isEqualTo("socket hang up");
    }

    @Test
    void readsNewmanJson() throws IOException {
        List<CaseResult> cases = Reports.fromFile("newman-results.json", resource("newman-results.json"));
        assertThat(cases).extracting(CaseResult::testId).containsExactly(
                "Shop API › Users › Get user › Status code is 200",
                "Shop API › Users › Get user › Response has an email",
                "Shop API › Health",
                "Shop API › Cart › Add item QA-301 › Status code is 201");
        assertThat(cases).extracting(CaseResult::status).containsExactly(Status.PASS, Status.FAIL, Status.FAIL, Status.SKIP);
        assertThat(cases.get(1).message()).isEqualTo("AssertionError: expected undefined to be a string");
        assertThat(cases.get(2).message()).isEqualTo("connect ECONNREFUSED 10.0.4.12:443");
        assertThat(cases.get(0).durationMs()).isEqualTo(120L);
        assertThat(cases.get(3).jiraKeys()).containsExactly("QA-301");
        assertThat(cases).allMatch(c -> c.framework().equals("POSTMAN"));
    }

    @Test
    void readsEveryReportInAZipAndIgnoresTheRest() throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(buf)) {
            add(zip, "surefire-reports/TEST-com.shop.CartTest.xml", resource("TEST-com.shop.CartTest.xml"));
            add(zip, "playwright/results.json", resource("playwright-results.json"));
            add(zip, "api/bruno-results.json", resource("bruno-results.json"));
            add(zip, "api/newman-results.json", resource("newman-results.json"));
            add(zip, "playwright/index.html", "<html></html>".getBytes());
            add(zip, "package.json", "{\"name\":\"x\"}".getBytes());
            add(zip, "broken.json", "{not json".getBytes());
        }
        assertThat(Reports.fromZip(buf.toByteArray())).hasSize(17);
    }

    private static void add(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }
}
