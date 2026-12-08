<script setup>
defineProps({ links: { type: Array, default: () => [] } })
</script>

<template>
  <span v-if="!links.length" class="muted">none</span>
  <span v-else class="links">
    <span v-for="j in links" :key="j.key" class="link">
      <a v-if="j.url" :href="j.url" target="_blank" rel="noopener">{{ j.key }}</a>
      <span v-else>{{ j.key }}</span>
      <span class="status">{{ j.status }}</span>
    </span>
  </span>
</template>

<style scoped>
.links { display: flex; flex-direction: column; gap: 2px; }
.link { white-space: nowrap; font-size: 13px; }
.status { color: var(--text-secondary); margin-left: 6px; font-size: 12px; }
</style>
