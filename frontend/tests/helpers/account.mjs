import assert from 'node:assert/strict'
export async function createTestAccount(context,base,prefix='m46'){
 const username=(prefix+'_'+Date.now()+'_'+Math.random().toString(36).slice(2,6)).slice(0,40)
 const response=await context.request.post(base+'/api/auth/register',{data:{username,nickname:'验收小屋',password:'acceptance123'}})
 assert.ok(response.ok(),'Isolated registration: '+response.status()+' '+await response.text())
 return {username,password:'acceptance123'}
}
export async function api(context,base,method,path,data){let response;try{response=await context.request.fetch(base+'/api'+path,{method,data})}catch(e){throw new Error(method+' '+path+' '+e.message.split('Call log:')[0])};assert.ok(response.ok(),method+' '+path+' '+response.status()+' '+await response.text());return (await response.json()).data}
