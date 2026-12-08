# Producing reports the dashboard can read

The dashboard reads the latest nightly run from Jenkins or GitHub Actions and parses the test reports in it.
This guide shows, for each test tool, which report to write and how to hand it over.

| Tool | Report to write | Jenkins | GitHub Actions | Shown as |
|---|---|---|---|---|
| Spring Boot (JUnit 5, Maven or Gradle) | JUnit XML (Surefire, Failsafe, Gradle) | `junit` step | upload as artifact | JUnit |
| Playwright | `junit` reporter (Jenkins) or `json` reporter (GitHub) | `junit` step | upload as artifact | Playwright |
| Bruno | `bru run --reporter-json` | `archiveArtifacts` | upload as artifact | Bruno |
| Postman (newman) | `newman run -r json` | `archiveArtifacts` | upload as artifact | Postman |

Working pipelines with all four suites: [examples/Jenkinsfile](../examples/Jenkinsfile) and
[examples/nightly-github-actions.yml](../examples/nightly-github-actions.yml).

## Rules that apply to every tool

1. **Write the report even when tests fail.** A failing suite usually exits non-zero; the step that publishes or
   uploads the report must still run (`post { always { ... } }` in Jenkins, `if: always()` in GitHub Actions),
   and the next suite must still start (`catchError` in Jenkins, `continue-on-error: true` in GitHub Actions).
2. **Hand each result over once.** If the same tests arrive as both JUnit XML and JSON, they count twice.
   Pick one format per tool, as in the table above.
3. **Keep test names stable.** History, flaky detection and Jira matching all key on the test id. Renaming a
   test, or putting a date, random value or environment URL in its name, starts a new test with no history.
4. **Name artifacts and files so they are found.**
   - GitHub Actions: the artifact name must contain `test`, `report`, `surefire`, `failsafe`, `junit`,
     `playwright`, `bruno`, `newman` or `postman` (override with `QA_GITHUB_ARTIFACTPATTERN`).
     Inside it, every `.xml` and `.json` file is checked; files that are not reports are ignored.
   - Jenkins: an archived file is read when its path matches `(?i).*(bruno|newman|postman).*\.json`
     (override with `QA_JENKINS_ARTIFACTPATTERN`), so
     `reports/bruno-results.json` and `reports/newman-results.json` work as they are.
5. **Link failures to Jira by putting the issue key in the test name.** See
   [examples/linking-tests-to-jira.md](../examples/linking-tests-to-jira.md).

## Spring Boot tests (JUnit 5)

Spring Boot tests of every kind, including `@SpringBootTest`, `@WebMvcTest`, MockMvc, RestAssured and
Testcontainers tests, are plain JUnit tests and report as JUnit XML. The dashboard shows them as
`com.shop.CartTest.addItem` and labels them **JUnit**.

### Maven

Unit tests (`*Test`) run in Surefire during `mvn test`; integration tests (`*IT`) run in Failsafe during
`mvn verify` once the plugin is declared:

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-failsafe-plugin</artifactId>
  <executions>
    <execution>
      <goals><goal>integration-test</goal><goal>verify</goal></goals>
    </execution>
  </executions>
</plugin>
```

Run them so a test failure doesn't stop the pipeline before the report is published:

```bash
mvn -B verify -Dmaven.test.failure.ignore=true
```

Reports land in `target/surefire-reports/TEST-*.xml` and `target/failsafe-reports/TEST-*.xml`.

**To show `@DisplayName` instead of the method name** (needed if you put Jira keys in display names), tell
Surefire and Failsafe to write phrased names:

```xml
<configuration>
  <statelessTestsetReporter implementation="org.apache.maven.plugins.surefire.report.DefaultStatelessReportMojoConfiguration">
    <usePhrasedTestCaseMethodName>true</usePhrasedTestCaseMethodName>
  </statelessTestsetReporter>
</configuration>
```

Put that `<configuration>` in both the Surefire and the Failsafe plugin. Changing it renames every test that
has a display name, so their history starts over once.

### Gradle

```groovy
test {
    useJUnitPlatform()
    ignoreFailures = true
    reports.junitXml.required = true
}
```

Reports land in `build/test-results/test/*.xml`.

### Publishing

- Jenkins: `junit testResults: '**/target/surefire-reports/*.xml, **/target/failsafe-reports/*.xml', allowEmptyResults: true`
  (Gradle: `**/build/test-results/**/*.xml`).
- GitHub Actions: upload the same paths in an artifact named e.g. `test-reports`.

## Playwright

- **Jenkins:** use the junit reporter and publish it with the `junit` step.
  ```js
  // playwright.config.ts
  reporter: [['list'], ['junit', { outputFile: 'results/junit.xml' }]],
  ```
- **GitHub Actions:** use the json reporter; it keeps the browser project in the test id.
  ```js
  reporter: [['list'], ['json', { outputFile: 'results/results.json' }]],
  ```

Jira keys can go in a tag (`{ tag: '@QA-142' }`) or an annotation (`{ annotation: { type: 'issue', description: 'QA-142' } }`).

## Bruno

Install the CLI and run the collection from its folder, writing the JSON report:

```bash
npm install -g @usebruno/cli
cd api-tests            # the folder with bruno.json
bru run --env ci --reporter-json ../reports/bruno-results.json
```

- One dashboard test per assertion and per `test()` in the request's script:
  `orders/Create order › res.status eq 201`, `orders/Create order › Order id is returned`.
- A request with no assertions or tests is one test named after the request; it fails if the request errors.
- Put the Jira key in the request name or the test description: `test("QA-210 order id is returned", ...)`.
- Keep environment values (host, ids) in the Bruno environment, not in request names.

In Jenkins, archive the file (`archiveArtifacts artifacts: 'reports/*.json'`); do not also publish Bruno's JUnit
output with the `junit` step, or every API test counts twice.

## Postman (newman)

Export the collection (and environment) from Postman into the repo, then run it with newman:

```bash
npm install -g newman
newman run api-tests/shop.postman_collection.json \
  -e api-tests/ci.postman_environment.json \
  -r cli,json --reporter-json-export reports/newman-results.json
```

- One dashboard test per `pm.test()`: `Shop API › Users › Get user › Status code is 200`
  (collection › folders › request › test).
- A request with no `pm.test()` is one test named after the request; it fails on a connection error.
- Put the Jira key in the request name or the test name: `pm.test("QA-301 cart total updates", ...)`.

Only newman's JSON report is supported. The newer `postman collection run` CLI writes its own report format,
which the dashboard has not been tested with.

In Jenkins, archive the file; do not also publish newman's JUnit output with the `junit` step.

## Push results from the pipeline

Instead of waiting for the dashboard to pull the nightly build, a pipeline can send its reports as soon as a
suite finishes. Every report type above is accepted, as single files or as one zip.

```bash
curl -fsS -u "$DASHBOARD_USER:$DASHBOARD_PASSWORD" \
  -F "build=$BUILD_NUMBER" \
  -F "buildUrl=$BUILD_URL" \
  -F "files=@reports/bruno-results.json" \
  -F "files=@reports/newman-results.json" \
  https://qa-dashboard.example.com/api/upload
```

- **`build`**: send the CI build number (`$BUILD_NUMBER` in Jenkins, `${{ github.run_number }}` in GitHub
  Actions). Every upload with the same number lands in the same run, so each suite can push on its own: a test
  sent again replaces its earlier result. Without `build`, each upload becomes a run of its own.
- **`buildUrl`**: optional; the dashboard links the run to it. Must start with `http://` or `https://`.
- **Many XML files** (Surefire writes one per class): zip them and send the zip:
  `cd target && zip -qr ../surefire.zip surefire-reports failsafe-reports && curl ... -F "files=@../surefire.zip"`.
- **Login**: uploads use the dashboard login (`DASHBOARD_USER` / `DASHBOARD_PASSWORD`); keep them in the CI
  secret store. When `DASHBOARD_PASSWORD` is empty, anyone who can reach the dashboard can upload.
- **Size**: 50 MB per file and 100 MB per upload by default (`QA_UPLOAD_MAX_FILE_SIZE`,
  `QA_UPLOAD_MAX_REQUEST_SIZE`).
- **Push only**: set `QA_SOURCE=upload` to turn off the scheduled pull. With `github` or `jenkins` both run,
  and pushed runs show next to pulled ones. Don't push and pull the same build, or it shows twice.
- **Reachability**: the CI agent must be able to reach the dashboard. GitHub-hosted runners can't reach a
  dashboard on a private network; use a self-hosted runner there, or keep the scheduled pull.

The answer says what happened: `{"status":"collected","buildNumber":412,...}` for a new run,
`"merged"` when results were added to an existing one, and HTTP 400 with an `error` when no report was found.

**Jenkins**, at the end of the pipeline (needs the *Credentials Binding* plugin and a username/password
credential `qa-dashboard`):

```groovy
post {
  always {
    withCredentials([usernamePassword(credentialsId: 'qa-dashboard', usernameVariable: 'QA_USER', passwordVariable: 'QA_PASS')]) {
      sh '''
        cd target && zip -qr ../surefire.zip surefire-reports failsafe-reports || true; cd ..
        args=""
        for f in surefire.zip e2e/results/junit.xml reports/*.json; do [ -f "$f" ] && args="$args -F files=@$f"; done
        curl -fsS -u "$QA_USER:$QA_PASS" -F "build=$BUILD_NUMBER" -F "buildUrl=$BUILD_URL" $args \
          https://qa-dashboard.example.com/api/upload
      '''
    }
  }
}
```

**GitHub Actions**, as the last step (secrets `QA_DASHBOARD_USER` and `QA_DASHBOARD_PASSWORD`):

```yaml
      - name: Push results to the QA dashboard
        if: always()
        run: |
          (cd target && zip -qr ../surefire.zip surefire-reports failsafe-reports) || true
          args=()
          for f in surefire.zip e2e/results.json reports/*.json; do [ -f "$f" ] && args+=(-F "files=@$f"); done
          curl -fsS -u "${{ secrets.QA_DASHBOARD_USER }}:${{ secrets.QA_DASHBOARD_PASSWORD }}" \
            -F "build=${{ github.run_number }}" \
            -F "buildUrl=${{ github.server_url }}/${{ github.repository }}/actions/runs/${{ github.run_id }}" \
            "${args[@]}" https://qa-dashboard.example.com/api/upload
```

## Check a report before wiring it into CI

Run the suite locally, then confirm the file is the expected kind:

| Tool | The file should contain |
|---|---|
| JUnit XML | `<testsuite` and `<testcase` elements |
| Playwright JSON | top-level `"config"` and `"suites"` |
| Bruno JSON | top-level `"summary"` and `"results"`, each result with `"assertionResults"` |
| newman JSON | top-level `"collection"` and `"run"`, with `"run": { "executions": [...] }` |

After the first nightly run, open the dashboard and press **Collect now**. If the build shows no tests, check
the dashboard log for `Skipping <file>` or `Could not read artifact` lines.
