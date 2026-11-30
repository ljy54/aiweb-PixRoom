<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import type { Pet, PetLifeEvent } from '@/types/pet'
import type { AiStatus } from '@/types/ai'
import type { LifeState } from '@/types/life'
import PetActor from '@/components/room/PetActor.vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import { relativeTime } from '@/lib/format'
import {
  PLAN_STEP_STATUS_LABELS,
  activeThoughtText,
  connectionNotice,
  isPlanActive,
  lifeLocationText,
  visiblePlanSteps,
} from '@/lib/life'

const props = withDefaults(
  defineProps<{
    pet: Pet | null
    loading?: boolean
    aiStatus?: AiStatus | null
    busyAction?: string | null
    /** 最近生活事件，最多显示 3 条“今天的小事”。 */
    lifeEvents?: PetLifeEvent[]
    /** 服务端生活状态：位置、真实念头、计划与连接状态都从这里读。 */
    life?: LifeState | null
    /** 每日首次进入房间的问候（RoomPage 调 POST /pet/greeting 后传入）。 */
    greeting?: string | null
  }>(),
  {
    loading: false,
    aiStatus: null,
    busyAction: null,
    lifeEvents: () => [],
    life: null,
    greeting: null,
  },
)

const emit = defineEmits<{
  action: [action: 'FEED' | 'PET' | 'PLAY']
  cancelPlan: [id: number]
}>()

const bars = computed(() => {
  if (!props.pet) return []
  return [
    { key: 'hunger', label: '饥饿', value: props.pet.hunger, tone: 'coral' },
    { key: 'energy', label: '精力', value: props.pet.energy, tone: 'blue' },
    { key: 'mood', label: '心情', value: props.pet.mood, tone: 'mint' },
  ]
})

const levelProgress = computed(() => {
  if (!props.pet) return 0
  return Math.max(0, Math.min(100, 100 - props.pet.expToNext))
})

const recentLife = computed(() => props.lifeEvents.slice(0, 3))
const locationText = computed(() => lifeLocationText(props.life))
const thoughtText = computed(() => activeThoughtText(props.life))
const plan = computed(() => props.life?.plan ?? null)
const planSteps = computed(() => visiblePlanSteps(plan.value))
const canCancelPlan = computed(() => isPlanActive(plan.value))
const systemNotice = computed(() => connectionNotice(props.life?.connection))

function stepStatusLabel(status: keyof typeof PLAN_STEP_STATUS_LABELS): string {
  return PLAN_STEP_STATUS_LABELS[status] ?? status
}
</script>

<template>
  <aside class="pet-side">
    <div class="pet-side__stage">
      <PetActor :form="pet?.form" :name="pet?.name ?? '小鲸'" :mood="pet?.mood ?? 70" />
    </div>

    <div v-if="loading" class="pet-side__state"><AppSpinner label="宠物醒来中" /></div>
    <template v-else-if="pet">
      <div class="pet-side__head">
        <h2 class="pet-side__name">{{ pet.name }}</h2>
        <span class="pet-side__level">Lv.{{ pet.level }}</span>
      </div>
      <p class="pet-side__species">原创像素鲸</p>

      <div class="pet-side__exp">
        <span>经验 {{ pet.exp }}</span>
        <span>{{ pet.expToNext }} 到下一级</span>
      </div>
      <div class="pet-side__bar pet-side__bar--exp"><span :style="{ width: levelProgress + '%' }" /></div>

      <ul class="pet-side__bars">
        <li v-for="bar in bars" :key="bar.key">
          <div class="pet-side__bar-head">
            <span>{{ bar.label }}</span>
            <span>{{ bar.value }}/100</span>
          </div>
          <div class="pet-side__bar" :class="'pet-side__bar--' + bar.tone">
            <span :style="{ width: bar.value + '%' }" />
          </div>
        </li>
      </ul>

      <div class="pet-side__actions">
        <AppButton size="sm" variant="soft" :loading="busyAction === 'FEED'" @click="emit('action', 'FEED')">喂食</AppButton>
        <AppButton size="sm" variant="soft" :loading="busyAction === 'PET'" @click="emit('action', 'PET')">摸头</AppButton>
        <AppButton size="sm" variant="soft" :loading="busyAction === 'PLAY'" @click="emit('action', 'PLAY')">玩耍</AppButton>
      </div>

      <div class="pet-side__ai">
        <span class="pet-side__ai-dot" :class="{ 'pet-side__ai-dot--online': aiStatus?.mode === 'online' }" />
        <span :title="aiStatus?.model">{{ aiStatus?.mode === 'online' ? (aiStatus.supportsVision ? 'AI 在线 · 可看图' : 'AI 在线') : '离线陪伴模式' }}</span>
      </div>

      <section class="pet-side__life" aria-label="小鲸的生活">
        <div class="pet-side__life-row pet-side__now" data-testid="pet-now">
          <span class="pet-side__life-label">她现在</span>
          <p class="pet-side__life-text pet-side__now-text">{{ locationText }}</p>
        </div>
        <div v-if="thoughtText" class="pet-side__life-row pet-side__thought">
          <span class="pet-side__life-label">她在想</span>
          <p class="pet-side__life-text">{{ thoughtText }}</p>
        </div>
        <div v-if="plan" class="pet-side__life-row pet-side__plan">
          <span class="pet-side__life-label">计划</span>
          <p class="pet-side__life-text pet-side__plan-status">{{ plan.statusText }}</p>
          <ol v-if="planSteps.length > 0" class="pet-side__steps" :aria-label="'计划步骤：' + plan.goal">
            <li
              v-for="step in planSteps"
              :key="step.index"
              class="pet-side__step"
              :class="'pet-side__step--' + step.status.toLowerCase()"
            >
              <span class="pet-side__step-dot" aria-hidden="true" />
              <span class="pet-side__step-label">{{ step.label }}</span>
              <span class="pet-side__step-state">{{ stepStatusLabel(step.status) }}</span>
            </li>
          </ol>
          <AppButton
            v-if="canCancelPlan"
            size="sm"
            variant="ghost"
            class="pet-side__stop"
            @click="emit('cancelPlan', plan.id)"
          >
            让她停下
          </AppButton>
        </div>
        <p v-if="systemNotice" class="pet-side__system" role="status">
          <span class="pet-side__system-label">系统状态</span>
          <span class="pet-side__system-text">{{ systemNotice }}</span>
        </p>
        <div v-if="greeting" class="pet-side__life-row">
          <span class="pet-side__life-label">她今天说</span>
          <p class="pet-side__life-text">{{ greeting }}</p>
        </div>
        <div v-if="recentLife.length > 0" class="pet-side__life-row">
          <span class="pet-side__life-label">今天的小事</span>
          <ul class="pet-side__life-list">
            <li v-for="event in recentLife" :key="event.id">
              <span class="pet-side__life-time">{{ relativeTime(event.occurredAt) }}</span>
              <span class="pet-side__life-title">{{ event.title }}</span>
            </li>
          </ul>
        </div>
      </section>

      <RouterLink to="/pet" class="pet-side__link">查看宠物档案与记忆 →</RouterLink>
    </template>
  </aside>
</template>

<style scoped>
.pet-side {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  min-height: 0;
}

.pet-side__stage {
  display: grid;
  place-items: center;
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-bg-deep);
  background:
    radial-gradient(circle at 50% 70%, rgba(242, 193, 78, 0.16), transparent 70%),
    var(--pr-bg-deep);
  min-height: 110px;
}

.pet-side__stage :deep(.pet-actor) {
  width: 72px;
}

.pet-side__state {
  padding: var(--pr-space-3);
}

.pet-side__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.pet-side__name {
  font-size: 18px;
}

.pet-side__level {
  padding: 2px 6px;
  border: 1px solid rgba(242, 193, 78, 0.5);
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 12px;
}

.pet-side__species {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.pet-side__exp {
  display: flex;
  justify-content: space-between;
  color: var(--pr-muted-2);
  font-size: 12px;
  font-family: var(--pr-font-display);
}

.pet-side__bars {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
}

.pet-side__bar-head {
  display: flex;
  justify-content: space-between;
  color: var(--pr-muted);
  font-size: 12px;
}

.pet-side__bar {
  height: 8px;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  padding: 1px;
}

.pet-side__bar span {
  display: block;
  height: 100%;
  background: var(--pr-lamp);
  transition: width 240ms steps(6);
}

.pet-side__bar--exp span {
  background: var(--pr-blue);
}
.pet-side__bar--coral span {
  background: var(--pr-coral);
}
.pet-side__bar--blue span {
  background: var(--pr-blue);
}
.pet-side__bar--mint span {
  background: var(--pr-mint);
}

.pet-side__actions {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 4px;
}

.pet-side__actions :deep(.app-button) {
  padding: 7px 4px;
}

.pet-side__ai {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-top: var(--pr-space-2);
  border-top: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 12px;
}

.pet-side__ai-dot {
  width: 8px;
  height: 8px;
  background: var(--pr-coral);
  border: 1px solid rgba(0, 0, 0, 0.4);
}

.pet-side__ai-dot--online {
  background: var(--pr-success);
}

.pet-side__life {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: var(--pr-space-2);
  border-top: 2px dashed var(--pr-line);
  min-width: 0;
}

.pet-side__life-row {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.pet-side__life-label {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.pet-side__life-text {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  color: var(--pr-muted);
  font-size: 12px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

.pet-side__life-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.pet-side__life-list li {
  display: flex;
  align-items: baseline;
  gap: 4px;
  min-width: 0;
}

.pet-side__life-time {
  flex: none;
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 12px;
}

.pet-side__life-title {
  min-width: 0;
  overflow: hidden;
  color: var(--pr-muted);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pet-side__now-text {
  color: var(--pr-text);
}

.pet-side__plan-status {
  color: var(--pr-lamp-soft);
}

.pet-side__steps {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin: 2px 0 0;
  padding: 0;
  list-style: none;
  min-width: 0;
}

.pet-side__step {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  color: var(--pr-muted);
  font-size: 12px;
}

.pet-side__step-dot {
  width: 5px;
  height: 5px;
  flex: none;
  background: var(--pr-muted-2);
}

.pet-side__step--running .pet-side__step-dot {
  background: var(--pr-lamp);
}

.pet-side__step--succeeded .pet-side__step-dot {
  background: var(--pr-mint);
}

.pet-side__step--failed .pet-side__step-dot {
  background: var(--pr-coral);
}

.pet-side__step--cancelled {
  opacity: 0.55;
}

.pet-side__step-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pet-side__step-state {
  margin-left: auto;
  flex: none;
  color: var(--pr-muted-2);
  font-size: 12px;
}

.pet-side__stop {
  align-self: flex-start;
  margin-top: 2px;
}

.pet-side__system {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 6px 8px;
  border: 1px dashed var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font-size: 12px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

.pet-side__system-label {
  color: var(--pr-coral);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.pet-side__link {
  color: var(--pr-mint);
  font-size: 12px;
}
</style>
