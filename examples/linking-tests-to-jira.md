# Linking tests to Jira

A Jira issue tracks a test when any of these hold (see `TriageService.match`):

1. **The test names the issue key.** Strongest link, works whatever the bug's summary says.
   - Playwright tag: `test('pays with card', { tag: '@QA-142' }, async ({ page }) => { ... })`
   - Playwright annotation: `test('pays with card', { annotation: { type: 'issue', description: 'QA-142' } }, ...)`
   - JUnit 5: `@DisplayName("QA-142 pays with card")`
2. **The issue summary contains the full test id**: `com.shop.CartTest.addItem`, or for Playwright
   `cart.spec.ts › Cart › adds an item [chromium]`. Bugs filed by the dashboard (`QA_CREATE_BUGS=true`) use
   `[Nightly] <testId> failing`, so they always match.
3. **The summary contains the short name as a whole word**: `CartTest.addItem` for JUnit, or the test title
   (`adds an item`) for Playwright.

Only issues returned by the JQL search (default: open bugs in `JIRA_PROJECT`, plus bugs with `JIRA_LABEL`)
are matched by summary. Issues named by key in a test are fetched by key even if the search misses them.
