import { chromium } from 'playwright'
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await ctx.newPage()
const ok = (n, cond, d = '') => { console.log((cond ? 'PASS ' : 'FAIL ') + n + (cond ? '' : ' ' + d)); if (!cond) process.exitCode = 1 }
await ctx.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })
await page.goto(BASE + '/studio', { waitUntil: 'networkidle' })
await page.locator('.pixel-canvas').waitFor()

const info = () => page.locator('.pixel-canvas').evaluate((el) => {
  const r = el.getBoundingClientRect()
  return { attrW: el.width, attrH: el.height, clientW: el.clientWidth, clientH: el.clientHeight, rectW: Math.round(r.width), rectH: Math.round(r.height) }
})

// 16x16: 28 倍缩放 => 448 内容像素，1:1 清晰显示
await page.getByRole('button', { name: '28', exact: true }).click()
await page.waitForTimeout(300)
let i = await info()
ok('16x zoom28 intrinsic', i.attrW === 448 && i.attrH === 448, JSON.stringify(i))
ok('16x zoom28 1:1 content', i.clientW === i.attrW && i.clientH === i.attrH, JSON.stringify(i))

// 32x32: 只提供 8/12/16；默认钳制到 16 => 512 内容像素
await page.locator('.studio-tools__size select').selectOption('32')
await page.waitForTimeout(400)
i = await info()
ok('32x default clamped to 16', i.attrW === 512 && i.attrH === 512, JSON.stringify(i))
ok('32x 1:1 content', i.clientW === i.attrW && i.clientH === i.attrH, JSON.stringify(i))
const zoomButtons = await page.locator('.studio-stage__zoom-button').allInnerTexts()
ok('32x zoom options limited', JSON.stringify(zoomButtons.map((s) => s.trim())) === JSON.stringify(['8', '12', '16']), JSON.stringify(zoomButtons))
await page.locator('.studio-stage__canvas').screenshot({ path: 'screenshots/73-canvas-fixed-32x16.png' })
await page.getByRole('button', { name: '8', exact: true }).click()
await page.waitForTimeout(300)
i = await info()
ok('32x zoom8 intrinsic', i.attrW === 256 && i.clientW === 256, JSON.stringify(i))
await page.click('.pixel-canvas', { position: { x: 40, y: 40 } })
await page.waitForTimeout(200)
await page.screenshot({ path: 'screenshots/74-studio-fixed-32x8.png', fullPage: true })

// 切回 16x16 自动选择合法缩放
await page.locator('.studio-tools__size select').selectOption('16')
await page.waitForTimeout(400)
i = await info()
ok('16x back to a valid zoom', i.attrW === 448 || i.attrW === 320, JSON.stringify(i))
await browser.close()
