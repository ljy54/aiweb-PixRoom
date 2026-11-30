import {chromium} from '@playwright/test'
import {mkdirSync,writeFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
mkdirSync('screenshots/m46',{recursive:true})
const browser=await chromium.launch({channel:'chromium'})
try{
 const page=await browser.newPage({viewport:{width:1920,height:1080}}),errors=[]
 page.on('pageerror',e=>errors.push(e.message));page.on('console',m=>{if(m.text().startsWith('[benchmark]'))console.log(m.text())})
 const gpu=await page.evaluate(()=>{const canvas=document.createElement('canvas'),gl=canvas.getContext('webgl2')??canvas.getContext('webgl'),debug=gl?.getExtension('WEBGL_debug_renderer_info');return debug?gl.getParameter(debug.UNMASKED_RENDERER_WEBGL):'unknown'})
 console.log('GPU '+gpu)
 await page.goto(BASE+'/qa/scene-benchmark.html',{waitUntil:'networkidle'})
 const results=[]
 for(const button of ['run','low']){
  await page.locator('#'+button).click()
  await page.waitForFunction(()=>/完成|失败/.test(document.querySelector('#status').textContent),null,{timeout:90000})
  assert.ok((await page.locator('#status').innerText()).includes('完成'),await page.locator('#status').innerText())
  const result={...JSON.parse(await page.locator('#json').innerText()),gpu,browserChannel:'chromium'};results.push(result)
  writeFileSync('screenshots/m46/benchmark-metrics.json',JSON.stringify(results,null,2))
  console.log(JSON.stringify(result))
  await page.screenshot({path:`screenshots/m46/benchmark-${button}.png`,fullPage:true})
  assert.equal(result.results.length,6)
  for(const row of result.results)assert.ok(row.textureBytes<48*1048576,'texture budget')
 }
 for(const row of results[1].results){const cold=results[0].results.find(r=>r.scene===row.scene&&r.weather===row.weather);assert.equal(row.textureBytes,cold.textureBytes,'stable texture allocation across renderer recreation');assert.ok(row.readyMs<=300,'cached ready budget')}
 for(const run of results)for(const row of run.results){assert.ok(row.fps>=(row.quality==='low'?28.5:55),row.scene+' '+row.weather+' '+row.quality+' '+row.fps+'fps');assert.equal(row.longTasks.length,0,'steady-state long tasks');assert.ok(row.readyMs<=1200,'scene ready budget')}
 assert.deepEqual(errors,[])
 console.log('PASS benchmark measured normal and low tiers across 3 scenes × 2 weather conditions')
}finally{await browser.close()}
