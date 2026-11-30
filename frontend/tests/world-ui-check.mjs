// 私人世界 W1 浏览器冒烟：真实后端 + 真实用户，验证“我的世界”入口与三场景切换。
// 用法：cd frontend && PIXROOM_BASE=http://localhost:5174 node tests/world-ui-check.mjs
// M2：默认渲染器 Pixi；私有世界 HOME 也走 pixi（相机/天气/拍照），脚本末尾保留 legacy 回退检查。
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
page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 240)) })
page.on('pageerror', (e) => errors.push('pageerror: ' + String(e).slice(0, 240)))
const sceneStats = () => page.evaluate(() => window.__pixroomSceneStats?.() ?? null)
const expectedSky = (environment) => {
  if (!environment) return null
  if (environment.weather === 'RAIN' || environment.weather === 'SNOW') return 'sky-rain.png'
  if (environment.phase === 'NIGHT') return 'sky-night.png'
  if (environment.phase === 'DUSK') return 'sky-dusk.png'
  return 'sky-day.png'
}
try {
  const login = await context.request.post(BASE + '/api/auth/login', {
    data: { username: 'demo', password: 'pixroom123' },
  })
  ok('demo login', login.ok(), String(login.status()))
  await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage-pixi').waitFor({ timeout: 20000 })
  await page.getByRole('button', { name: '白天', exact: true }).click()
  await page.waitForFunction(() => window.__pixroomSceneStats?.()?.phase === 'DAY')
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('.private-world').waitFor({ timeout: 10000 })
  await page.locator('.world-map').waitFor({ timeout: 10000 })
  const homeStage = page.locator('[data-current-scene="HOME"] .room-stage-pixi')
  await homeStage.waitFor({ timeout: 10000 })
  ok(
    'world follows home day phase',
    (await page.locator('.private-world .world-stage-frame[data-day-phase="DAY"]').count()) > 0,
  )
  ok('world view opens', (await page.locator('.private-world').count()) === 1)
  ok('three scene tabs', (await page.locator('.world-map__scene').count()) === 3)
  ok('private world home uses pixi', (await homeStage.count()) === 1)

  // HOME 相机/天气：pixi 舞台 stats 应与服务端 environment 一致，拖拽可平移
  const worldData = (await (await context.request.get(BASE + '/api/world')).json()).data
  await page
    .waitForFunction(
      () => window.__pixroomSceneStats?.()?.homeBackdrop === true,
      null,
      { timeout: 20000 },
    )
    .catch(() => {})
  await page.waitForTimeout(300)
  const homeStats = await sceneStats()
  const environment = worldData.environment
  ok(
    'private world home follows environment sky',
    homeStats != null &&
      homeStats.sky === expectedSky(environment) &&
      (environment?.weather === 'RAIN' || environment?.weather === 'SNOW'
        ? homeStats.mode === 'rain'
        : true),
    JSON.stringify({ environment, stats: { sky: homeStats?.sky, mode: homeStats?.mode } }),
  )
  await homeStage.scrollIntoViewIfNeeded()
  await page.waitForTimeout(200)
  const homeBox = await homeStage.boundingBox()
  const cameraBefore = homeStats?.camera ?? null
  // 空白处起手拖拽（避开摆放物热点），否则 pointerdown 会被家具选中逻辑拦截
  const dragPoint = await page.evaluate(() => {
    const stage = document.querySelector('[data-current-scene="HOME"] .room-stage-pixi')
    if (!stage) return null
    const rect = stage.getBoundingClientRect()
    for (const [fx, fy] of [[0.5, 0.9], [0.4, 0.9], [0.6, 0.9], [0.3, 0.8], [0.7, 0.8], [0.5, 0.75]]) {
      const px = rect.left + rect.width * fx
      const py = rect.top + rect.height * fy
      const element = document.elementFromPoint(px, py)
      if (!element || element.closest('.room-placement')) continue
      return { x: px, y: py }
    }
    return null
  })
  if (homeBox && dragPoint) {
    await page.mouse.move(dragPoint.x, dragPoint.y)
    await page.mouse.down()
    await page.mouse.move(dragPoint.x + 70, dragPoint.y, { steps: 8 })
    await page.mouse.up()
    await page.waitForTimeout(250)
  }
  const homeStatsPanned = await sceneStats()
  ok(
    'private world home camera pans',
    cameraBefore != null &&
      homeStatsPanned?.camera != null &&
      (homeStatsPanned.camera.x !== cameraBefore.x || homeStatsPanned.camera.y !== cameraBefore.y),
    JSON.stringify({ before: cameraBefore, after: homeStatsPanned?.camera }),
  )

  // HOME 拍照：pixi 路径走 extract，成片为 320×224 × zoom3
  const photoButton = page.locator('.world-stage-footer').getByRole('button', { name: '拍照' })
  await photoButton.scrollIntoViewIfNeeded()
  await photoButton.click()
  const photoImage = page.locator('img.world-photo')
  await photoImage.waitFor({ timeout: 30000 })
  const photoSize = await photoImage.evaluate((img) => ({
    width: img.naturalWidth,
    height: img.naturalHeight,
  }))
  ok(
    'private world home photo uses extract',
    photoSize.width === 960 && photoSize.height === 672,
    JSON.stringify(photoSize),
  )
  await page.keyboard.press('Escape')
  await page.locator('img.world-photo').waitFor({ state: 'detached', timeout: 10000 }).catch(() => {})

  // M2：GARDEN/BEACH 默认也走 pixi 舞台（canvas + DOM 热点/摆件/门户 overlay）
  const gardenStage = page.locator('[data-current-scene="GARDEN"] .outdoor--pixi')
  await page.locator('[data-scene-tab="GARDEN"]').click()
  await gardenStage.waitFor({ timeout: 15000 })
  ok('garden outdoor stage renders', (await page.locator('.outdoor').count()) === 1)
  ok(
    'garden pixi canvas renders',
    (await gardenStage.locator('[data-scene-renderer="pixi"] canvas').count()) === 1,
  )
  const worldNow = (await (await context.request.get(BASE + '/api/world')).json()).data
  const gardenActive =
    worldNow.scenes.find((s) => s.code === 'GARDEN')?.placements.filter((p) => p.active).length ?? 0
  ok(
    'garden placements/hotspots/portals overlay',
    (await gardenStage.locator('.outdoor__placement').count()) === gardenActive &&
      (await gardenStage.locator('.outdoor__spot').count()) > 0 &&
      (await gardenStage.locator('.outdoor__portal').count()) > 0,
    JSON.stringify({
      placements: await gardenStage.locator('.outdoor__placement').count(),
      expected: gardenActive,
      spots: await gardenStage.locator('.outdoor__spot').count(),
      portals: await gardenStage.locator('.outdoor__portal').count(),
    }),
  )
  // 户外相机：task-22 渲染器多场景化就绪后 enabled=true；未就绪时跳过（记录，不判失败）
  const gardenCameraEnabled = (await gardenStage.getAttribute('data-camera-enabled')) === 'true'
  if (gardenCameraEnabled) {
    await gardenStage.scrollIntoViewIfNeeded()
    await page.waitForTimeout(200)
    const gardenCameraBefore = await gardenStage.evaluate((el) => ({
      x: Number(el.getAttribute('data-camera-x')),
      y: Number(el.getAttribute('data-camera-y')),
    }))
    const dragPoint = await page.evaluate(() => {
      const stage = document.querySelector('[data-current-scene="GARDEN"] .outdoor--pixi')
      if (!stage) return null
      const rect = stage.getBoundingClientRect()
      for (const [fx, fy] of [[0.5, 0.86], [0.42, 0.86], [0.58, 0.86], [0.35, 0.8], [0.65, 0.8]]) {
        const px = rect.left + rect.width * fx
        const py = rect.top + rect.height * fy
        const element = document.elementFromPoint(px, py)
        if (!element || element.closest('button')) continue
        return { x: px, y: py }
      }
      return null
    })
    if (dragPoint) {
      await page.mouse.move(dragPoint.x, dragPoint.y)
      await page.mouse.down()
      await page.mouse.move(dragPoint.x + 70, dragPoint.y, { steps: 8 })
      await page.mouse.up()
      await page.waitForTimeout(250)
    }
    const gardenStats = await page.evaluate(() => window.__pixroomSceneStats?.() ?? null)
    ok(
      'garden camera pans',
      gardenStats?.camera != null &&
        (gardenStats.camera.x !== gardenCameraBefore.x ||
          gardenStats.camera.y !== gardenCameraBefore.y),
      JSON.stringify({ before: gardenCameraBefore, after: gardenStats?.camera }),
    )
  } else {
    console.log('SKIP garden camera pan — 渲染器户外相机尚未启用（task-22 SceneBackdrop 未就绪）')
  }
  ok('world records render', (await page.locator('.world-records').innerText()).length > 0)
  const proposalCard = page.locator('.world-proposal-card').first()
  if ((await proposalCard.count()) > 0) {
    await proposalCard.click()
    await page.getByRole('dialog').waitFor({ timeout: 5000 })
    await page.waitForTimeout(350)
    ok('proposal dialog opens', (await page.getByRole('button', { name: '一起建吧' }).count()) > 0)
    await page.screenshot({ path: SHOT_DIR + '/78-private-world-proposal.png' })
    await page.keyboard.press('Escape')
  }
  await page.screenshot({ path: SHOT_DIR + '/76-private-world-garden.png' })
  await gardenStage.screenshot({ path: SHOT_DIR + '/m2-garden-pixi.png' })

  // 户外拍照：pixi 路径 extract（相机启用 960×672，未启用则整场景 384×256）
  const gardenPhotoButton = page.locator('.world-stage-footer').getByRole('button', { name: '拍照' })
  await gardenPhotoButton.scrollIntoViewIfNeeded()
  await gardenPhotoButton.click()
  const gardenPhoto = page.locator('img.world-photo')
  await gardenPhoto.waitFor({ timeout: 30000 })
  const gardenPhotoSize = await gardenPhoto.evaluate((img) => ({
    width: img.naturalWidth,
    height: img.naturalHeight,
  }))
  ok(
    'garden photo uses extract',
    gardenCameraEnabled
      ? gardenPhotoSize.width === 960 && gardenPhotoSize.height === 672
      : gardenPhotoSize.width === 384 && gardenPhotoSize.height === 256,
    JSON.stringify(gardenPhotoSize),
  )
  await page.keyboard.press('Escape')
  await page.locator('img.world-photo').waitFor({ state: 'detached', timeout: 10000 }).catch(() => {})

  // BEACH：pixi 舞台 + overlay
  await page.locator('[data-scene-tab="BEACH"]').click()
  const beachStage = page.locator('[data-current-scene="BEACH"] .outdoor--pixi')
  await beachStage.waitFor({ timeout: 15000 })
  ok('beach pixi stage renders', (await beachStage.count()) === 1)
  ok(
    'beach pixi canvas + overlay renders',
    (await beachStage.locator('[data-scene-renderer="pixi"] canvas').count()) === 1 &&
      (await beachStage.locator('.outdoor__spot').count()) > 0 &&
      (await beachStage.locator('.outdoor__portal').count()) > 0,
  )
  await beachStage.screenshot({ path: SHOT_DIR + '/m2-beach-pixi.png' })
  // BEACH 相机/拍照：layers.json 就绪后自动启用相机；未就绪时记录跳过
  const beachCameraEnabled = (await beachStage.getAttribute('data-camera-enabled')) === 'true'
  if (beachCameraEnabled) {
    await beachStage.scrollIntoViewIfNeeded()
    await page.waitForTimeout(200)
    const beachCameraBefore = await beachStage.evaluate((el) => ({
      x: Number(el.getAttribute('data-camera-x')),
      y: Number(el.getAttribute('data-camera-y')),
    }))
    const beachDragPoint = await page.evaluate(() => {
      const stage = document.querySelector('[data-current-scene="BEACH"] .outdoor--pixi')
      if (!stage) return null
      const rect = stage.getBoundingClientRect()
      for (const [fx, fy] of [[0.5, 0.9], [0.4, 0.9], [0.6, 0.9], [0.35, 0.8]]) {
        const px = rect.left + rect.width * fx
        const py = rect.top + rect.height * fy
        const element = document.elementFromPoint(px, py)
        if (!element || element.closest('button')) continue
        return { x: px, y: py }
      }
      return null
    })
    if (beachDragPoint) {
      await page.mouse.move(beachDragPoint.x, beachDragPoint.y)
      await page.mouse.down()
      await page.mouse.move(beachDragPoint.x + 70, beachDragPoint.y, { steps: 8 })
      await page.mouse.up()
      await page.waitForTimeout(250)
    }
    const beachStats = await page.evaluate(() => window.__pixroomSceneStats?.() ?? null)
    ok(
      'beach camera pans',
      beachStats?.camera != null &&
        (beachStats.camera.x !== beachCameraBefore.x ||
          beachStats.camera.y !== beachCameraBefore.y),
      JSON.stringify({ before: beachCameraBefore, after: beachStats?.camera }),
    )
  } else {
    console.log('SKIP beach camera pan — beach layers.json 未就绪（素材待产出）')
  }
  const beachPhotoButton = page.locator('.world-stage-footer').getByRole('button', { name: '拍照' })
  await beachPhotoButton.scrollIntoViewIfNeeded()
  await beachPhotoButton.click()
  const beachPhoto = page.locator('img.world-photo')
  await beachPhoto.waitFor({ timeout: 30000 })
  const beachPhotoSize = await beachPhoto.evaluate((img) => ({
    width: img.naturalWidth,
    height: img.naturalHeight,
  }))
  ok(
    'beach photo uses extract',
    beachCameraEnabled
      ? beachPhotoSize.width === 960 && beachPhotoSize.height === 672
      : beachPhotoSize.width === 384 && beachPhotoSize.height === 256,
    JSON.stringify(beachPhotoSize),
  )
  await page.keyboard.press('Escape')
  await page.locator('img.world-photo').waitFor({ state: 'detached', timeout: 10000 }).catch(() => {})

  await page.getByRole('button', { name: '返回我的小屋', exact: true }).click()
  await page.reload({ waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage-pixi').waitFor({ timeout: 20000 })
  const actor = (await (await context.request.get(BASE + '/api/world')).json()).data.actor
  if (actor.scene === 'HOME') {
    ok(
      'home shows server actor after reload',
      (await page.locator('.room-layout .room-stage-pixi__pet-name').count()) === 1,
    )
    if (actor.state === 'SLEEPING') {
      ok(
        'home keeps server sleeping state',
        (await page.locator('.room-layout .room-stage-pixi[data-pet-x]').count()) === 1 &&
          actor.state === 'SLEEPING',
      )
    }
  } else {
    ok(
      'home does not duplicate actor from another scene',
      (await page.locator('.room-layout .room-stage-pixi__pet-name').count()) === 0,
    )
    ok('home shows elsewhere note', (await page.locator('.world-home-note').innerText()).includes('小鲸正在'))
  }
  await page.screenshot({ path: SHOT_DIR + '/83-home-after-world-reload.png' })
  await page.setViewportSize({ width: 390, height: 844 })
  await page.waitForTimeout(300)
  const overflow = await page.evaluate(() => ({ sw: document.documentElement.scrollWidth, iw: innerWidth }))
  ok('390px no horizontal overflow', overflow.sw <= overflow.iw, JSON.stringify(overflow))
  await page.screenshot({ path: SHOT_DIR + '/77-private-world-390.png' })

  // M2 回退检查：legacy 渲染器下私有世界 HOME/GARDEN 仍是 legacy 舞台
  await page.goto(BASE + '/room?renderer=legacy', { waitUntil: 'networkidle' })
  await page.locator('.room-layout .room-stage').waitFor({ timeout: 20000 })
  await page.getByRole('button', { name: '我的世界', exact: true }).click()
  await page.locator('[data-current-scene="HOME"] .room-stage').waitFor({ timeout: 10000 })
  ok(
    'legacy private world home still renders',
    (await page.locator('[data-current-scene="HOME"] .room-stage').count()) === 1,
  )
  await page.locator('[data-scene-tab="GARDEN"]').click()
  const legacyGarden = page.locator('[data-current-scene="GARDEN"] .outdoor:not(.outdoor--pixi)')
  await legacyGarden.waitFor({ timeout: 10000 })
  ok(
    'legacy private world garden still renders',
    (await legacyGarden.count()) === 1 &&
      (await page.locator('[data-current-scene="GARDEN"] .outdoor__landscape').count()) === 1,
  )

  ok('no console/page errors', errors.length === 0, errors.join(' || '))
} finally {
  await browser.close()
}
console.log(failed === 0 ? 'ALL PASS' : failed + ' FAILED')
process.exitCode = failed === 0 ? 0 : 1
