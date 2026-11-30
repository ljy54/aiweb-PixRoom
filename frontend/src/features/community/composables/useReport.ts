import { ref } from 'vue'
import { communityApi } from '@/api/community'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'

export interface ReportPayload {
  targetType: 'POST' | 'COMPONENT' | 'USER'
  targetId: number
  reason: string
  detail?: string
}

export function useReport() {
  const ui = useUiStore()
  const submitting = ref(false)

  async function submit(payload: ReportPayload): Promise<boolean> {
    if (submitting.value) return false
    submitting.value = true
    try {
      await communityApi.report({
        targetType: payload.targetType,
        targetId: payload.targetId,
        reason: payload.reason,
        detail: payload.detail?.trim() ? payload.detail.trim() : undefined,
      })
      ui.toast('举报已提交，管理员会尽快处理', 'success')
      return true
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
      return false
    } finally {
      submitting.value = false
    }
  }

  return { submitting, submit }
}
