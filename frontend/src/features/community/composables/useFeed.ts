import { computed } from 'vue'
import { useInfiniteQuery } from '@tanstack/vue-query'
import { communityApi } from '@/api/community'
import type { PostType } from '@/types/community'
import { queryKeys } from '@/queries/keys'

const PAGE_SIZE = 20

export function useFeedInfinite(type: () => PostType | 'ALL') {
  const query = useInfiniteQuery({
    queryKey: computed(() => queryKeys.feed(type())),
    queryFn: ({ pageParam }) => communityApi.feed(type(), pageParam, PAGE_SIZE),
    initialPageParam: null as number | null,
    getNextPageParam: (lastPage) =>
      lastPage.hasMore && lastPage.nextCursor !== null ? lastPage.nextCursor : undefined,
  })

  const items = computed(() => query.data.value?.pages.flatMap((page) => page.items) ?? [])

  return {
    items,
    isPending: query.isPending,
    isError: query.isError,
    error: query.error,
    refetch: query.refetch,
    fetchNextPage: query.fetchNextPage,
    hasNextPage: query.hasNextPage,
    isFetchingNextPage: query.isFetchingNextPage,
  }
}
