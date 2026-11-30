import {chromium,expect} from '@playwright/test'
import assert from 'node:assert/strict'
import {mkdirSync,writeFileSync} from 'node:fs'
import {createTestAccount,api} from './helpers/account.mjs'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
mkdirSync('screenshots/m46',{recursive:true})
const browser=await chromium.launch({channel:'chromium'})
try{
 const context=await browser.newContext({viewport:{width:1920,height:1080}}),page=await context.newPage(),errors=[]
 page.on('pageerror',e=>{errors.push(e.message);console.log('BROWSER ERROR '+e.stack)});await createTestAccount(context,BASE,'quality')
 await api(context,BASE,'POST','/world/reconcile',{});await api(context,BASE,'PUT','/pet/autonomy-settings',{enabled:false})
 await page.goto(BASE+'/room',{waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__pixroomSceneStats?.()?.backdrop==='HOME')
 const first=await page.evaluate(()=>window.__pixroomSceneStats())
 await page.getByRole('button',{name:'预览房间',exact:true}).click()
 await page.getByRole('button',{name:'放大相机',exact:true}).click()
 const camera=await page.evaluate(()=>window.__pixroomSceneStats().camera)
 await page.reload({waitUntil:'domcontentloaded'});await page.waitForFunction(()=>window.__pixroomSceneStats?.()?.backdrop==='HOME')
 await page.getByRole('button',{name:'预览房间',exact:true}).click()
 assert.deepEqual(await page.evaluate(()=>window.__pixroomSceneStats().camera),camera)
 await page.getByRole('button',{name:'重置相机',exact:true}).click()
 assert.deepEqual(await page.evaluate(()=>window.__pixroomSceneStats().camera),{x:32,y:16,zoom:3})
 const stage=page.locator('.room-stage-pixi');await stage.focus();await page.keyboard.press('ArrowRight')
 await expect(stage.locator('.keyboard-cell')).toBeVisible()
 await Promise.all([page.waitForRequest(r=>r.url().endsWith('/api/world/move')&&r.method()==='POST'),page.keyboard.press('Enter')])
 await api(context,BASE,'POST','/world/poke',{})
 const focus=await stage.evaluate(e=>({outline:getComputedStyle(e).outlineStyle,label:e.getAttribute('aria-description')}))
 assert.ok(focus.label.includes('方向键'))
 const paused=await page.evaluate(async()=>{Object.defineProperty(document,'hidden',{configurable:true,get:()=>true});document.dispatchEvent(new Event('visibilitychange'));const before=window.__pixroomSceneStats().frameCount;await new Promise(r=>setTimeout(r,180));const after=window.__pixroomSceneStats().frameCount;delete document.hidden;document.dispatchEvent(new Event('visibilitychange'));await new Promise(r=>setTimeout(r,100));return {before,after,resumed:window.__pixroomSceneStats().frameCount}})
 assert.equal(paused.before,paused.after);assert.ok(paused.resumed>paused.after)
 console.log('PASS visibility pause/resume handler; shared app ticker')
 console.log('PASS camera persists per scene, reset and keyboard controls available')
 await page.getByRole('button',{name:'我的世界',exact:true}).click()
 const metrics=[]
 for(const scene of ['HOME','GARDEN','BEACH']){
  await page.locator(`[data-scene-tab="${scene}"]`).click();await page.waitForFunction(code=>window.__pixroomSceneStats?.()?.backdrop===code,scene)
  const sample=await page.evaluate(async()=>{
   const long=[];const observer=new PerformanceObserver(entries=>long.push(...entries.getEntries().map(e=>e.duration)));observer.observe({type:'longtask',buffered:false})
   const times=[];await new Promise(resolve=>{let previous=performance.now();const step=now=>{times.push(now-previous);previous=now;if(times.length<90)requestAnimationFrame(step);else resolve()};requestAnimationFrame(step)})
   observer.disconnect();const sorted=times.slice(1).sort((a,b)=>a-b),median=sorted[Math.floor(sorted.length/2)]
   return {fps:1000/median,p95FrameMs:sorted[Math.floor(sorted.length*.95)],longTasks:long,stats:window.__pixroomSceneStats()}
  })
  metrics.push({scene,...sample});writeFileSync('screenshots/m46/quality-partial.json',JSON.stringify(metrics,null,2));console.log('SAMPLE '+scene+' '+sample.fps.toFixed(1)+'fps')
  assert.ok(sample.stats.textureBytes<48*1024*1024)
 }
 const swing=page.getByTestId('perform-water')
 await swing.evaluate(button=>{window.__feedbackClickAt=0;button.addEventListener('click',()=>window.__feedbackClickAt=performance.now(),{once:true,capture:true});new MutationObserver((_,o)=>{if(document.querySelector('[data-testid="performance-feedback"]')){requestAnimationFrame(()=>requestAnimationFrame(()=>window.__feedbackMs=performance.now()-window.__feedbackClickAt));o.disconnect()}}).observe(button.parentElement,{childList:true,subtree:true})})
 await swing.focus();await page.keyboard.press('Enter');await page.waitForFunction(()=>typeof window.__feedbackMs==='number')
 const feedback=await page.evaluate(()=>window.__feedbackMs);assert.ok(feedback<100,'first feedback frame must stay below CI tolerance 100ms')
 console.log('PASS frame/texture samples; click-to-frame '+feedback.toFixed(1)+'ms')
 for(const width of [390,768]){
  await page.setViewportSize({width,height:900})
  for(const route of ['/room','/pet','/explore','/studio']){
   await page.goto(BASE+route,{waitUntil:'domcontentloaded'});await page.locator(({'/room':'.room-stage-pixi','/pet':'.pet-card','/explore':'.template-library','/studio':'.pixel-canvas'})[route]).waitFor();await page.evaluate(()=>document.fonts.ready);const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth)
   assert.equal(overflow,false,route+' horizontal overflow at '+width);await page.screenshot({path:`screenshots/m46/${route.slice(1)}-${width}.png`})
  }
  await page.goto(BASE+'/room',{waitUntil:'domcontentloaded'});await page.getByRole('button',{name:'小鲸日常',exact:true}).click()
  await expect(page.getByRole('dialog',{name:'小鲸的日常'})).toBeVisible();await page.getByRole('button',{name:'关闭面板',exact:true}).click()
  await page.getByRole('button',{name:'我的世界',exact:true}).click();await page.locator('.world-sidebar-toggle').click()
  await expect(page.getByRole('dialog',{name:'小鲸与世界概览'})).toBeVisible();await page.getByRole('button',{name:'关闭面板',exact:true}).click()
  console.log('PASS '+width+'px layouts and both mobile drawers')
 }
 await page.setViewportSize({width:1440,height:1000});await page.emulateMedia({reducedMotion:'reduce'})
 await page.goto(BASE+'/room?quality=low',{waitUntil:'domcontentloaded'});await page.getByRole('button',{name:'我的世界',exact:true}).click();await page.locator('[data-scene-tab="GARDEN"]').click()
 const reduced=[]
 for(const scene of ['HOME','GARDEN','BEACH']){
  await page.locator(`[data-scene-tab="${scene}"]`).click()
  await page.waitForFunction(code=>window.__pixroomSceneStats?.()?.reducedMotion===true&&window.__pixroomSceneStats?.()?.backdrop===code,scene)
  const sample=await page.evaluate(()=>({stats:window.__pixroomSceneStats(),animations:[...document.querySelectorAll('*')].filter(e=>e.getBoundingClientRect().width>0&&getComputedStyle(e).animationName!=='none').length}))
  assert.equal(sample.animations,0);assert.equal(sample.stats.fpsLimit,30);reduced.push({scene,...sample});await page.screenshot({path:`screenshots/m46/reduced-motion-low-${scene.toLowerCase()}.png`})
 }
 await page.goto(BASE+'/room?renderer=static',{waitUntil:'domcontentloaded'});await expect(page.locator('[data-scene-renderer="static"]:visible')).toBeVisible()
 assert.ok(await page.locator('.scene-surface:visible .scene-surface__static img').evaluate(i=>i.complete&&i.naturalWidth>0));await page.screenshot({path:'screenshots/m46/static-fallback.png'})
 await page.getByRole('button',{name:'我的世界',exact:true}).click()
 for(const scene of ['HOME','GARDEN','BEACH']){
  await page.locator(`[data-scene-tab="${scene}"]`).click();await expect(page.locator('[data-scene-renderer="static"]:visible')).toBeVisible()
  await expect.poll(()=>page.locator('.scene-surface:visible .scene-surface__static img').evaluate(i=>i.complete&&i.naturalWidth>0)).toBe(true)
  await page.screenshot({path:`screenshots/m46/static-${scene.toLowerCase()}.png`})
 }
 await page.addInitScript(()=>{const original=HTMLCanvasElement.prototype.getContext;HTMLCanvasElement.prototype.getContext=function(type,...args){return /webgl/.test(type)?null:original.call(this,type,...args)}})
 await page.goto(BASE+'/room',{waitUntil:'domcontentloaded'});await expect(page.locator('[data-scene-renderer="static"]:visible')).toBeVisible();console.log('PASS automatic fallback when WebGL context is unavailable')
 assert.deepEqual(errors,[])
 writeFileSync('screenshots/m46/quality-metrics.json',JSON.stringify({first,metrics,feedbackMs:feedback,reduced},null,2))
 console.log('PASS reduced motion, low quality, static fallback; no browser errors')
 for(const sample of metrics)assert.ok(sample.fps>=29,'30fps fallback budget: '+sample.scene+' '+sample.fps)
}finally{await browser.close()}
