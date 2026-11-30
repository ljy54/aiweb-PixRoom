import { computed } from 'vue'
import { useQuery } from '@tanstack/vue-query'
import { visionApi } from '@/api/activities'
import { useAuthStore } from '@/stores/auth'
import { queryKeys } from './keys'

export function usePrivatePhotosQuery() {
  const auth = useAuthStore()
  return useQuery({
    queryKey: computed(() => queryKeys.privatePhotos(auth.user?.id)),
    queryFn: visionApi.photos,
    enabled: computed(() => Boolean(auth.user)),
  })
}
