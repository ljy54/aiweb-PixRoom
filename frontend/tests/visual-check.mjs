import { chromium } from 'playwright'
import fs from 'node:fs'
import { settlePage } from './helpers/motion.mjs'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const OUT = 'screenshots'
fs.mkdirSync(OUT, { recursive: true })

const errors = []
const failedRequests = []

function attach(page, label) {
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(label + ' console: ' + msg.text().slice(0, 300))
  })
  page.on('pageerror', (err) => errors.push(label + ' pageerror: ' + String(err).slice(0, 300)))
  page.on('requestfailed', (req) => failedRequests.push(label + ' failed: ' + req.url()))
}

async function shot(page, path, label) {
  // 等路由进入动画 / 首屏编排 settle，并滚完整页触发 reveal 与懒加载，再拍全页截图
  await settlePage(page)
  await page.screenshot({ path: OUT + '/' + path, fullPage: true })
  console.log('SHOT', path, '|', label)
}

const browser = await chromium.launch()
const guest = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const guestPage = await guest.newPage()
attach(guestPage, 'landing')

await guestPage.goto(BASE + '/', { waitUntil: 'networkidle' })
await shot(guestPage, '01-landing.png', 'landing')
const mediaStats = await guestPage.evaluate(() => ({
  imgs: Array.from(document.querySelectorAll('img')).map((img) => ({ src: img.getAttribute('src'), ok: img.naturalWidth > 0, alt: img.getAttribute('alt') })),
  videos: Array.from(document.querySelectorAll('video')).length,
}))
console.log('LANDING MEDIA', JSON.stringify(mediaStats))

await guestPage.goto(BASE + '/login', { waitUntil: 'networkidle' })
await shot(guestPage, '02-login.png', 'login')

const demo = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const demoPage = await demo.newPage()
attach(demoPage, 'demo')
const loginRes = await demo.request.post(BASE + '/api/auth/login', {
  data: { username: 'demo', password: 'pixroom123' },
})
console.log('LOGIN', loginRes.status(), (await loginRes.text()).slice(0, 120))

await demoPage.goto(BASE + '/room', { waitUntil: 'networkidle' })
await shot(demoPage, '03-room.png', 'room')
const roomStats = await demoPage.evaluate(() => ({
  stage: !!document.querySelector('.room-stage'),
  pixi: !!document.querySelector('[data-scene-renderer="pixi"] canvas'),
  placements: document.querySelectorAll('.room-placement').length,
  pet: !!document.querySelector('.pet-actor') || !!document.querySelector('.room-stage-pixi__pet-name'),
}))
console.log('ROOM STATS', JSON.stringify(roomStats))

await demoPage.goto(BASE + '/studio', { waitUntil: 'networkidle' })
await shot(demoPage, '04-studio.png', 'studio')

await demoPage.goto(BASE + '/explore', { waitUntil: 'networkidle' })
await shot(demoPage, '05-explore.png', 'explore')

await demoPage.goto(BASE + '/post/1', { waitUntil: 'networkidle' })
await shot(demoPage, '06-post.png', 'post')

await demoPage.goto(BASE + '/pet', { waitUntil: 'networkidle' })
await shot(demoPage, '07-pet.png', 'pet')

await demoPage.goto(BASE + '/me', { waitUntil: 'networkidle' })
await shot(demoPage, '08-me.png', 'me')

const mobile = await browser.newContext({ viewport: { width: 390, height: 844 } })
const mobilePage = await mobile.newPage()
attach(mobilePage, 'mobile')
await mobile.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })
for (const [route, name] of [['/room', '09-room-mobile.png'], ['/explore', '10-explore-mobile.png'], ['/studio', '11-studio-mobile.png']]) {
  await mobilePage.goto(BASE + route, { waitUntil: 'networkidle' })
  await shot(mobilePage, name, 'mobile ' + route)
  const overflow = await mobilePage.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
  console.log('MOBILE OVERFLOW', route, overflow)
}

const admin = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const adminPage = await admin.newPage()
attach(adminPage, 'admin')
const adminLogin = await admin.request.post(BASE + '/api/auth/login', { data: { username: 'admin', password: 'admin123' } })
console.log('ADMIN LOGIN', adminLogin.status())
await adminPage.goto(BASE + '/admin', { waitUntil: 'networkidle' })
await shot(adminPage, '12-admin.png', 'admin')

console.log('CONSOLE ERRORS', JSON.stringify(errors, null, 1))
console.log('FAILED REQUESTS', JSON.stringify([...new Set(failedRequests)], null, 1))
await browser.close()
