<script setup lang="ts">
import { computed } from 'vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import { sceneName } from '@/lib/life'
import type { WorldActor } from '@/types/world'

const props = defineProps<{ actor: WorldActor | null; now: number; stopping: boolean }>()
const emit = defineEmits<{ stop: [] }>()

const secondsLeft = computed(() => {
  const actor = props.actor
  return actor?.state === 'ACTING' && actor.endsAt != null
    ? Math.max(0, Math.ceil((actor.endsAt - props.now) / 1000))
    : null
})
const active = computed(() => props.actor?.state === 'ACTING' && secondsLeft.value !== 0)
const activity = computed(() => {
  const actor = props.actor
  if (!actor) return '暂时读不到活动状态'
  if (actor.state === 'SLEEPING') return '睡着了'
  if (actor.state === 'TRAVELING') return `正在前往${sceneName(actor.targetScene ?? actor.scene)}`
  if (secondsLeft.value === 0) return '活动时间已到'
  return actor.activityLabel?.trim() || (active.value ? '正在活动' : '在休息')
})
const countdown = computed(() => {
  const seconds = secondsLeft.value ?? 0
  const minutes = Math.floor(seconds / 60)
  return `${String(minutes).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`
})
</script>

<template>
  <section class="room-activity" :class="{ 'room-activity--active': active }" aria-label="小鲸的日常">
    <header class="room-activity__head">
      <AppIcon name="whale" :size="18" />
      <h2>小鲸的日常</h2>
      <span v-if="actor" class="room-activity__scene">{{ sceneName(actor.scene) }}</span>
    </header>
    <p class="room-activity__name" aria-live="polite">{{ activity }}</p>
    <div v-if="active" class="room-activity__controls">
      <div v-if="secondsLeft !== null" class="room-activity__time">
        <span>活动剩余</span>
        <time role="timer" :datetime="`PT${secondsLeft}S`" :aria-label="`活动剩余 ${secondsLeft} 秒`">
          {{ countdown }}
        </time>
      </div>
      <AppButton size="sm" variant="ghost" :loading="stopping" @click="emit('stop')">让她停下</AppButton>
    </div>
  </section>
</template>

<style scoped>
.room-activity {
  display: grid;
  gap: var(--pr-space-2);
  min-width: 0;
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  border-top-color: var(--pr-line-strong);
  background: var(--pr-surface);
}

.room-activity--active {
  border-top-color: var(--pr-mint);
}

.room-activity__head {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  color: var(--pr-mint);
}

.room-activity__head h2 {
  color: var(--pr-text);
  font-family: var(--pr-font-display);
  font-size: 16px;
}

.room-activity__scene {
  margin-inline-start: auto;
  padding: 2px 6px;
  border: 1px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 12px;
  white-space: nowrap;
}

.room-activity__name {
  color: var(--pr-text);
  font-size: 15px;
  overflow-wrap: anywhere;
}

.room-activity__controls {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--pr-space-2);
  padding-top: var(--pr-space-2);
  border-top: 1px dashed var(--pr-line-strong);
}

.room-activity__time {
  display: grid;
  color: var(--pr-muted);
  font-size: 12px;
}

.room-activity__time time {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 20px;
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}
</style>
