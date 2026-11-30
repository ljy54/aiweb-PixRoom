// M1c：默认渲染器已切 Pixi；本脚本等待 legacy DOM 舞台，显式 pin `?renderer=legacy`（生产预览 8081 环境，未实测）。
import { chromium } from 'playwright'
import assert from 'node:assert/strict'
import { settlePage } from './helpers/motion.mjs'
const BASE = process.env.PIXROOM_BASE ?? 'http://127.0.0.1:8081'
const errors = []
const warnings = []
const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await ctx.newPage()
page.on('console', (m) => { if (m.type() === 'error' && !(m.location().url.endsWith('/api/auth/me')&&m.text().includes('401'))) errors.push(m.text().slice(0, 200)) })
page.on('pageerror', (e) => errors.push('pageerror: ' + String(e).slice(0, 200)))
page.on('requestfailed', (request) => {
  const url = request.url()
  const errorText = request.failure()?.errorText ?? ''
  const line = `requestfailed: ${url} (${errorText})`
  // 离开页面 / 关闭 context 时的请求中断只告警（设计稿 §12 known noise；首页已无视频）
  if (errorText.includes('ABORTED') || url.includes('favicon')) {
    warnings.push(line)
    return
  }
  errors.push(line)
})
await page.goto(BASE + '/', { waitUntil: 'networkidle' })
// 滚完整页触发 v-reveal 与懒加载，回顶后再校验首页 <img> 全部加载（保留原「有图/有文案」意图；无视频改版后由实时演示钩子承担媒体证据）
await settlePage(page)
const media = await page.evaluate(() => ({
  imgs: [...document.querySelectorAll('img')].map((i) => ({ src: i.getAttribute('src'), ok: i.naturalWidth > 0, loading: i.getAttribute('loading') })),
  demoReels: document.querySelectorAll('.demo-reel').length,
  liveRooms: document.querySelectorAll('.live-room').length,
  videos: document.querySelectorAll('video').length,
  text: document.body.innerText.includes('像素房间'),
}))
console.log('LANDING', JSON.stringify(media))
assert.ok(media.imgs.length > 0 && media.imgs.every((img) => img.ok), 'production landing assets: all <img> loaded')
assert.ok(media.demoReels > 0 && media.liveRooms > 0, 'production landing demo: .demo-reel + .live-room present')
assert.ok(media.videos === 0, 'production landing demo: no <video> on landing (无视频改版)')
assert.ok(media.text, 'production landing assets: copy present')
await page.screenshot({ path: 'screenshots/40-prod-landing.png' })
const login = await ctx.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })
console.log('LOGIN', login.status())
assert.ok(login.ok(),'production login')
await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
await page.locator('.room-stage').waitFor({ timeout: 15000 })
console.log('ROOM', await page.locator('.room-placement').count(), 'placements')
await page.screenshot({ path: 'screenshots/41-prod-room.png' })
await page.goto(BASE + '/studio', { waitUntil: 'networkidle' })
await page.locator('.pixel-canvas').waitFor({ timeout: 15000 })
console.log('STUDIO canvas ok')
await page.goto(BASE + '/explore', { waitUntil: 'networkidle' })
await page.locator('.post-card').first().waitFor({ timeout: 15000 })
console.log('EXPLORE cards', await page.locator('.post-card').count())
console.log('ERRORS', JSON.stringify([...new Set(errors)]))
console.log('WARNINGS', JSON.stringify([...new Set(warnings)]))
await browser.close()
assert.deepEqual(errors,[],'production browser errors')
console.log('ALL PASS')
