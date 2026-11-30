// 私人世界 W3 真实浏览器验收：提案预览 -> 同意 -> 事务内建成。
// 前置：隔离后端 8082 + 隔离 Vite 5175；测试用户已由 scripts/world_test_db.py ready 写入三次阅读证据并创建提案。
// M1c：默认渲染器已切 Pixi；本脚本等待 legacy DOM 舞台，显式 pin `?renderer=legacy`（隔离环境，未实测）。
import { mkdirSync } from 'node:fs'
import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5175'
const USER = process.env.PIXROOM_USER ?? 'worldcheck_e2e_20261104'
const PASS = process.env.PIXROOM_PASSWORD ?? 'worldcheck123'
const SHOT_DIR = 'screenshots'
mkdirSync(SHOT_DIR, { recursive: true })
const errors = []
let failed = 0
const ok = (name, condition, detail = '') => {
  console.log((condition ? 'PASS ' : 'FAIL ') + name + (condition ? '' : ' ' + detail))
  if (!condition) failed += 1
}
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 240)) })
page.on('pageerror', (e) => errors.push('pageerror: ' + String(e).slice(0, 240)))
try {
  const login = await context.request.post(BASE + '/api/auth/login', { data: { username: USER, password: PASS } })
  ok('test user login', login.ok(), String(login.status()))
  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage').waitFor({ timeout: 20000 })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('.world-map').waitFor({ timeout: 10000 })
  await page.locator('[data-scene-tab="GARDEN"]').click()
  const card = page.locator('.world-proposal-card').first()
  await card.waitFor({ timeout: 10000 })
  ok('pending proposal card visible', (await card.count()) === 1)
  await card.click()
  await page.getByRole('dialog').waitFor({ timeout: 5000 })
  await page.waitForTimeout(350)
  ok('proposal dialog shows accept', (await page.getByRole('button', { name: '一起建吧' }).count()) === 1)
  await page.getByRole('button', { name: '一起建吧' }).click()
  await page.getByRole('dialog').waitFor({ state: 'detached', timeout: 10000 })
  await page.waitForTimeout(500)
  await page.locator('.world-built').first().waitFor({ timeout: 10000 })
  ok('building card appears', (await page.locator('.world-built').count()) === 1)
  const res = await context.request.get(BASE + '/api/world')
  const payload = await res.json()
  const snapshot = payload.data
  const completed = snapshot.proposals.find((p) => p.status === 'COMPLETED')
  const building = snapshot.scenes.find((s) => s.code === 'GARDEN')?.placements.find((p) => p.kind === 'BUILDING' && p.active)
  ok('snapshot proposal completed', Boolean(completed), JSON.stringify(snapshot.proposals))
  ok('snapshot has one active building', Boolean(building), JSON.stringify(completed))
  ok('building belongs to completed proposal', building?.id === completed?.completedPlacementId)
  await page.screenshot({ path: SHOT_DIR + '/80-world-built.png' })
  ok('no console/page errors', errors.length === 0, errors.join(' || '))
} finally {
  await browser.close()
}
console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
