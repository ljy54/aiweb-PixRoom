import type { PetFacing } from '@/lib/petPose'
import { ACTIVITIES } from '@/lib/activities'
export interface InteractionSpec {
 type: string; partKey?: string | null; approach: {dx:number;dy:number}
 anchor: {part?:string|null;dx:number;dy:number}; facing: PetFacing; actorClip: string
 propClips: {part:string;clip:string;bindActor:boolean}[]; camera?: {zoom:number;focus:string}|null
 duration: 'ACTIVITY' | number; forms: string[]; priority: number; enabled: boolean
}
export interface InteractionTarget {
 key: string; x: number; y: number; width: number; height: number
 kind: 'part'|'body'|'water'|'floor'|'background'|'pet'; partKey?: string; movable?: boolean
 type?: string; interaction?: InteractionSpec | null
}
export function defaultInteraction(type: string): InteractionSpec | null {
 if(!(type in ACTIVITIES))return null
 return {type,approach:{dx:0,dy:0},anchor:{dx:0,dy:0},facing:'left',actorClip:type.toLowerCase(),propClips:[],duration:'ACTIVITY',forms:['WHALE','HUMANOID'],priority:0,enabled:true}
}
export function hitPriority(t: InteractionTarget): number {return t.kind==='part'&&t.movable?5:t.kind==='pet'?4:t.kind==='body'||t.kind==='part'?3:t.kind==='background'?0:1}
export function resolveInteraction(target: InteractionTarget, partHit?: InteractionTarget | null, snapshot?: {defaults?:Record<string,InteractionSpec>}) {
 const hit=partHit&&hitPriority(partHit)>hitPriority(target)?partHit:target
 const spec=hit.interaction??target.interaction??snapshot?.defaults?.[hit.type??'']??defaultInteraction(hit.type??target.type??'')
 if(!spec?.enabled||![hit.x,hit.y,spec.anchor.dx,spec.anchor.dy].every(Number.isFinite))return null
 return {spec,partKey:hit.partKey??spec.partKey,anchor:{x:target.x+spec.anchor.dx,y:target.y+spec.anchor.dy},facing:spec.facing}
}
