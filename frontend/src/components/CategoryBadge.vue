<script setup>
import { computed } from 'vue'
import { CATEGORIES } from '../api.js'

const props = defineProps({ category: { type: String, required: true } })
const meta = computed(() => CATEGORIES[props.category] ?? { label: props.category, icon: '', tone: 'none', action: '' })
</script>

<template>
  <span class="badge" :class="meta.tone" :title="meta.action" :data-category="category">
    <span class="icon" aria-hidden="true">{{ meta.icon }}</span>{{ meta.label }}
  </span>
</template>

<style scoped>
.badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  color: var(--on-status);
}
.icon { font-size: 11px; }
.critical { background: var(--status-critical); }
.serious { background: var(--status-serious); color: #0b0b0b; }
.warning { background: var(--status-warning); color: var(--on-warning); }
.good { background: var(--status-good); color: #0b0b0b; }
.none { background: var(--surface-2); color: var(--text-primary); }
</style>
