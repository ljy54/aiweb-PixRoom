import { chromium } from 'playwright'
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await ctx.newPage()
const errors = []
page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 200)) })
page.on('pageerror', (e) => errors.push('pageerror: ' + String(e).slice(0, 200)))
const ok = (n, c, d = '') => { console.log((c ? 'PASS ' : 'FAIL ') + n + (c ? '' : ' ' + d)); if (!c) process.exitCode = 1 }

await page.goto(BASE + '/register', { waitUntil: 'networkidle' })
const uname = 'newbie' + String(Date.now()).slice(-6)
await page.locator('input[autocomplete="username"]').fill(uname)
await page.locator('input').nth(1).fill('新来的小鲸')
await page.locator('input[type="password"]').first().fill('pixroom123')
await page.locator('input[type="password"]').nth(1).fill('pixroom123')
await page.getByRole('button', { name: '创建房间并入住' }).click()
await page.waitForURL(/\/room$/, { timeout: 20000 })
// M1c 起默认渲染器为 Pixi：新用户进房后是 pixi 舞台（legacy 回退用 ?renderer=legacy）
await page.locator('.room-stage-pixi').waitFor({ timeout: 15000 })
ok('register -> room', true, page.url())
const room = (await (await ctx.request.get(BASE + '/api/room')).json()).data
const inventory = (await (await ctx.request.get(BASE + '/api/me/components/inventory')).json()).data
const diary = (await (await ctx.request.get(BASE + '/api/pet/diary')).json()).data
ok('new user furnished room', room.placements.length === 16)
ok('new user inventory includes all starter furniture',
  inventory.length === 11 && room.placements.every((item) => inventory.some((component) => component.id === item.componentId)))
ok('new user empty diary', diary.length === 0)

await page.goto(BASE + '/me', { waitUntil: 'networkidle' })
const nickInput = page.locator('input').first()
await nickInput.fill('改名小鲸')
await page.getByRole('button', { name: '保存资料' }).click()
await page.waitForTimeout(1200)
ok('profile update', (await page.locator('.user-chip__name').innerText()) === '改名小鲸')
await page.getByRole('button', { name: '退出登录' }).first().click()
await page.waitForURL(/\/login$/, { timeout: 15000 })
ok('logout', true)
console.log('ERRORS', JSON.stringify([...new Set(errors)]))
await browser.close()
