import { computed, onMounted, onUnmounted, ref, shallowRef } from 'vue'
import { petApi } from '@/api/pet'
import { worldApi } from '@/api/world'
import type {
  BuildingTemplate,
  Cell,
  ProposalDecision,
  SceneCode,
  WorldActor,
  WorldProposal,
  WorldSnapshot,
} from '@/types/world'

const INTERACTION_RETRY_MS = 10 * 60 * 1000

function phaseOf(serverTime: number): string {
  const hour = new Date(serverTime + 8 * 3600 * 1000).getUTCHours()
  return hour >= 21 || hour < 6 ? 'NIGHT' : hour >= 18 ? 'DUSK' : 'DAY'
}

interface LineCache {
  line: string | null
  at: number
}

export function useWorld(onSnapshot: (snapshot: WorldSnapshot) => void) {
  const snapshot = shallowRef<WorldSnapshot | null>(null)
  const browsing = ref<SceneCode>('HOME')
  const loading = ref(false)
  const busy = ref(false)
  const error = ref('')
  const receivedAt = ref(Date.now())
  const scene = computed(
    () => snapshot.value?.scenes.find((item) => item.code === browsing.value) ?? null,
  )
  let disposed = false
  let polling = false
  let actionError = false
  let timer: ReturnType<typeof setInterval> | undefined
  const lineCache = new Map<number, LineCache>()
  const lineRequests = new Set<number>()

  function apply(value: WorldSnapshot) {
    if (disposed || (snapshot.value && value.version < snapshot.value.version)) return
    snapshot.value = value
    receivedAt.value = Date.now()
    onSnapshot(value)
    void enrichHomeFurniture(value)
  }

  /**
   * HOME 的探索台词仍由现有 interaction-line 接口生成；它只影响浏览器里的气泡，
   * 不回写世界快照，也不改变活动事实。
   */
  async function enrichHomeFurniture(value: WorldSnapshot) {
    const actor = value.actor
    const componentId = actor.targetComponentId
    if (
      actor.scene !== 'HOME' ||
      actor.state !== 'ACTING' ||
      actor.activity !== 'EXPLORE' ||
      !componentId ||
      actor.bubble ||
      lineRequests.has(componentId)
    ) {
      return
    }
    const cached = lineCache.get(componentId)
    if (cached && (cached.line !== null || Date.now() - cached.at < INTERACTION_RETRY_MS)) {
      if (cached.line) patchBubble(actor.startedAt, componentId, cached.line)
      return
    }

    lineRequests.add(componentId)
    try {
      const result = await petApi.interactionLine(componentId, phaseOf(value.serverTime))
      const line = result.line?.trim() || null
      lineCache.set(componentId, { line, at: Date.now() })
      if (line) patchBubble(actor.startedAt, componentId, line)
    } catch {
      // 台词失败不阻塞世界推进；十分钟内不再重试同一组件
      lineCache.set(componentId, { line: null, at: Date.now() })
    } finally {
      lineRequests.delete(componentId)
    }
  }

  function patchBubble(startedAt: number, componentId: number, line: string) {
    const current = snapshot.value
    if (
      !current ||
      current.actor.startedAt !== startedAt ||
      current.actor.targetComponentId !== componentId ||
      current.actor.bubble
    ) {
      return
    }
    const patched: WorldSnapshot = {
      ...current,
      actor: { ...current.actor, bubble: line } as WorldActor,
    }
    snapshot.value = patched
    onSnapshot(patched)
  }

  async function refresh() {
    if (polling || busy.value || disposed) return
    polling = true
    loading.value = !snapshot.value
    try {
      // 世界推进由服务端调度；页面只读快照，不再用 reconcile 推进。
      apply(await worldApi.get())
      if (!actionError) error.value = ''
    } catch (cause) {
      if (!actionError)
        error.value = cause instanceof Error ? cause.message : '世界暂时连不上，稍后再试。'
    } finally {
      loading.value = false
      polling = false
    }
  }
  async function mutate(request: () => Promise<WorldSnapshot>) {
    if (busy.value || disposed) return false
    busy.value = true
    error.value = ''
    actionError = false
    try {
      apply(await request())
      return true
    } catch (cause) {
      actionError = true
      error.value = cause instanceof Error ? cause.message : '这次没有完成，请重试。'
      // Refresh authoritative facts after conflicts; do not retry a consent automatically.
      try {
        apply(await worldApi.get())
      } catch {
        /* keep the last confirmed snapshot */
      }
      return false
    } finally {
      busy.value = false
    }
  }
  function browse(code: SceneCode) {
    browsing.value = code
  }
  async function retry() {
    actionError = false
    error.value = ''
    await refresh()
  }
  const version = () => scene.value?.version ?? 0
  const onVisibility = () => {
    if (document.visibilityState !== 'hidden') void refresh()
  }
  onMounted(() => {
    void refresh()
    timer = setInterval(() => {
      if (document.visibilityState !== 'hidden') void refresh()
    }, 1000)
    document.addEventListener('visibilitychange', onVisibility)
  })
  onUnmounted(() => {
    disposed = true
    clearInterval(timer)
    document.removeEventListener('visibilitychange', onVisibility)
  })
  return {
    snapshot,
    apply,
    browsing,
    scene,
    loading,
    busy,
    error,
    receivedAt,
    browse,
    refresh,
    /** 兼容旧调用名：现在只读 GET /api/world，不再 POST reconcile。 */
    reconcile: refresh,
    retry,
    travel: (code: SceneCode) => mutate(() => worldApi.travel(code)),
    move: (cell: Cell) => mutate(() => worldApi.move(cell)),
    poke: () => mutate(worldApi.poke),
    activity: (type: string, componentId?: number) => mutate(() => worldApi.activity(type, componentId)),
    settings: (enabled: boolean) => mutate(() => worldApi.settings(enabled)),
    addPlacement: (template: string, cell: Cell) =>
      mutate(() => worldApi.addPlacement(template, cell, version())),
    movePlacement: (id: string, cell: Cell) =>
      mutate(() => worldApi.movePlacement(id, cell, version())),
    removePlacement: (id: string) => mutate(() => worldApi.removePlacement(id, version())),
    undo: (id: string) => mutate(() => worldApi.undo(id)),
    restore: (id: string) => mutate(() => worldApi.restore(id)),
    propose: (template: BuildingTemplate) => mutate(() => worldApi.propose(template)),
    relocate: (proposal: WorldProposal, cell: Cell) =>
      mutate(() => worldApi.relocate(proposal.id, cell, proposal.revision)),
    respond: (proposal: WorldProposal, decision: ProposalDecision) =>
      mutate(() => worldApi.respond(proposal.id, decision, proposal.revision)),
  }
}
