// 私人世界交互验收：点击墙上物品 → 走到墙下抬头看；户外热点点击；以及场景切换时延。
// M2：默认渲染器 Pixi（含 GARDEN/BEACH 舞台），末尾补 legacy 户外回退检查。
import { chromium } from '@playwright/test'
import assert from 'node:assert/strict'

const BASE = process.env.PIXROOM_BASE ?? 'http://127.0.0.1:5176'
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
const errors = []
page.on('pageerror', (error) => errors.push(error.message))
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const api = async (method, path, data) => {
  const response = await context.request.fetch(BASE + '/api' + path, { method, data })
  assert.equal(response.status(), 200, `${method} ${path}: ${await response.text()}`)
  return (await response.json()).data
}
async function waitWorld(predicate, timeout = 20000) {
  const started = Date.now()
  while (Date.now() - started < timeout) {
    const world = await api('GET', '/world')
    if (predicate(world)) return { world, elapsed: Date.now() - started }
    await sleep(250)
  }
  throw new Error('等待世界状态超时')
}
try {
  await api('POST', '/auth/login', { username: 'demo', password: 'pixroom123' })
  let world = await api('GET', '/world')
  if (world.actor.scene !== 'HOME') {
    await api('POST', '/world/travel', { scene: 'HOME' })
    world = (await waitWorld((value) => value.actor.scene === 'HOME' && value.actor.state !== 'TRAVELING')).world
  }
  if (world.actor.state === 'SLEEPING') await api('POST', '/world/poke', {})
  if (world.actor.state !== 'IDLE') {
    world = (await waitWorld((value) => value.actor.state === 'IDLE')).world
  }

  await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('[data-current-scene="HOME"]').waitFor()

  const wall = page.locator('.world-stage-frame .room-placement[data-layer="2"]').first()
  await wall.waitFor()
  const componentId = Number(await wall.getAttribute('data-component-id'))
  assert.ok(componentId > 0)
  const [activityResponse] = await Promise.all([
    page.waitForResponse(
      (response) =>
        response.url().includes('/api/world/activity') && response.request().method() === 'POST',
    ),
    wall.click(),
  ])
  const payload = activityResponse.request().postDataJSON()
  assert.equal(payload.type, 'LOOK_UP')
  assert.equal(payload.componentId, componentId)
  const activity = await activityResponse.json()
  assert.equal(activity.data.actor.state, 'ACTING')
  assert.equal(activity.data.actor.activityLabel, '抬头看看')
  assert.ok(activity.data.actor.endsAt - activity.data.actor.startedAt <= 8000)
  console.log('PASS 点击墙上物品只触发一次精确的抬头看，不会触发慢慢走走')
  await page.getByText('抬头看看「').first().waitFor()
  await page.screenshot({ path: 'screenshots/100-wall-look-up.png', fullPage: true })

  const wallDone = await waitWorld((value) => value.actor.state === 'IDLE', 15000)
  console.log(`PASS 抬头看 ${(wallDone.elapsed / 1000).toFixed(1)} 秒内结束`)
  assert.ok(wallDone.elapsed < 12000)

  const started = Date.now()
  await api('POST', '/world/travel', { scene: 'GARDEN' })
  const arrived = await waitWorld(
    (value) => value.actor.scene === 'GARDEN' && value.actor.state !== 'TRAVELING',
    20000,
  )
  console.log(`PASS 场景切换 ${((Date.now() - started) / 1000).toFixed(1)} 秒到达（服务端确认）`)
  assert.ok(Date.now() - started < 12000)
  await api('POST', '/world/travel', { scene: 'HOME' })
  await waitWorld((value) => value.actor.scene === 'HOME' && value.actor.state !== 'TRAVELING', 20000)

  // M2：GARDEN 的 pixi DOM 热点点击仍触发 activity
  await api('POST', '/world/travel', { scene: 'GARDEN' })
  await waitWorld((value) => value.actor.scene === 'GARDEN' && value.actor.state !== 'TRAVELING', 20000)
  await page.locator('[data-scene-tab="GARDEN"]').click()
  const gardenStage = page.locator('[data-current-scene="GARDEN"] .outdoor--pixi')
  await gardenStage.waitFor({ timeout: 15000 })
  // 等页面世界快照跟上（1s 轮询），atScene 为真后热点才会发 activity
  await page
    .waitForFunction(
      () => document.querySelector('.world-status__location')?.textContent?.includes('小花园'),
      null,
      { timeout: 15000 },
    )
    .catch(() => {})
  const gardenSpot = gardenStage.locator('.outdoor__spot').first()
  await gardenSpot.waitFor({ timeout: 10000 })
  const [gardenActivityResponse] = await Promise.all([
    page.waitForResponse(
      (response) =>
        response.url().includes('/api/world/activity') && response.request().method() === 'POST',
      { timeout: 20000 },
    ),
    gardenSpot.click(),
  ])
  const gardenPayload = gardenActivityResponse.request().postDataJSON()
  assert.ok(gardenPayload.type, '户外热点应带活动类型')
  console.log('PASS 户外热点点击触发 activity（GARDEN pixi DOM overlay）')

  // M2 回退：legacy 渲染器下 GARDEN 仍是 legacy SVG 舞台
  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage').waitFor({ timeout: 20000 })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('[data-scene-tab="GARDEN"]').click()
  const legacyGarden = page.locator('[data-current-scene="GARDEN"] .outdoor:not(.outdoor--pixi)')
  await legacyGarden.waitFor({ timeout: 15000 })
  console.log('PASS legacy GARDEN 户外舞台回退可用')

  assert.deepEqual(errors, [])
  console.log('PASS 无浏览器异常')
} finally {
  await browser.close()
}
