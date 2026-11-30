// 私人世界 W2 浏览器验收：自主装饰撤销/恢复只影响一个稳定 id。
// M1c：默认渲染器已切 Pixi；本脚本等待 legacy DOM 舞台，显式 pin `?renderer=legacy`（隔离环境，未实测）。
import { mkdirSync } from 'node:fs'
import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5175'
const USER = process.env.PIXROOM_USER ?? 'worldcheck_e2e_20261104'
const PASS = process.env.PIXROOM_PASSWORD ?? 'worldcheck123'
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
  await context.request.post(BASE + '/api/auth/login', { data: { username: USER, password: PASS } })
  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage').waitFor({ timeout: 20000 })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('.world-map').waitFor({ timeout: 10000 })
  await page.locator('[data-scene-tab="GARDEN"]').click()
  await page.getByText('布置与收藏', { exact: true }).click()
  const petItem = page.locator('.decorations__list li').filter({ hasText: '她带来的' }).first()
  ok('pet decoration visible', (await petItem.count()) === 1)
  const before = (await (await context.request.get(BASE + '/api/world')).json()).data
  const beforePet = before.scenes.find((s) => s.code === 'GARDEN').placements.find((p) => p.source === 'PET' && p.kind === 'DECORATION' && p.active)
  ok('api shows active pet decoration', Boolean(beforePet), JSON.stringify(beforePet))
  await petItem.getByRole('button', { name: '撤销' }).click()
  await page.waitForTimeout(400)
  const afterUndo = (await (await context.request.get(BASE + '/api/world')).json()).data
  const undone = afterUndo.scenes.find((s) => s.code === 'GARDEN').placements.find((p) => p.id === beforePet.id)
  ok('undo only deactivates one placement', undone && undone.active === false, JSON.stringify(undone))
  const restore = page.getByRole('button', { name: '恢复' }).first()
  await restore.waitFor({ timeout: 5000 })
  await restore.click()
  await page.waitForTimeout(400)
  const afterRestore = (await (await context.request.get(BASE + '/api/world')).json()).data
  const restored = afterRestore.scenes.find((s) => s.code === 'GARDEN').placements.find((p) => p.id === beforePet.id)
  ok('restore brings the same id back', restored && restored.active === true, JSON.stringify(restored))
  await page.screenshot({ path: SHOT_DIR + '/81-world-decoration-restore.png' })
} finally {
  await browser.close()
}
console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
