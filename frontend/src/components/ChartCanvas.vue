<script setup>
// Thin Chart.js wrapper: rebuilds the chart when its config or the color theme changes.
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { Chart, registerables } from 'chart.js'

Chart.register(...registerables)

const props = defineProps({
  // function(themeColors) -> Chart.js config, so colors follow light/dark mode
  build: { type: Function, required: true },
  theme: { type: String, default: '' },
  height: { type: Number, default: 240 },
  label: { type: String, default: '' },
})

const canvas = ref(null)
let chart

function render() {
  chart?.destroy()
  chart = new Chart(canvas.value, props.build())
}

onMounted(render)
watch(() => [props.build, props.theme], render)
onBeforeUnmount(() => chart?.destroy())
</script>

<template>
  <div class="chart" :style="{ height: height + 'px' }">
    <canvas ref="canvas" role="img" :aria-label="label"></canvas>
  </div>
</template>

<style scoped>
.chart { position: relative; width: 100%; }
</style>
