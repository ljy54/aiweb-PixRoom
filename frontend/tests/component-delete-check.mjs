import { createTestAccount } from './helpers/account.mjs'
import { chromium, expect } from '@playwright/test'
const browser = await chromium.launch(); const context = await browser.newContext(); const page = await context.newPage(); const base = process.env.PIXROOM_BASE ?? 'http://localhost:5176';
try {
 await context.request.post(base+'/api/auth/login',{data:{username:'demo',password:'pixroom123'}});
 for (const route of ['/studio','/explore','/pet','/me']) {
 const errors=[]; const handler=r=>{if(r.url().includes('/api/')&&r.status()>=400)errors.push(r.status()+r.url())};page.on('response',handler);
 await page.goto(base+route,{waitUntil:'networkidle'}); await expect(page.getByText('Failed to fetch',{exact:true})).toHaveCount(0); if(errors.length)throw Error(errors.join(','));page.off('response',handler); console.log('PASS '+route);
 }
 await context.request.post(base+'/api/auth/logout');
 await createTestAccount(context,base,'delete');
 const name='删除验证'+Date.now();const result=await context.request.post(base+'/api/components',{data:{name,category:'FURNITURE',width:16,height:16,palette:['#00000000','#ffffffff'],data:Array(256).fill(1),anchorX:8,anchorY:15,footprintW:1,footprintH:1,layer:3,tags:[],visibility:'PRIVATE'}});expect(result.ok()).toBeTruthy();const id=(await result.json()).data.id;
 await page.goto(base+'/me',{waitUntil:'networkidle'});const card=page.locator('.component-card').filter({has:page.getByRole('heading',{name,exact:true})}).first(); await card.getByRole('button',{name:'删除组件'}).click();await page.getByRole('button',{name:'取消',exact:true}).click();await expect(card).toBeVisible();await card.getByRole('button',{name:'删除组件'}).click();await page.getByRole('button',{name:'确认删除'}).click();await expect(page.getByText('组件已删除',{exact:true})).toBeVisible();await page.reload({waitUntil:'networkidle'});await expect(page.getByRole('heading',{name,exact:true})).toHaveCount(0);console.log('PASS delete cancel/confirm/reload');
} finally {await browser.close()}
