// Creates and removes an isolated draft using the existing component API.
import {chromium} from '@playwright/test'
import assert from 'node:assert/strict'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
const browser=await chromium.launch()
let id,context
try {
 context=await browser.newContext();const page=await context.newPage(),errors=[];page.on('pageerror',e=>errors.push(e.message))
 assert.ok((await context.request.post(BASE+'/api/auth/login',{data:{username:'demo',password:'pixroom123'}})).ok())
 const palette=['#00000000','#B97A4B'],data=Array(64).fill(1)
 const part={partKey:'seat',role:'MOVABLE',offsetX:2,offsetY:1,width:8,height:8,palette,data,z:1,animType:'OSCILLATE',anim:{periodMs:1800}}
 const response=await context.request.post(BASE+'/api/components',{data:{name:'M3验收临时草稿',category:'FURNITURE',width:8,height:8,palette,data,anchorX:0,anchorY:0,footprintW:1,footprintH:1,layer:3,tags:[],visibility:'PRIVATE',parts:[part]}})
 assert.ok(response.ok(),await response.text());const saved=(await response.json()).data;id=saved.id
 assert.equal(saved.parts?.[0]?.partKey,'seat','Live backend must support M3 component parts')
 await page.goto(BASE+'/studio/'+id,{waitUntil:'networkidle'});await page.getByTestId('studio-parts').waitFor()
 await page.getByLabel('部件 X 偏移').fill('4');await Promise.all([page.waitForResponse(r=>r.url().endsWith('/api/components/'+id)&&r.request().method()==='PUT'),page.getByRole('button',{name:'保存草稿',exact:true}).click()])
 const loaded=await context.request.get(BASE+'/api/components/'+id).then(r=>r.json()).then(r=>r.data)
 assert.equal(loaded.parts[0].offsetX,4);assert.deepEqual(errors,[]);console.log('PASS Studio parts save/read')
}finally{if(id&&context)await context.request.delete(BASE+'/api/components/'+id);await browser.close()}
