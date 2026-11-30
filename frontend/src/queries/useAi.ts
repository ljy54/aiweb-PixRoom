import { useQuery } from '@tanstack/vue-query'
import { aiApi } from '@/api/ai'
import { queryKeys } from './keys'

export function useAiStatusQuery() {
  return useQuery({
    queryKey: queryKeys.aiStatus,
    queryFn: aiApi.status,
  })
}
