import { useInfiniteQuery, useQuery } from '@tanstack/vue-query'
import { computed, toValue, type MaybeRefOrGetter } from 'vue'
import { petApi } from '@/api/pet'
import type { PetMemoryFilters } from '@/types/pet'
import { queryKeys } from './keys'

export function usePetQuery() {
  return useQuery({
    queryKey: queryKeys.pet,
    queryFn: petApi.get,
  })
}

export function usePetMemoryPages(filters: MaybeRefOrGetter<PetMemoryFilters>) {
  return useInfiniteQuery({
    queryKey: computed(() => [...queryKeys.petMemories, 'page', toValue(filters)] as const),
    initialPageParam: null as string | null,
    queryFn: ({ queryKey, pageParam }) => petApi.memoryPage(queryKey[3], pageParam),
    getNextPageParam: (page) => page.nextCursor ?? undefined,
    refetchInterval: 60_000,
  })
}

export function usePetMemorySummary() {
  return useQuery({
    queryKey: [...queryKeys.petMemories, 'summary'],
    queryFn: petApi.memorySummary,
    refetchInterval: 60_000,
  })
}

/** 小鲸最近的生活事件（默认 50 条），供宠物页时间线/侧栏使用。 */
export function usePetLifeQuery(limit = 50) {
  return useQuery({
    queryKey: queryKeys.petLife,
    queryFn: () => petApi.life(limit),
  })
}
