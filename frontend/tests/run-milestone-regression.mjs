import {readdirSync,mkdirSync,writeFileSync} from 'node:fs'
import {spawnSync} from 'node:child_process'
const excluded=new Set(['run-milestone-regression.mjs','world-check.mjs','world-decor-check.mjs','prod-check.mjs','isolated-world-check.mjs','scene-benchmark-check.mjs','doc20-model-check.mjs','pet-form-check.mjs','workshop-template-check.mjs','humanoid-perform-check.mjs','scene-quality-check.mjs','weather-picker-check.mjs','weather-picker-persistence-check.mjs'])
const files=process.argv.slice(2).length?process.argv.slice(2):readdirSync('tests').filter(f=>f.endsWith('.mjs')&&!excluded.has(f)).sort()
const summaryFile=process.argv.length>2?'results-targeted.json':'results.json'
mkdirSync('screenshots/m46/regression',{recursive:true})
const results=[]
for(const file of files){
 const start=Date.now(),result=spawnSync(process.execPath,['tests/'+file],{encoding:'utf8',timeout:180000,env:process.env,maxBuffer:8*1024*1024})
 const output=((result.stdout??'')+'\n'+(result.stderr??'')).replace(/pixroom_token=[^\s'"]+/g,'pixroom_token=[redacted]')
 writeFileSync('screenshots/m46/regression/'+file+'.log',output)
 const item={file,code:result.status,seconds:(Date.now()-start)/1000,pass:result.status===0,error:result.error?.message}
 results.push(item);console.log((item.pass?'PASS ':'FAIL ')+file+' ('+item.seconds.toFixed(1)+'s)')
 if(!item.pass)console.log(output.slice(-2200))
 writeFileSync('screenshots/m46/regression/'+summaryFile,JSON.stringify(results,null,2))
}
console.log(JSON.stringify({pass:results.filter(r=>r.pass).length,fail:results.filter(r=>!r.pass).length}))
process.exitCode=results.every(r=>r.pass)?0:1
