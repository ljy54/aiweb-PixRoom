/**
 * 动效验收脚本（设计稿 §12 / 计划 Task 12 / 审阅修订 §15.3）。
 *
 * 覆盖断言 a–h：
 *   a. 首页 settle 后 h1 可见、section ≥6、锚点齐全、无 console error / 失败请求（允许已知噪音）；
 *   b. 滚动到 #features/#showcase/#loop/#cta 后区块内 `.motion-reveal.is-revealed` 出现；
 *   c. showcase 三视图：aria-pressed、3 个 [data-showcase-id] 节点身份不变、切换锁释放、连点不误导航；
 *   d. demo 登录 → /room：`.page-view` 存在、路由进入动画 ≤400ms 结束；/room→/explore 路由切换；
 *   e. 相机对话框关闭：data-state="closed" 在 DOM 停留 ≥40ms、≤800ms 内卸载、焦点回到触发按钮；
 *   f. reduced-motion context：reveal opacity=1、无 running 动画（loading 类除外）；
 *   g. 390×844：首页 / /room / /explore 无横向溢出；
 *   h. 骨架屏：延迟 /api/feed 后 /explore 出现 6 张 `.app-skeleton--card` 并截图。
 *
 * 已知噪音（只告警不判失败）：
 *   1. 游客首页 `/api/auth/me` 401 → console "Failed to load resource: ... 401"；
 *   2. 关闭 context 时未完成的图片/接口请求可能 `net::ERR_ABORTED`（首页已无视频）；
 *   3. headless Chromium 的 rAF 可能被节流（~4fps）：弹层退场用浏览器内 setTimeout 采样，
 *      并放宽「closed 停留 ≥40ms 且 ≤800ms 内卸载」。
 *
 * 用法（frontend 目录）：BASE 默认 http://localhost:5173
 *   node tests/motion-check.mjs
 *   PIXROOM_BASE=http://localhost:5176 node tests/motion-check.mjs
 * 需要后端 8080 + 前端 dev 5173（demo/pixroom123）。
 *
 * 退出码：全部通过 0；有失败项 1。
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'
import { settlePage, loginDemo } from './helpers/motion.mjs'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5173'
const OUT = path.resolve(HERE, '../screenshots/motion')

fs.mkdirSync(OUT, { recursive: true })
// 清理上次运行的截图，避免断言/截图顺序调整后残留旧编号文件（只清理本脚本输出目录下的 png）
for (const entry of fs.readdirSync(OUT)) {
  if (entry.endsWith('.png')) fs.rmSync(path.join(OUT, entry), { force: true })
}

/** @type {{ ok: boolean, message: string }[]} */
const checks = []
/** @type {string[]} */
const failures = []
/** @type {string[]} */
const warnings = []
let shotIndex = 0
/** @type {import('playwright').Browser | undefined} */
let browser

function short(value) {
  const text = value instanceof Error ? (value.stack ?? value.message) : String(value)
  return text.replace(/\s+/g, ' ').slice(0, 400)
}

function check(ok, message) {
  const passed = Boolean(ok)
  checks.push({ ok: passed, message })
  if (passed) {
    console.log('PASS', message)
  } else {
    failures.push(message)
    console.log('FAIL', message)
  }
  return passed
}

function warn(message) {
  warnings.push(message)
  console.log('WARN', message)
}

async function shot(page, name, fullPage = false) {
  shotIndex += 1
  const file = path.join(OUT, `${String(shotIndex).padStart(2, '0')}-${name}`)
  try {
    await page.screenshot({ path: file, fullPage })
    console.log('SHOT', path.relative(process.cwd(), file))
    return file
  } catch (error) {
    warn(`截图失败 ${name}: ${short(error)}`)
    return null
  }
}

/**
 * 挂 console / pageerror / requestfailed 监听。
 * strict=true（首页）时未知错误进本地 errors 数组（由调用方 check）；
 * strict=false（应用页）时一律只告警，避免导航中断等测试噪音误判。
 */
function collect(page, label, strict = true) {
  const errors = []
  const record = (message, allowed) => {
    if (allowed) {
      warn(`[${label}] ${message}`)
      return
    }
    if (strict) errors.push(`[${label}] ${message}`)
    else warn(`[${label}] ${message}`)
  }

  page.on('console', (msg) => {
    if (msg.type() !== 'error') return
    const text = msg.text().slice(0, 300)
    const url = msg.location()?.url ?? ''
    // 已知噪音 1：游客首页探测 /api/auth/me 的 401 会被浏览器记成 console error
    if (text.includes('401') && (url.includes('/api/auth/me') || url === '')) {
      record(`console(allowlist auth/me 401): ${text}`, true)
      return
    }
    // 已知噪音 2：页面/ context 关闭时媒体请求被中断
    if (text.includes('ERR_ABORTED')) {
      record(`console(allowlist ERR_ABORTED): ${text}`, true)
      return
    }
    record(`console error: ${text} @ ${url}`, false)
  })

  page.on('pageerror', (error) => record(`pageerror: ${String(error).slice(0, 300)}`, false))

  page.on('requestfailed', (request) => {
    const url = request.url()
    const errorText = request.failure()?.errorText ?? ''
    const line = `requestfailed: ${url} (${errorText})`
    if (url.includes('favicon')) {
      record(line, true)
      return
    }
    // 已知噪音 2：离开首页/关闭 context 时视频请求中断
    if (errorText.includes('ABORTED')) {
      record(line, true)
      return
    }
    record(line, false)
  })

  return errors
}

/** 等 showcase 切换锁释放（按钮不再 aria-disabled） */
async function waitSwitchLockReleased(page, timeout = 2500) {
  try {
    await page.waitForFunction(
      () => !document.querySelector('.showcase__view-btn[aria-disabled="true"]'),
      undefined,
      { timeout },
    )
    return true
  } catch {
    return false
  }
}

/** 解析 computed animationDuration（如 "0.18s"）为毫秒 */
function firstDurationMs(value) {
  const token = String(value).split(',')[0].trim()
  const number = Number.parseFloat(token)
  if (Number.isNaN(number)) return Number.NaN
  return token.endsWith('ms') ? number : number * 1000
}

function newPage(context, label, strict = true) {
  return context.newPage().then((page) => {
    page.setDefaultTimeout(20000)
    const errors = collect(page, label, strict)
    return { page, errors }
  })
}

// ---------------------------------------------------------------------------
// a + b + c：首页（1440）
// ---------------------------------------------------------------------------
async function runLanding() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const { page, errors } = await newPage(context, 'landing-1440', true)
  try {
    await page.goto(BASE + '/', { waitUntil: 'domcontentloaded' })
    await settlePage(page)

    const landing = await page.evaluate(() => {
      const h1 = document.querySelector('#hero-title') ?? document.querySelector('h1')
      const rect = h1?.getBoundingClientRect()
      const style = h1 ? getComputedStyle(h1) : null
      return {
        settled: document.documentElement.dataset.motionSettled,
        h1Visible: Boolean(rect && rect.width > 0 && rect.height > 0 && style?.visibility !== 'hidden' && Number(style?.opacity ?? 0) > 0.5),
        h1Text: h1?.textContent?.trim().slice(0, 40) ?? null,
        sections: document.querySelectorAll('section').length,
        anchors: ['features', 'demo', 'loop', 'showcase', 'cta'].map((id) => ({ id, exists: Boolean(document.getElementById(id)) })),
        revealTotal: document.querySelectorAll('.motion-reveal').length,
        revealDone: document.querySelectorAll('.motion-reveal.is-revealed').length,
        scrollWidth: document.documentElement.scrollWidth,
        innerWidth: window.innerWidth,
      }
    })

    check(landing.settled === 'true', 'a 首页 settle 标记 html[data-motion-settled="true"] 出现')
    check(landing.h1Visible, `a 首页 hero h1 可见（${landing.h1Text ?? '缺失'}）`)
    check(landing.sections >= 6, `a 首页 section ≥ 6（实际 ${landing.sections}）`)
    for (const anchor of landing.anchors) check(anchor.exists, `a 锚点 #${anchor.id} 存在`)
    check(landing.revealTotal > 0, `a 首页存在 .motion-reveal 元素（${landing.revealTotal} 个）`)
    check(landing.revealDone > 0, `a settle 后有 reveal 元素已显示（${landing.revealDone}/${landing.revealTotal}）`)
    check(landing.scrollWidth <= landing.innerWidth + 1, `a 首页 1440 无横向溢出（${landing.scrollWidth}/${landing.innerWidth}）`)
    await shot(page, 'landing-1440.png', true)

    // b) 滚动到各锚点，断言区块内 reveal 出现
    for (const id of ['features', 'showcase', 'loop', 'cta']) {
      await page.evaluate((anchorId) => document.getElementById(anchorId)?.scrollIntoView({ block: 'start' }), id)
      await page.waitForTimeout(750)
      const info = await page.evaluate((anchorId) => {
        const section = document.getElementById(anchorId)
        return {
          ownDone: section ? section.querySelectorAll('.motion-reveal.is-revealed').length : 0,
          ownTotal: section ? section.querySelectorAll('.motion-reveal').length : 0,
          allDone: document.querySelectorAll('.motion-reveal.is-revealed').length,
        }
      }, id)
      check(info.ownDone > 0, `b 滚动到 #${id} 后区块内 reveal 出现（${info.ownDone}/${info.ownTotal}，全页 ${info.allDone}）`)
      await shot(page, `reveal-${id}.png`, false)
    }

    // c) showcase 三视图
    await page.evaluate(() => document.getElementById('showcase')?.scrollIntoView({ block: 'center' }))
    await page.waitForTimeout(500)
    check(await waitSwitchLockReleased(page), 'c showcase 初始切换锁已释放')

    await page.evaluate(() => {
      window.__showcaseNodes = Array.from(document.querySelectorAll('[data-showcase-id]'))
    })
    const initialCount = await page.evaluate(() => document.querySelectorAll('[data-showcase-id]').length)
    check(initialCount === 3, `c showcase 初始 3 个 [data-showcase-id]（实际 ${initialCount}）`)

    for (const view of [
      { text: '列表', name: 'list' },
      { text: '卡片', name: 'card' },
      { text: '叠放', name: 'pack' },
    ]) {
      await page.locator('.showcase__view-btn', { hasText: view.text }).click()
      const released = await waitSwitchLockReleased(page)
      check(released, `c 切到「${view.text}」后切换锁已释放`)
      const state = await page.evaluate(() => {
        const buttons = Array.from(document.querySelectorAll('.showcase__view-btn'))
        const pressed = buttons.filter((button) => button.getAttribute('aria-pressed') === 'true')
        const nodes = Array.from(document.querySelectorAll('[data-showcase-id]'))
        const before = window.__showcaseNodes ?? []
        const stage = document.querySelector('.showcase__stage')
        return {
          pressedLabels: pressed.map((button) => button.textContent?.trim() ?? ''),
          pressedCount: pressed.length,
          stageClass: stage instanceof Element ? stage.className : '',
          count: nodes.length,
          sameNodes: nodes.length === 3 && before.length === 3 && nodes.every((node, index) => node === before[index]),
          uniqueIds: new Set(nodes.map((node) => node.dataset.showcaseId)).size,
        }
      })
      check(
        state.pressedCount === 1 && state.pressedLabels[0] === view.text,
        `c 切到「${view.text}」恰好一个 aria-pressed=true（实际 ${state.pressedCount}: ${state.pressedLabels.join(',') || '无'}）`,
      )
      check(
        state.stageClass.includes(`showcase__stage--${view.name}`),
        `c 切到「${view.text}」stage class 为 showcase__stage--${view.name}`,
      )
      check(
        state.count === 3 && state.sameNodes && state.uniqueIds === 3,
        `c 切到「${view.text}」3 个条目 DOM 身份不变（count=${state.count}, same=${state.sameNodes}, unique=${state.uniqueIds}）`,
      )
      await page.waitForTimeout(120)
      await shot(page, `showcase-${view.name}.png`, false)
    }

    // 连点 10 次：不误导航、不重挂载、不报错、锁最终释放
    const rapidErrors = []
    for (let index = 0; index < 10; index += 1) {
      try {
        await page.locator('.showcase__view-btn').nth(index % 3).click({ timeout: 2000 })
      } catch (error) {
        rapidErrors.push(short(error))
      }
      await page.waitForTimeout(60)
    }
    await page.waitForTimeout(500)
    const rapid = await page.evaluate(() => {
      const buttons = Array.from(document.querySelectorAll('.showcase__view-btn'))
      const nodes = Array.from(document.querySelectorAll('[data-showcase-id]'))
      const before = window.__showcaseNodes ?? []
      return {
        pressed: buttons.filter((button) => button.getAttribute('aria-pressed') === 'true').length,
        count: nodes.length,
        same: nodes.length === 3 && before.length === 3 && nodes.every((node, index) => node === before[index]),
      }
    })
    check(new URL(page.url()).pathname === '/', `c 连点 10 次期间没有误导航（当前 ${new URL(page.url()).pathname}）`)
    check(rapidErrors.length === 0, `c 连点 10 次点击全部命中按钮（失败 ${rapidErrors.length} 次）`)
    for (const rapidError of rapidErrors) console.log('  rapid click error:', rapidError)
    check(rapid.pressed === 1, `c 连点后恰好一个 aria-pressed=true（实际 ${rapid.pressed}）`)
    check(rapid.count === 3 && rapid.same, `c 连点后 3 个条目 DOM 身份不变（count=${rapid.count}, same=${rapid.same}）`)
    check(await waitSwitchLockReleased(page), 'c 连点后切换锁最终释放')
    await shot(page, 'showcase-after-rapid.png', false)

    // a) 首页无 console error / 失败请求（已知噪音已在 collect 中降级为告警）
    check(errors.length === 0, `a 首页无 console error / 失败请求（实际 ${errors.length} 条）`)
    for (const error of errors) console.log('  landing error:', error)
  } finally {
    await context.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// d + e：应用页（1440）
// ---------------------------------------------------------------------------
async function runApp() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const { page } = await newPage(context, 'app-1440', false)
  try {
    const loginResponse = await context.request.post(BASE + '/api/auth/login', {
      data: { username: 'demo', password: 'pixroom123' },
    })
    const loginOk = check(loginResponse.ok(), `d demo 登录成功（HTTP ${loginResponse.status()}）`)
    if (!loginOk) return

    // d) /room：.page-view 存在 + 路由进入动画 ≤400ms 结束
    await page.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
    await page.waitForSelector('.page-view', { state: 'visible', timeout: 20000 })
    const beforeAnim = await page.evaluate(() => {
      const element = document.querySelector('.page-view')
      if (!element) return { exists: false }
      const style = getComputedStyle(element)
      const animations = typeof element.getAnimations === 'function' ? element.getAnimations() : []
      return {
        exists: true,
        count: document.querySelectorAll('.page-view').length,
        animationName: style.animationName,
        animationDuration: style.animationDuration,
        durationMs: animations
          .map((animation) => Number(animation.effect?.getTiming?.().duration ?? Number.NaN))
          .filter((value) => !Number.isNaN(value)),
      }
    })
    check(beforeAnim.exists && beforeAnim.count === 1, `d /room 存在唯一 .page-view（实际 ${beforeAnim.count ?? 0}）`)
    check(
      beforeAnim.animationName?.includes('page-in'),
      `d /room .page-view 使用路由进入动画 page-in（实际 ${beforeAnim.animationName}）`,
    )
    const computedDuration = firstDurationMs(beforeAnim.animationDuration ?? '')
    check(
      Number.isFinite(computedDuration) && computedDuration <= 400,
      `d /room 路由进入动画时长 ≤400ms（实际 ${computedDuration}ms）`,
    )
    if (beforeAnim.durationMs.length > 0) {
      check(
        beforeAnim.durationMs.every((duration) => duration <= 400),
        `d /room 动画对象时长 ≤400ms（${beforeAnim.durationMs.join(',')}ms）`,
      )
    }
    await page.waitForTimeout(450)
    const afterAnim = await page.evaluate(() => {
      const element = document.querySelector('.page-view')
      if (!element) return { exists: false }
      const style = getComputedStyle(element)
      const running = (typeof element.getAnimations === 'function' ? element.getAnimations() : []).filter(
        (animation) => animation.playState === 'running',
      )
      return { exists: true, running: running.length, opacity: style.opacity, transform: style.transform }
    })
    check(afterAnim.exists && afterAnim.running === 0, `d /room 路由进入动画 ≤400ms 内结束（running=${afterAnim.running}）`)
    check(afterAnim.opacity === '1', `d /room 动画结束后 .page-view opacity=1（实际 ${afterAnim.opacity}）`)
    await settlePage(page)
    await shot(page, 'room-1440.png', true)

    // e) 相机对话框退场（先在本页打开/关闭，再切路由）
    try {
      const trigger = page.locator('.room-head__actions button', { hasText: '相机' }).first()
      await trigger.waitFor({ state: 'visible', timeout: 15000 })
      await trigger.click()
      await page.waitForSelector('.app-dialog', { state: 'visible', timeout: 10000 })
      await page.waitForTimeout(350)
      await shot(page, 'camera-dialog-open.png', false)

      // 浏览器内同步点击关闭 + setTimeout 采样（headless 下 rAF/定时器会被节流，不依赖帧率）；
      // 同时用 MutationObserver 精确记录「进入 closed」与「卸载」时刻，作为时序断言的主依据。
      await page.evaluate(() => {
        const triggerButton =
          Array.from(document.querySelectorAll('.room-head__actions button')).find((button) =>
            (button.textContent ?? '').includes('相机'),
          ) ?? null
        const samples = []
        const events = { closedAt: null, unmountAt: null }
        const startedAt = performance.now()
        const observer = new MutationObserver((mutations) => {
          for (const mutation of mutations) {
            if (mutation.type === 'attributes' && mutation.attributeName === 'data-state') {
              const target = mutation.target
              if (
                target instanceof Element &&
                target.classList.contains('app-dialog') &&
                target.getAttribute('data-state') === 'closed' &&
                events.closedAt === null
              ) {
                events.closedAt = Math.round(performance.now() - startedAt)
              }
              continue
            }
            if (mutation.type === 'childList') {
              for (const node of mutation.removedNodes) {
                if (!(node instanceof Element)) continue
                const isDialog =
                  node.classList.contains('app-dialog') || Boolean(node.querySelector('.app-dialog'))
                if (isDialog && events.unmountAt === null) {
                  events.unmountAt = Math.round(performance.now() - startedAt)
                }
              }
            }
          }
        })
        observer.observe(document.body, {
          subtree: true,
          childList: true,
          attributes: true,
          attributeFilter: ['data-state'],
        })
        window.__motionDialog = { trigger: triggerButton, samples, events }
        window.__dialogDone = new Promise((resolve) => {
          const interval = setInterval(() => {
            const dialog = document.querySelector('.app-dialog')
            samples.push({
              t: Math.round(performance.now() - startedAt),
              exists: Boolean(dialog),
              state: dialog?.getAttribute('data-state') ?? null,
            })
          }, 20)
          setTimeout(() => {
            clearInterval(interval)
            observer.disconnect()
            const dialog = document.querySelector('.app-dialog')
            samples.push({
              t: Math.round(performance.now() - startedAt),
              exists: Boolean(dialog),
              state: dialog?.getAttribute('data-state') ?? null,
            })
            resolve({
              samples,
              events,
              activeIsTrigger: document.activeElement === triggerButton,
              activeText: (document.activeElement?.textContent ?? '').replace(/\s+/g, ' ').trim().slice(0, 24),
            })
          }, 900)
        })
        document.querySelector('button[aria-label="关闭对话框"]')?.click()
      })
      // 截图会强制渲染一帧，帮助 headless 播放退场动画并触发卸载（rAF/定时器被节流时必要；
      // 截图本身耗时可能 > 120ms 动画，因此这两张可能是关闭完成后的状态，仅作过程证据）
      await page.waitForTimeout(60)
      await shot(page, 'camera-dialog-exit-frame-1.png', false)
      await page.waitForTimeout(120)
      await shot(page, 'camera-dialog-exit-frame-2.png', false)
      const exit = await page.evaluate(() => window.__dialogDone)
      const samples = Array.isArray(exit?.samples) ? exit.samples : []
      const events = exit?.events ?? {}
      const closedSamples = samples.filter((sample) => sample.exists && sample.state === 'closed')
      const unmounted = samples.find((sample) => !sample.exists)
      const closedAt = Number.isFinite(events.closedAt) ? events.closedAt : null
      const unmountAt = Number.isFinite(events.unmountAt) ? events.unmountAt : (unmounted?.t ?? null)
      // headless 下 setTimeout 采样会被节流（可能只有 1 个 closed 样本）：
      // 主依据用 MutationObserver 记录的进入 closed → 卸载时间差；
      // 没有 mutation 记录时退回「首次观测到 closed → 卸载」的采样下界。
      const stayedMs =
        closedAt !== null && unmountAt !== null
          ? unmountAt - closedAt
          : closedSamples.length >= 2
            ? closedSamples[closedSamples.length - 1].t - closedSamples[0].t
            : closedSamples.length === 1 && unmounted
              ? unmounted.t - closedSamples[0].t
              : -1
      console.log('INFO dialog samples:', JSON.stringify(samples))
      console.log('INFO dialog events:', JSON.stringify(events))

      check(
        closedSamples.length > 0 || closedAt !== null,
        `e 关闭后元素带 data-state="closed"（采样 closed=${closedSamples.length}，mutation closedAt=${closedAt ?? 'null'}）`,
      )
      check(stayedMs >= 40, `e closed 状态在 DOM 停留 ≥40ms（实际 ≈${stayedMs}ms）`)
      check(
        unmountAt !== null && unmountAt <= 800,
        `e 弹层在关闭后 ≤800ms 内卸载（实际 ${unmountAt ?? '>900'}ms）`,
      )
      check(
        closedAt !== null && unmountAt !== null && unmountAt > closedAt,
        'e 先播 closed 退场动画再卸载（不是瞬间移除）',
      )
      check(
        Boolean(exit?.activeIsTrigger),
        `e 关闭后焦点回到相机触发按钮（当前 ${exit?.activeText || 'null'}）`,
      )

      // 退场视觉证据：headless 下 page.screenshot 自身等待帧可能长达数百 ms，而退场动画只有 ~120ms，
      // 直接截图会拍到已卸载状态。这里再打开一次，关闭后把退场动画暂停在 60ms 帧截图，
      // 仅作 screenshots/motion 归档证据；上面的时序断言用的是真实播放（未暂停）。
      try {
        await trigger.click()
        await page.waitForSelector('.app-dialog', { state: 'visible', timeout: 10000 })
        await page.waitForTimeout(250)
        await page.evaluate(() => {
          document.querySelector('button[aria-label="关闭对话框"]')?.click()
          window.setTimeout(() => {
            for (const animation of document.getAnimations()) {
              const target = animation.effect?.target
              const className = target instanceof Element ? String(target.className) : ''
              if (/app-dialog/.test(className)) {
                try {
                  animation.pause()
                  animation.currentTime = 60
                } catch {
                  /* 忽略：个别动画对象不可暂停 */
                }
              }
            }
          }, 60)
        })
        await page.waitForTimeout(250)
        await shot(page, 'camera-dialog-closing-frame.png', false)
        await page.evaluate(() => {
          for (const animation of document.getAnimations()) {
            try {
              animation.play()
            } catch {
              /* 忽略 */
            }
          }
        })
        await page.waitForSelector('.app-dialog', { state: 'detached', timeout: 6000 }).catch(() => undefined)
      } catch (error) {
        warn(`对话框退场截图失败（不影响断言）: ${short(error)}`)
      } finally {
        // 暂停动画可能阻止 Presence 卸载：兜底直接移除，避免遮挡后续路由操作
        await page
          .evaluate(() => {
            if (document.querySelector('.app-dialog')) {
              document.querySelectorAll('.app-dialog, .app-dialog__overlay').forEach((node) => node.remove())
            }
          })
          .catch(() => undefined)
      }
    } finally {
      // 兜底：无论断言如何，保证弹层不残留到后续步骤
      await page
        .evaluate(() => {
          const dialog = document.querySelector('.app-dialog')
          if (dialog) document.querySelector('button[aria-label="关闭对话框"]')?.click()
        })
        .catch(() => undefined)
      await page.waitForSelector('.app-dialog', { state: 'detached', timeout: 4000 }).catch(() => undefined)
    }

    // d) /room → /explore 路由切换
    await page.locator('.topnav__link', { hasText: '探索' }).first().click()
    await page.waitForURL('**/explore', { timeout: 20000 })
    await page.waitForSelector('.page-view', { state: 'visible', timeout: 20000 })
    const explore = await page.evaluate(() => ({
      path: location.pathname,
      pageViews: document.querySelectorAll('.page-view').length,
      hasExplore: Boolean(document.querySelector('.feed-grid, .feed-skeleton')),
    }))
    check(explore.path === '/explore', `d /room→/explore 路由切换成功（path=${explore.path}）`)
    check(explore.pageViews === 1, `d /explore 存在唯一 .page-view（实际 ${explore.pageViews}）`)
    await settlePage(page)
    await shot(page, 'explore-1440.png', true)
  } finally {
    await context.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// f：reduced-motion
// ---------------------------------------------------------------------------
async function runReducedMotion() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 }, reducedMotion: 'reduce' })
  const { page } = await newPage(context, 'reduced-motion', false)
  try {
    await page.goto(BASE + '/', { waitUntil: 'domcontentloaded' })
    await settlePage(page)
    await page.waitForTimeout(400)
    const info = await page.evaluate(() => {
      const reveals = Array.from(document.querySelectorAll('.motion-reveal'))
      const hidden = reveals.filter((element) => Number.parseFloat(getComputedStyle(element).opacity) < 0.99)
      const running = document.getAnimations().filter((animation) => animation.playState === 'running')
      // 允许 loading 类（骨架屏 shimmer / spinner / 点阵）在 reduced-motion 下仍存在
      const allowedRunning = running.filter((animation) => {
        const name = animation.animationName ?? ''
        const target = animation.effect?.target
        const className = target instanceof Element ? String(target.className) : ''
        return /skeleton|shimmer|spin|matrix|loader/i.test(`${name} ${className}`)
      })
      return {
        settle: document.documentElement.dataset.motionSettled,
        revealCount: reveals.length,
        hiddenCount: hidden.length,
        hiddenClasses: hidden.slice(0, 3).map((element) => String(element.className).slice(0, 80)),
        runningCount: running.length,
        disallowedCount: running.length - allowedRunning.length,
        runningNames: running.slice(0, 8).map((animation) => animation.animationName ?? 'waapi'),
      }
    })
    check(info.settle === 'true', 'f reduced-motion 首页 settle 标记出现')
    check(info.revealCount > 0, `f reduced-motion 首页存在 reveal 元素（${info.revealCount} 个）`)
    check(
      info.hiddenCount === 0,
      `f reduced-motion reveal 元素 opacity=1（隐藏 ${info.hiddenCount}/${info.revealCount}${info.hiddenClasses.length ? '：' + info.hiddenClasses.join(' | ') : ''}）`,
    )
    check(
      info.disallowedCount === 0,
      `f reduced-motion 无 running 动画（loading 类除外，实际 ${info.disallowedCount} 个${info.runningNames.length ? '：' + info.runningNames.join(',') : ''}）`,
    )
    await shot(page, 'reduced-motion-1440.png', true)
  } finally {
    await context.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// g：390×844 无横向溢出
// ---------------------------------------------------------------------------
async function runMobile() {
  const context = await browser.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true })
  const { page } = await newPage(context, 'mobile-390', false)
  try {
    const metrics = async () =>
      page.evaluate(() => ({
        scrollWidth: document.documentElement.scrollWidth,
        innerWidth: window.innerWidth,
        bodyScrollWidth: document.body.scrollWidth,
      }))

    await page.goto(BASE + '/', { waitUntil: 'domcontentloaded' })
    await settlePage(page)
    const landing = await metrics()
    check(
      landing.scrollWidth <= landing.innerWidth + 1,
      `g 390 首页无横向溢出（scrollWidth=${landing.scrollWidth}, innerWidth=${landing.innerWidth}）`,
    )
    await shot(page, 'landing-390.png', true)

    const loginResponse = await context.request.post(BASE + '/api/auth/login', {
      data: { username: 'demo', password: 'pixroom123' },
    })
    check(loginResponse.ok(), `g 390 demo 登录成功（HTTP ${loginResponse.status()}）`)

    for (const route of ['/room', '/explore']) {
      await page.goto(BASE + route, { waitUntil: 'domcontentloaded' })
      await settlePage(page)
      const info = await metrics()
      check(
        info.scrollWidth <= info.innerWidth + 1,
        `g 390 ${route} 无横向溢出（scrollWidth=${info.scrollWidth}, innerWidth=${info.innerWidth}）`,
      )
      await shot(page, `${route === '/room' ? 'room' : 'explore'}-390.png`, false)
    }
  } finally {
    await context.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// h：骨架屏（延迟 /api/feed）
// ---------------------------------------------------------------------------
async function runSkeleton() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const { page } = await newPage(context, 'skeleton-1440', false)
  try {
    const loginResponse = await context.request.post(BASE + '/api/auth/login', {
      data: { username: 'demo', password: 'pixroom123' },
    })
    check(loginResponse.ok(), `h 骨架屏 demo 登录成功（HTTP ${loginResponse.status()}）`)
    await page.route('**/api/feed**', async (route) => {
      await new Promise((resolve) => setTimeout(resolve, 1500))
      await route.continue()
    })
    await page.goto(BASE + '/explore', { waitUntil: 'domcontentloaded' })
    const skeletonAppeared = await page
      .waitForSelector('.feed-skeleton', { state: 'visible', timeout: 12000 })
      .then(() => true)
      .catch(() => false)
    check(skeletonAppeared, 'h 延迟 /api/feed 后 /explore 出现 .feed-skeleton')
    // 等路由进入动画播完（headless 帧率低时页面可能还处于淡入中），并滚到骨架屏再截图
    await page
      .waitForFunction(
        () => {
          const element = document.querySelector('.page-view')
          if (!element) return true
          const animations = typeof element.getAnimations === 'function' ? element.getAnimations() : []
          return (
            Number.parseFloat(getComputedStyle(element).opacity) >= 0.99 &&
            animations.every((animation) => animation.playState !== 'running')
          )
        },
        undefined,
        { timeout: 3000 },
      )
      .catch(() => undefined)
    await page.locator('.feed-skeleton').scrollIntoViewIfNeeded().catch(() => undefined)
    await page.waitForTimeout(100)
    const skeleton = await page.evaluate(() => {
      const root = document.querySelector('.feed-skeleton')
      const cards = root ? Array.from(root.querySelectorAll('.app-skeleton--card')) : []
      const visible = cards.filter((card) => {
        const rect = card.getBoundingClientRect()
        return rect.width > 0 && rect.height > 0
      })
      return {
        exists: Boolean(root),
        cards: cards.length,
        visible: visible.length,
        statusText: root?.querySelector('.sr-only')?.textContent?.trim() ?? null,
      }
    })
    check(skeleton.cards === 6, `h 骨架屏包含 6 张 .app-skeleton--card（实际 ${skeleton.cards}）`)
    check(skeleton.visible === 6, `h 骨架屏 6 张卡片可见（实际 ${skeleton.visible}）`)
    check(
      (skeleton.statusText ?? '').length > 0,
      `h 骨架屏带 role=status 无障碍文案（${skeleton.statusText ?? '缺失'}）`,
    )
    await shot(page, 'explore-skeleton-1440.png', false)

    // 请求放行后骨架屏应被真实内容替换（信息性日志，避免依赖后端数据量误判）
    await page.waitForSelector('.feed-skeleton', { state: 'detached', timeout: 10000 }).catch(() => undefined)
    const feedLoaded = await page.evaluate(() => document.querySelectorAll('.feed-grid > li').length)
    console.log('INFO 骨架屏后 feed 条目数:', feedLoaded)
    check(!(await page.locator('.feed-skeleton').count()), 'h feed 加载完成后骨架屏卸载')
    await shot(page, 'explore-loaded-1440.png', false)
  } finally {
    await context.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// 运行 & 汇总
// ---------------------------------------------------------------------------
console.log(`MOTION CHECK @ ${BASE}`)
try {
  // headless 下页面可能被当作遮挡/后台：禁用定时器与渲染降频，保证退场时序采样可信
  browser = await chromium.launch({
    args: [
      '--disable-background-timer-throttling',
      '--disable-backgrounding-occluded-windows',
      '--disable-renderer-backgrounding',
    ],
  })
  await runLanding()
  await runApp()
  await runReducedMotion()
  await runMobile()
  await runSkeleton()
} catch (error) {
  const message = `脚本异常: ${short(error)}`
  failures.push(message)
  console.log('FAIL', message)
  console.error(error)
} finally {
  await browser?.close().catch(() => undefined)
}

const passed = checks.filter((item) => item.ok).length
console.log('')
console.log('===== 汇总 =====')
console.log(`检查项: ${checks.length}（PASS ${passed} / FAIL ${checks.length - passed}）`)
console.log(`失败: ${failures.length}`)
for (const failure of failures) console.log(' -', failure)
console.log(`警告: ${warnings.length}`)
for (const warning of warnings) console.log(' -', warning)
console.log(`截图目录: ${OUT}`)
console.log(`MOTION CHECK: ${passed} passed, ${failures.length} failed`)
process.exit(failures.length === 0 ? 0 : 1)
