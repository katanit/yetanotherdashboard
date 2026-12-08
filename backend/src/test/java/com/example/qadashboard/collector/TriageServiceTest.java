package com.example.qadashboard.collector;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.example.qadashboard.model.Category;
import com.example.qadashboard.model.Status;

class TriageServiceTest {

    private final TriageService triage = new TriageService();

    private static CaseResult test(String id, Status status) {
        return new CaseResult(id, status, null, 10L, "JUNIT", Set.of());
    }

    private static JiraIssue open(String key, String summary) { return new JiraIssue(key, summary, "In Progress", false); }
    private static JiraIssue done(String key, String summary) { return new JiraIssue(key, summary, "Done", true); }

    private Category categoryOf(CaseResult c, JiraIssue... issues) {
        return triage.triage(List.of(c), List.of(issues)).get(0).category();
    }

    @Test
    void apiTestMatchesOnRequestAndTestNameNotTestNameAlone() {
        CaseResult getUser = new CaseResult("Shop API › Users › Get user › Status code is 200", Status.FAIL, null, 10L, "POSTMAN", Set.of());
        CaseResult addItem = new CaseResult("Shop API › Cart › Add item › Status code is 200", Status.FAIL, null, 10L, "POSTMAN", Set.of());
        JiraIssue bug = open("QA-9", "Get user › Status code is 200 fails after deploy");

        assertThat(categoryOf(getUser, bug)).isEqualTo(Category.KNOWN);
        assertThat(categoryOf(addItem, bug)).isEqualTo(Category.NEW);
    }

    @Test
    void brunoTestMatchesWithoutItsFolder() {
        CaseResult createOrder = new CaseResult("orders/Create order › res.status eq 201", Status.PASS, null, 10L, "BRUNO", Set.of());
        assertThat(categoryOf(createOrder, open("QA-13", "Create order › res.status eq 201 returns 500 intermittently")))
                .isEqualTo(Category.FIXED);
    }

    @Test
    void failingWithoutIssueIsNew() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.FAIL), open("QA-1", "Something else"))).isEqualTo(Category.NEW);
    }

    @Test
    void failingWithOpenIssueIsKnown() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.FAIL), open("QA-1", "CartTest.addItem throws NPE")))
                .isEqualTo(Category.KNOWN);
    }

    @Test
    void failingWithOnlyClosedIssuesIsReopen() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.FAIL),
                done("QA-1", "com.shop.CartTest.addItem flaky"), done("QA-2", "CartTest.addItem again")))
                .isEqualTo(Category.REOPEN);
    }

    @Test
    void openIssueWinsOverClosedOne() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.FAIL),
                done("QA-1", "CartTest.addItem old"), open("QA-2", "CartTest.addItem new")))
                .isEqualTo(Category.KNOWN);
    }

    @Test
    void passingWithOpenIssueIsFixed() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.PASS), open("QA-1", "[Nightly] com.shop.CartTest.addItem failing")))
                .isEqualTo(Category.FIXED);
    }

    @Test
    void passingWithClosedIssueIsPass() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.PASS), done("QA-1", "CartTest.addItem"))).isEqualTo(Category.PASS);
    }

    @Test
    void skippedStaysSkipped() {
        assertThat(categoryOf(test("com.shop.CartTest.addItem", Status.SKIP), open("QA-1", "CartTest.addItem"))).isEqualTo(Category.SKIP);
    }

    @Test
    void shortNameMustBeAWholeWord() {
        assertThat(TriageService.match("com.shop.CartTest.addItem", "CartTest.addItemTwice fails")).isFalse();
        assertThat(TriageService.match("com.shop.CartTest.addItem", "MiniCartTest.addItem fails")).isFalse();
        assertThat(TriageService.match("com.shop.CartTest.addItem", "Fix CartTest.addItem, it fails")).isTrue();
        assertThat(TriageService.match("com.shop.CartTest.addItem", "other.CartTest.addItem")).isFalse();
    }

    @Test
    void parameterizedJUnitNamesMatchOnTheMethod() {
        assertThat(TriageService.match("com.shop.CartTest.addItem(int)[2]", "CartTest.addItem breaks for 0")).isTrue();
    }

    @Test
    void playwrightTestsMatchOnTitleWithoutProject() {
        String id = "cart.spec.ts › Cart › adds an item to the cart [chromium]";
        assertThat(TriageService.match(id, "adds an item to the cart is red on staging")).isTrue();
        assertThat(TriageService.match(id, "cart page is slow")).isFalse();
    }

    @Test
    void keyNamedByTheTestAlwaysMatches() {
        CaseResult c = new CaseResult("checkout.spec.ts › pays [chromium]", Status.FAIL, null, 1L, "PLAYWRIGHT", Set.of("QA-142"));
        assertThat(categoryOf(c, open("QA-142", "Payment iframe broken"))).isEqualTo(Category.KNOWN);
    }
}
