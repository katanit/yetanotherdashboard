# Writing tests

Guidelines for the tests whose results this dashboard shows: Spring Boot (JUnit 5), Playwright, Bruno and
Postman. The first section applies to all of them; the rest is per tool. How to turn each suite into a report
the dashboard reads is in [reporting-guide.md](reporting-guide.md).

## For every test

### A test checks one behaviour
- One test, one reason to fail. When it goes red, its name alone should say what broke.
- Name the behaviour, not the method: `rejects an expired coupon`, not `testCoupon2`.
- Use active voice and plain English. In Playwright steps: `'Apply coupon - Discount shown'` (action - outcome).

### Names are identities
The dashboard keys history, flaky detection and Jira links on the test id (class + method, file + title,
request + test name).
- Don't put dates, random values, environment hosts or record ids in a name.
- Renaming a test starts a new history. Rename on purpose, not in passing.
- Parameterised tests: give each case a readable name (`@ParameterizedTest(name = "{0} is rejected")`) so one
  failing case doesn't hide behind an index.

### Tests are independent
- Each test creates the data it needs, or reads data that is guaranteed to exist. Never rely on the order tests
  run in, or on what an earlier test left behind.
- Name data a test creates `create*` (`createOrderId`) and data it only looks up `hardcoded*`
  (`hardcodedSupplierNumber`), so readers know which is which.
- Clean up what you create when it would affect other tests; do it in a `finally`/`afterEach`, and don't let a
  failed cleanup hide the real failure.

### Tests are deterministic
- Never sleep for a fixed time. Wait for a condition: a locator state, a response, a polled API status.
- No fixed timeout numbers in tests; use named constants (`TEST_TIMEOUTS.ORDER_SYNC`).
- Control time, randomness and external services: inject a `Clock`, seed randoms, stub third parties you don't
  own (WireMock, Playwright `page.route`).
- A test that fails sometimes is a bug. Fix it or quarantine it with a Jira key; don't add retries to hide it.
  The dashboard's **Flaky** list shows which tests switch between pass and fail across nights.

### Assertions say what was expected
- Assert on the outcome the user or caller sees, not on internals.
- Prefer one meaningful assertion over many incidental ones; when there are several, use soft assertions
  (`assertAll`, `expect.soft`) so one run shows every difference.
- Failure messages must be readable in the dashboard: `expected status 402 but was 500`, not `expected true`.

### Link known bugs
When a test fails because of a known bug, put the Jira key in the test name, tag or annotation
(see [linking tests to Jira](../examples/linking-tests-to-jira.md)). The dashboard then shows it as **Known**
instead of **New**, and as **Close?** once it passes again.

### Keep secrets out
- Credentials come from environment variables or the CI secret store, never from the repo.
- Fail fast with a clear message when a required variable is missing.
- Don't log tokens, passwords or personal data; mask them before logging.

## Spring Boot (JUnit 5)

- Pick the smallest slice that proves the behaviour:
  - plain unit test for logic (no Spring context),
  - `@WebMvcTest` / `@DataJpaTest` for one layer,
  - `@SpringBootTest` for wiring and end-to-end flows inside the service,
  - Testcontainers for real databases and brokers instead of in-memory look-alikes when behaviour differs.
- Unit tests end in `Test` (Surefire, `mvn test`); integration tests end in `IT` (Failsafe, `mvn verify`).
- Name tests with `@DisplayName("rejects an expired coupon")` or a descriptive method name
  (`rejectsExpiredCoupon`). For display names to reach the dashboard, enable phrased names in Surefire
  ([reporting guide](reporting-guide.md#maven)).
- Structure the body as arrange / act / assert, with a blank line between them.
- Use AssertJ for readable failures: `assertThat(order.total()).isEqualByComparingTo("90.00")`.
- Don't share mutable state through static fields; reset Spring context state with `@DirtiesContext` only when
  you must, as it slows the suite.

## Playwright

- Locators, most resilient first: `getByRole`, `getByLabel`, `getByText`, `getByTestId`, then CSS, XPath last.
- Use web-first assertions (`await expect(locator).toBeVisible()`); they retry until the timeout.
  Never `waitForTimeout`.
- Put page interactions in page objects (`src/page-objects/CheckoutPage.ts`); keep assertions in the spec.
- Set `test.setTimeout()` at the top of long tests, and wrap each phase in `test.step('Action - Outcome', ...)`.
- One workflow per `test()`; related workflows share a `describe()`.
- Log in once per worker with a stored `storageState`, not in every test.
- Tag tests with Jira keys: `test('pays with card', { tag: '@QA-142' }, ...)`.

## Bruno

- One request file per API call; group them in folders by resource (`orders/`, `users/`).
- Name the request for what it does (`Create order`), and keep hosts, tokens and ids in the environment
  (`{{baseUrl}}`, `{{token}}`), never in the request name.
- Use declarative assertions for simple checks (`res.status: eq 201`) and `test()` blocks for anything that
  needs logic; give each `test()` a description that states the expectation:
  ```js
  test("Order id is returned", function () {
    expect(res.body.id).to.be.a("string");
  });
  ```
- Pass data between requests with `bru.setVar()` in the creating request; don't hard-code ids from an earlier run.
- Keep a `ci` environment in the collection for the nightly run.

## Postman

- Keep the collection and its environments in the repo (export as v2.1 JSON) so the nightly run uses the
  reviewed version, not whatever is in someone's workspace.
- Organise requests in folders by resource; the dashboard shows `Collection › Folder › Request › test`.
- Every request gets at least one `pm.test()` with a name that states the expectation:
  ```js
  pm.test("Status code is 201", () => pm.response.to.have.status(201));
  pm.test("Cart total includes the item", () => {
    pm.expect(pm.response.json().total).to.eql(pm.environment.get("createItemPrice"));
  });
  ```
- Chain data with `pm.environment.set()` / `pm.collectionVariables.set()`; avoid global variables.
- Use pre-request scripts for setup only; assertions belong in the Tests tab.

## Before you merge a test

- [ ] It fails when the behaviour it checks is broken (break it once and watch it go red).
- [ ] It passes three runs in a row locally and in CI.
- [ ] Its name says what it checks, with no dynamic values.
- [ ] It creates or looks up its own data and cleans up after itself.
- [ ] No fixed sleeps, no hard-coded timeouts, no secrets.
- [ ] Its report reaches the dashboard (check the next nightly run, or **Collect now**).
