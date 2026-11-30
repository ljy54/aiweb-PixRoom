import {hitPriority,resolveInteraction,type InteractionTarget} from './interaction'
export interface InteractionEvent {target:InteractionTarget;resolved:ReturnType<typeof resolveInteraction>;source:'canvas'|'dom';now:number;reducedMotion:boolean}
export class InteractionBus {
 private last=new Map<string,number>()
 constructor(private deliver:(event:InteractionEvent)=>void,private cooldownMs=1500){}
 hitTest(x:number,y:number,targets:InteractionTarget[]){
  if(!Number.isFinite(x)||!Number.isFinite(y))return null
  return targets.filter(t=>x>=t.x&&y>=t.y&&x<t.x+t.width&&y<t.y+t.height)
   .sort((a,b)=>hitPriority(b)-hitPriority(a)||(b.interaction?.priority??0)-(a.interaction?.priority??0))[0]??null
 }
 dispatch(target:InteractionTarget,source:'canvas'|'dom',now:number,reducedMotion=false){
  if(!Number.isFinite(now)||target.interaction?.enabled===false)return false
  if(now-(this.last.get(target.key)??-Infinity)<this.cooldownMs)return false
  this.last.set(target.key,now)
  if(this.last.size>256)for(const [key,time] of this.last)if(now-time>this.cooldownMs)this.last.delete(key)
  this.deliver({target,resolved:resolveInteraction(target),source,now,reducedMotion});return true
 }
 clear(){this.last.clear()}
}
