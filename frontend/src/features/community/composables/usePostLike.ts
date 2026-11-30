import { ref } from 'vue'
import { useQueryClient } from '@tanstack/vue-query'
import type { InfiniteData } from '@tanstack/vue-query'
import { communityApi } from '@/api/community'
import type { Feed, PostDetail, PostSummary } from '@/types/community'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'

type LikeTarget = Pick<PostSummary, 'id' | 'liked' | 'likeCount'>

/**
 * 点赞乐观更新：先改 Feed 无限列表与帖子详情的缓存，再请求接口；
 * 失败时用快照回滚并 toast。
 */
export function usePostLike() {
  const queryClient = useQueryClient()
  const ui = useUiStore()
  const pending = ref<Set<number>>(new Set())

  function isPending(id: number): boolean {
    return pending.value.has(id)
  }

  function patchCaches(postId: number, liked: boolean, likeCount: number) {
    queryClient.setQueriesData<InfiniteData<Feed, number | null>>({ queryKey: ['feed'] }, (old) => {
      if (!old) return old
      return {
        ...old,
        pages: old.pages.map((page) => ({
          ...page,
          items: page.items.map((item) => (item.id === postId ? { ...item, liked, likeCount } : item)),
        })),
      }
    })
    queryClient.setQueryData<PostDetail>(queryKeys.post(postId), (old) =>
      old ? { ...old, liked, likeCount } : old,
    )
  }

  async function toggleLike(post: LikeTarget): Promise<void> {
    if (pending.value.has(post.id)) return
    const nextLiked = !post.liked
    const nextCount = Math.max(0, post.likeCount + (nextLiked ? 1 : -1))
    const feedSnapshots = queryClient.getQueriesData<InfiniteData<Feed, number | null>>({ queryKey: ['feed'] })
    const postSnapshot = queryClient.getQueryData<PostDetail>(queryKeys.post(post.id))
    pending.value.add(post.id)
    patchCaches(post.id, nextLiked, nextCount)
    try {
      if (nextLiked) await communityApi.like(post.id)
      else await communityApi.unlike(post.id)
    } catch (error) {
      for (const [key, data] of feedSnapshots) {
        if (data) queryClient.setQueryData(key, data)
      }
      if (postSnapshot) queryClient.setQueryData(queryKeys.post(post.id), postSnapshot)
      ui.toast(errorMessage(error), 'error')
    } finally {
      pending.value.delete(post.id)
    }
  }

  return { toggleLike, isPending }
}
