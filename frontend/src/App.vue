<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { CATEGORIES, dateTime, fetchSummary, pct, refresh, shortDate, themeColors } from './api.js'
import ChartCanvas from './components/ChartCanvas.vue'
import FailuresTable from './components/FailuresTable.vue'
import JiraLinks from './components/JiraLinks.vue'
import KpiTile from './components/KpiTile.vue'

const RANGES = [14, 30, 90]

const summary = ref(null)
const error = ref('')
const notice = ref('')
const loading = ref(false)
const collecting = ref(false)
const range = ref(Number(localStorage.getItem('qa.range')) || 30)

// Theme: '' follows the OS, otherwise 'light' or 'dark'.
const themeChoice = ref(localStorage.getItem('qa.theme') || '')
const systemDark = ref(window.matchMedia('(prefers-color-scheme: dark)').matches)
const effectiveTheme = computed(() => themeChoice.value || (systemDark.value ? 'dark' : 'light'))
const media = window.matchMedia('(prefers-color-scheme: dark)')
const onMedia = (e) => (systemDark.value = e.matches)

watch(
  themeChoice,
  (t) => {
    if (t) document.documentElement.dataset.theme = t
    else delete document.documentElement.dataset.theme
    localStorage.setItem('qa.theme', t)
  },
  { immediate: true },
)

function toggleTheme() {
  themeChoice.value = effectiveTheme.value === 'dark' ? 'light' : 'dark'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    summary.value = await fetchSummary(range.value)
  } catch (e) {
    error.value = e.message
  } finally {
    loading.value = false
  }
}

watch(range, (r) => {
  localStorage.setItem('qa.range', String(r))
  load()
})

async function collectNow() {
  collecting.value = true
  notice.value = ''
  error.value = ''
  try {
    const out = await refresh(false)
    notice.value =
      out.status === 'collected'
        ? `Collected build ${out.buildNumber}: ${out.message}.`
        : out.message || 'Nothing new to collect.'
    await load()
  } catch (e) {
    error.value = e.message
  } finally {
    collecting.value = false
  }
}

onMounted(() => {
  media.addEventListener('change', onMedia)
  load()
})
onBeforeUnmount(() => media.removeEventListener('change', onMedia))

const latest = computed(() => summary.value?.latest)
const untracked = computed(() => (latest.value ? latest.value.newCount + latest.value.reopenCount : 0))
const passDelta = computed(() => {
  const d = latest.value?.passRateDelta
  if (d == null) return { text: '', tone: '' }
  if (Math.abs(d) < 0.05) return { text: '→ no change', tone: '' }
  return { text: `${d > 0 ? '▲' : '▼'} ${Math.abs(d).toFixed(1)} pts`, tone: d > 0 ? 'good' : 'bad' }
})

const labels = computed(() => (summary.value?.history ?? []).map((h) => shortDate(h.collectedAt)))

function baseOptions(c) {
  return {
    responsive: true,
    maintainAspectRatio: false,
    animation: false,
    interaction: { mode: 'index', intersect: false },
    plugins: {
      legend: { display: false },
      tooltip: {
        backgroundColor: c.surface,
        titleColor: c.text,
        bodyColor: c.text,
        borderColor: c.axis,
        borderWidth: 1,
        padding: 10,
        boxPadding: 4,
        callbacks: {
          title: (items) => {
            const h = summary.value.history[items[0].dataIndex]
            return `Build ${h.buildNumber} · ${dateTime(h.collectedAt)}`
          },
        },
      },
    },
    scales: {
      x: {
        grid: { display: false },
        border: { color: c.axis },
        ticks: { color: c.muted, maxRotation: 0, autoSkipPadding: 12 },
      },
      y: {
        grid: { color: c.grid },
        border: { display: false },
        ticks: { color: c.muted },
      },
    },
  }
}

// Recomputed when data or theme changes, which makes ChartCanvas redraw.
const passRateChart = computed(() => {
  const history = summary.value?.history ?? []
  void effectiveTheme.value
  return () => {
    const c = themeColors()
    const values = history.map((h) => (h.passRate == null ? null : Number(h.passRate.toFixed(2))))
    const min = Math.min(...values.filter((v) => v != null), 100)
    const opts = baseOptions(c)
    opts.scales.y.suggestedMin = Math.max(0, Math.floor((min - 5) / 5) * 5)
    opts.scales.y.max = 100
    opts.scales.y.ticks.callback = (v) => `${v}%`
    opts.plugins.tooltip.callbacks.label = (item) => ` Pass rate: ${pct(item.parsed.y)}`
    return {
      type: 'line',
      data: {
        labels: labels.value,
        datasets: [
          {
            label: 'Pass rate',
            data: values,
            borderColor: c.series1,
            backgroundColor: c.series1,
            borderWidth: 2,
            pointRadius: history.length > 40 ? 0 : 3,
            pointHoverRadius: 5,
            pointBorderColor: c.surface,
            pointBorderWidth: 2,
            tension: 0,
          },
        ],
      },
      options: opts,
    }
  }
})

const categoryChart = computed(() => {
  const history = summary.value?.history ?? []
  void effectiveTheme.value
  return () => {
    const c = themeColors()
    const series = [
      { key: 'newCount', cat: 'NEW', color: c.critical },
      { key: 'reopenCount', cat: 'REOPEN', color: c.serious },
      { key: 'knownCount', cat: 'KNOWN', color: c.warning },
    ]
    const opts = baseOptions(c)
    opts.plugins.legend = {
      display: true,
      position: 'top',
      align: 'start',
      labels: { color: c.muted, boxWidth: 10, boxHeight: 10, useBorderRadius: true, borderRadius: 2 },
    }
    opts.scales.x.stacked = true
    opts.scales.y.stacked = true
    opts.scales.y.beginAtZero = true
    opts.scales.y.ticks.precision = 0
    opts.plugins.tooltip.callbacks.label = (item) => ` ${item.dataset.label}: ${item.parsed.y}`
    opts.plugins.tooltip.callbacks.footer = (items) =>
      `Failing: ${items.reduce((s, i) => s + i.parsed.y, 0)}`
    return {
      type: 'bar',
      data: {
        labels: labels.value,
        datasets: series.map((s, i) => ({
          label: `${CATEGORIES[s.cat].icon} ${CATEGORIES[s.cat].label}`,
          data: history.map((h) => h[s.key]),
          backgroundColor: s.color,
          borderColor: c.surface,
          borderWidth: { top: i === 0 ? 0 : 2 },
          borderSkipped: false,
          borderRadius: i === series.length - 1 ? { topLeft: 4, topRight: 4 } : 0,
          maxBarThickness: 28,
        })),
      },
      options: opts,
    }
  }
})

function cells(recent) {
  return [...recent].map((ch, i) => ({ ch, i }))
}
</script>

<template>
  <header class="top">
    <div class="title">
      <h1>Nightly QA Dashboard</h1>
      <p v-if="latest" class="muted" data-testid="build-info">
        Build
        <a v-if="latest.buildUrl" :href="latest.buildUrl" target="_blank" rel="noopener">#{{ latest.buildNumber }}</a>
        <span v-else>#{{ latest.buildNumber }}</span>
        from {{ { github: 'GitHub Actions', demo: 'demo data', upload: 'uploaded reports' }[summary.source] ?? 'Jenkins' }},
        collected {{ dateTime(latest.collectedAt) }}
      </p>
    </div>
    <div class="actions">
      <span v-if="summary?.demo" class="demo" data-testid="demo-badge" title="QA_DEMO=true: fake Jenkins and Jira data">
        Demo data
      </span>
      <div class="segmented" role="group" aria-label="Range">
        <button
          v-for="r in RANGES"
          :key="r"
          :class="{ active: range === r }"
          :aria-pressed="range === r"
          :data-testid="`range-${r}`"
          @click="range = r"
        >
          {{ r }} runs
        </button>
      </div>
      <button class="btn" data-testid="theme-toggle" :aria-label="`Switch to ${effectiveTheme === 'dark' ? 'light' : 'dark'} mode`" @click="toggleTheme">
        {{ effectiveTheme === 'dark' ? '☀ Light' : '☾ Dark' }}
      </button>
      <button class="btn primary" :disabled="collecting" data-testid="collect" @click="collectNow">
        {{ collecting ? 'Collecting…' : 'Collect now' }}
      </button>
    </div>
  </header>

  <main>
    <p v-if="error" class="banner error" role="alert" data-testid="error">{{ error }}</p>
    <p v-if="notice" class="banner" role="status" data-testid="notice">{{ notice }}</p>

    <div v-if="!summary && loading" class="card empty">Loading…</div>

    <div v-else-if="summary && !latest" class="card empty" data-testid="no-data">
      No runs collected yet. Press <strong>Collect now</strong>, or wait for the nightly schedule.
    </div>

    <template v-else-if="latest">
      <section class="kpis">
        <KpiTile
          testid="kpi-pass-rate"
          label="Pass rate"
          :value="pct(latest.passRate)"
          :delta="passDelta.text"
          :delta-tone="passDelta.tone"
          hint="vs previous run"
        />
        <KpiTile testid="kpi-failing" label="Failing tests" :value="latest.failed" :hint="`of ${latest.total} tests`" />
        <KpiTile testid="kpi-untracked" label="Untracked failures" :value="untracked" :hint="`${latest.newCount} new · ${latest.reopenCount} to reopen`" />
        <KpiTile testid="kpi-close" label="Bugs to close" :value="latest.fixedCount" hint="passing, Jira still open" />
        <KpiTile testid="kpi-flaky" label="Flaky tests" :value="summary.flaky.length" :hint="`last ${summary.flakyWindow} runs`" />
      </section>

      <section class="charts">
        <div class="card">
          <h2>Pass rate</h2>
          <p class="sub">Passed share of tests that ran, per nightly run</p>
          <ChartCanvas :build="passRateChart" :theme="effectiveTheme" label="Pass rate per nightly run" />
        </div>
        <div class="card">
          <h2>Failing tests by category</h2>
          <p class="sub">Per nightly run, by Jira triage outcome</p>
          <ChartCanvas :build="categoryChart" :theme="effectiveTheme" label="Failing tests per nightly run by category" />
        </div>
      </section>

      <section class="card">
        <h2>Failures in the latest run</h2>
        <p class="sub">New: file a bug · Reopen?: matching bug is closed · Known: already tracked</p>
        <FailuresTable :failures="summary.failures" />
      </section>

      <section class="split">
        <div class="card">
          <h2>Passing now, Jira bug still open</h2>
          <p class="sub">Verify the fix, then close the bug</p>
          <table data-testid="close-table">
            <thead>
              <tr><th>Test</th><th>Open bug</th></tr>
            </thead>
            <tbody>
              <tr v-for="c in summary.closeCandidates" :key="c.testId">
                <td class="test-id">{{ c.testId }}</td>
                <td><JiraLinks :links="c.jira" /></td>
              </tr>
              <tr v-if="!summary.closeCandidates.length"><td colspan="2" class="empty">No open bugs on passing tests.</td></tr>
            </tbody>
          </table>
        </div>
        <div class="card">
          <h2>Flaky tests</h2>
          <p class="sub">Switched between pass and fail at least twice in the last {{ summary.flakyWindow }} runs (oldest → newest)</p>
          <table data-testid="flaky-table">
            <thead>
              <tr><th>Test</th><th>Recent runs</th><th class="num">Flips</th></tr>
            </thead>
            <tbody>
              <tr v-for="f in summary.flaky" :key="f.testId">
                <td class="test-id">{{ f.testId }}</td>
                <td>
                  <span class="strip" :aria-label="`Recent results: ${f.recent}`">
                    <span v-for="c in cells(f.recent)" :key="c.i" class="cell" :class="c.ch" :title="{ P: 'Pass', F: 'Fail', S: 'Skipped', '-': 'Not run' }[c.ch]">{{ c.ch === 'F' ? '✕' : '' }}</span>
                  </span>
                </td>
                <td class="num">{{ f.flips }}</td>
              </tr>
              <tr v-if="!summary.flaky.length"><td colspan="3" class="empty">No flaky tests.</td></tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>
  </main>
</template>

<style scoped>
.top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
  padding: 16px 24px;
  background: var(--surface-1);
  border-bottom: 1px solid var(--border);
}
h1 { font-size: 20px; margin: 0; }
.title p { margin: 4px 0 0; font-size: 13px; }
.actions { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.demo {
  font-size: 12px;
  font-weight: 600;
  padding: 4px 10px;
  border-radius: 999px;
  background: var(--status-warning);
  color: var(--on-warning);
}
.segmented { display: inline-flex; border: 1px solid var(--border); border-radius: 8px; overflow: hidden; }
.segmented button { border: none; background: var(--surface-1); padding: 6px 10px; cursor: pointer; font-size: 13px; }
.segmented button + button { border-left: 1px solid var(--border); }
.segmented button.active { background: var(--text-primary); color: var(--surface-1); }
main { padding: 20px 24px 40px; display: flex; flex-direction: column; gap: 16px; max-width: 1440px; margin: 0 auto; }
.kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; }
.charts { display: grid; grid-template-columns: repeat(auto-fit, minmax(420px, 1fr)); gap: 16px; }
.split { display: grid; grid-template-columns: repeat(auto-fit, minmax(420px, 1fr)); gap: 16px; align-items: start; }
.banner { margin: 0; padding: 10px 14px; border-radius: 8px; background: var(--surface-1); border: 1px solid var(--border); }
.banner.error { border-color: var(--status-critical); }
.strip { display: inline-flex; gap: 2px; }
.cell {
  width: 14px;
  height: 14px;
  border-radius: 3px;
  font-size: 10px;
  line-height: 14px;
  text-align: center;
  color: #fff;
  background: var(--status-good);
}
.cell.F { background: var(--status-critical); }
.cell.S, .cell.- { background: var(--grid); }
@media (max-width: 520px) {
  .charts, .split { grid-template-columns: 1fr; }
}
</style>
