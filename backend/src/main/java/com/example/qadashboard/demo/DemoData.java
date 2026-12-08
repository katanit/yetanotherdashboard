package com.example.qadashboard.demo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import com.example.qadashboard.collector.BuildResults;
import com.example.qadashboard.collector.BuildSource;
import com.example.qadashboard.collector.CaseResult;
import com.example.qadashboard.collector.IssueTracker;
import com.example.qadashboard.collector.JiraIssue;
import com.example.qadashboard.model.Status;
import com.example.qadashboard.model.TestRunRepository;

/**
 * Fake Jenkins and Jira for QA_DEMO=true. Every number shown in demo mode comes from here, not from a
 * real system. The script below is built so each triage category and a few flaky tests appear.
 */
@Component
public class DemoData {

    public static final int SEEDED_NIGHTS = 30;

    private final TestRunRepository runs;
    private final List<JiraIssue> issues = new CopyOnWriteArrayList<>(List.of(
            new JiraIssue("QA-131", "CheckoutServiceTest.paymentDeclined returns 500 instead of 402", "In Progress", false),
            new JiraIssue("QA-98", "UserControllerTest.passwordReset: reset link already expired", "Done", true),
            new JiraIssue("QA-120", "SearchServiceTest.pagination skips the last page", "In Review", false),
            new JiraIssue("QA-142", "Card payment iframe never loads in Playwright checkout run", "To Do", false),
            new JiraIssue("QA-77", "Flaky: shows error for wrong password times out on CI", "To Do", false),
            new JiraIssue("QA-64", "com.shop.cart.CartTest.removeItem fails when cart has one item", "Done", true)));
    private final AtomicInteger nextBugKey = new AtomicInteger(500);

    public DemoData(TestRunRepository runs) {
        this.runs = runs;
    }

    private record Spec(String suite, String name, String framework, Set<String> keys) {
        CaseResult result(Status status, String message, long durationMs) {
            if (framework.equals("JUNIT")) return CaseResult.junit(suite, name, status, message, durationMs, keys);
            return new CaseResult(suite + " › " + name, status, message, durationMs, framework, keys);
        }

        boolean playwright() { return framework.equals("PLAYWRIGHT"); }

        boolean api() { return framework.equals("BRUNO") || framework.equals("POSTMAN"); }
    }

    private static Spec junit(String cls, String name) { return new Spec(cls, name, "JUNIT", Set.of()); }
    private static Spec pw(String path, String title, String... keys) { return new Spec(path, title, "PLAYWRIGHT", Set.of(keys)); }
    private static Spec bruno(String request, String test) { return new Spec(request, test, "BRUNO", Set.of()); }
    private static Spec postman(String request, String test) { return new Spec(request, test, "POSTMAN", Set.of()); }

    private static final List<Spec> SPECS = List.of(
            junit("com.shop.cart.CartTest", "addItem"),
            junit("com.shop.cart.CartTest", "removeItem"),
            junit("com.shop.cart.CartTest", "applyCoupon"),
            junit("com.shop.cart.CartTest", "emptyCartTotalIsZero"),
            junit("com.shop.checkout.CheckoutServiceTest", "placeOrder"),
            junit("com.shop.checkout.CheckoutServiceTest", "paymentDeclined"),
            junit("com.shop.checkout.CheckoutServiceTest", "taxIsAddedPerCountry"),
            junit("com.shop.checkout.CheckoutServiceTest", "sendsConfirmationEmail"),
            junit("com.shop.inventory.InventoryApiTest", "reserveStock"),
            junit("com.shop.inventory.InventoryApiTest", "releaseStock"),
            junit("com.shop.inventory.InventoryApiTest", "lowStockAlert"),
            junit("com.shop.user.UserControllerTest", "register"),
            junit("com.shop.user.UserControllerTest", "login"),
            junit("com.shop.user.UserControllerTest", "passwordReset"),
            junit("com.shop.search.SearchServiceTest", "fuzzyMatch"),
            junit("com.shop.search.SearchServiceTest", "sortByPrice"),
            junit("com.shop.search.SearchServiceTest", "pagination"),
            junit("com.shop.order.OrderRepositoryTest", "findsOrdersByCustomer"),
            junit("com.shop.order.OrderRepositoryTest", "archivesOldOrders"),
            junit("com.shop.order.RefundServiceTest", "partialRefund"),
            junit("com.shop.order.RefundServiceTest", "legacyRefundFlow"),
            pw("login.spec.ts › Login", "signs in with valid credentials [chromium]"),
            pw("login.spec.ts › Login", "shows error for wrong password [chromium]"),
            pw("cart.spec.ts › Cart", "adds an item to the cart [chromium]"),
            pw("cart.spec.ts › Cart", "updates quantity [chromium]"),
            pw("checkout.spec.ts › Checkout", "pays with card [chromium]", "QA-142"),
            pw("checkout.spec.ts › Checkout", "pays with invoice [chromium]"),
            pw("search.spec.ts › Search", "filters by category [firefox]"),
            pw("search.spec.ts › Search", "shows empty state [chromium]"),
            pw("account.spec.ts › Account", "edits shipping address [webkit]"),
            bruno("orders/Create order", "res.status eq 201"),
            bruno("orders/Create order", "Order id is returned"),
            bruno("orders/Get order", "res.status eq 200"),
            postman("Shop API › Users › Get user", "Status code is 200"),
            postman("Shop API › Users › Get user", "Response has an email"),
            postman("Shop API › Cart › Add item", "Status code is 201"));

    /** Outcome of one test on one night. Night 1 is the oldest seeded night. */
    static Status status(Spec s, int night, Random rnd) {
        String id = s.name();
        if (id.equals("legacyRefundFlow")) return Status.SKIP;
        if (night == 17 && (s.playwright() || s.api())) return Status.FAIL; // staging was down that night
        return switch (id) {
            case "paymentDeclined" -> night >= 24 ? Status.FAIL : Status.PASS;           // Known (QA-131 open)
            case "lowStockAlert" -> night >= SEEDED_NIGHTS - 1 ? Status.FAIL : Status.PASS; // New
            case "passwordReset" -> night >= SEEDED_NIGHTS - 2 || (night >= 5 && night <= 9) ? Status.FAIL : Status.PASS; // Reopen (QA-98 done)
            case "pagination" -> night >= 10 && night <= 25 ? Status.FAIL : Status.PASS;  // Close? (QA-120 still open)
            case "pays with card [chromium]" -> night >= 20 ? Status.FAIL : Status.PASS;  // Known by tag @QA-142
            case "filters by category [firefox]" -> rnd.nextDouble() < 0.4 || night == SEEDED_NIGHTS ? Status.FAIL : Status.PASS; // flaky
            case "applyCoupon" -> rnd.nextDouble() < 0.3 ? Status.FAIL : Status.PASS;    // flaky
            default -> Status.PASS;
        };
    }

    static String message(Spec s) {
        return switch (s.name()) {
            case "paymentDeclined" -> "org.opentest4j.AssertionFailedError: expected: <402> but was: <500>\n\tat com.shop.checkout.CheckoutServiceTest.paymentDeclined(CheckoutServiceTest.java:88)";
            case "lowStockAlert" -> "java.lang.NullPointerException: Cannot invoke \"Notifier.send(Alert)\" because \"this.notifier\" is null\n\tat com.shop.inventory.InventoryService.checkThreshold(InventoryService.java:142)";
            case "passwordReset" -> "org.opentest4j.AssertionFailedError: Reset link expired after 0 minutes\n\tat com.shop.user.UserControllerTest.passwordReset(UserControllerTest.java:61)";
            case "pagination" -> "expected: <5> but was: <4>";
            case "pays with card [chromium]" -> "TimeoutError: locator.click: Timeout 15000ms exceeded.\nCall log:\n  - waiting for frameLocator('#card-frame').getByRole('button', { name: 'Pay' })";
            case "filters by category [firefox]" -> "Error: expect(locator).toHaveCount(expected)\nExpected: 12\nReceived: 0";
            case "applyCoupon" -> "org.opentest4j.AssertionFailedError: expected: <90.00> but was: <100.00>";
            default -> s.api() ? "Error: connect ECONNREFUSED 10.0.4.12:443"
                    : s.playwright() ? "Error: page.goto: net::ERR_CONNECTION_REFUSED at https://staging.shop.local/" : "Test failed";
        };
    }

    public static BuildResults build(int night) {
        Random rnd = new Random(night * 7919L);
        List<CaseResult> cases = new ArrayList<>();
        for (Spec s : SPECS) {
            Status st = status(s, night, rnd);
            long duration = (s.playwright() ? 3000 : 120) + rnd.nextInt(s.playwright() ? 9000 : 900);
            cases.add(s.result(st, st == Status.FAIL ? message(s) : null, duration));
        }
        return new BuildResults(1000 + night, "https://jenkins.example.com/job/shop/job/nightly/" + (1000 + night) + "/", cases);
    }

    public List<JiraIssue> issues() { return List.copyOf(issues); }

    public BuildSource buildSource() {
        return new BuildSource() {
            public String name() { return "demo"; }

            /** Each call is "tomorrow's" build, so Collect now adds a night in demo mode. */
            public Optional<BuildResults> latestBuild() {
                long last = runs.findAllByOrderByCollectedAtDesc(PageRequest.of(0, 1)).stream()
                        .mapToLong(r -> r.getBuildNumber()).findFirst().orElse(1000);
                return Optional.of(build((int) (last - 1000) + 1));
            }
        };
    }

    public IssueTracker jira() {
        return new IssueTracker() {
            public List<JiraIssue> search(String jql) { return List.copyOf(issues); }

            public List<JiraIssue> findByKeys(Collection<String> keys) {
                return issues.stream().filter(i -> keys.contains(i.key())).toList();
            }

            public JiraIssue createBug(String summary, String description) {
                JiraIssue bug = new JiraIssue("QA-" + nextBugKey.getAndIncrement(), summary, "To Do", false);
                issues.add(bug);
                return bug;
            }

            public String browseUrl() { return "https://jira.example.com"; }
        };
    }
}
