<script setup>
import { computed, ref } from 'vue'
import { CATEGORIES, FRAMEWORKS, duration } from '../api.js'
import CategoryBadge from './CategoryBadge.vue'
import JiraLinks from './JiraLinks.vue'

const props = defineProps({ failures: { type: Array, required: true } })

const filter = ref('ALL')
const search = ref('')
const open = ref(new Set())

const counts = computed(() => {
  const c = { ALL: props.failures.length, NEW: 0, REOPEN: 0, KNOWN: 0 }
  for (const f of props.failures) c[f.category] = (c[f.category] ?? 0) + 1
  return c
})

const chips = computed(() => [
  { id: 'ALL', label: 'All' },
  ...['NEW', 'REOPEN', 'KNOWN'].map((id) => ({ id, label: CATEGORIES[id].label })),
])

const rows = computed(() => {
  const q = search.value.trim().toLowerCase()
  return props.failures.filter(
    (f) =>
      (filter.value === 'ALL' || f.category === filter.value) &&
      (!q ||
        f.testId.toLowerCase().includes(q) ||
        (f.message ?? '').toLowerCase().includes(q) ||
        f.jira.some((j) => j.key.toLowerCase().includes(q))),
  )
})

function toggle(id) {
  const s = new Set(open.value)
  s.has(id) ? s.delete(id) : s.add(id)
  open.value = s
}

function firstLine(msg) {
  return (msg ?? '').split('\n')[0]
}
</script>

<template>
  <div>
    <div class="controls">
      <div class="chips" role="group" aria-label="Filter by category">
        <button
          v-for="c in chips"
          :key="c.id"
          class="chip"
          :class="{ active: filter === c.id }"
          :aria-pressed="filter === c.id"
          :data-testid="`chip-${c.id}`"
          @click="filter = c.id"
        >
          {{ c.label }} <span class="count">{{ counts[c.id] ?? 0 }}</span>
        </button>
      </div>
      <input
        v-model="search"
        class="search"
        type="search"
        placeholder="Search test, error or Jira key"
        aria-label="Search failures"
        data-testid="failure-search"
      />
    </div>

    <table data-testid="failures-table">
      <thead>
        <tr>
          <th>Category</th>
          <th>Test</th>
          <th class="num">Failing for</th>
          <th>Jira</th>
        </tr>
      </thead>
      <tbody>
        <template v-for="f in rows" :key="f.testId">
          <tr class="row" data-testid="failure-row">
            <td><CategoryBadge :category="f.category" /></td>
            <td>
              <div class="test-id">{{ f.testId }}</div>
              <div class="meta">
                <span class="tag">{{ FRAMEWORKS[f.framework] ?? f.framework }}</span>
                <span v-if="f.flaky" class="tag flaky" title="Switched between pass and fail recently">Flaky</span>
                <span class="muted">{{ duration(f.durationMs) }}</span>
              </div>
              <button
                v-if="f.message"
                class="msg"
                :aria-expanded="open.has(f.testId)"
                data-testid="toggle-message"
                @click="toggle(f.testId)"
              >
                <span aria-hidden="true">{{ open.has(f.testId) ? '▾' : '▸' }}</span>
                {{ firstLine(f.message) }}
              </button>
              <pre v-if="open.has(f.testId)" class="trace" data-testid="message">{{ f.message }}</pre>
            </td>
            <td class="num">{{ f.age }} {{ f.age === 1 ? 'night' : 'nights' }}</td>
            <td><JiraLinks :links="f.jira" /></td>
          </tr>
        </template>
        <tr v-if="!rows.length">
          <td colspan="4" class="empty">
            {{ failures.length ? 'No failures match this filter.' : 'Nothing is failing in the latest run.' }}
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.controls { display: flex; gap: 12px; flex-wrap: wrap; justify-content: space-between; margin-bottom: 8px; }
.chips { display: flex; gap: 6px; flex-wrap: wrap; }
.chip {
  border: 1px solid var(--border);
  background: var(--surface-1);
  border-radius: 999px;
  padding: 4px 12px;
  cursor: pointer;
  font-size: 13px;
}
.chip.active { background: var(--text-primary); color: var(--surface-1); border-color: transparent; }
.count { opacity: 0.7; margin-left: 4px; font-variant-numeric: tabular-nums; }
.search {
  min-width: 260px;
  border: 1px solid var(--border);
  background: var(--surface-1);
  border-radius: 8px;
  padding: 6px 10px;
}
.meta { display: flex; gap: 8px; align-items: center; font-size: 12px; margin-top: 4px; }
.tag { border: 1px solid var(--border); border-radius: 4px; padding: 0 6px; color: var(--text-secondary); }
.tag.flaky { border-color: var(--status-warning); color: var(--text-primary); }
.msg {
  display: block;
  margin-top: 6px;
  max-width: 100%;
  text-align: left;
  background: none;
  border: none;
  padding: 0;
  cursor: pointer;
  color: var(--text-secondary);
  font-size: 13px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.msg:hover { color: var(--text-primary); }
.trace {
  margin: 6px 0 0;
  padding: 10px;
  background: var(--surface-2);
  border-radius: 6px;
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 280px;
  overflow: auto;
}
td:nth-child(2) { max-width: 0; width: 60%; }
</style>
