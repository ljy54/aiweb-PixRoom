import type { WorldActor, WorldHotspot } from '@/types/world'
import type { Room } from '@/types/room'
import type { InteractionSpec } from './interaction'
import { partBounds } from './parts'

export function interactionClip(clip: string | null | undefined, activity: string): string {
  const aliases: Record<string,string> = {sit_swing:'swing',seat:'sit',touch_water:'swim',watch:'idle',watch_waves:'idle',look_up:'look_up',sleep:'sleep',swim:'swim',read:'sit',rest:'sit',toggle_lamp:'wave'}
  return aliases[clip ?? ''] ?? aliases[activity.toLowerCase()] ?? clip ?? 'idle'
}
/** Client-only render anchor in cells. Actor coordinates and paths remain untouched. */
export function performanceAnchor(actor: WorldActor, spot: WorldHotspot | undefined, room: Pick<Room, 'placements' | 'components'> | null, spec: InteractionSpec | null) {
  if (!spec) return {x:actor.x,y:actor.y}
  const stand = actor.scene === 'HOME' ? actor.path.at(-1) ?? actor : spot ?? actor
  let { x, y } = stand
  if (actor.scene === 'HOME' && actor.activity !== 'LOOK_UP' && actor.targetComponentId && room) {
    const p=room.placements.find(p=>p.componentId===actor.targetComponentId)
    const c=room.components.find(c=>c.id===actor.targetComponentId)
    if(p&&c){
      const rotated=p.rotation===90||p.rotation===270,w=rotated?c.footprintH:c.footprintW,h=rotated?c.footprintW:c.footprintH
      x=p.x+w/2-.5;y=p.y+h-1
      const part=c.parts?.find(part=>part.partKey===(spec.anchor.part??spec.partKey))
      if(part){const b=partBounds(part,c.width,c.height,p.rotation);x+=(b.x+b.width/2-(rotated?c.height:c.width)/2)/16;y+=(-(rotated?c.width:c.height)+b.y+b.height)/16}
      else if(['SEAT','SIT_SWING'].includes(actor.activity))y-=.35
    }
  }
  return {x:x+spec.anchor.dx,y:y+spec.anchor.dy}
}
