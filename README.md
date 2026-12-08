# Nightly QA Dashboard

A web dashboard for the QA team. Every night it:

1. Reads the latest nightly test run from **GitHub Actions** (default) or **Jenkins**: Spring Boot (JUnit XML),
   Playwright, Bruno and Postman (newman) results.
2. Reads the related **Jira** issues.
3. Cross-checks each test result against Jira and shows what needs attention.
4. Keeps history, so trends and flaky tests are visible.

## Triage rules

| Category | Condition | Action for the team |
|---|---|---|
| New | Test fails, no Jira issue matches it | File a bug |
| Reopen? | Test fails, but every matching issue is closed (status category Done) | Reopen the bug |
| Known | Test fails, and an open Jira issue matches it | Already tracked |
| Close? | Test passes, but an open Jira issue still matches it | Verify, then close the bug |
| Flaky | Test switched between pass and fail at least twice in the last `QA_FLAKY_WINDOW` runs (default 10) | Stabilize the test |

How an issue "matches" a test is in [examples/linking-tests-to-jira.md](examples/linking-tests-to-jira.md): a key named
by the test (Playwright tag or annotation, JUnit display name), the full test id in the summary, or
`Class.method` / the Playwright title as a whole word.

With `QA_CREATE_BUGS=true` the app files a bug for each New failure (at most 10 a night), summary
`[Nightly] <testId> failing`, label `JIRA_LABEL`, so it matches on the next run.

## Run it

**Demo** (fake Jenkins and Jira, 30 seeded nights):

```bash
cd frontend && npm install && npm run build      # UI into backend/src/main/resources/static
cd ../backend && QA_DEMO=true mvn spring-boot:run
# open http://localhost:8080
```

**Your own results with a mock Jira** (no CI or Jira needed): pipelines or you push reports, and a JSON file
plays Jira.

```powershell
$env:QA_SOURCE = 'upload'; $env:JIRA_MOCK_FILE = 'mock-jira.json'; $env:QA_CREATE_BUGS = 'true'
cd backend; mvn spring-boot:run
curl.exe -F "files=@path/to/results.json" http://localhost:8080/api/upload
```

`mock-jira.json` is created empty; each issue is `{"key": "QA-1", "summary": "...", "status": "To Do"}`
(`Done`, `Closed` and `Resolved` count as done). It is read on every upload or collection, so edit a status and
upload again to see a failure move from Known to Reopen?, or a passing test show under Close?. With
`QA_CREATE_BUGS=true` new failures are filed into the file. Issue links open `/mock-jira/browse/<KEY>`.

**Real data** with Docker (app + Postgres):

```bash
cp .env.example .env       # fill it in
docker compose up -d --build
```

Run a single replica: each replica would run the nightly collection.

**Frontend development**: `cd frontend && npm run dev` (port 5173, proxies `/api` to 8080).

## Where results come from

The dashboard pulls results from CI on a schedule, or pipelines push them as soon as a suite finishes
(`POST /api/upload`); both can be used together.

**GitHub Actions** (`QA_SOURCE=github`): the latest completed run of `GITHUB_WORKFLOW` on `GITHUB_BRANCH`. The app
downloads every artifact whose name contains test/report/surefire/failsafe/junit/playwright/bruno/newman/postman
and reads the JUnit XML, Playwright `json`, Bruno JSON and newman JSON reports inside. See
[examples/nightly-github-actions.yml](examples/nightly-github-actions.yml). The token needs Actions read access.

**Jenkins** (`QA_SOURCE=jenkins`): `lastCompletedBuild` of `JENKINS_JOB`: its `testReport` (Spring Boot, and
Playwright through its `junit` reporter, published with the `junit` step) and its archived Bruno and newman JSON
reports (`archiveArtifacts`). See [examples/Jenkinsfile](examples/Jenkinsfile).

How to produce each report: [docs/reporting-guide.md](docs/reporting-guide.md). How to write the tests:
[docs/writing-tests.md](docs/writing-tests.md).

## Configuration

All settings are environment variables (see [.env.example](.env.example)).

| Area | Variables |
|---|---|
| Demo | `QA_DEMO` |
| Source | `QA_SOURCE` (`github`, the default, `jenkins`, or `upload` to only accept pushed results) |
| Dashboard login | `DASHBOARD_USER`, `DASHBOARD_PASSWORD` (empty = no login; `/actuator/health` is always open). Also protects `/api/upload`. |
| Uploads | `QA_UPLOAD_MAX_FILE_SIZE` (default `50MB`), `QA_UPLOAD_MAX_REQUEST_SIZE` (default `100MB`) |
| Jenkins | `JENKINS_URL`, `JENKINS_JOB`, `JENKINS_USER`, `JENKINS_TOKEN`, `QA_JENKINS_ARTIFACTPATTERN` |
| GitHub Actions | `GITHUB_REPO`, `GITHUB_WORKFLOW`, `GITHUB_BRANCH`, `GITHUB_TOKEN`, `GITHUB_API_URL`, `QA_GITHUB_ARTIFACTPATTERN` |
| Jira | `JIRA_URL`, `JIRA_EMAIL`, `JIRA_API_TOKEN`, `JIRA_PROJECT`, `JIRA_LABEL`, `JIRA_JQL`; `JIRA_MOCK_FILE` replaces Jira with a JSON file |
| Schedule | `QA_CRON` (Spring 6-field cron, default `0 0 7 * * *`), `QA_ZONE` |
| Behavior | `QA_CREATE_BUGS`, `QA_FLAKY_WINDOW` |
| Database | `DB_URL`, `DB_USER`, `DB_PASSWORD` (default: H2 file in `./data`) |

## API

- `GET /api/summary?days=30`: latest run, history of the last N runs, current failures, close candidates, flaky tests.
- `POST /api/refresh?force=false`: collect the latest build now. Without `force`, a stored build is skipped.
- `POST /api/upload` (multipart): push report files from a pipeline. Fields: `files` (one or more JUnit XML,
  Playwright, Bruno or newman JSON files, or a zip of them), `build` (optional build number; uploads with the
  same number merge into one run), `buildUrl` (optional link). See
  [docs/reporting-guide.md](docs/reporting-guide.md#push-results-from-the-pipeline).
- `GET /actuator/health`

## Tests

```bash
cd backend && mvn test                          # Spring Boot: triage, parsers, clients, API, security
cd frontend && npm run build && (cd ../backend && mvn -q package -DskipTests) \
  && npx playwright install chromium && npx playwright test   # end-to-end against the demo jar
```

`.github/workflows/ci.yml` runs both on every push.

## Project layout

```
backend/   Spring Boot 3.5, Java 21 (package com.example.qadashboard)
  config/     AppProperties (qa.*), SecurityConfig, SourcesConfig (picks Jenkins/GitHub/demo)
  collector/  JenkinsClient, GitHubActionsClient, JiraClient, TriageService, CollectorService
  report/     JUnit XML, Playwright, Bruno and newman JSON parsers, zip reader for artifacts
  model/      TestRun, TestResult + repositories (schema via ddl-auto: update)
  web/        DashboardService (summary, flaky detection), DashboardController
  demo/       fake data for QA_DEMO=true
frontend/  Vue 3 + Vite + Chart.js; e2e/ holds the Playwright tests
examples/  sample nightly pipelines and how to link tests to Jira
docs/      reporting guide and test-writing guidelines
```

## Not done yet

- Not yet run against a real Jenkins, GitHub or Jira instance; the clients are tested against recorded API shapes.
- Bruno and newman parsers are built from the reporters' source and sample reports, not yet from a real nightly run.
  The newer `postman collection run` CLI report format is not supported.
- No Flyway migrations yet (`ddl-auto: update`).
- Jira Cloud API v3 only; Data Center would need the v2 search endpoint.
