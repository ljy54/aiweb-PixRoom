// M1c pixi 场景冒烟：真实后端 + 前端 dev，验证默认 `/room` 走 pixi、相机平移/缩放、
// 点地坐标、相机对话框 extract 截图、天气天空、legacy 回退。
// 用法：node frontend/tests/scene-smoke.mjs（或 cd frontend && node tests/scene-smoke.mjs）
import { mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const SHOT_DIR = fileURLToPath(new URL('../screenshots/', import.meta.url))
mkdirSync(SHOT_DIR, { recursive: true })
const pageErrors = []
let failed = 0
const ok = (name, condition, detail = '') => {
  console.log((condition ? 'PASS ' : 'FAIL ') + name + (condition ? '' : ' ' + detail))
  if (!condition) failed += 1
}
const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
page.on('pageerror', (e) => pageErrors.push(String(e).slice(0, 400)))
const pixiStage = () => page.locator('.room-stage-pixi')
const petAttributes = () =>
  pixiStage().evaluate((el) => [el.getAttribute('data-pet-x'), el.getAttribute('data-pet-y')])
const sceneStats = () => page.evaluate(() => window.__pixroomSceneStats?.() ?? null)
try {
  const login = await context.request.post(BASE + '/api/auth/login', {
    data: { username: 'demo', password: 'pixroom123' },
  })
  ok('demo login', login.ok(), String(login.status()))

  // 演示世界的宠物会自主旅行/活动；本冒烟依赖 HOME 舞台（相机/点地），
  // 先确保她回到小屋且处于 IDLE（M3 表演/活动会让 move 接口 409，需要先唤醒）
  for (let attempt = 0; attempt < 8; attempt++) {
    const world = await context.request
      .get(BASE + '/api/world')
      .then((response) => (response.ok() ? response.json() : null))
      .catch(() => null)
    const actor = world?.data?.actor
    if (actor?.scene === 'HOME' && actor.state === 'IDLE') break
    if (actor && actor.state !== 'TRAVELING') {
      await context.request.post(BASE + '/api/world/poke').catch(() => {})
    }
    if (actor && actor.scene !== 'HOME') {
      await context.request
        .post(BASE + '/api/world/travel', { data: { scene: 'HOME' } })
        .catch(() => {})
    }
    await page.waitForTimeout(2000)
  }

  // 1. 编辑模式显示完整房间，预览模式恢复相机视口。
  await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
  const canvas = page.locator('[data-scene-renderer="pixi"] canvas')
  await canvas.waitFor({ timeout: 20000 })
  ok('edit canvas shows full room', await canvas.evaluate((el) => el.width === 384 && el.height === 256))
  await page.getByRole('button', { name: '预览房间', exact: true }).click()
  await page.getByRole('button', { name: '布置房间', exact: true }).waitFor({ timeout: 10000 })
  await page
    .waitForFunction(
      () => {
        const stats = window.__pixroomSceneStats?.()
        return stats != null && stats.homeBackdrop === true && stats.camera?.zoom === 3
      },
      null,
      { timeout: 20000 },
    )
    .catch(() => {})
  const initialStats = await sceneStats()
  const canvasInfo = await canvas.evaluate((el) => {
    const rect = el.getBoundingClientRect()
    return { width: el.width, height: el.height, boxWidth: rect.width, boxHeight: rect.height }
  })
  ok(
    'default room renders pixi canvas',
    canvasInfo.width > 0 && canvasInfo.boxWidth > 0 && canvasInfo.height > 0,
    JSON.stringify(canvasInfo),
  )
  ok(
    'camera default 320x224 @ zoom3',
    initialStats?.camera?.x === 32 &&
      initialStats?.camera?.y === 16 &&
      initialStats?.camera?.zoom === 3 &&
      canvasInfo.width === 960 &&
      canvasInfo.height === 672,
    JSON.stringify({ camera: initialStats?.camera, canvasInfo }),
  )

  const layoutBaseline = (await sceneStats())?.layoutRebuilds ?? 0

  // 3. 空白处拖拽平移相机（>6px 阈值）：内容跟随指针，x/y 增大且不重建布局
  const dragPoint = await page.evaluate(() => {
    const stage = document.querySelector('.room-stage-pixi')
    if (!stage) return null
    const rect = stage.getBoundingClientRect()
    for (const [fx, fy] of [[0.5, 0.8], [0.45, 0.75], [0.6, 0.85], [0.35, 0.85], [0.55, 0.7]]) {
      const px = rect.left + rect.width * fx
      const py = rect.top + rect.height * fy
      const element = document.elementFromPoint(px, py)
      if (!element || element.closest('button') || element.closest('.room-placement')) continue
      return { x: px, y: py }
    }
    return null
  })
  let panned = null
  if (dragPoint) {
    await page.mouse.move(dragPoint.x, dragPoint.y)
    await page.mouse.down()
    await page.mouse.move(dragPoint.x - 80, dragPoint.y - 40, { steps: 8 })
    await page.mouse.up()
    await page.waitForTimeout(250)
    panned = await sceneStats()
  }
  ok(
    'camera drag pans viewport',
    panned?.camera != null &&
      panned.camera.x > initialStats.camera.x &&
      panned.camera.y > initialStats.camera.y &&
      panned.layoutRebuilds === layoutBaseline,
    JSON.stringify({ before: initialStats?.camera, after: panned?.camera, layout: panned?.layoutRebuilds }),
  )

  // 4. 滚轮按整数档缩放 2/3/4（默认 3 → 4 → 3），不重建布局
  await page.mouse.move(dragPoint?.x ?? 600, dragPoint?.y ?? 500)
  await page.mouse.wheel(0, -120)
  await page.waitForTimeout(200)
  const zoomedIn = await sceneStats()
  await page.mouse.wheel(0, 120)
  await page.waitForTimeout(200)
  const zoomedBack = await sceneStats()
  ok(
    'camera wheel zoom integer steps',
    zoomedIn?.camera?.zoom === 4 &&
      zoomedBack?.camera?.zoom === 3 &&
      zoomedBack.layoutRebuilds === layoutBaseline,
    JSON.stringify({ in: zoomedIn?.camera, back: zoomedBack?.camera }),
  )

  // 5. 点地：相机坐标换算正确，宠物姿态变化且不重建布局
  let before = null
  try {
    await page.waitForFunction(
      () => document.querySelector('.room-stage-pixi')?.getAttribute('data-pet-x') != null,
      null,
      { timeout: 15000 },
    )
    before = await petAttributes()
  } catch {
    before = null
  }
  let after = null
  let attempts = 0
  let lastCell = null
  for (let attempt = 0; before && attempt < 8 && after === null; attempt++) {
    attempts = attempt + 1
    const clickPoint = await page.evaluate(() => {
      const stage = document.querySelector('.room-stage-pixi')
      const canvas = stage?.querySelector('canvas')
      if (!stage || !canvas) return null
      const rect = stage.getBoundingClientRect()
      const stats = window.__pixroomSceneStats?.() ?? null
      const camera = stats?.camera ?? { x: 32, y: 16, zoom: 3 }
      const petX = Number(stage.getAttribute('data-pet-x'))
      const petY = Number(stage.getAttribute('data-pet-y'))
      const grid = {
        width: Number(stage.getAttribute('data-grid-width')) || 24,
        height: Number(stage.getAttribute('data-grid-height')) || 16,
      }
      // 相机视口（场景像素）= canvas 逻辑尺寸 / zoom
      const viewWidth = canvas.width / camera.zoom
      const viewHeight = canvas.height / camera.zoom
      const floorTop = Math.ceil(grid.height * 0.57)
      const cells = []
      for (let cy = floorTop; cy < grid.height; cy++) {
        for (let cx = 0; cx < grid.width; cx++) cells.push([cx, cy])
      }
      cells.sort(
        (a, b) =>
          Math.abs(a[0] - petX) + Math.abs(a[1] - petY) -
          (Math.abs(b[0] - petX) + Math.abs(b[1] - petY)),
      )
      for (const [cx, cy] of cells) {
        if (cx === petX && cy === petY) continue
        // 格子中心（场景像素）-> 视口比例（考虑相机平移）
        const fx = ((cx + 0.5) * 16 - camera.x) / viewWidth
        const fy = ((cy + 0.5) * 16 - camera.y) / viewHeight
        if (fx < 0.04 || fx > 0.96 || fy < 0.04 || fy > 0.96) continue
        const px = rect.left + rect.width * fx
        const py = rect.top + rect.height * fy
        const element = document.elementFromPoint(px, py)
        // M3：摆件/交互部件/宠物都是 DOM button 覆盖层，点到它们会触发演出而不是点地移动
        if (!element || element.closest('button') || element.closest('.room-placement')) continue
        return { x: px, y: py, cell: [cx, cy] }
      }
      return null
    })
    if (!clickPoint) break
    lastCell = clickPoint.cell
    await page.mouse.click(clickPoint.x, clickPoint.y)
    try {
      await page.waitForFunction(
        (previous) => {
          const el = document.querySelector('.room-stage-pixi')
          return (
            el != null &&
            (el.getAttribute('data-pet-x') !== previous[0] ||
              el.getAttribute('data-pet-y') !== previous[1])
          )
        },
        before,
        { timeout: 4000 },
      )
      after = await petAttributes()
    } catch {
      // 被自主活动占用时刷新基线再重试
      before = await petAttributes()
    }
  }
  ok(
    'floor click moves pet pose (camera aware)',
    before != null && after != null && (before[0] !== after[0] || before[1] !== after[1]),
    JSON.stringify({ before, after, attempts, lastCell }),
  )

  const layoutAfterClick = await sceneStats()
  ok(
    'camera + pet interactions keep layout (no rebuild)',
    layoutAfterClick?.layoutRebuilds === layoutBaseline,
    JSON.stringify({ baseline: layoutBaseline, after: layoutAfterClick?.layoutRebuilds }),
  )

  // 6. DEV 下 window.__pixroomSceneCapture 返回相机取景 PNG Blob（320×224 × zoom3）
  const capture = await page.evaluate(async () => {
    const captureFn = window.__pixroomSceneCapture
    if (typeof captureFn !== 'function') return { exists: false, size: 0, type: '', width: 0, height: 0 }
    const blob = await captureFn()
    if (!blob) return { exists: true, size: 0, type: '', width: 0, height: 0 }
    const bitmap = await createImageBitmap(blob)
    return { exists: true, size: blob.size, type: blob.type, width: bitmap.width, height: bitmap.height }
  })
  ok(
    'extract capture returns viewport png blob',
    capture.exists &&
      capture.size > 1000 &&
      capture.type === 'image/png' &&
      capture.width === 960 &&
      capture.height === 672,
    JSON.stringify(capture),
  )

  // 7. 相机对话框：pixi 路径走 extract 截图，成片 320×224 × zoom3
  await page.getByRole('button', { name: '相机', exact: true }).first().click()
  const dialog = page.getByRole('dialog')
  await dialog.getByText('房间相机').waitFor({ timeout: 10000 })
  await dialog.locator('[data-scene-renderer="pixi"] canvas').waitFor({ timeout: 20000 })
  await dialog.getByRole('button', { name: '拍照' }).click()
  const previewImage = dialog.locator('img[alt="房间照片预览"]')
  await previewImage.waitFor({ timeout: 30000 })
  const previewSize = await previewImage.evaluate((img) => ({
    width: img.naturalWidth,
    height: img.naturalHeight,
  }))
  ok(
      'camera dialog exports 960x672 scene with 16px border and 32px name footer',
      previewSize.width === 992 && previewSize.height === 736,
    JSON.stringify(previewSize),
  )
  await page.screenshot({ path: SHOT_DIR + 'm1c-camera-dialog.png' })
  await page.keyboard.press('Escape')
  await dialog.waitFor({ state: 'detached', timeout: 10000 }).catch(() => {})

  // 8. 天气接入（M1c）：page.route 模拟 environment=RAIN，天空切到 sky-rain、光照走 rain 档
  const environmentRoutes = /\/api\/world(?:\/environment)?(?:\?|$)/
  const mockWorldEnvironment = async (environment) => {
    await page.unroute(environmentRoutes).catch(() => {})
    await page.route(environmentRoutes, async (route) => {
      const response = await route.fetch()
      const json = await response.json()
      if (json?.data) {
        const standalone = new URL(route.request().url()).pathname.endsWith('/environment')
        if (environment === null) {
          if (standalone) json.data = null
          else delete json.data.environment
        } else {
          const resolved = { ...(standalone ? json.data : json.data.environment), ...environment, phaseOverride: environment.phase ?? 'AUTO', manual: true }
          if (standalone) json.data = resolved
          else json.data.environment = resolved
        }
      }
      await route.fulfill({ response, json })
    })
  }
  await mockWorldEnvironment({
    serverTime: Date.now(),
    phase: 'DAY',
    weather: 'RAIN',
    weatherUntil: Date.now() + 3600_000,
    seed: 7,
  })
  await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
  await page
    .waitForFunction(
      () => {
        const stats = window.__pixroomSceneStats?.()
        return stats != null && stats.homeBackdrop === true && stats.sky === 'sky-rain.png'
      },
      null,
      { timeout: 20000 },
    )
    .catch(() => {})
  const rainStats = await sceneStats()
  ok(
    'rain environment switches sky + rain mode',
    rainStats?.sky === 'sky-rain.png' && rainStats?.mode === 'rain' && rainStats?.weather === 'RAIN',
    JSON.stringify(rainStats),
  )
  ok('weather change keeps single layout build', rainStats?.layoutRebuilds === 1, JSON.stringify(rainStats))
  await page.screenshot({ path: SHOT_DIR + 'm1c-rain.png' })

  // 8c. 环境粒子（M2）：RAIN 时 fx 激活（HOME 窗洞裁剪），且只有一次布局构建
  ok(
    'rain fx active (window masked)',
    rainStats?.fx?.kind === 'rain' && rainStats.fx.count > 0 && rainStats.fx.reducedMotion === false,
    JSON.stringify(rainStats?.fx),
  )
  ok(
    'rain fx keeps single layout build',
    rainStats?.layoutRebuilds === 1,
    JSON.stringify({ layout: rainStats?.layoutRebuilds, fx: rainStats?.fx }),
  )

  // 8d. 同页天气切换不重建布局：打开「我的世界」抽屉后，其每秒 /api/world 轮询会把
  //     environment 依次推成 CLEAR/RAIN，HOME pixi 舞台（v-show 保持挂载）只更新粒子层。
  await mockWorldEnvironment({
    serverTime: Date.now(),
    phase: 'DAY',
    weather: 'CLEAR',
    weatherUntil: Date.now() + 3600_000,
    seed: 7,
  })
  await page.getByRole('button', { name: '我的世界' }).click()
  await page
    .waitForFunction(
      () => {
        const stats = window.__pixroomSceneStats?.()
        return stats != null && stats.fx?.kind !== 'rain'
      },
      null,
      { timeout: 25000 },
    )
    .catch(() => {})
  const fxCleared = await sceneStats()
  await mockWorldEnvironment({
    serverTime: Date.now(),
    phase: 'DAY',
    weather: 'RAIN',
    weatherUntil: Date.now() + 3600_000,
    seed: 7,
  })
  await page
    .waitForFunction(
      () => {
        const stats = window.__pixroomSceneStats?.()
        return stats != null && stats.fx?.kind === 'rain'
      },
      null,
      { timeout: 25000 },
    )
    .catch(() => {})
  const fxRained = await sceneStats()
  await page.getByRole('button', { name: '返回我的小屋' }).click().catch(() => {})
  ok(
    'weather change updates fx without layout rebuild',
    fxCleared?.fx?.kind === 'none' &&
      fxRained?.fx?.kind === 'rain' &&
      fxRained?.layoutRebuilds === 1,
    JSON.stringify({
      cleared: fxCleared?.fx,
      rained: fxRained?.fx,
      layout: fxRained?.layoutRebuilds,
    }),
  )

  // 8a. 相机对话框跟随房间天气：对话框内 pixi 舞台的 stats 也应是 sky-rain / rain 档
  //     （重新进入 /room 以恢复主舞台的 dev stats 钩子；世界抽屉里的 pixi 舞台已卸载）
  await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
  await page.getByRole('button', { name: '相机', exact: true }).first().click()
  const weatherDialog = page.getByRole('dialog')
  await weatherDialog.getByText('房间相机').waitFor({ timeout: 10000 })
  await weatherDialog.locator('[data-scene-renderer="pixi"] canvas').waitFor({ timeout: 20000 })
  await page
    .waitForFunction(
      () => {
        const stats = window.__pixroomSceneStats?.()
        return stats != null && stats.homeBackdrop === true && stats.sky === 'sky-rain.png'
      },
      null,
      { timeout: 20000 },
    )
    .catch(() => {})
  const weatherDialogStats = await sceneStats()
  ok(
    'camera dialog follows room weather (rain)',
    weatherDialogStats?.sky === 'sky-rain.png' &&
      weatherDialogStats?.mode === 'rain' &&
      weatherDialogStats?.weather === 'RAIN',
    JSON.stringify(weatherDialogStats),
  )
  await page.screenshot({ path: SHOT_DIR + 'm1c-camera-weather.png' })
  await page.keyboard.press('Escape')
  await weatherDialog.waitFor({ state: 'detached', timeout: 10000 }).catch(() => {})

  // 8b. 无 environment 的旧快照：用 dayPhase（显式 DAY 覆盖）回退晴天 day 天空
  await page.evaluate(() => localStorage.setItem('pixroom:day-phase-override', 'DAY'))
  await mockWorldEnvironment(null)
  await page.reload({ waitUntil: 'networkidle' })
  await page
    .waitForFunction(
      () => {
        const stats = window.__pixroomSceneStats?.()
        return stats != null && stats.homeBackdrop === true && stats.sky !== ''
      },
      null,
      { timeout: 20000 },
    )
    .catch(() => {})
  const fallbackStats = await sceneStats()
  ok(
    'missing environment falls back to dayPhase clear sky',
    fallbackStats?.sky === 'sky-day.png' &&
      fallbackStats?.mode === 'day' &&
      fallbackStats?.weather === 'CLEAR',
    JSON.stringify(fallbackStats),
  )
  await page.unroute(environmentRoutes).catch(() => {})

  // 9. `?renderer=legacy` 回归保护：仍走 legacy DOM 舞台
  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage').waitFor({ timeout: 20000 })
  const legacyStage = await page.locator('.room-layout .room-stage').count()
  const legacySprites = await page.locator('.room-layout .room-stage .pixel-sprite').count()
  const pixiLeftovers = await page.locator('[data-scene-renderer="pixi"]').count()
  ok(
    'legacy renderer unaffected',
    legacyStage > 0 && legacySprites > 0 && pixiLeftovers === 0,
    JSON.stringify({ legacyStage, legacySprites, pixiLeftovers }),
  )

  // 10. 页面无未捕获异常
  ok('no page errors', pageErrors.length === 0, pageErrors.join(' || '))
} finally {
  await browser.close()
}
console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
