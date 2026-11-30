import type { InteractionSpec } from './interaction'
export type PerformancePhase='IDLE'|'APPROACH'|'ALIGN'|'PERFORM'|'EXIT'|'SLEEP'|'TRAVEL'|'TALK'
export interface PerformanceInput {now:number;current?:'IDLE'|'SLEEP'|'TRAVEL'|'TALK';spec:InteractionSpec|null;actorPos:{x:number;y:number};anchor?:{x:number;y:number};startedAt?:number;approachEndsAt?:number;endsAt?:number;reducedMotion:boolean}
/** Projection of server time/state. Never settles an activity or changes persisted position. */
export class PetPerformanceController {
 private phase:PerformancePhase='IDLE'
 update(i:PerformanceInput){
  if(!Number.isFinite(i.now)||!Number.isFinite(i.actorPos.x)||!Number.isFinite(i.actorPos.y))throw new Error('Invalid performance input')
  const anchor=i.anchor??i.actorPos
  if(i.current&&i.current!=='IDLE')this.phase=i.current
  else if(!i.spec?.enabled)this.phase='IDLE'
  else {
   const start=i.startedAt??i.now, approach=i.approachEndsAt??start
   const end=i.endsAt??approach+(typeof i.spec.duration==='number'?i.spec.duration:3000)
   const align=i.reducedMotion?0:120, exit=i.reducedMotion?0:180
   this.phase=i.now<approach?'APPROACH':i.now<approach+align?'ALIGN':i.now<end?'PERFORM':i.now<end+exit?'EXIT':'IDLE'
  }
  return {phase:this.phase,target:this.phase==='PERFORM'||this.phase==='ALIGN'?anchor:i.actorPos,facing:i.spec?.facing??'left',clip:this.phase==='PERFORM'?i.spec?.actorClip:null}
 }
 interrupt(){this.phase='IDLE';return this.phase}
}
