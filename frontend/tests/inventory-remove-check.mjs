import { createTestAccount } from './helpers/account.mjs'
import { chromium, expect } from '@playwright/test'
const browser=await chromium.launch();const context=await browser.newContext();const page=await context.newPage();const base=process.env.PIXROOM_BASE ?? 'http://localhost:5176';
try {
 await createTestAccount(context,base,'inventory');
 await context.request.post(base+'/api/components',{data:{name:'库存夹具',category:'FURNITURE',width:8,height:8,palette:['#00000000','#FFFFFF'],data:Array(64).fill(1),footprintW:1,footprintH:1,layer:3,tags:[],visibility:'PRIVATE'}});
 const inventory=(await (await context.request.get(base+'/api/me/components/inventory')).json()).data;const item=inventory[0];if(!item)throw Error('Missing fixture');
 const roomBefore=(await (await context.request.get(base+'/api/room')).json()).data;
 await page.goto(base+'/me',{waitUntil:'networkidle'});const section=page.locator('section[aria-labelledby="inventory-title"]');const card=section.locator('.component-card').filter({has:page.getByRole('heading',{name:item.name,exact:true})}).first();await card.getByRole('button',{name:'移出库存'}).click();await page.getByRole('button',{name:'取消',exact:true}).click();await expect(card).toBeVisible();await card.getByRole('button',{name:'移出库存'}).click();await page.getByRole('button',{name:'确认移出'}).click();await expect(page.getByText('已从库存移除',{exact:true})).toBeVisible();await page.reload({waitUntil:'networkidle'});expect((await (await context.request.get(base+'/api/me/components/inventory')).json()).data.some(x=>x.id===item.id)).toBe(false);expect((await (await context.request.get(base+'/api/room')).json()).data.placements).toEqual(roomBefore.placements);expect((await context.request.get(base+'/api/components/'+item.id)).ok()).toBeTruthy();console.log('PASS inventory cancel/remove/reload; room and original retained');
}finally{await browser.close()}
