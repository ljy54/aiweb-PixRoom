import { useQuery } from '@tanstack/vue-query'
import { componentsApi } from '@/api/components'
import { queryKeys } from './keys'

export function useInventoryQuery() {
  return useQuery({
    queryKey: queryKeys.inventory,
    queryFn: componentsApi.inventory,
  })
}

export function useMyComponentsQuery() {
  return useQuery({
    queryKey: queryKeys.myComponents,
    queryFn: () => componentsApi.mine(1, 50),
  })
}

export function useComponentQuery(id: () => number | null) {
  return useQuery({
    queryKey: ['components', 'detail', id] as const,
    queryFn: () => componentsApi.get(id() as number),
    enabled: () => id() !== null,
  })
}
