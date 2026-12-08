import { defineConfig, devices } from '@playwright/test'

// End-to-end tests run against the real Spring Boot jar in demo mode with an in-memory database,
// so every run starts from the same 30 seeded nights.
// Build first: (cd ../backend && mvn -q package -DskipTests) after `npm run build`.
const PORT = Number(process.env.E2E_PORT || 8085)

export default defineConfig({
  testDir: './e2e',
  timeout: 30_000,
  fullyParallel: false,
  workers: 1,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI
    ? [['list'], ['json', { outputFile: 'test-results/results.json' }], ['junit', { outputFile: 'test-results/junit.xml' }]]
    : [['list']],
  use: {
    baseURL: `http://localhost:${PORT}`,
    trace: 'retain-on-failure',
    // Lets a machine with a preinstalled browser skip `npx playwright install`.
    launchOptions: process.env.PW_EXECUTABLE_PATH ? { executablePath: process.env.PW_EXECUTABLE_PATH } : {},
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: `java -jar ../backend/target/qa-dashboard.jar --server.port=${PORT}`,
    url: `http://localhost:${PORT}/actuator/health`,
    timeout: 120_000,
    reuseExistingServer: !process.env.CI,
    env: {
      QA_DEMO: 'true',
      DB_URL: 'jdbc:h2:mem:e2e;DB_CLOSE_DELAY=-1',
      DASHBOARD_PASSWORD: '',
    },
  },
})
