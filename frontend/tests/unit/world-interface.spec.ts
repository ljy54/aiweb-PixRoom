import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {createPinia,setActivePinia} from 'pinia'
import { flushPromises, mount } from '@vue/test-utils'
import PrivateWorld from '@/features/world/PrivateWorld.vue'
import OutdoorStage from '@/features/world/OutdoorStage.vue'
import type { WorldSnapshot } from '@/types/world'

const fixture: WorldSnapshot = {
  serverTime: 1793804400000,
  version: 2,
  actor: {
    scene: 'BEACH',
    x: 4,
    y: 6,
    state: 'ACTING',
    activity: 'WATCH_WAVES',
    activityLabel: '看浪',
    bubble: '海风很轻',
    startedAt: 1793804400000,
    endsAt: 1793804460000,
    nextDecisionAt: 1793804460000,
    path: [],
    travelPhase: null,
    targetScene: null,
  },
  scenes: ['HOME', 'GARDEN', 'BEACH'].map((code) => ({
    code: code as 'HOME' | 'GARDEN' | 'BEACH',
    name: { HOME: '小屋', GARDEN: '花园', BEACH: '海边' }[code]!,
    width: 20,
    height: 14,
    version: 3,
    entry: { x: 1, y: 8 },
    walkable: Array.from({ length: 14 }, () => Array(20).fill(true)),
    placements:
      code === 'GARDEN'
        ? [
            {
              id: 'undone-shell',
              kind: 'DECORATION' as const,
              template: 'shell',
              name: '海边的贝壳',
              x: 3,
              y: 7,
              width: 1,
              height: 1,
              source: 'PET' as const,
              active: false,
              createdAt: 1793804400000,
              sourceEventId: 7,
              takenOver: false,
            },
          ]
        : [],
    hotspots: [{ type: 'REST', name: '歇一会', x: 6, y: 8 }],
    portals: [],
  })),
  proposals: [],
  decorationsEnabled: true,
  events: [],
  offlineNote: null,
}
const wrappers: ReturnType<typeof mount>[] = []
beforeEach(()=>setActivePinia(createPinia()))
afterEach(() => {
  wrappers.forEach((w) => w.unmount())
  wrappers.length = 0
  vi.unstubAllGlobals()
})
function setup(data = fixture) {
  const requests: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      if (!url.startsWith('/api/')) return new Response(null, { status: 404 })
      requests.push(url)
      return new Response(JSON.stringify({ code: 0, data }), { status: 200 })
    }),
  )
  const w = mount(PrivateWorld, { props: { pet: null, homeRoom: null } })
  wrappers.push(w)
  return { w, requests }
}
describe('private world visible interactions', () => {
  it('finding the pet changes the viewed scene without traveling', async () => {
    const { w, requests } = setup()
    await flushPromises()
    const find = w.findAll('button').find((b) => b.text().includes('去找她'))!
    await find.trigger('click')
    await flushPromises()
    expect(w.find('[data-current-scene]').attributes('data-current-scene')).toBe('BEACH')
    expect(w.findAll('.outdoor__pet')).toHaveLength(1)
    expect(requests).toEqual(['/api/world'])
  })
  it('keeps withdrawn pet decorations visible as recoverable objects', async () => {
    const { w } = setup()
    await flushPromises()
    await w.find('[data-scene-tab="GARDEN"]').trigger('click')
    expect(w.text()).toContain('海边的贝壳')
    expect(w.findAll('button').some((b) => b.text() === '恢复')).toBe(true)
    expect(w.findAll('.outdoor__placement')).toHaveLength(0)
  })
  it('shows a retryable server error rather than fabricating an initialized world', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async () =>
          new Response(JSON.stringify({ code: 503, message: '暂时无法连接' }), { status: 503 }),
      ),
    )
    const w = mount(PrivateWorld, { props: { pet: null, homeRoom: null } })
    wrappers.push(w)
    await flushPromises()
    expect(w.text()).toContain('暂时无法连接')
    expect(w.find('[data-current-scene]').exists()).toBe(false)
  })
  it('shows a shell brought back from the shore as a home inventory keepsake', async () => {
    const { w } = setup({ ...fixture, collection: ['shell'] })
    await flushPromises()
    expect(w.text()).toContain('带回的小收藏')
    expect(w.text()).toContain('海边的贝壳')
    expect(w.text()).toContain('小屋库存')
  })
  it('labels different activities on the same furniture separately', async () => {
    const data = structuredClone(fixture)
    data.scenes[0]!.hotspots = [{type:'EXPLORE',name:'书架',x:6,y:8},{type:'READ',name:'书架',x:6,y:8}]
    const {w} = setup(data)
    await flushPromises()
    expect(w.text()).toContain('探索 · 书架')
    expect(w.text()).toContain('阅读 · 书架')
  })
  it('does not request a walk onto nonwalkable outdoor terrain', async () => {
    const data = structuredClone(fixture)
    data.scenes[2]!.walkable[0]![0] = false
    const {w,requests} = setup(data)
    await flushPromises()
    await w.find('[data-scene-tab="BEACH"]').trigger('click')
    w.findComponent(OutdoorStage).vm.$emit('cell',{x:0,y:0})
    await flushPromises()
    expect(requests).toEqual(['/api/world'])
    expect(w.text()).toContain('不是能走的地面')
  })
})
