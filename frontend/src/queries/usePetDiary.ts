import { useQuery } from '@tanstack/vue-query'
import { petApi } from '@/api/pet'
import { queryKeys } from './keys'

export function usePetDiaryQuery(limit = 30) {
  return useQuery({
    queryKey: [...queryKeys.petDiary, limit] as const,
    queryFn: () => petApi.diary(limit),
  })
}
