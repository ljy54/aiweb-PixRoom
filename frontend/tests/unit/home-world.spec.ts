import { describe, expect, it } from 'vitest'
import { homePetVisible, homeWorldPose } from '@/lib/worldHome'
import { worldActorPerformance } from '@/features/world/lib/actor'
import { defaultInteraction } from '@/scene/core/interaction'
import type { Room } from '@/types/room'
import type { WorldActor } from '@/types/world'

const actor: WorldActor = {
  scene: 'HOME', x: 3, y: 10, state: 'IDLE', activity: '', activityLabel: '休息',
  bubble: null, startedAt: 1000, endsAt: null, nextDecisionAt: 2000,
  path: [], travelPhase: null, targetScene: null,
}

describe('home and camera share the only real whale', () => {
  it('hides the whale at home after she leaves for the beach', () => {
    const away: WorldActor = { ...actor, scene: 'BEACH' }
    expect(homePetVisible(away)).toBe(false)
    expect(homeWorldPose(away, 1000, 1500)).toBeNull()
  })
  it('keeps sleeping whale visible but removes her during a scene crossing', () => {
    expect(homePetVisible({ ...actor, state: 'SLEEPING' })).toBe(true)
    expect(homePetVisible({ ...actor, state: 'TRAVELING', travelPhase: 'CROSS_SCENE', targetScene: 'GARDEN' })).toBe(false)
  })
  it('uses the server position and sleep state rather than a new local actor', () => {
    const pose = homeWorldPose({ ...actor, state: 'SLEEPING' }, 1000, 5000)
    expect(pose).toMatchObject({ x: 3, y: 10, state: 'SLEEP' })
  })

  it('shows the same furniture anchor in both rooms after the approach ends', () => {
    const room: Pick<Room, 'placements' | 'components'> = {
      placements: [{ id: 9, componentId: 4, x: 8, y: 12, rotation: 90, layer: 3, zIndex: 0 }],
      components: [{
        id: 4, name: '草莓蛋糕', category: 'FURNITURE', width: 16, height: 32,
        pixel: { width: 16, height: 32, palette: [], data: [] },
        author: { id: 1, nickname: '测试', avatarUrl: null }, anchorX: 8, anchorY: 31,
        footprintW: 1, footprintH: 2, layer: 3, tags: ['蛋糕'], visibility: 'PRIVATE',
        status: 'ACTIVE', usageCount: 0, remixOf: null, createdAt: '',
      }],
    }
    const exploring: WorldActor = {
      ...actor, state: 'ACTING', activity: 'EXPLORE', targetComponentId: 4,
      path: [{ x: 3, y: 10 }, { x: 7, y: 12 }], pathEndsAt: 2000, endsAt: 5000,
      interaction: defaultInteraction('EXPLORE'),
    }
    const options = { room, form: 'HUMANOID' as const, reducedMotion: true }
    expect(homeWorldPose(exploring, 1000, 1500, options)).toMatchObject({ x: 5, y: 11, state: 'WALK' })
    const pose = homeWorldPose(exploring, 1000, 2500, options)
    expect(pose).toMatchObject({ x: 8.5, y: 12, facing: 'left', clip: 'explore', performing: true })
    expect(worldActorPerformance(exploring, 1000, 2500, {
      ...options, hotspots: [{ type: 'EXPLORE', name: '另一个摆设', x: 1, y: 11 }],
    })?.pose).toEqual(pose)
    expect(homeWorldPose({ ...exploring, activity: 'LOOK_UP', interaction: defaultInteraction('LOOK_UP') }, 1000, 2500, options))
      .toMatchObject({ x: 7, y: 12, clip: 'look_up', performing: true })
    expect(exploring.x).toBe(3)
  })
})
