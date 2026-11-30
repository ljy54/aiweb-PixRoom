<script setup lang="ts">
import { RouterLink } from 'vue-router'
import PhotoAlbumSection from '@/features/room/PhotoAlbumSection.vue'
</script>

<template>
  <div class="album-page">
    <RouterLink :to="{ name: 'room' }" class="album-page__back">← 返回我的小屋</RouterLink>
    <PhotoAlbumSection />
  </div>
</template>

<style scoped>
.album-page { display: grid; gap: 12px; max-width: 1040px; margin-inline: auto; }
.album-page__back { justify-self: start; color: var(--pr-lamp); font-size: 13px; }
</style>
