import { onUnmounted, ref } from 'vue'
import { useQueryClient } from '@tanstack/vue-query'
import { petApi } from '@/api/pet'
import type { Pet, PetMemory } from '@/types/pet'
import { ApiError } from '@/api/http'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'

export type PetActionId = 'FEED' | 'PET' | 'PLAY'

export const PET_ACTIONS: Array<{ id: PetActionId; label: string; emoji: string; note: string }> = [
  { id: 'FEED', label: '喂食', emoji: '🍖', note: '冷却 30 秒' },
  { id: 'PET', label: '摸头', emoji: '🖐️', note: '冷却 10 秒' },
  { id: 'PLAY', label: '玩耍', emoji: '🎾', note: '冷却 60 秒' },
]

const FALLBACK_COOLDOWN_MS = 5000

/** 宠物互动：使用接口返回的最新状态，处理 429 冷却与重复提交。 */
export function usePetActions() {
  const queryClient = useQueryClient()
  const ui = useUiStore()
  const pendingAction = ref<PetActionId | null>(null)
  const cooldownUntil = ref<Record<PetActionId, number>>({ FEED: 0, PET: 0, PLAY: 0 })
  const now = ref(Date.now())

  const timer = window.setInterval(() => {
    now.value = Date.now()
  }, 1000)

  onUnmounted(() => {
    window.clearInterval(timer)
  })

  function remaining(action: PetActionId): number {
    return Math.max(0, Math.ceil((cooldownUntil.value[action] - now.value) / 1000))
  }

  function isBlocked(action: PetActionId): boolean {
    return pendingAction.value !== null || remaining(action) > 0
  }

  async function act(action: PetActionId): Promise<void> {
    if (isBlocked(action)) return
    pendingAction.value = action
    try {
      const result = await petApi.act(action)
      queryClient.setQueryData<Pet>(queryKeys.pet, result.pet)
      void queryClient.invalidateQueries({ queryKey: queryKeys.petMemories })
      if (result.cooldownUntil) {
        const until = new Date(result.cooldownUntil).getTime()
        if (Number.isFinite(until)) {
          cooldownUntil.value = { ...cooldownUntil.value, [action]: until }
        }
      }
      ui.toast(result.message, 'success')
    } catch (error) {
      if (error instanceof ApiError && error.status === 429) {
        cooldownUntil.value = {
          ...cooldownUntil.value,
          [action]: Date.now() + FALLBACK_COOLDOWN_MS,
        }
        ui.toast(errorMessage(error) + '，稍等几秒再试', 'error')
      } else {
        ui.toast(errorMessage(error), 'error')
      }
    } finally {
      pendingAction.value = null
    }
  }

  return { pendingAction, cooldownUntil, remaining, isBlocked, act }
}

/** 宠物记忆：新增与删除后失效记忆列表。 */
export function usePetMemoryActions() {
  const queryClient = useQueryClient()
  const ui = useUiStore()
  const submitting = ref(false)
  const deletingId = ref<number | null>(null)

  async function addMemory(type: PetMemory['type'], content: string, expiresAt?: string): Promise<boolean> {
    const text = content.trim()
    if (!text || submitting.value) return false
    submitting.value = true
    try {
      await petApi.addMemory({ type, content: text, expiresAt })
      await queryClient.invalidateQueries({ queryKey: queryKeys.petMemories })
      ui.toast('记忆已记下', 'success')
      return true
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
      return false
    } finally {
      submitting.value = false
    }
  }

  async function deleteMemory(id: number): Promise<void> {
    if (deletingId.value !== null) return
    deletingId.value = id
    try {
      await petApi.deleteMemory(id)
      await queryClient.invalidateQueries({ queryKey: queryKeys.petMemories })
      await queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
      ui.toast('记忆已删除', 'success')
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
    } finally {
      deletingId.value = null
    }
  }

  return { submitting, deletingId, addMemory, deleteMemory }
}
