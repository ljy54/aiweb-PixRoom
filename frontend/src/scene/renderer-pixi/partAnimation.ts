import type {ComponentPart} from '../core/parts'
export function partAnimation(part: ComponentPart, elapsed: number, reducedMotion=false) {
 const number=(key:string,fallback:number,min:number,max:number)=>{const n=Number(part.anim?.[key]);return Number.isFinite(n)?Math.max(min,Math.min(max,n)):fallback}
 const period=number('periodMs',1800,100,60000), a=number('amplitude',2,0,8)
 const t=reducedMotion?0:Math.max(0,elapsed)/period*Math.PI*2
 const wave=reducedMotion?0:Math.sin(t)
 return {x:part.animType==='SWAY'?wave*a:0,y:part.animType==='OSCILLATE'?wave*a:0,
 rotation:part.animType==='ROTATE'&&!reducedMotion?t:0,
 alpha:part.animType==='FRAME'?0.8+wave*0.2:part.animType==='PARTICLE'?0.7:1,
 frame:part.animType==='FRAME'&&!reducedMotion?Math.floor(Math.max(0,elapsed)/200)%3:0,
 particleFrame:part.animType==='PARTICLE'&&!reducedMotion?Math.floor(Math.max(0,elapsed)/100)%11:0}
}
