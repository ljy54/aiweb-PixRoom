import { describe, expect, it } from 'vitest'
import { worldActorPose } from '@/features/world/lib/actor'
import type { WorldActor } from '@/types/world'

const actor: WorldActor = {
  scene: 'GARDEN',
  x: 0,
  y: 1,
  state: 'TRAVELING',
  activity: 'TRAVEL',
  activityLabel: '去海边',
  bubble: '走吧',
  startedAt: 1000,
  endsAt: 3000,
  nextDecisionAt: 3000,
  path: [
    { x: 0, y: 1 },
    { x: 1, y: 1 },
    { x: 1, y: 2 },
  ],
  travelPhase: 'APPROACH_EXIT',
  targetScene: 'BEACH',
}
describe('server world actor performance', () => {
  it('interpolates saved path segments using server time, without mutating facts', () => {
    expect(worldActorPose(actor, 1000, 1500)).toMatchObject({
      x: 0.5,
      y: 1,
      state: 'WALK',
      facing: 'right',
      bubble: null,
    })
    expect(worldActorPose(actor, 1000, 2500)).toMatchObject({ x: 1, y: 1.5, facing: 'down' })
    expect(actor.x).toBe(0)
  })
  it('clamps to last path point after completion and hides cross-scene actor', () => {
    expect(worldActorPose(actor, 1000, 9000)).toMatchObject({ x: 1, y: 2, state: 'IDLE' })
    expect(worldActorPose({ ...actor, travelPhase: 'CROSS_SCENE' }, 1000, 1500)).toBeNull()
  })
  it('preserves sleeping and bubble without inventing movement', () => {
    expect(
      worldActorPose({ ...actor, state: 'SLEEPING', path: [], travelPhase: null }, 1000, 2000),
    ).toMatchObject({ x: 0, y: 1, state: 'SLEEP', bubble: '走吧' })
  })
  it('finishes the approach at pathEndsAt while the saved activity continues', () => {
    expect(
      worldActorPose(
        {
          ...actor,
          state: 'ACTING',
          activity: 'READ',
          travelPhase: null,
          pathEndsAt: 2000,
          endsAt: 8000,
          bubble: null,
        },
        1000,
        2500,
      ),
    ).toMatchObject({ x: 1, y: 2, state: 'LOOK' })
    expect(
      worldActorPose(
        { ...actor, state: 'ACTING', travelPhase: null, pathEndsAt: 2000, endsAt: 8000 },
        1000,
        2500,
      ),
    ).toMatchObject({ x: 1, y: 2, state: 'TALK' })
  })
})
