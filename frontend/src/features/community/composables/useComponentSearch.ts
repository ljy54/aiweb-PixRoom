import { computed } from 'vue'
import { useQuery } from '@tanstack/vue-query'
import { componentsApi } from '@/api/components'
import { queryKeys } from '@/queries/keys'

const PAGE_SIZE = 20

export function useComponentSearch(q: () => string, page: () => number) {
  const query = useQuery({
    queryKey: computed(() => queryKeys.components({ scope: 'search', q: q(), page: page() })),
    queryFn: () => componentsApi.list({ q: q(), page: page(), pageSize: PAGE_SIZE, sort: 'popular' }),
    enabled: computed(() => q().trim().length > 0),
  })

  const records = computed(() => query.data.value?.records ?? [])
  const total = computed(() => query.data.value?.total ?? 0)

  return {
    records,
    total,
    pageSize: PAGE_SIZE,
    isPending: query.isPending,
    isFetching: query.isFetching,
    isError: query.isError,
    error: query.error,
    refetch: query.refetch,
  }
}