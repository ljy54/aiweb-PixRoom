// 私人世界「读书后动不了」回归：活动中显示剩余时间，且“让她停下”能回到 IDLE。
// M2：默认渲染器 Pixi（含私有世界 HOME）；本脚本按默认 pixi 路径验证。
import { mkdirSync } from 'node:fs'
import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const USER = process.env.PIXROOM_USER ?? 'demo'
const PASS = process.env.PIXROOM_PASSWORD ?? 'pixroom123'
const SHOT_DIR = 'screenshots'
mkdirSync(SHOT_DIR, { recursive: true })
let failed = 0
const ok = (name, condition, detail = '') => {
  console.log((condition ? 'PASS ' : 'FAIL ') + name + (condition ? '' : ' ' + detail))
  if (!condition) failed += 1
}
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
try {
  const login = await context.request.post(BASE + '/api/auth/login', { data: { username: USER, password: PASS } })
  ok('test user login', login.ok(), String(login.status()))
  // 把真实 actor 移到花园并保持 IDLE；必要时先唤醒/等待旅行完成。
  for (let i = 0; i < 40; i++) {
    const res = await context.request.post(BASE + '/api/world/reconcile', { data: {} })
    const actor = (await res.json()).data?.actor
    if (actor?.scene === 'GARDEN' && actor.state === 'IDLE') break
    if (actor?.state === 'SLEEPING' || actor?.state === 'ACTING') {
      await context.request.post(BASE + '/api/world/poke', { data: {} })
    } else if (actor?.state === 'IDLE') {
      await context.request.post(BASE + '/api/world/travel', { data: { scene: 'GARDEN' } })
    }
    await new Promise((resolve) => setTimeout(resolve, 1000))
  }

  await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage-pixi').waitFor({ timeout: 20000 })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('.world-map').waitFor({ timeout: 10000 })
  ok(
    'private world home uses pixi',
    (await page.locator('[data-current-scene="HOME"] .room-stage-pixi').count()) === 1,
  )
  await page.locator('[data-scene-tab="GARDEN"]').click()
  await page.locator('.outdoor').waitFor({ timeout: 10000 })

  const read = page.locator('.world-activities button').filter({ hasText: '阅读' }).first()
  await read.click()
  await page.waitForTimeout(800)
  const hint = await page.locator('.world-status .world-hint').last().innerText()
  ok('reading shows remaining time', /正在安静读书|还有 \d+ 秒/.test(hint), hint)
  ok('stop control visible', (await page.getByRole('button', { name: '让她停下' }).count()) === 1)
  await page.locator('.world-layout').screenshot({ path: SHOT_DIR + '/84-reading-stop.png' })

  await page.getByRole('button', { name: '让她停下' }).click()
  await page.waitForTimeout(600)
  const snapshot = (await (await context.request.get(BASE + '/api/world')).json()).data
  ok('stop returns actor to IDLE', snapshot.actor.state === 'IDLE', JSON.stringify(snapshot.actor))
} finally {
  await browser.close()
}
console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
