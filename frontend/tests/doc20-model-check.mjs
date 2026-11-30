if(process.env.PIXROOM_REAL_MODEL!=='1'){console.log('SKIP real model (set PIXROOM_REAL_MODEL=1)');process.exit(0)}
// Explicit real-model acceptance check; uses the demo account and restores its autonomy setting.
import { chromium } from 'playwright'
import assert from 'node:assert/strict'
const base=process.env.PIXROOM_BASE??'http://localhost:5176'
const browser=await chromium.launch()
const context=await browser.newContext()
const api=async(method,path,data)=>{
  const response=await context.request.fetch(base+'/api'+path,{method,data})
  assert.equal(response.ok(),true,method+' '+path+' '+response.status()+' '+await response.text())
  return (await response.json()).data
}
let settings
try {
  const username=process.env.PIXROOM_DOC20_USER??'demo'
  const password=process.env.PIXROOM_DOC20_PASSWORD??'pixroom123'
  await api('POST','/auth/login',{username,password})
  const original=await api('GET','/pet/life-state')
  settings=original.settings
  if(original.plan && ['PENDING','RUNNING'].includes(original.plan.status)) await api('POST','/pet/plans/'+original.plan.id+'/cancel')
  if(!settings.enabled) await api('PUT','/pet/autonomy-settings',{enabled:true})
  const response=await context.request.post(base+'/api/ai/chat',{data:{message:'请现在在原地安静等30秒。这是明确的行动请求，请安排一个WAIT步骤，waitSeconds为30；还没完成时只说准备做，不要说做完了。'},timeout:90000})
  const text=await response.text()
  const frames=text.split(/\r?\n\r?\n/).filter(Boolean).map(frame=>{
    const lines=frame.split(/\r?\n/)
    return {event:lines.find(l=>l.startsWith('event:'))?.slice(6).trim(),data:JSON.parse(lines.filter(l=>l.startsWith('data:')).map(l=>l.slice(5)).join('\n')||'{}')}
  })
  console.log('MODEL events:',frames.map(f=>f.event).join(','))
  const accepted=frames.find(f=>f.event==='plan.accepted')
  const error=frames.find(f=>f.event==='error')
  assert.ok(accepted,error?.data?.message??'No plan accepted')
  assert.ok(frames.some(f=>f.event==='done'))
  console.log('PASS real model speech + accepted plan',accepted.data.planId)
  let seenRunning=false,finished=false
  for(let i=0;i<14;i++){
    const state=await api('GET','/pet/life-state')
    if(state.plan?.id===accepted.data.planId){
      seenRunning ||=state.plan.steps.some(s=>s.type==='WAIT'&&s.status==='RUNNING')
      if(state.plan.status==='SUCCEEDED'){finished=true;break}
      assert.ok(!['FAILED','CANCELLED'].includes(state.plan.status),state.plan.status)
    }
    await new Promise(resolve=>setTimeout(resolve,5000))
  }
  assert.ok(seenRunning,'accepted WAIT must actually start')
  assert.ok(finished,'WAIT must complete on server')
  console.log('PASS accepted -> started -> succeeded without client completion callback')
} finally {
  // 如果为了本次验收临时恢复过自主生活，结束后恢复为用户原本的设置。
  if(settings && !settings.enabled) await api('PUT','/pet/autonomy-settings',{enabled:false})
  await browser.close()
}
