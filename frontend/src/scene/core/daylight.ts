/** Shanghai local hour -> continuous lighting keyframes, including midnight wrap. */
export type LightMode='day'|'dusk'|'night'|'rain'
export function daylightBlend(hour:number):{from:LightMode;to:LightMode;t:number}{
 const h=Number.isFinite(hour)?((hour%24)+24)%24:12
 const keys:[number,LightMode][]=[[0,'night'],[5,'night'],[7,'day'],[17,'day'],[19,'dusk'],[21,'night'],[24,'night']]
 for(let i=1;i<keys.length;i++){const [end,to]=keys[i]!,[start,from]=keys[i-1]!;if(h<=end)return {from,to,t:(h-start)/(end-start)}}
 return {from:'night',to:'night',t:0}
}
export function mixColor(a:string,b:string,t:number):string{
 const x=parseInt(a.replace('#',''),16)||0,y=parseInt(b.replace('#',''),16)||0,k=Math.min(1,Math.max(0,t))
 return '#'+[16,8,0].map(s=>Math.round(((x>>s)&255)*(1-k)+((y>>s)&255)*k).toString(16).padStart(2,'0')).join('')
}
export function mixStyle(a:{color:string;alpha:number},b:{color:string;alpha:number},t:number){return {color:mixColor(a.color,b.color,t),alpha:a.alpha+(b.alpha-a.alpha)*t}}
