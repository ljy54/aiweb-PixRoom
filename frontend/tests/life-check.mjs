// P0/P1 生活事件验收：房间侧栏“她现在/她今天说/今天的小事” + 宠物页时间线。
// 用法：cd frontend && node tests/life-check.mjs
// 前置：Vite 5173 + 后端 8080 已启动；demo 账号已有至少一条今天的生活事件。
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
page.on('console', (message) => {
  if (message.type() === 'error') errors.push(message.text().slice(0, 240))
})
page.on('pageerror', (error) => errors.push('pageerror: ' + String(error).slice(0, 240)))

try {
  const login = await context.request.post(BASE + '/api/auth/login', {
    data: { username: 'demo', password: 'pixroom123' },
  })
  ok('demo login', login.ok(), String(login.status()))

  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-stage').waitFor({ timeout: 20000 })
  await page.locator('.pet-side__life').waitFor({ timeout: 10000 })

  // “她现在”是服务端 actor 的诚实位置行，必须始终存在，不能靠事件模板兜底。
  const nowRow = page.locator('.pet-side__now')
  await nowRow.waitFor({ timeout: 10000 })
  const nowText = (await nowRow.innerText()).trim()
  ok('room side always has now/location row', nowText.includes('她现在') && nowText.length > 3, nowText)

  const pageText = await page.locator('.room-page').innerText()
  ok('no default fake thought phrase', !pageText.includes('在房间里慢慢转悠'))

  const labels = await page.locator('.pet-side__life-label').allInnerTexts()
  console.log('side rows:', labels.join(' | '))

  const lifeRes = await context.request.get(BASE + '/api/pet/life-state')
  const life = (await lifeRes.json()).data
  ok('LifeState API readable', lifeRes.ok() && life != null, String(lifeRes.status()))

  const thoughtRow = page.locator('.pet-side__thought')
  if (life.thought?.status === 'ACTIVE' && String(life.thought.text ?? '').trim()) {
    const appeared = await thoughtRow
      .waitFor({ timeout: 7000 })
      .then(() => true)
      .catch(() => false)
    const text = appeared ? (await thoughtRow.innerText()).trim() : ''
    ok('live thought row appears when API has thought', appeared && text.length > 2, text)
  } else {
    console.log('no active thought in LifeState; skip thought-row assertion')
  }

  const planRow = page.locator('.pet-side__plan')
  if (life.plan) {
    const appeared = await planRow
      .waitFor({ timeout: 7000 })
      .then(() => true)
      .catch(() => false)
    const text = appeared ? (await planRow.innerText()).trim() : ''
    const stepCount = appeared ? await planRow.locator('.pet-side__steps li').count() : 0
    ok('plan row appears when API has plan', appeared && text.length > 2, text)
    ok('plan steps capped at 3', stepCount <= 3, String(stepCount))
  } else {
    console.log('no plan in LifeState; skip plan-row assertion')
  }

  const sideItems = page.locator('.pet-side__life-list li')
  const sideCount = await sideItems.count()
  ok('today events capped at 3', sideCount <= 3, String(sideCount))
  console.log('today side events:', sideCount)
  await page.locator('.room-layout__left').screenshot({ path: SHOT_DIR + '/72-room-life-panel.png' })

  await page.goto(BASE + '/pet', { waitUntil: 'networkidle' })
  await page.locator('.life-timeline').waitFor({ timeout: 20000 })
  const lifeDays = await page.locator('.life-day').count()
  const lifeEvents = await page.locator('.life-event').count()
  ok('timeline has at least one day group', lifeDays >= 1, String(lifeDays))
  const currentEvents=(await (await context.request.get(BASE+'/api/pet/life/recent?limit=100')).json()).data
  ok('timeline matches current API event count',lifeEvents===currentEvents.length,`${lifeEvents}/${currentEvents.length}`)
  const timelineText=await page.locator('.life-timeline').innerText()
  ok('timeline shows API event titles',currentEvents.every(e=>timelineText.includes(e.title)))
  const memories=(await (await context.request.get(BASE+'/api/pet/memories')).json()).data
  ok('memory list matches API availability',memories.length===0||(await page.locator('.memory').count())===memories.length)
  const lifeCard = page.locator('.life-now')
  ok('pet page has current life card', (await lifeCard.count()) === 1)
  if ((await lifeCard.count()) === 1) {
    const cardText = await lifeCard.innerText()
    ok(
      'pet life card shows location row',
      (cardText.includes('现在的她') || cardText.includes('她现在')) && cardText.length > 8,
      cardText.slice(0, 120),
    )
  }
  await page.locator('.life-timeline').screenshot({ path: SHOT_DIR + '/73-pet-life-timeline.png' })

  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(300)
  const overflow = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    innerWidth: window.innerWidth,
  }))
  ok('390px no horizontal overflow', overflow.scrollWidth <= overflow.innerWidth, JSON.stringify(overflow))
  await page.locator('.life-timeline').screenshot({ path: SHOT_DIR + '/74-pet-life-timeline-390.png' })

  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-stage').waitFor({ timeout: 20000 })
  await page.waitForTimeout(300)
  const roomOverflow = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    innerWidth: window.innerWidth,
  }))
  ok('390px room no horizontal overflow', roomOverflow.scrollWidth <= roomOverflow.innerWidth, JSON.stringify(roomOverflow))
  await page.screenshot({ path: SHOT_DIR + '/75-room-life-390.png', fullPage: true })

  ok('no console/page errors', errors.length === 0, errors.join(' || '))
} finally {
  await browser.close()
}

console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
