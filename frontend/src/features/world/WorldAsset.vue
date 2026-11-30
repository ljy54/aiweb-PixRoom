<script setup lang="ts">
defineProps<{ template: string }>()
</script>

<template>
  <svg
    class="world-asset"
    viewBox="0 0 48 48"
    fill="none"
    shape-rendering="crispEdges"
    aria-hidden="true"
  >
    <g v-if="template === 'reading_pavilion'">
      <path fill="#243e38" d="M2 38h44v8H2z" />
      <path fill="#b88b59" d="M4 34h40v9H4z" />
      <path fill="#dfba77" d="M7 33h34v3H7zM8 13h4v20H8zM36 13h4v20h-4z" />
      <path fill="#806045" d="M10 35h2v7h-2zM22 35h2v7h-2zM34 35h2v7h-2z" />
      <path fill="#213b37" d="M2 12h44v6H2zM6 8h36v4H6zM12 4h24v4H12z" />
      <path fill="#5a8c69" d="M4 11h40v3H4zM10 7h28v3H10zM17 3h14v4H17z" />
      <path fill="#503d38" d="M14 18h19v14H14z" />
      <path fill="#ad8056" d="M14 24h19v2H14zM14 31h19v2H14z" />
      <path fill="#e1b463" d="M16 19h3v5h-3zM25 26h3v5h-3z" />
      <path fill="#8ec9bd" d="M20 20h3v4h-3zM16 27h4v4h-4z" />
      <path fill="#d98773" d="M25 19h5v5h-5zM29 27h2v4h-2z" />
      <path fill="#f6dc9b" d="M18 29h5v4h-5zM24 28h5v5h-5z" />
      <path stroke="#856341" stroke-width="2" d="M23 29v5" />
    </g>
    <g v-else-if="template === 'stargazing_deck'">
      <path fill="#283c4b" d="M2 38h44v7H2z" />
      <path fill="#a27b58" d="M3 27h42v14H3z" />
      <path fill="#ccac78" d="M3 27h42v3H3zM5 18h3v13H5zM40 18h3v13h-3zM6 20h36v2H6z" />
      <path stroke="#785a47" stroke-width="1" d="M9 31v9m7-9v9m7-9v9m7-9v9m7-9v9" />
      <path stroke="#52606b" stroke-width="3" d="m25 24-6 13m6-13 9 13m-9-13 1 14" />
      <path fill="#92b6c2" d="m16 17 16-7 4 8-16 7z" />
      <path fill="#d4e0d6" d="m29 10 6-3 5 10-6 3z" />
      <path fill="#263f4e" d="m35 7 3-1 5 10-3 1z" />
      <path fill="#f3d58c" d="M10 5h2v8h-2zM7 8h8v2H7zM39 2h2v5h-2zM37 4h6v1h-6z" />
    </g>
    <g v-else-if="template.includes('shell')">
      <path fill="#243e38" d="M6 37h36v6H6z" />
      <path fill="#e7c5ad" d="M9 31h30v6H9z" />
      <path fill="#d98773" d="M12 26h24v5H12zM15 20h18v6H15zM19 14h10v6H19z" />
      <path fill="#f6e6c9" d="M12 26h24v2H12zM15 20h18v2H15zM19 14h10v2H19z" />
      <path stroke="#bb8f89" stroke-width="2" d="M8 32h32M12 26h24M15 20h18M19 14h10" />
    </g>
    <g v-else-if="template.includes('flower') || template === 'bouquet'">
      <path
        fill="#335e44"
        d="M17 29h3v10h-3zM28 24h3v15h-3zM22 19h3v21h-3zM14 29h5v4h-5zM29 28h6v3h-6z"
      />
      <path fill="#a67c50" d="M14 37h21v6H14z" />
      <path fill="#e2ba65" d="M19 12h10v5H19zM16 17h16v7H16zM19 24h10v4H19z" />
      <path
        fill="#e4938b"
        d="M9 22h10v4H9zM7 26h14v6H7zM11 32h8v3h-8zM29 17h8v4h-8zM26 21h14v6H26zM29 27h8v3h-8z"
      />
      <path fill="#f5dfaa" d="M21 18h5v5h-5zM12 27h4v4h-4zM31 22h4v4h-4z" />
    </g>
    <g v-else-if="template.includes('pebble') || template.includes('stone')">
      <path fill="#334741" d="M7 35h34v7H7z" />
      <path fill="#8b9c9d" d="M8 25h12v12H5v-7h3zM23 29h14v10H20v-6h3zM29 17h10v11H26v-7h3z" />
      <path fill="#c0c9b5" d="M9 25h9v4H9zM25 29h9v4h-9zM30 17h7v4h-7z" />
    </g>
    <g v-else-if="template.includes('flag')">
      <path fill="#b99b67" d="M14 6h3v35h-3z" />
      <path fill="#6b7d55" d="M8 39h19v5H8z" />
      <path fill="#e5957b" d="M17 7h22v5h-5v5h-8v5h-9z" />
      <path fill="#f4cc91" d="M18 9h10v3H18z" />
    </g>
    <g v-else>
      <path fill="#516d65" d="M8 36h32v6H8z" />
      <path fill="#e7c5ad" d="M16 13h16v4h6v8h4v10h-7v5H13v-5H6V25h4v-8h6z" />
      <path fill="#f6e6c9" d="M17 14h13v4H17zM11 21h5v11h-5z" />
      <path stroke="#bb8f89" stroke-width="2" d="m18 19 3 16m4-18v18m7-15-4 15m-14-2 7 3h6l8-4" />
    </g>
  </svg>
</template>

<style scoped>
.world-asset {
  display: block;
  width: 100%;
  height: 100%;
  image-rendering: pixelated;
  overflow: visible;
}
</style>
