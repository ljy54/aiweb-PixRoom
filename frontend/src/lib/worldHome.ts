import type { WorldActor } from '@/types/world'
import type { PixelComponent } from '@/types/component'
import { worldActorPerformance, type ActorPerformanceOptions } from '@/features/world/lib/actor'

export function homePetVisible(actor: WorldActor | null): boolean {
  return actor === null || (actor.scene === 'HOME' && !(actor.state === 'TRAVELING' && actor.travelPhase === 'CROSS_SCENE'))
}

export function homeWorldPose(actor: WorldActor, serverTime: number, now: number, options?: ActorPerformanceOptions) {
  return homePetVisible(actor) ? worldActorPerformance(actor, serverTime, now, options)?.pose ?? null : null
}

export function homeFurnitureActivity(component: PixelComponent): string {
  if (component.category === 'WALL') return 'LOOK_UP'
  const configured = component.interactions?.[0]?.type
  if (configured) return configured
  const text = [component.name, ...component.tags].join(' ')
  if (/台灯|落地灯|lamp/i.test(text)) return 'TOGGLE_LAMP'
  if (/床|椅|沙发|bed|chair|sofa/i.test(text)) return 'SEAT'
  return 'EXPLORE'
}
