import {request} from '@playwright/test'
import assert from 'node:assert/strict'
import {readFileSync,writeFileSync} from 'node:fs'
const BASE=process.env.PIXROOM_BASE??'http://localhost:5176'
assert.ok(!['5173','8080'].includes(new URL(BASE).port),'Use the isolated environment')
const proof=JSON.parse(readFileSync('screenshots/weather/restart-proof.json','utf8')),client=await request.newContext()
try{
 assert.ok((await client.post(BASE+'/api/auth/login',{data:{username:proof.username,password:'acceptance123'}})).ok())
 const response=await client.get(BASE+'/api/world/environment');assert.ok(response.ok())
 const env=(await response.json()).data
 assert.equal(env.weather,proof.weather);assert.equal(env.phase,proof.phase);assert.equal(env.manual,true)
 writeFileSync('screenshots/weather/restart-result.json',JSON.stringify({pass:true,environment:env},null,2))
 console.log('PASS saved manual environment survives backend process restart and a new login session')
}finally{await client.dispose()}
