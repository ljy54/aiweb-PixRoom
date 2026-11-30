import { PixiSceneRenderer } from '../src/scene/renderer-pixi/PixiSceneRenderer'
import type { SceneSnapshot } from '../src/scene/core/types'
const status=document.querySelector('#status')!,table=document.querySelector('#results')!,json=document.querySelector('#json')!
const buttons=[...document.querySelectorAll<HTMLButtonElement>('button')]
let renderer:PixiSceneRenderer|null=null,url=''
async function run(low=false){
 buttons.forEach(b=>b.disabled=true);table.innerHTML='';json.textContent='';const results=[]
 try{
  history.replaceState(null,'',location.pathname+(low?'?quality=low':'?quality=normal'))
  for(const code of ['HOME','GARDEN','BEACH'])for(const weather of ['CLEAR','RAIN'] as const){
   status.textContent=code+' / '+weather+' 采样中…';renderer?.destroy();renderer=new PixiSceneRenderer()
   const canvas=document.createElement('canvas');document.querySelector('.stage-wrap')!.replaceChildren(canvas)
   const snapshot:SceneSnapshot={code,grid:{width:24,height:16},virtual:{width:384,height:256},wallStyle:'night',floorStyle:'wood',placements:[],pet:{x:12,y:11,state:'IDLE',facing:'down',form:'HUMANOID',bubble:null},dayPhase:'DAY',environment:{serverTime:Date.UTC(2026,10,6,4),phase:'DAY',weather,seed:1,weatherUntil:Date.now()+60000}}
   await renderer.init(canvas,snapshot.virtual);renderer.apply(snapshot)
   const deadline=performance.now()+12000
   while(renderer.stats.backdrop!==code || renderer.stats.renderedForm!=='HUMANOID'){if(performance.now()>deadline)throw new Error(code+' 场景或人形图集加载超时');await new Promise(r=>setTimeout(r,30))}
   await new Promise(r=>setTimeout(r,300))
   const long:number[]=[],observer=new PerformanceObserver(entries=>long.push(...entries.getEntries().map(e=>e.duration)))
   observer.observe({type:'longtask',buffered:false})
   const frames:number[]=[],start=performance.now(),count=renderer.stats.frameCount
   await new Promise<void>(resolve=>{let previous=performance.now();const sample=(now:number)=>{frames.push(now-previous);previous=now;if(frames.length%4===0)renderer?.panCameraBy(Math.sin(frames.length/12)*5,Math.cos(frames.length/12)*2);if(now-start<2000)requestAnimationFrame(sample);else resolve()};requestAnimationFrame(sample)})
   const end=performance.now();observer.disconnect();const sorted=frames.slice(1).sort((a,b)=>a-b)
   const result={scene:code,weather,quality:low?'low':'normal',fps:+((renderer.stats.frameCount-count)*1000/(end-start)).toFixed(1),p95FrameMs:+(sorted[Math.floor(sorted.length*.95)]??0).toFixed(1),longTasks:long,textureBytes:renderer.stats.textureBytes,readyMs:+renderer.stats.readyMs.toFixed(1)}
   results.push(result);console.info('[benchmark]'+JSON.stringify(result))
   const tr=document.createElement('tr');for(const text of [code+' / '+weather,result.fps,result.p95FrameMs,long.length?long.map(n=>n.toFixed(1)).join(','):'无',(result.textureBytes/1048576).toFixed(2),result.readyMs]){const td=document.createElement('td');td.textContent=String(text);tr.appendChild(td)}table.appendChild(tr)
  }
  const output={viewport:{width:innerWidth,height:innerHeight},device:{cpu:navigator.hardwareConcurrency,memory:(navigator as Navigator&{deviceMemory?:number}).deviceMemory,userAgent:navigator.userAgent},reducedMotion:matchMedia('(prefers-reduced-motion: reduce)').matches,results}
  json.textContent=JSON.stringify(output,null,2);status.textContent='验收采样完成';status.className='pass'
  if(url)URL.revokeObjectURL(url);url=URL.createObjectURL(new Blob([JSON.stringify(output,null,2)],{type:'application/json'}));const link=document.querySelector<HTMLAnchorElement>('#download')!;link.href=url;link.hidden=false
 }catch(e){status.textContent='采样失败：'+String(e)}finally{renderer?.destroy();renderer=null;buttons.forEach(b=>b.disabled=false)}
}
document.querySelector('#run')!.addEventListener('click',()=>void run())
document.querySelector('#low')!.addEventListener('click',()=>void run(true))
