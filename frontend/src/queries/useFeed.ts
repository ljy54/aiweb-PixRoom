import { computed } from 'vue'
import { useQuery } from '@tanstack/vue-query'
import { communityApi } from '@/api/community'
import type { PostType } from '@/types/community'
import { queryKeys } from './keys'

export function useFeedQuery(type: () => PostType | 'ALL') {
  const key = computed(() => queryKeys.feed(type()))
  return useQuery({
    queryKey: key,
    queryFn: () => communityApi.feed(type(), null, 20),
  })
}

export function usePostQuery(id: () => number) {
  return useQuery({
    queryKey: computed(() => queryKeys.post(id())),
    queryFn: () => communityApi.post(id()),
  })
}
