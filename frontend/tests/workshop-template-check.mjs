import {chromium,expect} from '@playwright/test'
import assert from 'node:assert/strict'
import {mkdirSync} from 'node:fs'
import {createTestAccount,api} from './helpers/account.mjs'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
mkdirSync('screenshots/m46',{recursive:true})
const browser=await chromium.launch()
try{
 const context=await browser.newContext({viewport:{width:1440,height:1000}}),page=await context.newPage(),errors=[]
 page.on('pageerror',e=>errors.push(e.message));await createTestAccount(context,BASE,'palette')
 const call=(m,p,d)=>api(context,BASE,m,p,d)
 const templates=await call('GET','/components/templates?pageSize=50')
 assert.ok(templates.records.length>=7,'six official furniture templates and blank seed')
 const multipart=templates.records.filter(c=>c.parts?.some(p=>p.partKey!=='body'))
 assert.ok(multipart.some(c=>c.name==='木床'),'real V19 multipart bed fixture')
 for(const template of multipart){
  const instance=await call('POST',`/components/${template.id}/use-template`,{})
  assert.deepEqual(instance.colorSlots.slots,template.colorSlots.slots)
  await call('PUT',`/components/${instance.id}/palette`,{body:'#123456',accent:'#ABCDEF'})
  const saved=await call('GET',`/components/${instance.id}`)
  assert.deepEqual(saved.colorSlots.slots,template.colorSlots.slots)
 }
 const source=templates.records.find(c=>c.name==='空白织物模板'),original=JSON.stringify(source.basePixel)
 const copy=await call('POST',`/components/${source.id}/use-template`,{})
 assert.equal(copy.status,'DRAFT');assert.equal(copy.visibility,'PRIVATE');assert.equal(copy.remixOf,source.id)
 await page.goto(BASE+'/studio/'+copy.id,{waitUntil:'networkidle'})
 const rendered=await page.evaluate(async templates=>{
  const {PlacementRenderer}=await import('/src/scene/renderer-pixi/placementRenderer.ts')
  const source=await (await fetch('/src/scene/renderer-pixi/placementRenderer.ts')).text()
  const pixiUrl=source.match(/from ["']([^"']*pixi__js[^"']*)["']/)[1]
  const {Texture}=await import(pixiUrl)
  return templates.map(component=>{
   const capture=override=>{
    const palettes=[]
    const placement=new PlacementRenderer({key:'probe',componentId:component.id,x:0,y:0,w:2,h:2,rotation:0,layer:3,zIndex:0,
     pixel:component.basePixel,colorSlots:component.colorSlots,parts:component.parts,paletteOverride:override},
     pixel=>{palettes.push([...pixel.palette]);return Texture.EMPTY})
    placement.destroy()
    return palettes
   }
   return {id:component.id,colors:capture({body:'#123456',accent:'#ABCDEF'}),other:capture({body:'#654321'})}
  })
 },multipart)
 for(const result of rendered){
  const template=multipart.find(c=>c.id===result.id)
  const parts=[...template.parts].sort((a,b)=>a.z-b.z)
  // Static fixtures can create animation frame textures as well, so locate by palette.
  for(const part of parts.filter(p=>p.partKey!=='body')){
   const primary=template.colorSlots.slots[0].partPaletteIndexes?.[part.partKey]
   const accent=template.colorSlots.slots[1].partPaletteIndexes?.[part.partKey]
   assert.ok(primary?.length&&accent?.length,template.name+' '+part.partKey+' explicit map')
   assert.ok(result.colors.some(p=>primary.every(i=>p[i]==='#123456')&&accent.every(i=>p[i]==='#ABCDEF')))
   assert.ok(result.other.some(p=>primary.every(i=>p[i]==='#654321')&&accent.every(i=>p[i]===part.palette[i])))
  }
 }
 console.log('PASS real official multipart templates copy/save maps; renderer recolors body and local part indexes independently')
 const panel=page.getByRole('region',{name:'色槽上色'})
 await panel.getByRole('button',{name:'布料 #6689C8',exact:true}).click()
 await page.getByRole('button',{name:'保存草稿',exact:true}).click()
 await expect.poll(async()=> (await call('GET',`/components/${copy.id}`)).colorSlots.values.cloth).toBe('#6689C8')
 await page.reload({waitUntil:'networkidle'})
 await expect(panel.getByRole('button',{name:'布料 #6689C8',exact:true})).toHaveAttribute('aria-pressed','true')
 await page.screenshot({path:'screenshots/m46/template-color-studio.png',fullPage:true})
 const saved=await call('GET',`/components/${copy.id}`);assert.equal(saved.pixel.palette[2],'#6689C8');assert.equal(saved.basePixel.palette[2],'#F8F5EE')
 assert.equal(JSON.stringify((await call('GET',`/components/${source.id}`)).basePixel),original)
 assert.equal((await context.request.put(BASE+`/api/components/${copy.id}/palette`,{data:{unknown:'#FFFFFF'}})).status(),400)
 console.log('PASS template -> private instance -> live color -> save/reload; source isolated')
 const room=await call('GET','/room')
 const updated=await call('PUT','/room/placements',{version:room.version,placements:[{componentId:copy.id,x:3,y:12,layer:3,rotation:0,zIndex:0,paletteOverride:{cloth:'#D9A76C'}}]})
 assert.equal(updated.placements[0].paletteOverride.cloth,'#D9A76C')
 await page.goto(BASE+'/room',{waitUntil:'networkidle'})
 await page.waitForFunction(()=>window.__pixroomSceneStats?.()?.backdrop==='HOME')
 await page.screenshot({path:'screenshots/m46/template-room-pixi.png'})
 await page.goto(BASE+'/room?renderer=legacy',{waitUntil:'networkidle'})
 const pixel=await page.locator('.room-placement canvas').evaluate(canvas=>Array.from(canvas.getContext('2d').getImageData(2,2,1,1).data))
 assert.deepEqual(pixel,[217,167,108,255]);console.log('PASS placement override read/write and exact legacy canvas pixel')
 await call('POST',`/components/${copy.id}/publish`,{})
 const another=await browser.newContext();await createTestAccount(another,BASE,'remix')
 const remix=await api(another,BASE,'POST',`/components/${copy.id}/remix`,{})
 assert.equal(remix.remixOf,copy.id);assert.equal(remix.pixel.palette[2],'#6689C8');assert.equal(remix.basePixel.palette[2],'#F8F5EE')
 const latest=await call('GET',`/components/${source.id}`);assert.equal(latest.usageCount,source.usageCount+1)
 await page.goto(BASE+'/explore',{waitUntil:'networkidle'});await expect(page.getByRole('region',{name:'模板库'})).toBeVisible();await page.screenshot({path:'screenshots/m46/template-library.png'})
 assert.deepEqual(errors,[]);console.log('PASS publish -> second account remix; source chain/statistics and template library')
}finally{await browser.close()}
