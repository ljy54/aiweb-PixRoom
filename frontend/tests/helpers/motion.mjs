/**
 * 动效验收辅助（计划 Task 12 / 设计稿 §12、§15）。
 *
 * - `settlePage(page)`：等 `html[data-motion-settled="true"]`（3s 超时不抛）→
 *   逐屏滚到底触发 v-reveal / 懒加载 → 等 reveal 过渡结束、图片 complete → 回顶 → 短等待。
 *   供 motion-check 与既有截图脚本（visual-check / prod-check）复用，
 *   避免 reveal 的 opacity:0 区域和未加载的懒图被拍进截图。
 * - `loginDemo(page, base)`：用 demo/pixroom123 调 POST /api/auth/login（写 context cookie），
 *   再 goto /room。
 *
 * 注意：headless Chromium 的 rAF 可能被节流（约 4fps），这里只用
 * `waitForFunction`（rAF 轮询）与 `setTimeout` 兜底，不依赖固定帧率。
 */

export const DEFAULT_BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5173'

/** 等 settle 标记（超时 resolve，不抛错；调用方自行决定是否断言标记存在） */
async function waitMotionSettled(page, timeout = 3000) {
  await page
    .waitForFunction(() => document.documentElement.dataset.motionSettled === 'true', undefined, { timeout })
    .catch(() => undefined)
}

/**
 * 等动画稳定 + 滚完整页触发 reveal/懒加载 + 回顶。
 * @param {import('playwright').Page} page
 * @param {{ settleTimeout?: number, stepRatio?: number, stepDelay?: number, settleDelay?: number, scroll?: boolean }} [options]
 */
export async function settlePage(page, options = {}) {
  const {
    settleTimeout = 3000,
    stepRatio = 0.8,
    stepDelay = 100,
    settleDelay = 160,
    scroll = true,
  } = options

  await waitMotionSettled(page, settleTimeout)
  // settle 标记只代表「首屏编排结束」，给 CSS 过渡留一点余量
  await page.waitForTimeout(settleDelay)

  if (!scroll) return

  const viewportHeight = await page.evaluate(() => window.innerHeight).catch(() => 800)
  const stepPx = Math.max(240, Math.round(Math.max(1, viewportHeight) * stepRatio))
  // 懒加载/无限列表可能增高文档，边滚边重算高度；上限防死循环
  for (let index = 0, y = 0; index < 40; index += 1, y += stepPx) {
    const height = await page.evaluate(() => document.documentElement.scrollHeight).catch(() => 0)
    if (height === 0) break
    if (y > height) break
    await page.evaluate((top) => window.scrollTo(0, top), y).catch(() => undefined)
    await page.waitForTimeout(stepDelay)
  }
  await page.evaluate(() => window.scrollTo(0, 0)).catch(() => undefined)
  await page.waitForTimeout(stepDelay)

  // 等已触发的 reveal 过渡结束（未触发的元素保持 opacity:0，最终超时也不抛）
  await page
    .waitForFunction(
      () =>
        Array.from(document.querySelectorAll('.motion-reveal')).every(
          (el) => Number.parseFloat(getComputedStyle(el).opacity) >= 0.99,
        ),
      undefined,
      { timeout: 2000 },
    )
    .catch(() => undefined)

  // 等图片加载完成（complete 包含加载失败，仅用于避免截到半张图）
  await page
    .waitForFunction(() => Array.from(document.images).every((img) => img.complete), undefined, { timeout: 2500 })
    .catch(() => undefined)

  await page.waitForTimeout(settleDelay)
}

/**
 * demo 账号登录并进入 /room。
 * @param {import('playwright').Page} page
 * @param {string} [base]
 * @param {{ gotoRoom?: boolean }} [options]
 * @returns {Promise<import('playwright').APIResponse>}
 */
export async function loginDemo(page, base = DEFAULT_BASE, options = {}) {
  const { gotoRoom = true } = options
  const response = await page.context().request.post(base + '/api/auth/login', {
    data: { username: 'demo', password: 'pixroom123' },
  })
  if (!response.ok()) {
    throw new Error(`demo 登录失败: HTTP ${response.status()} ${(await response.text()).slice(0, 200)}`)
  }
  if (gotoRoom) {
    await page.goto(base + '/room', { waitUntil: 'domcontentloaded' })
  }
  return response
}
