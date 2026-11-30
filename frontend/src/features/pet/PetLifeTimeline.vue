<script setup lang="ts">
import { computed } from 'vue'
import type { PetLifeEvent } from '@/types/pet'
import AppButton from '@/components/ui/AppButton.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'

type TagTone = 'default' | 'lamp' | 'mint' | 'coral' | 'blue' | 'danger'

const props = withDefaults(
  defineProps<{
    events: PetLifeEvent[]
    loading?: boolean
    error?: string | null
    title?: string
  }>(),
  { loading: false, error: null, title: '小鲸的一天' },
)

const emit = defineEmits<{ retry: [] }>()

const EVENT_TYPE_META: Record<string, { label: string; tone: TagTone }> = {
  FEED: { label: '喂食', tone: 'coral' },
  PET: { label: '摸头', tone: 'mint' },
  PLAY: { label: '玩耍', tone: 'blue' },
  LISTEN: { label: '一起听歌', tone: 'lamp' },
  EXPLORE: { label: '探索', tone: 'mint' },
  CHAT: { label: '聊天', tone: 'blue' },
  ROOM_EDIT: { label: '布置', tone: 'lamp' },
  MILESTONE: { label: '第一次', tone: 'lamp' },
  GREETING: { label: '问候', tone: 'lamp' },
  EVENT: { label: '小事', tone: 'default' },
}

const SCENE_LABELS: Record<string, string> = {
  HOME: '小屋',
  GARDEN: '花园',
}

const WEEKDAY_LABELS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

interface LifeDayGroup {
  key: string
  label: string
  weekday: string
  events: PetLifeEvent[]
}

function parseDate(value: string | null | undefined): Date | null {
  if (!value) return null
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? null : date
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

/** 本地日期 key：YYYY-MM-DD（与后端 Asia/Shanghai 的日期语义一致）。 */
function dayKeyOf(date: Date): string {
  return date.getFullYear() + '-' + pad2(date.getMonth() + 1) + '-' + pad2(date.getDate())
}

function timeOf(value: string): string {
  const date = parseDate(value)
  if (!date) return '--:--'
  return pad2(date.getHours()) + ':' + pad2(date.getMinutes())
}

function weekdayOf(key: string): string {
  const date = parseDate(key + 'T00:00:00')
  return date ? (WEEKDAY_LABELS[date.getDay()] ?? '') : ''
}

function dayLabelOf(key: string, todayKey: string, yesterdayKey: string): string {
  if (key === 'unknown') return '时间未知'
  if (key === todayKey) return '今天'
  if (key === yesterdayKey) return '昨天'
  const date = parseDate(key + 'T00:00:00')
  if (!date) return key
  return date.getMonth() + 1 + ' 月 ' + date.getDate() + ' 日'
}

function metaOf(event: PetLifeEvent): { label: string; tone: TagTone } {
  if (event.eventType === 'LISTEN' && event.origin === 'SHARED') return { label: '一起听歌', tone: 'lamp' }
  if (event.eventType === 'READ' && event.origin === 'SHARED') return { label: '一起读书', tone: 'mint' }
  if (event.eventType === 'STARGAZE' && event.origin === 'SHARED') return { label: '一起看星星', tone: 'blue' }
  const known = EVENT_TYPE_META[event.eventType]
  if (known) return known
  return { label: SCENE_LABELS[event.scene] ?? '小事', tone: 'default' }
}

/** 事件类型已经用场景名兜底时不再重复显示场景，避免出现两个「花园」。 */
function sceneOf(event: PetLifeEvent): string | null {
  if (!event.scene || event.scene === 'HOME') return null
  const label = SCENE_LABELS[event.scene] ?? event.scene
  return label === metaOf(event).label ? null : label
}

const groups = computed<LifeDayGroup[]>(() => {
  const buckets = new Map<string, PetLifeEvent[]>()
  for (const event of props.events) {
    const date = parseDate(event.occurredAt)
    const key = date ? dayKeyOf(date) : 'unknown'
    const bucket = buckets.get(key)
    if (bucket) bucket.push(event)
    else buckets.set(key, [event])
  }

  const today = new Date()
  const todayKey = dayKeyOf(today)
  const yesterday = new Date(today.getTime() - 24 * 60 * 60 * 1000)
  const yesterdayKey = dayKeyOf(yesterday)

  const keys = Array.from(buckets.keys()).sort((left, right) => {
    if (left === 'unknown') return 1
    if (right === 'unknown') return -1
    return left < right ? 1 : left > right ? -1 : 0
  })

  return keys.map((key) => {
    const dayEvents = [...(buckets.get(key) ?? [])].sort((left, right) => {
      const leftTime = parseDate(left.occurredAt)?.getTime() ?? 0
      const rightTime = parseDate(right.occurredAt)?.getTime() ?? 0
      if (leftTime !== rightTime) return rightTime - leftTime
      return right.id - left.id
    })
    return {
      key,
      label: dayLabelOf(key, todayKey, yesterdayKey),
      weekday: key === 'unknown' ? '' : weekdayOf(key),
      events: dayEvents,
    }
  })
})
</script>

<template>
  <section class="life-timeline pixel-frame" aria-labelledby="pet-life-title">
    <header class="life-timeline__head">
      <div class="life-timeline__heading">
        <p class="life-timeline__eyebrow">A DAY WITH HER</p>
        <h2 id="pet-life-title" class="life-timeline__title">{{ title }}</h2>
        <p class="life-timeline__sub">她真实经历过的小事，按天回看。</p>
      </div>
      <span v-if="events.length > 0" class="life-timeline__count">{{ events.length }} 条</span>
    </header>

    <AppSpinner v-if="loading" label="正在翻开小鲸的一天" />

    <div v-else-if="error" class="life-timeline__error" role="alert">
      <p class="life-timeline__error-text">{{ error }}</p>
      <AppButton variant="ghost" size="sm" @click="emit('retry')">重试</AppButton>
    </div>

    <AppEmpty
      v-else-if="events.length === 0"
      title="今天还没有小事"
      description="喂喂她、陪她玩，或去房间走走；这里会慢慢长出属于你们的一天。"
    >
      <template #icon><AppIcon name="heart" :size="22" /></template>
    </AppEmpty>

    <div v-else class="life-timeline__days">
      <section
        v-for="group in groups"
        :key="group.key"
        class="life-day"
        :aria-label="group.label + '的小事'"
      >
        <header class="life-day__head">
          <h3 class="life-day__title">{{ group.label }}</h3>
          <span v-if="group.weekday" class="life-day__weekday">{{ group.weekday }}</span>
        </header>
        <ul class="life-day__list">
          <li
            v-for="event in group.events"
            :key="event.id"
            class="life-event"
            :class="{ 'life-event--milestone': event.eventType === 'MILESTONE' }"
          >
            <time class="life-event__time" :datetime="event.occurredAt">{{ timeOf(event.occurredAt) }}</time>
            <div class="life-event__body">
              <div class="life-event__head">
                <AppTag :tone="metaOf(event).tone">{{ metaOf(event).label }}</AppTag>
                <span v-if="sceneOf(event)" class="life-event__scene">{{ sceneOf(event) }}</span>
              </div>
              <h4 class="life-event__title">{{ event.title }}</h4>
              <p v-if="event.detail" class="life-event__detail">{{ event.detail }}</p>
            </div>
          </li>
        </ul>
      </section>
    </div>
  </section>
</template>

<style scoped>
.life-timeline {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
  width: 100%;
  min-width: 0;
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
}

.life-timeline__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
  padding-bottom: var(--pr-space-3);
  border-bottom: 2px solid var(--pr-line);
}

.life-timeline__heading {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  min-width: 0;
}

.life-timeline__eyebrow {
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.24em;
}

.life-timeline__title {
  font-size: 20px;
  color: var(--pr-text);
  overflow-wrap: anywhere;
}

.life-timeline__sub {
  color: var(--pr-muted);
  font-size: 13px;
}

.life-timeline__count {
  flex: none;
  padding: 2px 8px;
  border: 1px solid var(--pr-line);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 12px;
  white-space: nowrap;
}

.life-timeline__error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--pr-space-2);
  padding: var(--pr-space-4);
  border: 2px dashed var(--pr-danger);
}

.life-timeline__error-text {
  color: var(--pr-danger);
  font-size: 14px;
  overflow-wrap: anywhere;
}

/* 按天回看会无限增长：列表内部滚动，页面高度保持稳定。 */
.life-timeline__days {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-5);
  min-width: 0;
  max-height: min(62vh, 620px);
  overflow-y: auto;
  overscroll-behavior: contain;
  padding-right: 4px;
}

.life-day {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  min-width: 0;
}

.life-day__head {
  display: flex;
  align-items: baseline;
  gap: var(--pr-space-2);
}

.life-day__title {
  font-size: 16px;
  color: var(--pr-lamp);
}

.life-day__weekday {
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 12px;
}

.life-day__list {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  min-width: 0;
}

.life-event {
  display: flex;
  align-items: flex-start;
  gap: var(--pr-space-3);
  padding: var(--pr-space-2) var(--pr-space-3);
  border: 1px solid var(--pr-line);
  background: var(--pr-bg);
  border-radius: var(--pr-radius);
  min-width: 0;
}

.life-event--milestone {
  border-color: var(--pr-lamp);
  background: var(--pr-surface-2);
}

.life-event__time {
  flex: none;
  width: 38px;
  padding-top: 2px;
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.04em;
}

.life-event__body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  flex: 1;
  min-width: 0;
}

.life-event__head {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.life-event__scene {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.life-event__title {
  font-size: 15px;
  color: var(--pr-text);
  font-family: var(--pr-font-body);
  font-weight: 400;
  line-height: 1.5;
  overflow-wrap: anywhere;
}

.life-event__detail {
  color: var(--pr-muted);
  font-size: 13px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

@media (max-width: 640px) {
  .life-timeline {
    padding: var(--pr-space-3);
  }

  .life-event {
    gap: var(--pr-space-2);
    padding: var(--pr-space-2);
  }

  .life-event__time {
    width: 34px;
  }
}

@media (max-width: 390px) {
  .life-timeline__head {
    align-items: flex-start;
  }
}
</style>
