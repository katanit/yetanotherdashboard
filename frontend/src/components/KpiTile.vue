<script setup>
defineProps({
  label: { type: String, required: true },
  value: { type: [String, Number], required: true },
  hint: { type: String, default: '' },
  delta: { type: String, default: '' },
  // 'good' | 'bad' | '' : direction of the delta, shown with an arrow as well as color
  deltaTone: { type: String, default: '' },
  testid: { type: String, default: '' },
})
</script>

<template>
  <div class="tile card" :data-testid="testid">
    <div class="label">{{ label }}</div>
    <div class="value">{{ value }}</div>
    <div class="foot">
      <span v-if="delta" class="delta" :class="deltaTone">{{ delta }}</span>
      <span v-if="hint" class="muted">{{ hint }}</span>
    </div>
  </div>
</template>

<style scoped>
.tile { padding: 14px 16px; min-width: 0; }
.label { font-size: 13px; color: var(--text-secondary); }
.value { font-size: 30px; font-weight: 600; margin: 4px 0 2px; line-height: 1.15; }
.foot { font-size: 12px; display: flex; gap: 8px; flex-wrap: wrap; min-height: 16px; }
.delta { font-weight: 600; }
.delta.good { color: var(--delta-good); }
.delta.bad { color: var(--delta-bad); }
</style>
