import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { defineComponent } from 'vue'
import { useWorld } from '@/features/world/useWorld'
import type { WorldSnapshot } from '@/types/world'
const fixture: WorldSnapshot = {
  serverTime: 1000,
  version: 1,
  actor: {
    scene: 'HOME',
    x: 5,
    y: 10,
    state: 'IDLE',
    activity: 'REST',
    activityLabel: '歇一会',
    bubble: null,
    startedAt: 1000,
    endsAt: null,
    nextDecisionAt: 2000,
    path: [],
    travelPhase: null,
    targetScene: null,
  },
  scenes: ['HOME', 'GARDEN', 'BEACH'].map((code) => ({
    code: code as 'HOME' | 'GARDEN' | 'BEACH',
    name: code,
    width: 20,
    height: 14,
    version: 4,
    entry: { x: 1, y: 8 },
    walkable: Array.from({ length: 14 }, () => Array(20).fill(true)),
    placements: [],
    hotspots: [],
    portals: [],
  })),
  proposals: [
    {
      id: 'p/1',
      template: 'reading_pavilion',
      name: '阅读亭',
      scene: 'GARDEN',
      x: 4,
      y: 4,
      width: 3,
      height: 3,
      revision: 7,
      status: 'PENDING',
      reason: '喜欢阅读',
      benefit: '一起读书',
      createdAt: 1000,
      availableAt: 1000,
      completedPlacementId: null,
    },
  ],
  decorationsEnabled: true,
  events: [],
  offlineNote: null,
}
const wrappers: ReturnType<typeof mount>[] = []
afterEach(() => {
  wrappers.forEach((w) => w.unmount())
  wrappers.length = 0
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})
function setup(data=fixture) {
  const requests: { url: string; body: unknown }[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init: RequestInit) => {
      requests.push({ url, body: JSON.parse((init.body as string) || '{}') })
      return new Response(JSON.stringify({ code: 0, data: structuredClone(url.endsWith('/interaction-line')?{line:'这排书闻起来很安心。',source:'OFFLINE'}:data) }), {
        status: 200,
      })
    }),
  )
  let world!: ReturnType<typeof useWorld>
  const wrapper = mount(
    defineComponent({
      setup() {
        world = useWorld(() => {})
        return () => null
      },
    }),
  )
  wrappers.push(wrapper)
  return { world, requests }
}
describe('world state and mutations', () => {
  it('performs HOME furniture exploration lines outside world calls and reuses the id cache',async()=>{
    const {world,requests}=setup({...fixture,actor:{...fixture.actor,state:'ACTING',activity:'EXPLORE',targetComponentId:42}})
    await flushPromises()
    expect(world.snapshot.value?.actor.bubble).toBe('这排书闻起来很安心。')
    await world.refresh();await flushPromises()
    expect(requests.filter(r=>r.url.endsWith('/interaction-line'))).toEqual([{url:'/api/pet/interaction-line',body:{componentId:42,phase:'DAY'}}])
    expect(world.snapshot.value?.actor.bubble).toBe('这排书闻起来很安心。')
  })
  it('does not request an AI furniture line for reading',async()=>{
    const {requests}=setup({...fixture,actor:{...fixture.actor,state:'ACTING',activity:'READ',targetComponentId:42}})
    await flushPromises()
    expect(requests.some(r=>r.url.endsWith('/interaction-line'))).toBe(false)
  })
  it('does not apply a delayed furniture line to a newer saved activity',async()=>{
    const {world}=setup();await flushPromises()
    let reply!: (response: Response)=>void
    let modelCalls=0
    let data:WorldSnapshot={...fixture,version:2,actor:{...fixture.actor,state:'ACTING',activity:'EXPLORE',targetComponentId:42}}
    vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
      if(url.endsWith('/interaction-line')) {modelCalls++;return new Promise<Response>(resolve=>{reply=resolve})}
      return new Response(JSON.stringify({code:0,data}),{status:200})
    }))
    await world.refresh();await world.refresh()
    expect(modelCalls).toBe(1)
    data={...data,version:3,actor:{...data.actor,startedAt:3000,bubble:'新的活动'}}
    await world.refresh()
    reply(new Response(JSON.stringify({code:0,data:{line:'上一段活动的台词',source:'AI'}}),{status:200}));await flushPromises()
    expect(world.snapshot.value?.actor.bubble).toBe('新的活动')
  })
  it('waits ten minutes after furniture-line failure before retrying and keeps world usable',async()=>{
    const {world}=setup();await flushPromises()
    let clientTime=1000
    vi.spyOn(Date,'now').mockImplementation(()=>clientTime)
    let modelCalls=0
    const data={...fixture,version:2,actor:{...fixture.actor,state:'ACTING',activity:'EXPLORE',targetComponentId:42}}
    vi.stubGlobal('fetch',vi.fn(async(url:string)=>{
      if(url.endsWith('/interaction-line')){modelCalls++;return new Response(JSON.stringify({code:503,message:'offline'}),{status:503})}
      return new Response(JSON.stringify({code:0,data}),{status:200})
    }))
    await world.refresh();await flushPromises();await world.refresh();await flushPromises()
    expect(modelCalls).toBe(1);expect(world.error.value).toBe('')
    clientTime=601001
    await world.refresh();await flushPromises()
    expect(modelCalls).toBe(2)
  })
  it('browses independently from actual pet scene and keeps that choice on refreshed snapshots', async () => {
    const { world, requests } = setup()
    await flushPromises()
    world.browse('BEACH')
    await world.refresh()
    expect(world.browsing.value).toBe('BEACH')
    expect(world.snapshot.value?.actor.scene).toBe('HOME')
    expect(requests.filter((r) => r.url.includes('/travel'))).toHaveLength(0)
  })
  it('submits the exact viewed proposal revision and replaces snapshot with the response', async () => {
    const { world, requests } = setup()
    await flushPromises()
    await world.respond(fixture.proposals[0]!, 'ACCEPT')
    expect(requests.at(-1)).toEqual({
      url: '/api/world/proposals/p%2F1/respond',
      body: { decision: 'ACCEPT', revision: 7 },
    })
    expect(world.snapshot.value?.version).toBe(1)
  })
  it('undo targets one stable decoration id without sending a scene replacement', async () => {
    const { world, requests } = setup()
    await flushPromises()
    await world.undo('d/2')
    expect(requests.at(-1)).toEqual({ url: '/api/world/decorations/d%2F2/undo', body: {} })
  })
  it('relocates with the latest viewed revision and placement move uses scene version', async () => {
    const { world, requests } = setup()
    await flushPromises()
    await world.relocate(fixture.proposals[0]!, { x: 9, y: 6 })
    expect(requests.at(-1)?.body).toEqual({ x: 9, y: 6, revision: 7 })
    world.browse('GARDEN')
    await world.movePlacement('d2', { x: 2, y: 3 })
    expect(requests.at(-1)).toEqual({
      url: '/api/world/placements/d2/move',
      body: { x: 2, y: 3, version: 4 },
    })
  })
  it('keeps a rejected consent explanation visible when background reconciliation succeeds', async () => {
    const { world } = setup()
    await flushPromises()
    vi.stubGlobal(
      'fetch',
      vi.fn(
        async (url: string) =>
          new Response(
            JSON.stringify(
              url.endsWith('/respond')
                ? { code: 409, message: '这个位置已经改变，请重新看一下。' }
                : { code: 0, data: fixture },
            ),
            { status: url.endsWith('/respond') ? 409 : 200 },
          ),
      ),
    )
    expect(await world.respond(fixture.proposals[0]!, 'ACCEPT')).toBe(false)
    await world.refresh()
    expect(world.error.value).toContain('这个位置已经改变')
  })
  it('lets an explicit refresh clear a previous action failure', async () => {
    const {world} = setup()
    await flushPromises()
    vi.stubGlobal('fetch',vi.fn(async(url:string)=>new Response(JSON.stringify(url.endsWith('/respond')?{code:409,message:'方案已更新'}:{code:0,data:fixture}),{status:url.endsWith('/respond')?409:200})))
    await world.respond(fixture.proposals[0]!,'ACCEPT')
    await world.retry()
    expect(world.error.value).toBe('')
  })
})
