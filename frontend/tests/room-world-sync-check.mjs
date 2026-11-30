// 使用独立新账号，验证删除家具后进入私人世界、刷新以及保存失败时的行为。
// M1c：默认渲染器已切 Pixi；本脚本依赖 legacy DOM 舞台/摆放物，显式 pin `?renderer=legacy`。
import assert from 'node:assert/strict'
import { chromium, expect } from '@playwright/test'

const BASE = process.env.PIXROOM_BASE ?? 'http://127.0.0.1:5176'
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
const api = async (method, path, data) => {
  const response = await context.request.fetch(BASE + '/api' + path, { method, data })
  assert.equal(response.status(), 200, `${method} ${path}: ${await response.text()}`)
  return (await response.json()).data
}
try {
  const username = process.env.PIXROOM_SYNC_USER ?? 'roomsync_' + Date.now()
  assert.match(username, /^roomsync_[a-zA-Z0-9_]+$/, '只允许使用 roomsync_ 专用测试账号')
  await api('POST', process.env.PIXROOM_SYNC_USER ? '/auth/login' : '/auth/register', {
    username, nickname: '房间同步验证', password: 'roomsync_test123',
  })
  console.log('TEST USER ' + username)
  // 测试账号不需要自主生活：注册后立即暂停，避免服务端调度器长期为一次性账号调用模型。
  const paused = await api('PUT', '/pet/autonomy-settings', { enabled: false })
  assert.equal(paused.settings.enabled, false)
  console.log('PASS 测试账号自主生活已暂停，不再消耗模型额度')
  const lamp = await api('POST', '/components', {
    name: '同步验证小灯' + Date.now(), category: 'FURNITURE', width: 16, height: 16,
    palette: ['#00000000', '#f2c14eff'], data: Array(256).fill(1),
    anchorX: 8, anchorY: 15, footprintW: 1, footprintH: 1, layer: 3,
    tags: ['灯'], visibility: 'PRIVATE',
  })
  const placements = [{ componentId: lamp.id, x: 8, y: 10, layer: 3, rotation: 0, zIndex: 0 }]
  async function seedLamp() {
    const room = await api('GET', '/room')
    await api('PUT', '/room/placements', { version: room.version, placements })
    await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
    await expect(page.locator('.room-layout .room-placement')).toHaveCount(1)
  }
  async function removeLamp() {
    await page.locator('.room-layout .room-placement').click()
    await page.getByRole('button', { name: '删除', exact: true }).click()
    await expect(page.locator('.room-layout .room-placement')).toHaveCount(0)
    await expect(page.locator('.room-head__dirty')).toBeVisible()
  }
  async function enterWorld() {
    await page.getByRole('button', { name: '我的世界', exact: true }).click()
    await expect(page.locator('[data-current-scene="HOME"]')).toBeVisible()
  }

  await seedLamp()
  await removeLamp()
  await enterWorld()
  await expect(page.locator('[data-current-scene="HOME"] .room-placement')).toHaveCount(0)
  assert.equal((await api('GET', '/room')).placements.length, 0)
  await page.reload({ waitUntil: 'networkidle' })
  await expect(page.locator('.room-layout .room-placement')).toHaveCount(0)
  await enterWorld()
  await expect(page.locator('[data-current-scene="HOME"] .room-placement')).toHaveCount(0)
  console.log('PASS 删除后进入世界会先保存；世界小屋和刷新后的房间均无小灯')

  const refreshWouldWarn = () => page.evaluate(() => {
    const event = new Event('beforeunload', { cancelable: true })
    window.dispatchEvent(event)
    return event.defaultPrevented
  })
  assert.equal(await refreshWouldWarn(), false)
  await seedLamp()
  await removeLamp()
  assert.equal(await refreshWouldWarn(), true)
  const refreshDialog = page.waitForEvent('dialog')
  const cancelledReload = page.reload({ timeout: 10000 }).catch(() => null)
  const warning = await refreshDialog
  assert.equal(warning.type(), 'beforeunload')
  await warning.dismiss()
  await cancelledReload
  await expect(page.locator('.room-layout .room-placement')).toHaveCount(0)
  await page.route('**/api/room/placements', (route) => route.fulfill({
    status: 503, contentType: 'application/json',
    body: JSON.stringify({ code: 503, message: '模拟保存失败' }),
  }))
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await expect(page.getByText('模拟保存失败', { exact: true })).toBeVisible()
  await expect(page.locator('.world-map')).toHaveCount(0)
  await expect(page.locator('.room-head__dirty')).toBeVisible()
  await expect(page.locator('.room-layout .room-placement')).toHaveCount(0)
  assert.equal((await api('GET', '/room')).placements.length, 1)
  await page.unroute('**/api/room/placements')
  await enterWorld()
  assert.equal((await api('GET', '/room')).placements.length, 0)
  assert.equal(await refreshWouldWarn(), false)
  console.log('PASS 保存失败保留删除草稿并阻止切换；重试成功；未保存时刷新有提醒')

  await seedLamp()
  await removeLamp()
  await page.getByRole('button', { name: '设置', exact: true }).click()
  const settings = page.getByRole('dialog', { name: '房间设置' })
  await settings.locator('input').fill('同步验证房间')
  await settings.getByRole('button', { name: '保存设置', exact: true }).click()
  await expect(settings).not.toBeVisible()
  await expect(page.locator('.room-head__dirty')).toBeVisible()
  await enterWorld()
  assert.equal((await api('GET', '/room')).placements.length, 0)
  await expect(page.locator('[data-current-scene="HOME"] .room-placement')).toHaveCount(0)
  console.log('PASS 修改房间设置不会把未保存的家具删除误标为已保存')

  await seedLamp()
  await removeLamp()
  let releaseSave
  const savingGate = new Promise((resolve) => { releaseSave = resolve })
  await page.route('**/api/room/placements', async (route) => {
    await savingGate
    await route.continue()
  })
  const saveStarted = page.waitForRequest((request) =>
    request.method() === 'PUT' && request.url().endsWith('/api/room/placements'))
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await saveStarted
  await page.locator('.room-layout__right .inventory__item').filter({ hasText: lamp.name }).click()
  releaseSave()
  await expect(page.getByText('本次修改已保存，还有新的修改未保存', { exact: true })).toBeVisible()
  await expect(page.locator('.world-map')).toHaveCount(0)
  await expect(page.locator('.room-head__dirty')).toBeVisible()
  await expect(page.locator('.room-layout .room-placement')).toHaveCount(1)
  assert.equal((await api('GET', '/room')).placements.length, 0)
  await page.unroute('**/api/room/placements')
  await enterWorld()
  assert.equal((await api('GET', '/room')).placements.length, 1)
  console.log('PASS 保存期间继续编辑不会丢失新修改或打开旧布局')

  await seedLamp()
  await removeLamp()
  const current = await api('GET', '/room')
  await api('PUT', '/room/placements', {
    version: current.version, placements: [{ ...placements[0], x: 9 }],
  })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  const conflict = page.getByRole('dialog', { name: '房间已在其他页面更新' })
  await expect(conflict).toBeVisible()
  await conflict.getByRole('button', { name: '保留当前草稿', exact: true }).click()
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await expect(conflict).toBeVisible()
  await expect(page.locator('.world-map')).toHaveCount(0)
  await expect(page.locator('.room-layout .room-placement')).toHaveCount(0)
  assert.equal((await api('GET', '/room')).placements[0].x, 9)
  console.log('PASS 多页面版本冲突保留草稿；再次尝试仍不会覆盖远端房间')
} finally {
  await browser.close()
}
