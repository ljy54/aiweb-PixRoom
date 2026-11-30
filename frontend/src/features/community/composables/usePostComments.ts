import { computed, ref } from 'vue'
import { useQuery, useQueryClient } from '@tanstack/vue-query'
import { communityApi } from '@/api/community'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'

export function usePostComments(postId: () => number) {
  const queryClient = useQueryClient()
  const ui = useUiStore()
  const submitting = ref(false)

  const query = useQuery({
    queryKey: computed(() => ['post', postId(), 'comments'] as const),
    queryFn: () => communityApi.comments(postId()),
  })

  const comments = computed(() => query.data.value ?? [])

  async function submit(content: string): Promise<boolean> {
    const text = content.trim()
    if (!text || submitting.value) return false
    submitting.value = true
    try {
      await communityApi.comment(postId(), text)
      await queryClient.invalidateQueries({ queryKey: ['post', postId()] })
      ui.toast('评论已发布', 'success')
      return true
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
      return false
    } finally {
      submitting.value = false
    }
  }

  return {
    comments,
    isPending: query.isPending,
    isError: query.isError,
    error: query.error,
    refetch: query.refetch,
    submitting,
    submit,
  }
}
