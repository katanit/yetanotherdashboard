// Fetch helpers, category metadata, and chart colors read from the CSS variables in style.css.

export async function fetchSummary(days) {
  const res = await fetch(`/api/summary?days=${days}`, { headers: { Accept: 'application/json' } })
  if (!res.ok) throw new Error(`Summary failed: HTTP ${res.status}`)
  return res.json()
}

export async function refresh(force = false) {
  const res = await fetch(`/api/refresh?force=${force}`, { method: 'POST' })
  const body = await res.json().catch(() => ({}))
  if (!res.ok) throw new Error(body.error || `Collect failed: HTTP ${res.status}`)
  return body
}

// Order is the triage priority. Icons keep the category readable without color.
export const CATEGORIES = {
  NEW: { label: 'New', icon: '✚', action: 'File a bug', tone: 'critical' },
  REOPEN: { label: 'Reopen?', icon: '↺', action: 'Reopen the bug', tone: 'serious' },
  KNOWN: { label: 'Known', icon: '●', action: 'Already tracked', tone: 'warning' },
  FIXED: { label: 'Close?', icon: '✓', action: 'Verify, then close the bug', tone: 'good' },
}

/** Display names for the framework a test came from. */
export const FRAMEWORKS = {
  JUNIT: 'JUnit',
  PLAYWRIGHT: 'Playwright',
  BRUNO: 'Bruno',
  POSTMAN: 'Postman',
}

export function cssVar(name) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}

export function themeColors() {
  return {
    text: cssVar('--text-primary'),
    muted: cssVar('--text-secondary'),
    grid: cssVar('--grid'),
    axis: cssVar('--axis'),
    surface: cssVar('--surface-1'),
    series1: cssVar('--series-1'),
    critical: cssVar('--status-critical'),
    serious: cssVar('--status-serious'),
    warning: cssVar('--status-warning'),
    good: cssVar('--status-good'),
  }
}

export function pct(v, digits = 1) {
  return v == null ? '–' : `${v.toFixed(digits)}%`
}

export function duration(ms) {
  if (ms == null) return '–'
  if (ms < 1000) return `${ms} ms`
  const s = ms / 1000
  return s < 60 ? `${s.toFixed(1)} s` : `${Math.floor(s / 60)} min ${Math.round(s % 60)} s`
}

export function shortDate(iso) {
  return new Date(iso).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

export function dateTime(iso) {
  return new Date(iso).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' })
}
