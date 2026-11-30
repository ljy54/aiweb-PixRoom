import { partPalette } from '@/features/studio/colorSlots'
import {Container,Sprite,Texture,Graphics} from 'pixi.js'
import { partFrame } from '../core/partFrames'
import type {ScenePlacementView} from '../core/types'
import type {PixelData} from '@/types/api'
import {componentParts,partBounds,type ComponentPart} from '../core/parts'
import {partAnimation} from './partAnimation'
export class PlacementRenderer {
 readonly container=new Container()
 private nodes:{part:ComponentPart;sprite:Sprite;x:number;y:number;activeUntil:number;lampLit:boolean|null;frames:Texture[];particles:Graphics|null}[]=[]
 private elapsed=0
 constructor(readonly placement:ScenePlacementView,texture:(pixel:PixelData,rotation:number)=>Texture){
  const rotated=placement.rotation===90||placement.rotation===270
  const width=rotated?placement.pixel.height:placement.pixel.width,height=rotated?placement.pixel.width:placement.pixel.height
  this.container.position.set((placement.x+placement.w/2)*16-width/2,(placement.y+placement.h)*16-height)
  this.container.zIndex=placement.zIndex;this.container.sortableChildren=true
  for(const part of componentParts(placement.pixel,placement.parts)){
   const bounds=partBounds(part,placement.pixel.width,placement.pixel.height,placement.rotation)
   const palette = partPalette(part, placement.colorSlots, placement.paletteOverride)
   const sprite=new Sprite(texture({width:part.width,height:part.height,palette,data:part.data},placement.rotation))
   sprite.position.set(bounds.x,bounds.y);sprite.zIndex=part.z
   const isLamp = placement.lampParts?.includes(part.partKey) ?? false
   const frames=!isLamp&&part.animType==='FRAME'?[0,1,2].map(frame=>texture(partFrame({width:part.width,height:part.height,palette,data:part.data},frame),placement.rotation)):[]
   const particles=!isLamp&&part.animType==='PARTICLE'?new Graphics():null
   this.container.addChild(sprite);if(particles){particles.zIndex=part.z+1;this.container.addChild(particles)}
   this.nodes.push({part,sprite,x:bounds.x,y:bounds.y,activeUntil:0,lampLit:isLamp?true:null,frames,particles})
  }
 }
 get parts(){return this.nodes.length}
 get animatedParts(){return this.nodes.filter(n=>n.lampLit===null&&n.part.animType!=='NONE').length}
 play(partKey:string,clip:string,opts?:{durationMs?:number}){
  const node=this.nodes.find(n=>n.part.partKey===partKey);if(!node)return false
  if (node.lampLit !== null) {
   if (clip !== 'toggle') return false
   node.lampLit = !node.lampLit
   node.sprite.tint = node.lampLit ? 0xffffff : 0x8a8068
   return true
  }
  node.activeUntil=this.elapsed+Math.min(5000,Math.max(100,opts?.durationMs??1500))
  return true
 }
 tick(dt:number,reduced:boolean){this.elapsed+=dt;for(const n of this.nodes){
  if (n.lampLit !== null) continue
  const v=partAnimation(n.part,this.elapsed,reduced)
  const push=!reduced&&n.activeUntil>this.elapsed?Math.sin((n.activeUntil-this.elapsed)/90):0
  n.sprite.position.set(n.x+v.x,n.y+v.y+push);n.sprite.rotation=v.rotation;n.sprite.alpha=v.alpha
  if(n.frames.length)n.sprite.texture=n.frames[v.frame%n.frames.length]!
  if(n.particles){n.particles.clear();if(!reduced)for(let i=0;i<6;i++){const life=((this.elapsed+i*167)%1100)/1100;n.particles.rect(Math.round(n.x+n.part.width/2+Math.sin(i*2+life*3)*3),Math.round(n.y-life*12),i%2+1,i%2+1).fill({color:0xd8e4e8,alpha:(1-life)*.6})}}
 }}
 destroy(){this.container.destroy({children:true})}
}
