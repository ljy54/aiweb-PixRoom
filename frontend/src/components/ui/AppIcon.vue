<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{ name: string; size?: number }>(), { size: 18 })

const ICONS: Record<string, string[]> = {
  home: ['M3 11.5 12 3l9 8.5', 'M5 10v10h5v-6h4v6h5V10'],
  brush: ['M4 20c3 0 4-2 4-4 0-1.5 1-2 2-2l9-9 2 2-9 9c0 1-.5 2-2 2', 'M4 20c0-3 1-4 3-4'],
  compass: ['M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18Z', 'm15.5 8.5-2 5-5 2 2-5 5-2Z'],
  whale: ['M3 13c3-4 8-5 12-3 2 1 3 3 3 5 0 2-2 3-4 3H7c-2 0-4-2-4-5Z', 'M6 12.5h.01', 'M9 8c0-2 2-3 4-3', 'M16 16c1-2 3-3 5-2'],
  user: ['M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z', 'M4 21c0-4 4-6 8-6s8 2 8 6'],
  shield: ['M12 3 4 6v6c0 5 4 8 8 9 4-1 8-4 8-9V6l-8-3Z', 'm9 12 2 2 4-4'],
  camera: ['M4 8h3l2-3h6l2 3h3v11H4V8Z', 'M12 17a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z'],
  save: ['M4 4h13l3 3v13H4V4Z', 'M8 4v6h8V4', 'M8 14h8v6H8v-6Z'],
  undo: ['M9 7 4 12l5 5', 'M4 12h9a6 6 0 0 1 6 6'],
  redo: ['M15 7l5 5-5 5', 'M20 12h-9a6 6 0 0 0-6 6'],
  rotate: ['M20 12a8 8 0 1 1-2.3-5.7', 'M20 4v5h-5'],
  trash: ['M4 7h16', 'M9 7V4h6v3', 'm6 7 1 14h10l1-14', 'M10 11v6M14 11v6'],
  plus: ['M12 5v14M5 12h14'],
  heart: ['M12 20s-8-5-8-10a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 10c0 5-8 10-8 10Z'],
  comment: ['M4 5h16v11H9l-5 4V5Z'],
  star: ['m12 3 2.7 5.6 6.3.9-4.5 4.3 1 6.2-5.5-3-5.5 3 1-6.2L3 9.5l6.3-.9L12 3Z'],
  eye: ['M2 12s4-6 10-6 10 6 10 6-4 6-10 6S2 12 2 12Z', 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6Z'],
  palette: ['M12 3a9 9 0 0 0 0 18h2a2 2 0 0 0 0-4h-1a2 2 0 0 1 0-4h4a4 4 0 0 0 0-8 9 9 0 0 0-5-2Z', 'M7 10h.01M10 7h.01M14 7h.01'],
  grid: ['M4 4h7v7H4V4ZM13 4h7v7h-7V4ZM4 13h7v7H4v-7ZM13 13h7v7h-7v-7Z'],
  logout: ['M10 4H5v16h5', 'M14 8l4 4-4 4', 'M8 12h10'],
  check: ['m4 12 5 5L20 6'],
  close: ['M5 5l14 14M19 5 5 19'],
  image: ['M3 5h18v14H3V5Z', 'm3 15 5-5 4 4 3-3 6 6', 'M15 9h.01'],
  play: ['M8 5l11 7-11 7V5Z'],
  send: ['M4 12 20 4l-4 16-4-7-8-1Z'],
  wand: ['M4 20 15 9', 'M17 3v4M15 5h4M19 11v3M17.5 12.5h3M9 3v3M7.5 4.5h3'],
}

const paths = computed(() => ICONS[props.name] ?? ICONS.grid)
</script>

<template>
  <svg
    class="app-icon"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="2"
    stroke-linecap="square"
    stroke-linejoin="miter"
    aria-hidden="true"
  >
    <path v-for="(d, index) in paths" :key="index" :d="d" />
  </svg>
</template>

<style scoped>
.app-icon {
  flex: none;
  display: inline-block;
  vertical-align: middle;
}
</style>
