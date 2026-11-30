import { computed, onMounted, onUnmounted, ref } from 'vue'
import {
  DAY_PHASE_STORAGE_KEY,
  PHASE_LABELS,
  PHASE_REFRESH_MS,
  formatClock,
  normalizeOverride,
  persistOverride,
  readStoredOverride,
  resolvePhase,
} from '@/lib/dayPhase'
import type { DayPhase, DayPhaseOverride } from '@/lib/dayPhase'

export interface UseDayPhaseOptions {
  storageKey?: string
  refreshMs?: number
}

/**
 * 当前时段 / 时钟 / 用户覆盖（AUTO/DAY/DUSK/NIGHT）。
 * 每 30s 刷新一次，覆盖值持久化到 localStorage。
 */
export function useDayPhase(options: UseDayPhaseOptions = {}) {
  const storageKey = options.storageKey ?? DAY_PHASE_STORAGE_KEY
  const refreshMs = Math.max(1000, options.refreshMs ?? PHASE_REFRESH_MS)
  const override = ref<DayPhaseOverride>(readStoredOverride(storageKey))
  const now = ref(new Date())

  const phase = computed<DayPhase>(() => resolvePhase(override.value, now.value))
  const label = computed(() => PHASE_LABELS[phase.value])
  const clock = computed(() => formatClock(now.value))
  const isAuto = computed(() => override.value === 'AUTO')

  let timer: number | null = null

  function refresh() {
    now.value = new Date()
  }

  function setOverride(value: DayPhaseOverride) {
    override.value = normalizeOverride(value)
    persistOverride(override.value, storageKey)
    refresh()
  }

  onMounted(() => {
    refresh()
    timer = window.setInterval(refresh, refreshMs)
  })

  onUnmounted(() => {
    if (timer !== null) {
      window.clearInterval(timer)
      timer = null
    }
  })

  return { phase, label, clock, override, isAuto, setOverride, refresh }
}
