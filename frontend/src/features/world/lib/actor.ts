import type { PetPose } from '@/lib/petPose'
import type { Room } from '@/types/room'
import type { WorldActor, WorldHotspot } from '@/types/world'
import { defaultInteraction } from '@/scene/core/interaction'
import { PetPerformanceController } from '@/scene/core/performance'
import { interactionClip, performanceAnchor } from '@/scene/core/petPerformance'

/** now must be server-aligned: snapshot.serverTime + (Date.now() - snapshotReceivedAt). */
export function worldActorPose(actor: WorldActor, serverTime: number, now: number): PetPose | null {
  if (actor.state === 'TRAVELING' && actor.travelPhase === 'CROSS_SCENE') return null
  const restingState = actor.state === 'ACTING' ? (actor.bubble ? 'TALK' : 'LOOK') : 'IDLE'
  const pose: PetPose = {
    form: actor.form ?? 'WHALE',
    x: actor.x,
    y: actor.y,
    facing: actor.form==='HUMANOID'&&actor.state==='IDLE'?'down':'right',
    state: actor.state === 'SLEEPING' ? 'SLEEP' : restingState,
    // 走路/旅行的过程只展示动作，不把出发提示一直挂在头顶
    bubble: actor.state === 'TRAVELING' ? null : actor.bubble,
  }
  if (actor.state === 'SLEEPING' || actor.path.length < 2) return pose
  const time = Math.max(serverTime, now)
  const duration = Math.max(
    1,
    (actor.pathEndsAt ?? actor.endsAt ?? actor.startedAt) - actor.startedAt,
  )
  const progress = Math.max(0, Math.min(1, (time - actor.startedAt) / duration))
  const position = progress * (actor.path.length - 1)
  const index = Math.min(Math.floor(position), actor.path.length - 2)
  const start = actor.path[index]!
  const end = actor.path[index + 1]!
  const part = position - index
  pose.x = start.x + (end.x - start.x) * part
  pose.y = start.y + (end.y - start.y) * part
  pose.state = progress < 1 ? 'WALK' : restingState
  pose.facing =
    end.x < start.x ? 'left' : end.x > start.x ? 'right' : end.y < start.y ? 'up' : 'down'
  if(pose.form==='HUMANOID'&&pose.state==='IDLE')pose.facing='down'
  return pose
}

export interface ActorPerformanceOptions {
  room?: Pick<Room, 'placements' | 'components'> | null
  hotspots?: WorldHotspot[]
  form?: PetPose['form']
  reducedMotion?: boolean
}

export function worldActorPerformance(actor: WorldActor, serverTime: number, now: number, options: ActorPerformanceOptions = {}) {
  const { room = null, hotspots = [], form = actor.form ?? 'WHALE', reducedMotion = false } = options
  const pose = worldActorPose({ ...actor, form }, serverTime, now)
  if (!pose) return null

  // HOME can also be rendered from life-state, which carries the resolved interaction without the scene hotspots.
  const spot = actor.scene === 'HOME' ? undefined : hotspots.find((item) => item.type === actor.activity)
  const candidate = actor.state === 'ACTING' ? actor.interaction ?? spot?.interaction ?? defaultInteraction(actor.activity) : null
  const spec = candidate?.forms.includes(form) ? candidate : null
  const result = new PetPerformanceController().update({
    now, actorPos: pose, spec, anchor: performanceAnchor(actor, spot, room, spec),
    startedAt: actor.startedAt, approachEndsAt: actor.pathEndsAt ?? actor.startedAt,
    endsAt: actor.endsAt ?? undefined, reducedMotion,
    current: actor.state === 'SLEEPING' ? 'SLEEP' : actor.state === 'TRAVELING' ? 'TRAVEL' : 'IDLE',
  })
  if (result.phase === 'PERFORM' && spec) {
    pose.x = result.target.x
    pose.y = result.target.y
    pose.facing = spec.facing
    pose.clip = interactionClip(spec.actorClip, actor.activity)
    pose.performing = true
    if (actor.activity === 'SLEEP') pose.state = 'SLEEP'
    if (actor.activity === 'SIT_SWING' && !reducedMotion) pose.y += Math.sin((now - actor.startedAt) / 280) * 0.12
    if (actor.activity === 'TOUCH_WATER') {
      pose.facing = form === 'HUMANOID' ? 'right' : 'up'
      pose.bubble = '凉凉的海水。'
    }
    if (actor.activity === 'SEAT' || actor.activity === 'SIT_SWING') pose.bubble = '在这里坐一会儿。'
    if (actor.activity === 'TOGGLE_LAMP') pose.bubble = '灯光暖暖的。'
  }
  return { ...result, pose }
}
