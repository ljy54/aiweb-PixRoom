// M3: real browser, client-only feedback plus explicit server capability gate.
import {chromium} from '@playwright/test'
import assert from 'node:assert/strict'
import {mkdirSync} from 'node:fs'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
const shots=new URL('../screenshots/m3-acceptance/',import.meta.url)
mkdirSync(shots,{recursive:true})
const browser=await chromium.launch()
try {
 const context=await browser.newContext({viewport:{width:1440,height:1000}}),page=await context.newPage(),errors=[]
 page.on('pageerror',e=>errors.push(e.message))
 const response=await context.request.post(BASE+'/api/auth/login',{data:{username:'demo',password:'pixroom123'}})
 assert.ok(response.ok(),'login')
 await page.goto(BASE+'/room',{waitUntil:'networkidle'})
 await page.getByRole('button',{name:'我的世界',exact:true}).click()
 for(const [scene,key] of [['GARDEN','swing'],['BEACH','water']]){
  await page.locator('[data-scene-tab="'+scene+'"]').click()
  const button=page.getByTestId('perform-'+key)
  await button.waitFor();await page.waitForTimeout(700)
  const requests=[];const listen=r=>{if(r.method()==='POST'&&/\/api\/(world|pet)\//.test(r.url()))requests.push(r.url())};page.on('request',listen)
  await button.focus();await page.keyboard.press('Enter')
  await page.getByTestId('performance-feedback').waitFor({state:'visible',timeout:1000})
  await page.screenshot({path:new URL(scene.toLowerCase()+'.png',shots).pathname.replace(/^\/(.:)/,'$1'),fullPage:false})
  await page.waitForTimeout(100)
  assert.deepEqual(requests,[],'pure performance must not POST server state')
  page.off('request',listen)
  console.log('PASS '+scene+' keyboard feedback, no state mutation request')
 }
 assert.deepEqual(errors,[]);console.log('PASS no pageerror')
 const world=await context.request.get(BASE+'/api/world').then(r=>r.json()).then(r=>r.data)
 assert.ok(world.scenes.some(s=>s.hotspots.some(h=>h.type==='SIT_SWING'&&h.interaction)), 'Live backend must load M3 before formal interaction lifecycle acceptance')
 console.log('PASS live M3 interaction snapshot')
}finally{await browser.close()}
