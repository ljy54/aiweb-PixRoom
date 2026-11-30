// 昼夜时段 + 宠物自主行为验收脚本（Playwright）
// 用法：cd frontend && node tests/time-pet-check.mjs
// 前置：隔离前端 http://localhost:5176 + 后端 http://localhost:8086 已启动。
// M1c：默认渲染器已切 Pixi；本脚本覆盖 legacy DOM 舞台（昼夜叠层/宠物 DOM），显式 pin `?renderer=legacy`。
import { mkdirSync } from 'node:fs'
import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const SHOT_DIR = 'screenshots'
mkdirSync(SHOT_DIR, { recursive: true })

const errors = []
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
page.on('console', (message) => {
  if (message.type() === 'error') errors.push(message.text().slice(0, 240))
})
page.on('pageerror', (error) => errors.push('pageerror: ' + String(error).slice(0, 240)))

let failed = 0
const ok = (name, condition, detail = '') => {
  console.log((condition ? 'PASS ' : 'FAIL ') + name + (condition ? '' : ' ' + detail))
  if (!condition) failed += 1
}
const skip = (name, reason) => console.log('SKIP ' + name + ' ' + reason)

const overlay = page.locator('.day-phase')
const clock = page.locator('.room-clock__time')

async function poseRect() {
  return page.locator('.room-stage__pet--pose').evaluate((element) => {
    const stage = element.closest('.room-stage')
    const stageRect = stage?.getBoundingClientRect()
    const rect = element.getBoundingClientRect()
    return {
      zIndex: getComputedStyle(element).zIndex,
      centerRatioX: stageRect ? (rect.left + rect.width / 2 - stageRect.left) / stageRect.width : -1,
      centerRatioY: stageRect ? (rect.top + rect.height - stageRect.top) / stageRect.height : -1,
    }
  })
}

try {
  const login = await context.request.post(BASE + '/api/auth/login', {
    data: { username: 'demo', password: 'pixroom123' },
  })
  ok('demo login', login.ok(), String(login.status()))

  // 私有世界以服务端 actor 为准：测试前把真实位置收回小屋，并明确唤醒。
  async function ensureHomeActor() {
    for (let i = 0; i < 40; i++) {
      const res = await context.request.post(BASE + '/api/world/reconcile', { data: {} })
      const body = await res.json()
      const actor = body.data?.actor
      if (!actor) break
      if (actor.scene === 'HOME' && actor.state === 'IDLE') return
      if (actor.state === 'SLEEPING' || actor.state === 'ACTING') {
        await context.request.post(BASE + '/api/world/poke', { data: {} })
      } else if (actor.state === 'IDLE' && actor.scene !== 'HOME') {
        await context.request.post(BASE + '/api/world/travel', { data: { scene: 'HOME' } })
      }
      await new Promise((resolve) => setTimeout(resolve, 1000))
    }
  }
  await ensureHomeActor()

  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-stage').waitFor({ timeout: 20000 })
  await page.locator('.room-stage__pet').waitFor({ timeout: 10000 })

  // 1) 时钟与时段切换（自动 / 白天 / 黄昏 / 夜晚）
  ok('clock visible', (await clock.count()) === 1)
  const clockText = (await clock.innerText()).trim()
  ok('clock format HH:mm', /^([01]\d|2[0-3]):[0-5]\d$/.test(clockText), clockText)
  for (const label of ['自动', '白天', '黄昏', '夜晚']) {
    ok(
      'toolbar has phase button ' + label,
      (await page.getByRole('button', { name: label, exact: true }).count()) > 0,
    )
  }

  // 2) 切到夜晚：叠层出现、z-index 在宠物之下（500 < 510），不使用 blend/filter
  await page.getByRole('button', { name: '夜晚', exact: true }).click()
  await page.locator('.day-phase[data-day-phase="NIGHT"]').waitFor({ timeout: 5000 })
  await page.waitForTimeout(700)
  ok('night overlay applied', (await page.locator('.day-phase--night').count()) === 1)
  const overlayStyle = await overlay.evaluate((element) => {
    const style = getComputedStyle(element)
    return { zIndex: style.zIndex, mixBlendMode: style.mixBlendMode, filter: style.filter }
  })
  ok('overlay z-index 500', overlayStyle.zIndex === '500', JSON.stringify(overlayStyle))
  ok(
    'overlay has no blend/filter',
    overlayStyle.mixBlendMode === 'normal' && overlayStyle.filter === 'none',
    JSON.stringify(overlayStyle),
  )
  const hasStars = await page
    .locator('.day-phase__layer--night')
    .evaluate((element) => getComputedStyle(element).backgroundImage.includes('radial-gradient'))
  ok('night layer draws star dots', hasStars)
  const stored = (await (await context.request.get(BASE + '/api/world/environment')).json()).data
  ok('night override persisted on server', stored?.phaseOverride === 'NIGHT', JSON.stringify(stored))

  // 3) 「逗它一下」：宠物姿态 + 气泡（3.5s 内截图留证据）
  await page.getByRole('button', { name: '逗它一下' }).click()
  const bubble = page.locator('.pet-bubble')
  await bubble.waitFor({ timeout: 6000 })
  const bubbleText = (await bubble.innerText()).trim()
  ok('pet bubble appears', bubbleText.length > 0, bubbleText)
  ok('pet pose applied', (await page.locator('.room-stage__pet--pose').count()) === 1)
  const poseStyle = await poseRect()
  const poseInStage =
    poseStyle.zIndex === '510' &&
    poseStyle.centerRatioX > 0 &&
    poseStyle.centerRatioX < 1 &&
    poseStyle.centerRatioY > 0.5 &&
    poseStyle.centerRatioY <= 1
  ok('pet pose positioned in stage', poseInStage, JSON.stringify(poseStyle))
  await page.locator('.room-layout__center').screenshot({ path: SHOT_DIR + '/63-day-night-pet.png' })
  // 等气泡自然消失，避免第 4 步误把「逗它一下」的气泡当成自主探索的气泡
  try {
    await page.locator('.pet-bubble').waitFor({ state: 'detached', timeout: 6000 })
  } catch {
    // 已经消失时 waitFor 会立刻通过；超时则忽略，后续断言仍能区分 walk 状态
  }

  // 4) 服务端 actor 已经接管小屋宠物位置；旧的本地自动探索不再是事实来源。
  ok('server actor rendered in home', (await page.locator('.room-stage__pet').count()) === 1)
  await page.getByRole('button', { name: '白天', exact: true }).click()
  await page.getByRole('button', { name: '预览房间' }).click()

  // 4.1) 点击地板：宠物跟随走过去，但不唤醒、不弹气泡
  const stageBox = await page.locator('.room-stage').boundingBox()
  if (stageBox) {
    try {
      await page.locator('.pet-bubble').waitFor({ state: 'detached', timeout: 6000 })
    } catch {
      // 气泡还在时可继续，下面的断言只关心移动
    }
    const clickPoseBefore = await poseRect()
    // 找一块没有家具覆盖、且离宠物当前位置较远的地板，避免点到家具或同格
    const clickPoint = await page.evaluate((preferLeft) => {
      const stage = document.querySelector('.room-stage')
      if (!stage) return null
      const rect = stage.getBoundingClientRect()
      const occupied = [...stage.querySelectorAll('.room-placement')].map((el) => el.getBoundingClientRect())
      const xs = preferLeft ? [0.1, 0.2, 0.3, 0.4] : [0.9, 0.8, 0.7, 0.6]
      for (const xRatio of xs) {
        for (const yRatio of [0.95, 0.9, 0.8]) {
          const x = rect.left + rect.width * xRatio
          const y = rect.top + rect.height * yRatio
          if (!occupied.some((box) => x >= box.left && x <= box.right && y >= box.top && y <= box.bottom)) {
            return { x, y }
          }
        }
      }
      return null
    }, clickPoseBefore.centerRatioX > 0.5)
    if (clickPoint) {
      await page.mouse.click(clickPoint.x, clickPoint.y)
    } else {
      await page.mouse.click(stageBox.x + stageBox.width * 0.85, stageBox.y + stageBox.height * 0.85)
    }
    await page.waitForTimeout(500)
    ok('click marker appears', (await page.locator('.room-stage__move-marker').count()) === 1)
    await page.waitForTimeout(2200)
    const clickPoseAfter = await poseRect()
    ok(
      'click-to-move follows',
      Math.abs(clickPoseAfter.centerRatioX - clickPoseBefore.centerRatioX) > 0.002 ||
        Math.abs(clickPoseAfter.centerRatioY - clickPoseBefore.centerRatioY) > 0.002,
      JSON.stringify({ clickPoseBefore, clickPoseAfter }),
    )
  } else {
    ok('stage box available', false)
  }

  // 5) 服务端 actor 的睡眠由 WorldServiceTest 覆盖；这里只验证夜间视觉仍可切换
  const hour = new Date().getHours()
  if (hour >= 21 || hour < 6) {
    await page.getByRole('button', { name: '夜晚', exact: true }).click()
    await page.locator('.day-phase[data-day-phase="NIGHT"]').waitFor({ timeout: 5000 })
    ok('night phase applied', (await page.locator('.day-phase--night').count()) === 1)
    skip('night actor sleep', '服务端睡眠由 WorldServiceTest 覆盖')
  } else {
    skip('night phase applied', '当前本机时间不是夜晚，视觉由单测覆盖')
  }

  // 6) 黄昏叠层 + 刷新后覆盖值仍在
  await page.getByRole('button', { name: '黄昏', exact: true }).click()
  await page.locator('.day-phase[data-day-phase="DUSK"]').waitFor({ timeout: 5000 })
  ok('dusk overlay applied', (await page.locator('.day-phase--dusk').count()) === 1)
  await page.reload({ waitUntil: 'networkidle' })
  await page.locator('.room-stage').waitFor({ timeout: 20000 })
  await page.locator('.day-phase[data-day-phase="DUSK"]').waitFor({ timeout: 5000 })
  ok('dusk override survives reload', (await page.locator('.day-phase--dusk').count()) === 1)

  // 7) 恢复自动模式
  await page.getByRole('button', { name: '自动', exact: true }).click()
  await page.waitForFunction(() => document.querySelector('[aria-label="房间时段"] button[aria-pressed="true"]')?.textContent === '自动')
  const autoPressed = await page
    .getByRole('button', { name: '自动', exact: true })
    .getAttribute('aria-pressed')
  ok('auto mode selected', autoPressed === 'true', String(autoPressed))
  const autoStored = (await (await context.request.get(BASE + '/api/world/environment')).json()).data
  ok('auto override persisted on server', autoStored?.phaseOverride === 'AUTO', JSON.stringify(autoStored))

  // 8) 相机：沿用当前时段（拍照时冻结），html-to-image 能截到叠层
  await page.getByRole('button', { name: '相机', exact: true }).click()
  const camera = page.getByRole('dialog')
  await camera.getByText('房间相机').waitFor({ timeout: 10000 })
  const frozenPhase = await camera.locator('.day-phase').getAttribute('data-day-phase')
  ok('camera freezes day phase', ['DAY', 'DUSK', 'NIGHT'].includes(frozenPhase ?? ''), String(frozenPhase))
  await camera.getByRole('button', { name: '拍照' }).click()
  const previewImage = camera.locator('img[alt="房间照片预览"]')
  await previewImage.waitFor({ timeout: 30000 })
  const naturalWidth = await previewImage.evaluate((element) => element.naturalWidth)
  ok('camera capture non-blank', naturalWidth > 0, String(naturalWidth))
  await page.screenshot({ path: SHOT_DIR + '/66-camera-with-dayphase.png' })
  await page.keyboard.press('Escape')

  // 9) 气泡在相机取景内：逗一下后立刻开相机，暂停时气泡冻结可被拍到
  await page.locator('.room-stage').waitFor({ timeout: 10000 })
  await page.getByRole('button', { name: '逗它一下' }).click()
  await page.locator('.pet-bubble').waitFor({ timeout: 5000 })
  const pokeText = (await page.locator('.pet-bubble').innerText()).trim()
  await page.getByRole('button', { name: '相机', exact: true }).click()
  const bubbleCamera = page.getByRole('dialog')
  await bubbleCamera.getByText('房间相机').waitFor({ timeout: 10000 })
  await bubbleCamera.locator('.pet-bubble').waitFor({ timeout: 5000 })
  const frozenBubble = (await bubbleCamera.locator('.pet-bubble').innerText()).trim()
  ok('camera view shows frozen bubble', frozenBubble.length > 0 && frozenBubble === pokeText, frozenBubble)
  await page.waitForTimeout(500)
  ok('camera dialog visible for screenshot', await bubbleCamera.isVisible())
  await page.screenshot({ path: SHOT_DIR + '/67-camera-with-bubble.png' })
  await page.keyboard.press('Escape')
} catch (error) {
  failed += 1
  console.log('FAIL unexpected error ' + String(error).slice(0, 400))
} finally {
  const realErrors = [...new Set(errors)]
  ok('no browser console errors', realErrors.length === 0, JSON.stringify(realErrors))
  console.log(failed === 0 ? 'ALL PASS' : 'FAILED ' + failed)
  await browser.close()
  if (failed > 0) process.exitCode = 1
}
