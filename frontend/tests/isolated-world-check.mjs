// Only the fixed m46 database and worldcheck_ accounts can receive SQL clock/evidence fixtures.
import {request} from '@playwright/test'
import {spawnSync} from 'node:child_process'
import assert from 'node:assert/strict'
import {createTestAccount,api} from './helpers/account.mjs'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
const client=await request.newContext(),context={request:client}
try{
 const account=await createTestAccount(context,BASE,'worldcheck')
 await api(context,BASE,'POST','/world/reconcile',{})
 await api(context,BASE,'PUT','/pet/autonomy-settings',{enabled:false})
 const fixture=action=>{const r=spawnSync('python',['../scripts/m46_acceptance_env.py',action,account.username],{encoding:'utf8'});assert.equal(r.status,0,r.stderr);console.log(r.stdout.trim())}
 fixture('ready')
 await api(context,BASE,'POST','/world/activity',{type:'READ'})
 fixture('finish')
 const world=await api(context,BASE,'POST','/world/reconcile',{})
 if(!world.proposals.some(p=>p.status==='PENDING'))await api(context,BASE,'POST','/world/proposals',{template:'reading_pavilion'})
 fixture('decoration')
 for(const file of ['world-check.mjs','world-decor-check.mjs']){
  const r=spawnSync(process.execPath,['tests/'+file],{encoding:'utf8',timeout:120000,env:{...process.env,PIXROOM_BASE:BASE,PIXROOM_USER:account.username,PIXROOM_PASSWORD:account.password}})
  console.log(r.stdout);assert.equal(r.status,0,(r.stderr??'').replace(/pixroom_token=[^\s'"]+/g,'pixroom_token=[redacted]'))
 }
 console.log('PASS isolated construction and decoration regression')
}finally{await client.dispose()}
