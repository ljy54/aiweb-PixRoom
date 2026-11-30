// 生活状态联调冒烟：demo 打开房间，确认“她现在”来自真实 LifeState API，且页面无报错、390px 不溢出。
// 用法：cd frontend && node tests/living-companion-check.mjs
// 前置：Vite 5173 + 后端 8080 已启动（PIXROOM_BASE 可覆盖）。
// M1c：默认渲染器已切 Pixi；本脚本等待 legacy DOM 舞台，显式 pin `?renderer=legacy`。
import { mkdirSync } from 'node:fs'
import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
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
let originalLevel
page.on('console', (message) => {
  if (message.type() === 'error') errors.push(message.text().slice(0, 240))
})
page.on('pageerror', (error) => errors.push('pageerror: ' + String(error).slice(0, 240)))

try {
  const login = await context.request.post(BASE + '/api/auth/login', {
    data: { username: 'demo', password: 'pixroom123' },
  })
  ok('demo login', login.ok(), String(login.status()))
  originalLevel = (await (await context.request.get(BASE + '/api/pet/life-state')).json()).data.settings.activityLevel
  await context.request.put(BASE + '/api/pet/autonomy-settings', { data: { activityLevel: 'NORMAL' } })

  const lifeResponsePromise = page
    .waitForResponse(
      (response) =>
        response.url().includes('/api/pet/life-state') && response.request().method() === 'GET',
      { timeout: 20000 },
    )
    .catch(() => null)

  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  const lifeResponse = await lifeResponsePromise
  ok(
    'LifeState API 200',
    lifeResponse?.status() === 200,
    lifeResponse ? String(lifeResponse.status()) : 'no life-state response',
  )

  await page.locator('.room-layout .room-stage').waitFor({ timeout: 20000 })
  await page.locator('.pet-side').waitFor({ timeout: 10000 })
  const nowRow = page.locator('.pet-side__now')
  await nowRow.waitFor({ timeout: 10000 })
  const nowText = (await nowRow.innerText()).trim()
  ok('pet side location row exists', nowText.includes('她现在') && nowText.length > 3, nowText)

  const sideText = await page.locator('.pet-side').innerText()
  ok('no fake default thought phrase', !sideText.includes('在房间里慢慢转悠'))

  await page.screenshot({ path: SHOT_DIR + '/90-living-companion-room.png', fullPage: true })

  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(400)
  const overflow = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    innerWidth: window.innerWidth,
  }))
  ok('390px no horizontal overflow', overflow.scrollWidth <= overflow.innerWidth, JSON.stringify(overflow))
  await page.screenshot({ path: SHOT_DIR + '/91-living-companion-room-390.png', fullPage: true })

  // 活跃度档位：宠物页切换安静/正常，校验 API 生效参数，最后必须恢复“正常”。
  await page.setViewportSize({ width: 1440, height: 1000 })
  await page.goto(BASE + '/pet', { waitUntil: 'networkidle' })
  await page.locator('.life-now').waitFor({ timeout: 20000 })
  const levelGroup = page.getByRole('group', { name: '小鲸活跃度' })
  await levelGroup.waitFor({ timeout: 10000 })
  ok('activity level group visible', await levelGroup.isVisible())
  const rhythm = page.locator('.life-now__rhythm')
  const normalRhythm = await rhythm.innerText()
  ok(
    'normal rhythm shows 2 minutes / 40 times',
    normalRhythm.includes('2 分钟') && normalRhythm.includes('40 次'),
    normalRhythm,
  )

  const levelPutPromise = page.waitForRequest(
    (request) => request.url().includes('/api/pet/autonomy-settings') && request.method() === 'PUT',
  )
  await levelGroup.getByRole('button', { name: '安静', exact: true }).click()
  const levelPayload = JSON.parse((await levelPutPromise).postData() ?? '{}')
  ok(
    'level change sends only activityLevel (no enabled replay)',
    levelPayload.activityLevel === 'QUIET' && !('enabled' in levelPayload),
    JSON.stringify(levelPayload),
  )
  await page.locator('.life-now__level-option.is-active', { hasText: '安静' }).waitFor({ timeout: 10000 })
  const quietRhythm = await rhythm.innerText()
  ok(
    'quiet rhythm shows 10 minutes / 12 times / 2 hours',
    quietRhythm.includes('10 分钟') && quietRhythm.includes('12 次') && quietRhythm.includes('2 小时'),
    quietRhythm,
  )
  const quietState = await (await context.request.get(BASE + '/api/pet/life-state')).json()
  const quietSettings = quietState.data?.settings ?? {}
  ok(
    'quiet level persisted with its numbers',
    quietSettings.activityLevel === 'QUIET' &&
      quietSettings.planningMinIntervalSeconds === 600 &&
      quietSettings.offlinePlanningIntervalMinutes === 120 &&
      quietSettings.dailyPlanningLimit === 12,
    JSON.stringify(quietSettings),
  )
  await page.screenshot({ path: SHOT_DIR + '/94-pet-activity-level.png', fullPage: true })

  await levelGroup.getByRole('button', { name: '正常', exact: true }).click()
  await page.locator('.life-now__rhythm').filter({ hasText: '2 分钟' }).waitFor({ timeout: 10000 })
  const restoredState = await (await context.request.get(BASE + '/api/pet/life-state')).json()
  ok('normal level restored', restoredState.data?.settings?.activityLevel === 'NORMAL')

  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(400)
  const petOverflow = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    innerWidth: window.innerWidth,
  }))
  ok(
    '390px pet page no horizontal overflow',
    petOverflow.scrollWidth <= petOverflow.innerWidth,
    JSON.stringify(petOverflow),
  )
  await page.screenshot({ path: SHOT_DIR + '/95-pet-activity-level-390.png', fullPage: true })
  await page.setViewportSize({ width: 1440, height: 1000 })

  // 长列表必须自己滚动，不能把整页无限撑长（记忆 / 一天 / 我的组件 / 库存）。
  const petPageHeight = await page.evaluate(() => document.documentElement.scrollHeight)
  ok('pet page height bounded', petPageHeight < 4200, String(petPageHeight))
  const petLists = await page.evaluate(() => {
    const pick = (selector) => {
      const el = document.querySelector(selector)
      return el ? { scroll: el.scrollHeight, client: el.clientHeight } : null
    }
    return { memory: pick('.memory-list'), timeline: pick('.life-timeline__days') }
  })
  ok(
    'pet timeline has bounded internal viewport',
    // Timeline has its own 620px cap; the separate memory list is capped at 480px.
    petLists.timeline !== null && petLists.timeline.client <= 620 && petLists.timeline.scroll >= petLists.timeline.client,
    JSON.stringify(petLists),
  )

  await page.goto(BASE + '/me', { waitUntil: 'networkidle' })
  await page.locator('.component-grid').first().waitFor({ timeout: 20000 })
  const mePageHeight = await page.evaluate(() => document.documentElement.scrollHeight)
  ok('profile page height bounded', mePageHeight < 3200, String(mePageHeight))
  const profileGrids = await page.evaluate(() =>
    [...document.querySelectorAll('.component-grid')].map((el) => ({
      scroll: el.scrollHeight,
      client: el.clientHeight,
    })),
  )
  ok(
    'profile grids scroll internally',
    profileGrids.some((grid) => grid.scroll > grid.client),
    JSON.stringify(profileGrids),
  )

  ok('no console/page errors', errors.length === 0, errors.join(' || '))
} finally {
  if (originalLevel) await context.request.put(BASE + '/api/pet/autonomy-settings', { data: { activityLevel: originalLevel } })
  await browser.close()
}

console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
