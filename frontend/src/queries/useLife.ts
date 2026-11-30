import { useQuery, useQueryClient } from '@tanstack/vue-query'
import { onMounted, onUnmounted } from 'vue'
import type { LifeState } from '@/types/life'
import { lifeApi } from '@/api/life'
import { queryKeys } from './keys'

/**
 * 小鲸的生活状态。房间页、世界页、宠物页共用同一个 queryKey；
 * 每 5 秒轮询；隐藏标签页停止轮询，避免把“最近活跃”窗口无限续期。
 * 页面刷新或切换不会触发模型规划（后端读取不 bump revision）。
 */
export function useLifeStateQuery() {
  const client = useQueryClient()
  let stream: EventSource | null = null
  function connect() {
    stream?.close()
    stream = null
    if (document.hidden || typeof EventSource === 'undefined') return
    stream = new EventSource('/api/pet/life-stream', { withCredentials: true })
    stream.addEventListener('snapshot', event => {
      try { client.setQueryData(queryKeys.lifeState, JSON.parse((event as MessageEvent).data) as LifeState) }
      catch { /* keep last authoritative snapshot; polling remains a fallback */ }
    })
  }
  onMounted(() => { connect(); document.addEventListener('visibilitychange', connect) })
  onUnmounted(() => { stream?.close(); document.removeEventListener('visibilitychange', connect) })
  return useQuery({
    queryKey: queryKeys.lifeState,
    queryFn: lifeApi.getState,
    refetchInterval: 60000,
    refetchIntervalInBackground: false,
    staleTime: 0,
    retry: 1,
  })
}
