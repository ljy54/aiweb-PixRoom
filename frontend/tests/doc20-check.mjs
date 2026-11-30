import { chromium } from 'playwright'
import assert from 'node:assert/strict'
const base = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 390, height: 844 } })
const page = await context.newPage()
let memoryId
const errors=[]
page.on('pageerror',error=>errors.push(error.message))
const api=async(method,path,data)=>{
  const response=await context.request.fetch(base+'/api'+path,{method,data})
  assert.equal(response.ok(),true,path+' '+response.status())
  return (await response.json()).data
}
try {
  const username = process.env.PIXROOM_DOC20_USER ?? 'demo'
  const password = process.env.PIXROOM_DOC20_PASSWORD ?? 'pixroom123'
  await api('POST','/auth/login',{username,password})
  // 本地验收使用演示账号；测试记忆会在 finally 删除，不改变自主生活设置。
  for(const path of ['/studio','/explore','/pet']) {
    await page.goto(base+path)
    await page.waitForLoadState('networkidle')
    assert.equal(await page.getByText('Failed to fetch',{exact:true}).count(),0)
    console.log('PASS page '+path)
  }
  const budget=await api('GET','/pet/life-budget')
  assert.ok(budget.planningLimit>0)
  await api('GET','/pet/reflections')
  console.log('PASS budget and reflection APIs')
  const memory=await api('POST','/pet/memories',{type:'FACT',content:'文档20测试：喜欢看海'})
  memoryId=memory.id
  const hidden=await api('PATCH','/pet/memories/'+memoryId+'/permission',{aiReadable:false})
  assert.equal(hidden.visibility,'PRIVATE')
  const corrected=await api('PATCH','/pet/memories/'+memoryId+'/content',{content:'文档20测试：更喜欢读书'})
  assert.equal(corrected.content,'文档20测试：更喜欢读书')
  assert.equal(corrected.visibility,'PRIVATE')
  await page.reload()
  await page.getByText('文档20测试：更喜欢读书',{exact:true}).waitFor()
  assert.ok(await page.getByRole('button',{name:'允许 AI 读取',exact:true}).count()>0)
  console.log('PASS memory correction and permission persist across refresh')
  const snapshots=await page.evaluate(async()=>{
    async function snapshot(){
      const response=await fetch('/api/pet/life-stream',{headers:{'Last-Event-ID':'old-session'},credentials:'include'})
      const reader=response.body.getReader()
      const decoder=new TextDecoder()
      let text=''
      while(!text.includes('\n\n')) text+=decoder.decode((await reader.read()).value,{stream:true})
      await reader.cancel()
      return JSON.parse(text.split('\n').find(line=>line.startsWith('data:')).slice(5))
    }
    return [await snapshot(),await snapshot()]
  })
  assert.equal(snapshots[0].actor.scene,snapshots[1].actor.scene)
  console.log('PASS SSE reconnect restores authoritative snapshot')
  assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true)
  assert.deepEqual(errors,[])
  await page.screenshot({path:'screenshots/98-doc20-pet-390.png',fullPage:true})
  console.log('PASS mobile layout and no browser exceptions')
} finally {
  if(memoryId) await api('DELETE','/pet/memories/'+memoryId)
  await browser.close()
}
