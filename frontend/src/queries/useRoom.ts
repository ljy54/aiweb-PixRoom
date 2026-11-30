import { useQuery } from '@tanstack/vue-query'
import { roomApi } from '@/api/room'
import { queryKeys } from './keys'

export function useRoomQuery() {
  return useQuery({
    queryKey: queryKeys.room,
    queryFn: roomApi.get,
  })
}

export function usePublicRoomQuery(id: () => number | null) {
  return useQuery({
    queryKey: ['room', 'public', id] as const,
    queryFn: () => roomApi.getPublic(id() as number),
    enabled: () => id() !== null,
  })
}
