import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import { communityApi } from '@/api/community'
import { componentsApi } from '@/api/components'
import { roomApi } from '@/api/room'
import type { PostDetail } from '@/types/community'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'

/** 帖子详情的写操作：收藏、使用组件、复刻房间、删除。 */
export function usePostActions(postId: () => number) {
  const queryClient = useQueryClient()
  const router = useRouter()
  const ui = useUiStore()
  const collectPending = ref(false)
  const usingComponent = ref(false)
  const remixing = ref(false)
  const removing = ref(false)

  async function toggleCollect(detail: PostDetail): Promise<void> {
    if (collectPending.value) return
    collectPending.value = true
    const snapshot = queryClient.getQueryData<PostDetail>(queryKeys.post(detail.id))
    const nextCollected = !detail.collected
    queryClient.setQueryData<PostDetail>(queryKeys.post(detail.id), (old) =>
      old
        ? {
            ...old,
            collected: nextCollected,
            collectCount: Math.max(0, old.collectCount + (nextCollected ? 1 : -1)),
          }
        : old,
    )
    try {
      if (nextCollected) await communityApi.collect(detail.id)
      else await communityApi.uncollect(detail.id)
    } catch (error) {
      if (snapshot) queryClient.setQueryData(queryKeys.post(detail.id), snapshot)
      ui.toast(errorMessage(error), 'error')
    } finally {
      collectPending.value = false
    }
  }

  async function useComponent(componentId: number): Promise<boolean> {
    if (usingComponent.value) return false
    usingComponent.value = true
    try {
      await componentsApi.use(componentId)
      await queryClient.invalidateQueries({ queryKey: queryKeys.inventory })
      ui.toast('已加入我的库存，回房间即可使用', 'success')
      return true
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
      return false
    } finally {
      usingComponent.value = false
    }
  }

  async function remixRoom(roomId: number): Promise<void> {
    if (remixing.value) return
    remixing.value = true
    try {
      const room = await roomApi.remix(roomId)
      queryClient.setQueryData(queryKeys.room, room)
      await queryClient.invalidateQueries({ queryKey: queryKeys.room })
      ui.toast('已复刻到我的房间，去布置看看吧', 'success')
      await router.push('/room')
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
    } finally {
      remixing.value = false
    }
  }

  async function removePost(): Promise<void> {
    if (removing.value) return
    removing.value = true
    try {
      await communityApi.remove(postId())
      await queryClient.invalidateQueries({ queryKey: ['feed'] })
      ui.toast('帖子已删除', 'success')
      await router.push('/explore')
    } catch (error) {
      ui.toast(errorMessage(error), 'error')
    } finally {
      removing.value = false
    }
  }

  return { collectPending, usingComponent, remixing, removing, toggleCollect, useComponent, remixRoom, removePost }
}