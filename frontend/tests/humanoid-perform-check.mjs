import {chromium,expect} from '@playwright/test'
import assert from 'node:assert/strict'
import {mkdirSync,writeFileSync} from 'node:fs'
import {createTestAccount,api} from './helpers/account.mjs'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
mkdirSync('screenshots/m46',{recursive:true})
const browser=await chromium.launch()
try{
 const context=await browser.newContext({viewport:{width:1440,height:1000},recordVideo:{dir:'screenshots/m46/video',size:{width:960,height:672}}}),page=await context.newPage(),errors=[]
 page.on('pageerror',e=>errors.push(e.message));await createTestAccount(context,BASE,'perform')
 const call=(m,p,d)=>api(context,BASE,m,p,d)
 const templates=await call('GET','/components/templates?pageSize=50'),bed=templates.records.find(c=>c.name.includes('宠物床'))
 assert.ok(bed,'sleep requires a real bed fixture')
 const bedCopy=await call('POST',`/components/${bed.id}/use-template`,{})
 const initialRoom=await call('GET','/room')
 await call('PUT','/room/placements',{version:initialRoom.version,placements:[{componentId:bedCopy.id,x:8,y:11,layer:3,rotation:0,zIndex:0}]})
 await call('POST','/world/reconcile',{});await call('PUT','/pet/autonomy-settings',{enabled:false});await call('PUT','/pet/form',{form:'HUMANOID'})
 await page.goto(BASE+'/room',{waitUntil:'networkidle'});await page.getByRole('button',{name:'我的世界',exact:true}).click()
 async function travel(scene){
  const w=await call('GET','/world');if(w.actor.scene===scene&&w.actor.state==='IDLE')return
  if(w.actor.state!=='TRAVELING')await call('POST','/world/poke',{})
  await call('POST','/world/travel',{scene})
  await expect.poll(async()=>{await page.waitForTimeout(180);const s=await call('POST','/world/reconcile',{});return s.actor.scene===scene&&s.actor.state==='IDLE'},{timeout:20000}).toBe(true)
 }
 async function capturePerformance(clip,file) {
  // Freeze pixels at the same instant as the phase assertion. Waiting for
  // Playwright to scroll a moving stage can outlast the activity itself.
  await page.waitForFunction(clip => {
   const stats=window.__pixroomSceneStats?.()
   const stage=document.querySelector('[data-performance-phase="PERFORM"][data-pet-clip="'+clip+'"]')
   if(!stage || stats?.renderedForm!=='HUMANOID' || stats.petClip!==clip)return false
   if(clip==='swim' && stats.petFacing!=='right')return false
   window.reviewFrame=window.__pixroomSceneCapture().then(blob=>new Promise((resolve,reject)=>{
    if(!blob){reject(new Error('Stage capture failed'));return}
    const reader=new FileReader()
    reader.onload=()=>resolve(reader.result)
    reader.onerror=()=>reject(reader.error)
    reader.readAsDataURL(blob)
   }))
   return true
  },clip,{timeout:8000})
  const url=await page.evaluate(()=>window.reviewFrame)
  writeFileSync(file,Buffer.from(url.split(',')[1],'base64'))
 }
 const results=[]
 for(const [scene,activity,clip] of [['GARDEN','SIT_SWING','swing'],['GARDEN','SEAT','sit'],['BEACH','TOUCH_WATER','swim'],['BEACH','WATCH_WAVES','idle']]){
  await travel(scene);await page.locator(`[data-scene-tab="${scene}"]`).click()
  await call('POST','/world/poke',{});const started=await call('POST','/world/activity',{type:activity})
  await capturePerformance(clip,`screenshots/m46/humanoid-${activity.toLowerCase()}.png`)
  const stage=page.locator('.outdoor--pixi'),spot=started.scenes.find(s=>s.code===scene).hotspots.find(h=>h.type===activity)
  assert.equal(await stage.getAttribute('data-pet-form'),'HUMANOID')
  assert.ok(Math.abs(Number(await stage.getAttribute('data-pet-x'))-(spot.x+started.actor.interaction.anchor.dx))<.01)
  const persisted=await call('GET','/world')
  // The server may settle its approach path during rendering. Both authoritative
  // positions are valid, while the presentation anchor must never be persisted.
  const positions=[started.actor,...started.actor.path.slice(-1)]
  assert.ok(positions.some(p=>p.x===persisted.actor.x&&p.y===persisted.actor.y))
  assert.equal(persisted.actor.state,'ACTING')
  await expect.poll(()=>page.evaluate(()=>window.__pixroomSceneStats?.()?.renderedForm)).toBe('HUMANOID')
  results.push({scene,activity,clip,anchor:{x:spot.x,y:spot.y},state:persisted.actor.state})
  await call('POST','/world/poke',{})
  await page.waitForFunction(()=>window.__pixroomSceneStats?.()?.petClip!=='swing'&&window.__pixroomSceneStats?.()?.petClip!=='swim')
  console.log('PASS human '+activity+' anchor/clip; persisted position unchanged; interrupt restores pose')
 }
 await travel('HOME');await page.locator('[data-scene-tab="HOME"]').click()
 await call('POST','/world/poke',{});const sleeping=await call('POST','/world/activity',{type:'SLEEP'})
 await capturePerformance('sleep','screenshots/m46/humanoid-sleep.png')
 const room=await call('GET','/room'),placement=room.placements.find(p=>p.componentId===sleeping.actor.targetComponentId),component=room.components.find(c=>c.id===sleeping.actor.targetComponentId)
 const width=placement.rotation===90||placement.rotation===270?component.footprintH:component.footprintW
 const sleepStage=page.locator('[data-performance-phase="PERFORM"]')
 assert.ok(Math.abs(Number(await sleepStage.getAttribute('data-pet-x'))-(placement.x+width/2-.5+sleeping.actor.interaction.anchor.dx))<.01)
 const persistedSleep=await call('GET','/world');assert.equal(persistedSleep.actor.x,sleeping.actor.x);assert.equal(persistedSleep.actor.y,sleeping.actor.y)
 await expect.poll(()=>page.evaluate(()=>window.__pixroomSceneStats?.()?.renderedForm)).toBe('HUMANOID')
 results.push({scene:'HOME',activity:'SLEEP',clip:'sleep',state:persistedSleep.actor.state})
 await call('POST','/world/poke',{});console.log('PASS human SLEEP furniture anchor/clip; server position unchanged; interruption')
 await travel('GARDEN');await page.locator('[data-scene-tab="GARDEN"]').click()
 let filteredActivity=''
 const incompatible=/\/api\/world(?:\/reconcile)?(?:\?|$)/
 await page.route(incompatible,async route=>{const response=await route.fetch(),body=await response.json();if(body.data?.actor?.interaction){body.data.actor.interaction.forms=['WHALE'];filteredActivity=body.data.actor.activity}await route.fulfill({response,json:body})})
 await call('POST','/world/activity',{type:'SIT_SWING'})
 await expect.poll(()=>filteredActivity,{timeout:10000}).toBe('SIT_SWING')
 await expect(page.locator('.outdoor--pixi')).toHaveAttribute('data-performance-phase','IDLE')
 await page.unrouteAll({behavior:'wait'});await call('POST','/world/poke',{})
 console.log('PASS incompatible forms fall back to idle without rendering the unsupported performance')
 // Isolated renderer snapshots cover transient clips at phone width without
 // racing a one-shot greeting or changing the account's persisted state.
 await page.setViewportSize({width:390,height:844})
 await page.goto(BASE+'/qa/scene-benchmark.html')
 for (const clip of ['walk','talk','wave']) {
  await page.evaluate(async clip => {
   const { PixiSceneRenderer } = await import('/src/scene/renderer-pixi/PixiSceneRenderer.ts')
   const renderer = new PixiSceneRenderer(), canvas = document.createElement('canvas')
   document.querySelector('.stage-wrap').replaceChildren(canvas)
   window.reviewRenderer = renderer
   const virtual = { width:384,height:256 }
   await renderer.init(canvas,virtual)
   renderer.apply({code:'HOME',virtual,grid:{width:24,height:16},wallStyle:'night',floorStyle:'wood',
    dayPhase:'DAY',placements:[],pet:{x:12,y:11,form:'HUMANOID',state:clip==='walk'?'WALK':'TALK',facing:clip==='walk'?'right':'down',clip}})
  },clip)
  await page.waitForFunction(clip => {
   const stats=window.reviewRenderer.stats
   return stats.backdrop==='HOME' && stats.renderedForm==='HUMANOID' && stats.petClip===clip
  },clip)
  await page.locator('.stage-wrap canvas').screenshot({path:`screenshots/m46/humanoid-${clip}-390.png`})
  await page.evaluate(()=>window.reviewRenderer.destroy())
 }
 writeFileSync('screenshots/m46/humanoid-perform.json',JSON.stringify(results,null,2))
 assert.deepEqual(errors,[]);await context.close()
 console.log('PASS no browser errors; performance video saved')
}finally{await browser.close()}
