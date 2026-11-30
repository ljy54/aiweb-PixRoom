/**
 * P1 增补验收脚本（task-9）：可直接复用开源社区组件落点验收。
 *
 * 覆盖断言 a–h（以实际实现选择器为准，2026-11-07 P1 三个实现落点）：
 *   a. 游客首页健康：无 allowlist 外 console error / 失败请求
 *      （允许 auth/me 401、net::ERR_ABORTED 两条已知噪音；首页已无视频）。
 *   b. Explore Feed 三视图（ViewSwitch：卡片/列表/叠放）：
 *      aria-pressed 恰好一个、[data-flip-key] 条目 DOM 身份不变、切换锁最终释放、
 *      URL 不变、列表视图 .post-card 可见；各视图截图。
 *   c. Profile 两个网格（我的组件/我的库存）各切 卡片/紧凑：切换成功 + DOM 身份不变；截图。
 *   d. AppLayout 桌面流体滑块 .topnav__fluid：hover 探索/宠物跟随（x/宽度 ≤2px）、
 *      离开淡出、键盘 focus 跟随、≤900px 隐藏。
 *   e. AppButton variant="bevel"：outline dotted + 4 层 inset box-shadow；截图。
 *   f. PixelTooltip：/room 库存面板 hover/focus 显示 [role=tooltip]（含组件名/占地/图层）、
 *      移出/Esc 消失；390 触摸 tap 显示、点外部消失；截图。
 *   g. CRT 404：/this-page-not-exist 断言 CRT 结构、404 文案、返回按钮可用、无横向溢出；1440/390 截图。
 *   h. 390×844：/explore 三视图、/room 库存 tooltip、/404 均无横向溢出。
 *
 * 截图输出：frontend/screenshots/p1/；末尾打印 `P1 CHECK: N passed, M failed`，失败 exit 1。
 *
 * 用法（frontend 目录，需 dev 5173 + 后端 8080，demo/pixroom123）：
 *   node tests/p1-check.mjs
 *   PIXROOM_BASE=http://localhost:5176 npm --prefix frontend run test:p1
 *
 * 已知噪音处理：headless 下截图/动画帧会被节流，本脚本等待均基于条件轮询而不是固定帧率；
 * 弹层/抽屉用 data-state / v-if 卸载断言。登录接口有频率限制，loginContext 带 429 重试。
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'
import { settlePage } from './helpers/motion.mjs'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5173'
const OUT = path.resolve(HERE, '../screenshots/p1')
// S 项（task-13：AppTagStack / PixelSceneLoader / Studio tooltip / Admin bevel）截图单独归档
const OUT_S = path.resolve(HERE, '../screenshots/s')

fs.mkdirSync(OUT, { recursive: true })
fs.mkdirSync(OUT_S, { recursive: true })
// 清理上次运行的 png，避免断言/截图顺序调整后残留旧文件
for (const entry of fs.readdirSync(OUT)) {
  if (entry.endsWith('.png')) fs.rmSync(path.join(OUT, entry), { force: true })
}
for (const entry of fs.readdirSync(OUT_S)) {
  if (entry.endsWith('.png')) fs.rmSync(path.join(OUT_S, entry), { force: true })
}

/** @type {{ ok: boolean, message: string }[]} */
const checks = []
/** @type {{ ok: boolean, message: string }[]} S 项独立计数 */
const sChecks = []
/** @type {string[]} */
const failures = []
/** @type {string[]} */
const warnings = []
let shotIndex = 0
let sShotIndex = 0
/** @type {import('playwright').Browser | undefined} */
let browser

function short(value) {
  const text = value instanceof Error ? (value.stack ?? value.message) : String(value)
  return text.replace(/\s+/g, ' ').slice(0, 400)
}

function check(ok, message) {
  const passed = Boolean(ok)
  checks.push({ ok: passed, message })
  if (passed) console.log('PASS', message)
  else {
    failures.push(message)
    console.log('FAIL', message)
  }
  return passed
}

/** S 项断言：同时计入总计与 S 独立计数，消息带「s」前缀便于区分 */
function checkS(ok, message) {
  const passed = Boolean(ok)
  sChecks.push({ ok: passed, message })
  return check(ok, message)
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

async function shotEl(locator, name) {
  shotIndex += 1
  const file = path.join(OUT, `${String(shotIndex).padStart(2, '0')}-${name}`)
  try {
    await locator.screenshot({ path: file })
    console.log('SHOT', path.relative(process.cwd(), file))
    return file
  } catch (error) {
    warn(`元素截图失败 ${name}: ${short(error)}`)
    return null
  }
}

/** S 项截图（frontend/screenshots/s/） */
async function shotS(page, name, fullPage = false) {
  sShotIndex += 1
  const file = path.join(OUT_S, `${String(sShotIndex).padStart(2, '0')}-${name}`)
  try {
    await page.screenshot({ path: file, fullPage })
    console.log('SHOT', path.relative(process.cwd(), file))
    return file
  } catch (error) {
    warn(`S 截图失败 ${name}: ${short(error)}`)
    return null
  }
}

async function shotElS(locator, name) {
  sShotIndex += 1
  const file = path.join(OUT_S, `${String(sShotIndex).padStart(2, '0')}-${name}`)
  try {
    await locator.screenshot({ path: file })
    console.log('SHOT', path.relative(process.cwd(), file))
    return file
  } catch (error) {
    warn(`S 元素截图失败 ${name}: ${short(error)}`)
    return null
  }
}

/**
 * console / pageerror / requestfailed 监听。
 * strict=true（仅游客首页）时未知错误进 errors 数组；应用页仅告警，避免登录/导航中断噪音误判。
 */
function collect(page, label, strict = false) {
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
    // 已知噪音 1：游客首页探测 /api/auth/me 的 401 被浏览器记成 console error
    if (text.includes('401') && (url.includes('/api/auth/me') || url === '')) {
      record(`console(allowlist auth/me 401): ${text}`, true)
      return
    }
    // 已知噪音 2：媒体/导航中断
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
    if (url.includes('favicon') || errorText.includes('ABORTED')) {
      record(line, true)
      return
    }
    record(line, false)
  })

  return errors
}

async function newPage(context, label, strict = false) {
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  const errors = collect(page, label, strict)
  return { page, errors }
}

/** 登录（后端登录限流时 429 重试，最多 3 次） */
async function loginAs(context, username = 'demo', password = 'pixroom123') {
  let lastStatus = 0
  for (let attempt = 0; attempt < 3; attempt += 1) {
    const response = await context.request.post(BASE + '/api/auth/login', {
      data: { username, password },
    })
    lastStatus = response.status()
    if (response.ok()) return response
    if (lastStatus !== 429) break
    await new Promise((resolve) => setTimeout(resolve, 2500))
  }
  throw new Error(`${username} 登录失败: HTTP ${lastStatus}`)
}

/** demo 登录（P1/S 主用账号） */
async function loginContext(context) {
  return loginAs(context)
}

async function gotoAndSettle(page, route) {
  await page.goto(BASE + route, { waitUntil: 'domcontentloaded' })
  await settlePage(page)
}

/** 等视图切换锁释放（范围内不再有 aria-disabled 按钮） */
async function waitLockReleased(page, scopeSelector, timeout = 3500) {
  try {
    await page.waitForFunction(
      (selector) => {
        const root = selector ? document.querySelector(selector) : document
        if (!root) return true
        return root.querySelectorAll('[aria-disabled="true"]').length === 0
      },
      scopeSelector,
      { timeout },
    )
    return true
  } catch {
    return false
  }
}

/** 读 ViewSwitch 状态（labels / aria-pressed / aria-disabled） */
async function readSwitch(page, scopeSelector) {
  return page.evaluate((selector) => {
    const root = document.querySelector(selector)
    const buttons = root ? Array.from(root.querySelectorAll('.view-switch__btn')) : []
    return {
      exists: Boolean(root),
      labels: buttons.map((button) => button.textContent?.trim() ?? ''),
      pressed: buttons
        .filter((button) => button.getAttribute('aria-pressed') === 'true')
        .map((button) => button.textContent?.trim() ?? ''),
      locked: buttons.some((button) => button.getAttribute('aria-disabled') === 'true'),
    }
  }, scopeSelector)
}

/** 按文本点击 ViewSwitch 按钮（返回是否命中） */
async function clickSwitch(page, scopeSelector, label) {
  return page.evaluate(
    ({ selector, text }) => {
      const root = document.querySelector(selector)
      const button = root
        ? Array.from(root.querySelectorAll('.view-switch__btn')).find(
            (candidate) => candidate.textContent?.trim() === text,
          )
        : null
      if (!button) return false
      button.click()
      return true
    },
    { selector: scopeSelector, text: label },
  )
}

/** 记录 selector 下的 DOM 节点引用（用于切换前后身份对比） */
async function stashNodes(page, key, selector) {
  await page.evaluate(
    ({ key: stashKey, selector: nodeSelector }) => {
      window.__p1Nodes = window.__p1Nodes ?? {}
      window.__p1Nodes[stashKey] = Array.from(document.querySelectorAll(nodeSelector))
    },
    { key, selector },
  )
}

/** 对比 stash 的节点身份是否完全一致 */
async function compareNodes(page, key, selector) {
  return page.evaluate(
    ({ key: stashKey, selector: nodeSelector }) => {
      const before = window.__p1Nodes?.[stashKey] ?? []
      const now = Array.from(document.querySelectorAll(nodeSelector))
      return {
        count: now.length,
        beforeCount: before.length,
        same:
          before.length > 0 &&
          now.length === before.length &&
          now.every((node, index) => node === before[index]),
      }
    },
    { key, selector },
  )
}

/** documentElement 横向溢出 */
async function measureOverflow(page) {
  return page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    innerWidth: window.innerWidth,
    bodyScrollWidth: document.body.scrollWidth,
  }))
}

async function checkOverflow(page, label) {
  const info = await measureOverflow(page)
  return check(
    info.scrollWidth <= info.innerWidth + 1,
    `${label} 无横向溢出（scrollWidth=${info.scrollWidth}, innerWidth=${info.innerWidth}）`,
  )
}

/** 读顶栏 fluid 滑块几何与目标链接 rect */
async function readFluid(page) {
  return page.evaluate(() => {
    const nav = document.querySelector('.topnav')
    const fluid = document.querySelector('.topnav__fluid')
    const rectOf = (element) => (element ? element.getBoundingClientRect().toJSON() : null)
    return {
      navExists: Boolean(nav),
      fluidExists: Boolean(fluid),
      navDisplay: nav ? getComputedStyle(nav).display : null,
      fluidDisplay: fluid ? getComputedStyle(fluid).display : null,
      fluidVisible: fluid?.classList.contains('is-visible') ?? false,
      fluidOpacity: fluid ? Number.parseFloat(getComputedStyle(fluid).opacity) : null,
      fluidRect: rectOf(fluid),
      links: Array.from(document.querySelectorAll('.topnav__link')).map((link) => ({
        label: link.textContent?.trim() ?? '',
        rect: rectOf(link),
      })),
    }
  })
}

function fluidFollow(fluid, label) {
  const target = fluid.links.find((link) => link.label === label)
  if (!target || !fluid.fluidRect) return { ok: false, deltaX: null, deltaW: null }
  const deltaX = Math.abs(fluid.fluidRect.left - target.rect.left)
  const deltaW = Math.abs(fluid.fluidRect.width - target.rect.width)
  return {
    ok: fluid.fluidVisible && fluid.fluidOpacity === 1 && deltaX <= 2 && deltaW <= 2,
    deltaX,
    deltaW,
    targetWidth: target.rect.width,
  }
}

/**
 * 等待 fluid 滑块跟到目标链接（≤2px）。
 * headless 下 CSS transition（steps(4)）只在渲染帧推进，固定 waitForTimeout 不可靠，
 * 这里用轮询条件等到几何真正到位。
 */
async function waitFluidFollow(page, label, timeout = 2500) {
  try {
    await page.waitForFunction(
      (text) => {
        const fluid = document.querySelector('.topnav__fluid')
        if (!fluid || !fluid.classList.contains('is-visible')) return false
        const target = Array.from(document.querySelectorAll('.topnav__link')).find(
          (link) => (link.textContent ?? '').trim() === text,
        )
        if (!target) return false
        const fluidRect = fluid.getBoundingClientRect()
        const targetRect = target.getBoundingClientRect()
        return Math.abs(fluidRect.left - targetRect.left) <= 2 && Math.abs(fluidRect.width - targetRect.width) <= 2
      },
      label,
      { timeout },
    )
    return true
  } catch {
    return false
  }
}

/** 等待 fluid 滑块隐藏且淡出完成（opacity 归 0） */
async function waitFluidHidden(page, timeout = 2500) {
  try {
    await page.waitForFunction(
      () => {
        const fluid = document.querySelector('.topnav__fluid')
        if (!fluid) return true
        return (
          !fluid.classList.contains('is-visible') &&
          Number.parseFloat(getComputedStyle(fluid).opacity) === 0
        )
      },
      undefined,
      { timeout },
    )
    return true
  } catch {
    return false
  }
}

/** 合成触摸 pointer 事件（长按/点外部用；真实 tap 由 Playwright 负责） */
async function dispatchTouchPointer(page, selector, eventType) {
  return page.evaluate(
    ({ selector: targetSelector, eventType: type }) => {
      const element = document.querySelector(targetSelector)
      if (!element) return false
      const rect = element.getBoundingClientRect()
      element.dispatchEvent(
        new PointerEvent(type, {
          bubbles: true,
          cancelable: true,
          composed: true,
          pointerId: 1,
          pointerType: 'touch',
          isPrimary: true,
          button: 0,
          buttons: type === 'pointerdown' ? 1 : 0,
          clientX: rect.left + rect.width / 2,
          clientY: rect.top + rect.height / 2,
        }),
      )
      return true
    },
    { selector, eventType },
  )
}

// ---------------------------------------------------------------------------
// a：游客首页健康
// ---------------------------------------------------------------------------
async function runGuestHealth() {
  const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const { page, errors } = await newPage(context, 'guest-landing', true)
  try {
    await gotoAndSettle(page, '/')
    const landing = await page.evaluate(() => ({
      settled: document.documentElement.dataset.motionSettled,
      h1: document.querySelector('#hero-title')?.textContent?.trim().slice(0, 40) ?? null,
    }))
    check(landing.settled === 'true', 'a 游客首页 settle 标记出现')
    check(Boolean(landing.h1), `a 游客首页 hero 标题可见（${landing.h1 ?? '缺失'}）`)
    await shot(page, 'landing-guest-1440.png', false)
    check(errors.length === 0, `a 游客首页无 allowlist 外 console error / 失败请求（实际 ${errors.length} 条）`)
    for (const error of errors) console.log('  guest error:', error)
  } finally {
    await context.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// b：Explore Feed 三视图
// ---------------------------------------------------------------------------
async function runExploreViews(page) {
  await gotoAndSettle(page, '/explore')
  await page.waitForSelector('.explore__viewbar .view-switch', { timeout: 25000 })
  await page.waitForSelector('.feed-grid [data-flip-key]', { timeout: 25000 })

  const scope = '.explore__viewbar'
  const initial = await readSwitch(page, scope)
  check(initial.exists, 'b Explore 找到「社区 Feed」视图切换控件')
  check(
    initial.labels.length === 3 && ['卡片', '列表', '叠放'].every((label) => initial.labels.includes(label)),
    `b Explore 视图选项为 卡片/列表/叠放（实际 ${initial.labels.join('/')}）`,
  )
  check(
    initial.pressed.length === 1 && initial.pressed[0] === '卡片',
    `b Explore 初始恰好一个 aria-pressed=true 且为卡片（实际 ${initial.pressed.join('/') || '无'}）`,
  )

  const nodeSelector = '.feed-grid [data-flip-key]'
  await stashNodes(page, 'explore-feed', nodeSelector)
  const initialNodes = await compareNodes(page, 'explore-feed', nodeSelector)
  check(initialNodes.count > 0, `b Explore Feed 条目存在（${initialNodes.count} 条）`)

  const views = [
    { label: '卡片', value: 'card' },
    { label: '列表', value: 'list' },
    { label: '叠放', value: 'pack' },
  ]

  for (const view of views) {
    const clicked = await clickSwitch(page, scope, view.label)
    check(clicked, `b Explore 点击「${view.label}」视图按钮`)
    const released = await waitLockReleased(page, scope)
    check(released, `b 切到「${view.label}」后切换锁已释放`)

    const state = await readSwitch(page, scope)
    check(
      state.pressed.length === 1 && state.pressed[0] === view.label,
      `b 切到「${view.label}」恰好一个 aria-pressed=true（实际 ${state.pressed.join('/') || '无'}）`,
    )

    const grid = await page.evaluate((gridSelector) => {
      const element = document.querySelector(gridSelector)
      if (!element) return null
      const card = element.querySelector('.post-card')
      const rect = card ? card.getBoundingClientRect() : null
      return {
        className: element.className,
        switching: element.classList.contains('is-switching'),
        cards: element.querySelectorAll('.post-card').length,
        firstCardVisible: Boolean(rect && rect.width > 0 && rect.height > 0),
      }
    }, '.feed-grid')
    check(Boolean(grid), `b 切到「${view.label}」后 .feed-grid 存在`)
    check(
      Boolean(grid?.className.includes(`feed-grid--${view.value}`)),
      `b 切到「${view.label}」.feed-grid 带 feed-grid--${view.value} 类（实际 ${grid?.className ?? '缺失'}）`,
    )
    check(Boolean(grid && !grid.switching), `b 切到「${view.label}」切换锁 class is-switching 已移除`)

    const identity = await compareNodes(page, 'explore-feed', nodeSelector)
    check(
      identity.same,
      `b 切到「${view.label}」可见条目 DOM 身份不变（当前 ${identity.count}/${identity.beforeCount}）`,
    )
    check(new URL(page.url()).pathname === '/explore', `b 切到「${view.label}」页面 URL 不变（/explore）`)

    if (view.value === 'list') {
      check(
        Boolean(grid?.firstCardVisible && grid.cards > 0),
        `b 列表视图下 .post-card 可见（${grid?.cards ?? 0} 张，首张可见=${grid?.firstCardVisible}）`,
      )
    }

    await page.locator('.explore__viewbar').scrollIntoViewIfNeeded()
    await page.waitForTimeout(120)
    await shot(page, `explore-view-${view.value}.png`, false)
  }
}

// ---------------------------------------------------------------------------
// c：Profile 两个网格（我的组件 / 我的库存）
// ---------------------------------------------------------------------------
async function runProfileViews(page) {
  await gotoAndSettle(page, '/me')
  const grids = [
    { key: 'mine', label: '我的组件', section: 'section[aria-labelledby="my-components-title"]' },
    { key: 'inventory', label: '我的库存', section: 'section[aria-labelledby="inventory-title"]' },
  ]

  for (const grid of grids) {
    await page.waitForSelector(`${grid.section} .view-switch`, { timeout: 25000 })
    await page.waitForSelector(`${grid.section} [data-flip-key]`, { timeout: 25000 })

    const switchScope = `${grid.section} .view-switch`
    const gridSelector = `${grid.section} .component-grid`
    const nodeSelector = `${grid.section} [data-flip-key]`

    const initial = await readSwitch(page, switchScope)
    check(initial.exists, `c ${grid.label} 找到视图切换控件`)
    check(
      initial.labels.length === 2 && ['卡片', '紧凑'].every((label) => initial.labels.includes(label)),
      `c ${grid.label} 视图选项为 卡片/紧凑（实际 ${initial.labels.join('/')}）`,
    )
    check(
      initial.pressed.length === 1 && initial.pressed[0] === '卡片',
      `c ${grid.label} 初始恰好一个 aria-pressed=true 且为卡片（实际 ${initial.pressed.join('/') || '无'}）`,
    )

    await stashNodes(page, `profile-${grid.key}`, nodeSelector)
    const initialNodes = await compareNodes(page, `profile-${grid.key}`, nodeSelector)
    check(initialNodes.count > 0, `c ${grid.label} 网格条目存在（${initialNodes.count} 条）`)

    const views = [
      { label: '紧凑', compact: true },
      { label: '卡片', compact: false },
    ]

    for (const view of views) {
      const clicked = await clickSwitch(page, switchScope, view.label)
      check(clicked, `c ${grid.label} 点击「${view.label}」视图按钮`)
      const released = await waitLockReleased(page, `${grid.section}`)
      check(released, `c ${grid.label} 切到「${view.label}」后切换锁已释放`)

      const state = await readSwitch(page, switchScope)
      check(
        state.pressed.length === 1 && state.pressed[0] === view.label,
        `c ${grid.label} 切到「${view.label}」恰好一个 aria-pressed=true（实际 ${state.pressed.join('/') || '无'}）`,
      )
      const gridClass = await page.evaluate(
        (selector) => document.querySelector(selector)?.className ?? null,
        gridSelector,
      )
      check(
        Boolean(gridClass && gridClass.includes('component-grid--compact') === view.compact),
        `c ${grid.label} 切到「${view.label}」component-grid--compact 类状态正确（实际 ${gridClass ?? '缺失'}）`,
      )
      const identity = await compareNodes(page, `profile-${grid.key}`, nodeSelector)
      check(
        identity.same,
        `c ${grid.label} 切到「${view.label}」DOM 身份不变（当前 ${identity.count}/${identity.beforeCount}）`,
      )
      await page.locator(grid.section).scrollIntoViewIfNeeded()
      await page.waitForTimeout(120)
      await shotEl(page.locator(grid.section), `profile-${grid.key}-${view.compact ? 'compact' : 'card'}.png`)
    }
  }
}

// ---------------------------------------------------------------------------
// S 项（task-13）：AppTagStack / PixelSceneLoader / Studio tooltip / Admin bevel
// ---------------------------------------------------------------------------

/** S 项横向溢出断言（计入 S 计数） */
async function checkOverflowS(page, label) {
  const info = await measureOverflow(page)
  return checkS(
    info.scrollWidth <= info.innerWidth + 1,
    `${label} 无横向溢出（scrollWidth=${info.scrollWidth}, innerWidth=${info.innerWidth}）`,
  )
}

/** 让 /explore feed 首条帖子变成非 ACTIVE（仅前端路由 mock，不写库），以覆盖 PostCard 多标签叠放 */
async function routeFeedWithHiddenFirstPost(page) {
  await page.route('**/api/feed**', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.continue()
      return
    }
    try {
      const response = await route.fetch()
      const payload = await response.json()
      const items = payload?.data?.items
      if (Array.isArray(items) && items.length > 0) items[0].status = 'HIDDEN'
      await route.fulfill({ response, json: payload })
    } catch {
      try {
        await route.continue()
      } catch {
        /* route 已失效时忽略 */
      }
    }
  })
}

/** 读指定 .app-tag-stack 元素的叠放/展开状态（用 locator 精确定位，避免误读第一个 stack） */
async function readTagStackState(stackLocator) {
  return stackLocator.evaluate((wrapper) => {
    const toggle = wrapper.querySelector('.app-tag-stack__toggle')
    const more = wrapper.querySelector('.app-tag-stack__more')
    const compactTags = Array.from(wrapper.querySelectorAll('.app-tag-stack__compact-tag'))
    const label = toggle?.getAttribute('aria-label') ?? ''
    const separator = label.lastIndexOf('：')
    const expectedTags =
      separator >= 0
        ? label
            .slice(separator + 1)
            .split('、')
            .map((text) => text.trim())
            .filter(Boolean)
        : []
    const moreRect = more ? more.getBoundingClientRect() : null
    return {
      expanded: toggle?.getAttribute('aria-expanded') ?? null,
      compactCount: compactTags.length,
      compactTexts: compactTags.map((tag) => tag.textContent?.trim() ?? ''),
      moreText: more?.textContent?.trim() ?? null,
      moreVisible: Boolean(moreRect && moreRect.width > 0 && moreRect.height > 0),
      expectedTags,
      wrapperRect: wrapper.getBoundingClientRect().toJSON(),
    }
  })
}

/** 读当前展开的标签浮层（Teleport 到 body） */
async function readOpenTagPanel(page) {
  return page.evaluate(() => {
    const panel = document.querySelector('.app-tag-stack__panel--open')
    const rect = panel?.getBoundingClientRect() ?? null
    return {
      exists: Boolean(panel),
      visible: Boolean(rect && rect.width > 0 && rect.height > 0),
      texts: panel
        ? Array.from(panel.querySelectorAll('.app-tag-stack__tag')).map((tag) => tag.textContent?.trim() ?? '')
        : [],
      pointerEvents: panel ? getComputedStyle(panel).pointerEvents : null,
      position: panel ? getComputedStyle(panel).position : null,
      rect: rect ? rect.toJSON() : null,
    }
  })
}

async function waitTagPanelOpen(page, timeout = 4000) {
  try {
    await page.waitForSelector('.app-tag-stack__panel--open', { state: 'visible', timeout })
    return true
  } catch {
    return false
  }
}

async function waitTagPanelClosed(page, timeout = 3000) {
  try {
    await page.waitForFunction(
      () => document.querySelectorAll('.app-tag-stack__panel--open').length === 0,
      undefined,
      { timeout },
    )
    return true
  } catch {
    return false
  }
}

/** s a：/explore PostCard 标签叠放（mock 一条非 ACTIVE 帖子以产生第二个标签） */
async function runExploreTagStack(page) {
  await routeFeedWithHiddenFirstPost(page)
  await gotoAndSettle(page, '/explore')
  const appeared = await page
    .waitForSelector('.post-card .app-tag-stack', { state: 'visible', timeout: 25000 })
    .then(() => true)
    .catch(() => false)
  checkS(appeared, 's a /explore 找到带 AppTagStack 的 .post-card（mock 非 ACTIVE 帖子以覆盖多标签）')
  if (!appeared) {
    await page.unroute('**/api/feed**').catch(() => undefined)
    return
  }

  const stackSelector = '.post-card .app-tag-stack'
  const stack = page.locator(stackSelector).first()
  const card = page.locator('.post-card').filter({ has: page.locator('.app-tag-stack') }).first()
  await card.scrollIntoViewIfNeeded()
  await page.waitForTimeout(150)

  const collapsed = await readTagStackState(stack)
  checkS(
    collapsed.compactCount >= 1 && collapsed.compactCount <= 2,
    `s a /explore 默认叠放态仅显示 ${collapsed.compactCount} 个标签（${collapsed.compactTexts.join('/')}）`,
  )
  checkS(
    collapsed.expanded === 'false',
    `s a /explore 初始 aria-expanded=false（实际 ${collapsed.expanded}）`,
  )
  checkS(
    collapsed.moreText !== null && /^\+\d+$/.test(collapsed.moreText),
    `s a /explore 叠放态存在「+N」徽标（实际 ${collapsed.moreText ?? '缺失'}）`,
  )
  checkS(collapsed.expectedTags.length >= 2, `s a /explore 标签总数为 ${collapsed.expectedTags.length}（${collapsed.expectedTags.join('/')}）`)
  await shotS(page, 'tagstack-explore-collapsed.png', false)

  const heightBefore = (await card.boundingBox())?.height ?? 0
  await stack.hover()
  const expandedOk = await waitTagPanelOpen(page)
  checkS(expandedOk, 's a /explore hover 后标签展开（浮层出现）')
  const opened = await readOpenTagPanel(page)
  const afterHover = await readTagStackState(stack)
  checkS(afterHover.expanded === 'true', `s a /explore hover 后 aria-expanded=true（实际 ${afterHover.expanded}）`)
  checkS(
    opened.visible && opened.texts.length === collapsed.expectedTags.length,
    `s a /explore 展开显示全部标签（${opened.texts.join('/')}）`,
  )
  checkS(
    collapsed.expectedTags.every((tag) => opened.texts.includes(tag)),
    's a /explore 展开浮层包含全部标签文本',
  )
  checkS(opened.pointerEvents === 'none', `s a /explore 浮层不拦截交互（pointer-events=${opened.pointerEvents}）`)
  const heightAfter = (await card.boundingBox())?.height ?? 0
  checkS(
    Math.abs(heightAfter - heightBefore) <= 1,
    `s a /explore 展开不产生卡片高度跳动（Δ=${(heightAfter - heightBefore).toFixed(1)}px）`,
  )
  await shotS(page, 'tagstack-explore-expanded.png', false)

  // 移出收起
  await page.mouse.move(10, 10)
  const collapsedAfterLeave = await waitTagPanelClosed(page)
  checkS(collapsedAfterLeave, 's a /explore 指针移出后标签收起')

  // 键盘 focus 展开 + Esc 收起
  await page.locator(`${stackSelector} .app-tag-stack__toggle`).first().focus()
  const focusExpanded = await waitTagPanelOpen(page)
  checkS(focusExpanded, 's a /explore 键盘 focus 可展开标签')
  await page.keyboard.press('Escape')
  const escCollapsed = await waitTagPanelClosed(page)
  checkS(escCollapsed, 's a /explore Esc 后标签收起')

  await page.unroute('**/api/feed**').catch(() => undefined)
}

/** s a：/me 组件卡标签叠放（真实数据，含「+N」徽标场景） */
async function runProfileTagStack(page) {
  const appeared = await page
    .waitForSelector('.component-card .app-tag-stack', { timeout: 25000 })
    .then(() => true)
    .catch(() => false)
  checkS(appeared, 's a /me 组件卡出现 AppTagStack 叠放')
  if (!appeared) return

  const stacks = page.locator('.component-card .app-tag-stack')
  const count = await stacks.count()
  checkS(count > 0, `s a /me AppTagStack 数量 ${count}`)

  // 优先选带「+N」徽标（3 个标签）的 stack，并锁定同一张卡片
  const moreStacks = page
    .locator('.component-card .app-tag-stack')
    .filter({ has: page.locator('.app-tag-stack__more') })
  const hasMoreStack = (await moreStacks.count()) > 0
  const stack = hasMoreStack ? moreStacks.first() : stacks.first()
  const card = hasMoreStack
    ? page.locator('.component-card').filter({ has: page.locator('.app-tag-stack__more') }).first()
    : page.locator('.component-card').filter({ has: page.locator('.app-tag-stack') }).first()
  await card.scrollIntoViewIfNeeded()
  await page.waitForTimeout(150)

  const collapsed = await readTagStackState(stack)
  checkS(
    collapsed.compactCount <= 2,
    `s a /me 默认叠放最多 2 个可见标签（实际 ${collapsed.compactCount}）`,
  )
  checkS(collapsed.expanded === 'false', `s a /me 初始 aria-expanded=false（实际 ${collapsed.expanded}）`)
  checkS(
    collapsed.moreText !== null && /^\+\d+$/.test(collapsed.moreText),
    `s a /me 存在「+N」徽标（实际 ${collapsed.moreText ?? '缺失，可能该卡只有 2 标签'}）`,
  )
  await shotS(page, 'tagstack-profile-collapsed.png', false)

  const heightBefore = (await card.boundingBox())?.height ?? 0
  await stack.hover()
  const expandedOk = await waitTagPanelOpen(page)
  checkS(expandedOk, 's a /me hover 后标签展开')
  const opened = await readOpenTagPanel(page)
  const afterHover = await readTagStackState(stack)
  checkS(afterHover.expanded === 'true', `s a /me hover 后 aria-expanded=true（实际 ${afterHover.expanded}）`)
  checkS(
    opened.texts.length === collapsed.expectedTags.length && opened.visible,
    `s a /me 展开显示全部标签（${opened.texts.join('/')}）`,
  )
  const heightAfter = (await card.boundingBox())?.height ?? 0
  checkS(
    Math.abs(heightAfter - heightBefore) <= 1,
    `s a /me 展开不产生卡片高度跳动（Δ=${(heightAfter - heightBefore).toFixed(1)}px）`,
  )
  await shotS(page, 'tagstack-profile-expanded.png', false)

  // 键盘 focus 展开
  await page.mouse.move(10, 10)
  await waitTagPanelClosed(page)
  await stack.locator('.app-tag-stack__toggle').focus()
  const focusExpanded = await waitTagPanelOpen(page)
  checkS(focusExpanded, 's a /me 键盘 focus 可展开标签')
  await page.keyboard.press('Escape')
  checkS(await waitTagPanelClosed(page), 's a /me Esc 后收起标签')
}

/** s a 抽查：/pet 记忆条目标签叠放（demo 无记忆时降级为告警） */
async function runPetTagStackSpotCheck(page) {
  await gotoAndSettle(page, '/pet')
  const count = await page.locator('.memory .app-tag-stack').count()
  if (count === 0) {
    warn('s a /pet 记忆条目未出现多标签 AppTagStack（无可抽查数据），已跳过')
    return
  }
  const stack = page.locator('.memory .app-tag-stack').first()
  await stack.scrollIntoViewIfNeeded()
  await stack.hover()
  const opened = await waitTagPanelOpen(page)
  checkS(opened, `s a /pet 记忆条目标签可展开（共 ${count} 处 AppTagStack）`)
  const info = await readOpenTagPanel(page)
  checkS(info.texts.length >= 2, `s a /pet 展开显示 ≥2 个记忆标签（${info.texts.join('/')}）`)
  await shotS(page, 'tagstack-pet-expanded.png', false)
  await page.mouse.move(10, 10)
  await waitTagPanelClosed(page)
}

/** s b：PixelSceneLoader（/room 延迟 reflections 与 inventory 接口制造 loading） */
async function runSceneLoader(page) {
  // 延迟期间页面可能已导航 / 已 unroute，route 对象失效时 continue 会抛错；统一吞掉避免未处理 rejection
  const slowRoute = (ms) => async (route) => {
    await new Promise((resolve) => setTimeout(resolve, ms))
    try {
      await route.continue()
    } catch {
      /* route 已失效（导航/unroute）时忽略 */
    }
  }
  const reflectionsPattern = '**/api/pet/reflections**'
  const inventoryPattern = '**/api/me/components/inventory**'

  // 1) 正常动画态（不用 settlePage：settle 会消耗掉 4s 的延迟窗口）
  await page.route(reflectionsPattern, slowRoute(4000))
  await page.route(inventoryPattern, slowRoute(4000))
  await page.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
  const appeared = await page
    .waitForSelector('.scene-loader', { state: 'visible', timeout: 8000 })
    .then(() => true)
    .catch(() => false)
  checkS(appeared, 's b /room 延迟接口后出现 .scene-loader')
  const spinnerAppeared = await page
    .waitForSelector('#room-inventory-panel .app-spinner', { timeout: 10000 })
    .then(() => true)
    .catch(() => false)
  checkS(spinnerAppeared, 's b 默认 AppSpinner（库存加载中）仍正常渲染')
  if (spinnerAppeared) {
    const spinnerInfo = await page.evaluate(() => {
      const spinner = document.querySelector('#room-inventory-panel .app-spinner')
      return {
        role: spinner?.getAttribute('role') ?? null,
        label: spinner?.querySelector('.app-spinner__label')?.textContent?.trim() ?? null,
        pixels: spinner?.querySelectorAll('.app-spinner__pixels i').length ?? 0,
      }
    })
    checkS(
      spinnerInfo.role === 'status' && spinnerInfo.pixels === 4,
      `s b 默认 AppSpinner 结构正确（role=${spinnerInfo.role}, 像素=${spinnerInfo.pixels}, label=${spinnerInfo.label}）`,
    )
  }

  if (appeared) {
    const info = await page.evaluate(() => {
      const loader = document.querySelector('.scene-loader')
      const windowEl = loader?.querySelector('.scene-loader__window')
      const style = windowEl ? getComputedStyle(windowEl) : null
      const animations = document
        .getAnimations()
        .filter((animation) => {
          const target = animation.effect?.target
          return target instanceof Element && Boolean(loader?.contains(target))
        })
        .map((animation) => ({
          name: animation.animationName ?? 'waapi',
          duration: Number(animation.effect?.getTiming?.().duration ?? Number.NaN),
          iterations: animation.effect?.getTiming?.().iterations,
          easing: String(animation.effect?.getTiming?.().easing ?? ''),
        }))
      return {
        exists: Boolean(loader),
        count: document.querySelectorAll('.scene-loader').length,
        role: loader?.getAttribute('role') ?? null,
        srText: loader?.querySelector('.sr-only')?.textContent?.trim() ?? null,
        windowRect: windowEl?.getBoundingClientRect().toJSON() ?? null,
        borderWidths: style
          ? [style.borderTopWidth, style.borderRightWidth, style.borderBottomWidth, style.borderLeftWidth]
          : null,
        borderStyles: style
          ? [style.borderTopStyle, style.borderRightStyle, style.borderBottomStyle, style.borderLeftStyle]
          : null,
        animations,
        // scoped CSS 会给 animationName 加 -hash 后缀；timing function 从 computed style 读（getTiming 对 CSS 动画恒为 linear）
        timingFunctions: Array.from(loader?.querySelectorAll('*') ?? [])
          .map((element) => getComputedStyle(element))
          .filter((style) => style.animationName !== 'none')
          .map((style) => ({
            name: style.animationName,
            timing: style.animationTimingFunction,
            duration: style.animationDuration,
          })),
      }
    })
    checkS(info.exists && info.count === 1, `s b 页面同时最多 1 个 scene loader（实际 ${info.count}）`)
    checkS(
      Boolean(info.windowRect && info.windowRect.width > 0 && info.windowRect.height > 0),
      's b scene loader 窗口可见（宽高 > 0）',
    )
    checkS(info.role === 'status' && Boolean(info.srText), `s b scene loader role=status + sr-only 文案（${info.srText}）`)
    checkS(
      (info.borderWidths ?? []).every((width) => width === '2px') &&
        (info.borderStyles ?? []).every((borderStyle) => borderStyle === 'solid'),
      `s b scene loader 2px 硬边窗口（border=${JSON.stringify(info.borderWidths)}）`,
    )
    const names = info.animations.map((animation) => animation.name)
    checkS(
      info.animations.length >= 3 &&
        names.some((name) => /^scene-swim-/.test(name)) &&
        names.some((name) => /^scene-bob-/.test(name)),
      `s b scene loader 动画数量/名称符合实现（${names.join(',')}）`,
    )
    checkS(
      info.animations.every((animation) => animation.duration >= 500 && animation.duration <= 5000),
      `s b scene loader 动画时长在 0.5–5s（${info.animations.map((animation) => animation.duration).join(',')}ms）`,
    )
    checkS(
      info.timingFunctions.some((entry) => /steps/.test(entry.timing)),
      `s b scene loader 使用 steps() 帧感（${info.timingFunctions.map((entry) => entry.timing).join(' | ')}）`,
    )
    await page.locator('.scene-loader').scrollIntoViewIfNeeded()
    await page.waitForTimeout(150)
    await shotS(page, 'scene-loader-room.png', false)
  }
  await page.unroute(reflectionsPattern).catch(() => undefined)
  await page.unroute(inventoryPattern).catch(() => undefined)

  // 2) reduced-motion：动画数 0、静态可见
  await page.emulateMedia({ reducedMotion: 'reduce' })
  await page.route(reflectionsPattern, slowRoute(4000))
  await page.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
  const reducedVisible = await page
    .waitForSelector('.scene-loader', { state: 'visible', timeout: 8000 })
    .then(() => true)
    .catch(() => false)
  checkS(reducedVisible, 's b reduced-motion 下 scene loader 仍静态可见')
  if (reducedVisible) {
    const reduced = await page.evaluate(() => {
      const loader = document.querySelector('.scene-loader')
      const windowEl = loader?.querySelector('.scene-loader__window')
      const style = windowEl ? getComputedStyle(windowEl) : null
      const animations = document.getAnimations().filter((animation) => {
        const target = animation.effect?.target
        return target instanceof Element && Boolean(loader?.contains(target))
      })
      const whale = loader?.querySelector('.scene-loader__whale')
      const whaleStyle = whale ? getComputedStyle(whale) : null
      return {
        animationCount: animations.length,
        windowRect: windowEl?.getBoundingClientRect().toJSON() ?? null,
        borderWidth: style?.borderTopWidth ?? null,
        whaleAnimationName: whaleStyle?.animationName ?? null,
      }
    })
    checkS(reduced.animationCount === 0, `s b reduced-motion 下 scene loader 动画数 = 0（实际 ${reduced.animationCount}）`)
    checkS(reduced.whaleAnimationName === 'none', `s b reduced-motion 下小鲸 animation=none（实际 ${reduced.whaleAnimationName}）`)
    checkS(
      Boolean(reduced.windowRect && reduced.windowRect.width > 0) && reduced.borderWidth === '2px',
      's b reduced-motion 下 scene loader 静态可见且保留 2px 边框',
    )
    await page.locator('.scene-loader').scrollIntoViewIfNeeded()
    await page.waitForTimeout(120)
    await shotS(page, 'scene-loader-reduced.png', false)
  }
  await page.unroute(reflectionsPattern).catch(() => undefined)
  await page.emulateMedia({ reducedMotion: 'no-preference' })
}

/** s c：/studio 调色板色块 PixelTooltip（独立 page，避免改脏状态触发路由守卫） */
async function runStudioTooltip(context) {
  const page = await context.newPage()
  page.setDefaultTimeout(25000)
  collect(page, 'studio-tooltip', false)
  try {
    await gotoAndSettle(page, '/studio')
    await page.waitForSelector('.studio-grid', { timeout: 25000 })
    const defineButton = page.getByRole('button', { name: /从调色板定义色槽/ })
    const canDefine = (await defineButton.count()) > 0
    if (canDefine) await defineButton.first().click()
    const slotsAppeared = await page
      .waitForSelector('.color-slots .color-slots__swatches button', { state: 'visible', timeout: 12000 })
      .then(() => true)
      .catch(() => false)
    checkS(slotsAppeared, 's c /studio 调色板色块（ColorSlotsEditor）出现')
    if (!slotsAppeared) return

    const swatch = page.locator('.color-slots .color-slots__swatches button').nth(1)
    await swatch.scrollIntoViewIfNeeded()
    await swatch.hover()
    const tooltipShown = await page
      .waitForSelector('[role="tooltip"]', { state: 'visible', timeout: 4000 })
      .then(() => true)
      .catch(() => false)
    checkS(tooltipShown, 's c /studio hover 色块显示 [role=tooltip]')
    const tooltipInfo = await page.evaluate(() => {
      const tooltip = document.querySelector('[role="tooltip"]')
      const rect = tooltip?.getBoundingClientRect() ?? null
      return {
        text: (tooltip?.textContent ?? '').replace(/\s+/g, ' ').trim(),
        pointerEvents: tooltip ? getComputedStyle(tooltip).pointerEvents : null,
        visible: Boolean(rect && rect.width > 0 && rect.height > 0),
      }
    })
    checkS(
      tooltipInfo.visible && tooltipInfo.text.length > 0 && tooltipInfo.text.includes('颜色槽'),
      `s c tooltip 文本非空且含色槽信息（${tooltipInfo.text}）`,
    )
    checkS(
      tooltipInfo.pointerEvents === 'none',
      `s c tooltip pointer-events=none，不遮挡色块点击（实际 ${tooltipInfo.pointerEvents}）`,
    )

    // tooltip 显示时点击另一个未选中色块，选择仍生效
    const unpressed = page.locator('.color-slots .color-slots__swatches button[aria-pressed="false"]').first()
    if ((await unpressed.count()) > 0) {
      const targetLabel = await unpressed.getAttribute('aria-label')
      await unpressed.hover()
      await unpressed.click()
      // 点击后列表重新渲染，按 aria-label 重新定位该色块再读 aria-pressed（避免读到下一个未选中色块）
      const pressedNow = await page.evaluate((label) => {
        const button = Array.from(document.querySelectorAll('.color-slots .color-slots__swatches button')).find(
          (candidate) => candidate.getAttribute('aria-label') === label,
        )
        return button?.getAttribute('aria-pressed') ?? null
      }, targetLabel)
      checkS(pressedNow === 'true', `s c tooltip 显示时点击色块仍选中（aria-pressed=${pressedNow}）`)
    } else {
      warn('s c 未找到未选中色块，跳过「点击仍生效」断言')
    }
    await shotS(page, 'studio-tooltip.png', false)

    // 键盘 focus 也显示
    await page.mouse.move(10, 10)
    await page.waitForTimeout(150)
    await page.locator('.color-slots .color-slots__swatches button').nth(2).focus()
    const focusTooltip = await page
      .waitForSelector('[role="tooltip"]', { state: 'visible', timeout: 4000 })
      .then(() => true)
      .catch(() => false)
    checkS(focusTooltip, 's c /studio 键盘 focus 色块也显示 tooltip')
  } finally {
    await page.close().catch(() => undefined)
  }
}

/** s d：/admin 举报行内 bevel 按钮（resolve 请求 mock，点击不改真实数据，保证幂等） */
async function runAdminBevel(context) {
  const { page, errors } = await newPage(context, 'admin-1440', false)
  try {
    let useFixtureList = false
    const fixtureReport = {
      id: 900001,
      targetType: 'POST',
      targetId: 1,
      reason: 'SPAM',
      detail: '验收 fixture（前端路由 mock，不写入数据库）',
      status: 'OPEN',
      reporterId: 1,
      reporterNickname: '验收 fixture',
      createdAt: '2026-11-07T00:00:00',
    }
    await page.route('**/api/admin/reports**', async (route) => {
      const url = route.request().url()
      if (url.includes('/resolve')) {
        // mock 掉写操作：不修改真实举报数据
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ code: 0, message: 'success', data: { id: 900001, status: 'REJECTED' } }),
        })
        return
      }
      if (useFixtureList && route.request().method() === 'GET') {
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            code: 0,
            message: 'success',
            data: { records: [fixtureReport], total: 1, page: 1, pageSize: 20 },
          }),
        })
        return
      }
      await route.continue()
    })

    await gotoAndSettle(page, '/admin')
    await page.waitForSelector('.admin-panel', { timeout: 25000 })
    await page
      .waitForSelector('.admin-panel .admin-list, .admin-panel .app-empty, .admin-panel [role="status"]', {
        timeout: 20000,
      })
      .catch(() => undefined)

    let bevelCount = await page.locator('.admin-panel .app-button--bevel').count()
    if (bevelCount === 0) {
      // 真实库没有待处理举报时，用 fixture 列表保证 bevel 行可验收
      useFixtureList = true
      await gotoAndSettle(page, '/admin')
      await page
        .waitForSelector('.admin-panel .app-button--bevel', { state: 'visible', timeout: 15000 })
        .catch(() => undefined)
      bevelCount = await page.locator('.admin-panel .app-button--bevel').count()
    }
    checkS(bevelCount > 0, `s d /admin 行内 .app-button--bevel 存在（${bevelCount} 个${useFixtureList ? '，fixture 数据' : ''}）`)
    if (bevelCount === 0) return

    const info = await page.locator('.admin-panel .app-button--bevel').first().evaluate((button) => {
      const style = getComputedStyle(button)
      const rect = button.getBoundingClientRect()
      return {
        text: button.textContent?.trim().slice(0, 20) ?? '',
        visible: rect.width > 0 && rect.height > 0,
        outlineStyle: style.outlineStyle,
        outlineWidth: style.outlineWidth,
        insetCount: (style.boxShadow.match(/inset/g) ?? []).length,
        boxShadow: style.boxShadow,
      }
    })
    checkS(info.visible, `s d bevel 按钮「${info.text}」可见`)
    checkS(info.outlineStyle === 'dotted' && info.outlineWidth === '1px', `s d bevel outline dotted/1px（${info.outlineStyle} ${info.outlineWidth}）`)
    checkS(info.insetCount >= 4, `s d bevel 含 4 层 inset box-shadow（实际 ${info.insetCount}）`)
    await shotS(page, 'admin-bevel.png', false)

    const errorsBefore = errors.length
    await page.locator('.admin-panel .app-button--bevel').first().click()
    await page.waitForTimeout(800)
    const afterClick = await page.evaluate(() => ({
      toast: document.body.innerText.includes('举报已驳回') || document.body.innerText.includes('已驳回'),
      stuck: Boolean(document.querySelector('.admin-panel .app-button--bevel[disabled]')),
    }))
    checkS(errors.length === errorsBefore, `s d bevel 点击后无新增 console/page 错误（新增 ${errors.length - errorsBefore}）`)
    checkS(afterClick.toast || !afterClick.stuck, `s d bevel 点击链路正常无卡死（toast=${afterClick.toast}, stuck=${afterClick.stuck}）`)
  } finally {
    await page.close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// d：AppLayout 流体导航滑块
// ---------------------------------------------------------------------------
async function runFluidNav(page) {
  const navScope = '.topnav'
  const exploreLink = page.locator('.topnav__link', { hasText: '探索' }).first()
  const petLink = page.locator('.topnav__link', { hasText: '宠物' }).first()

  const initial = await readFluid(page)
  check(initial.navExists && initial.fluidExists, 'd 桌面顶栏与 .topnav__fluid 存在')
  check(initial.navDisplay !== 'none', 'd 1440 桌面顶栏可见')

  // hover「探索」
  await exploreLink.hover()
  const exploreFollowed = await waitFluidFollow(page, '探索')
  const afterExplore = await readFluid(page)
  const exploreFollow = fluidFollow(afterExplore, '探索')
  check(
    afterExplore.fluidVisible && afterExplore.fluidOpacity === 1,
    `d hover「探索」fluid 滑块可见（visible=${afterExplore.fluidVisible}, opacity=${afterExplore.fluidOpacity}）`,
  )
  check(
    exploreFollowed && exploreFollow.ok,
    `d hover「探索」滑块 x/宽度跟随目标 ≤2px（Δx=${exploreFollow.deltaX}, Δw=${exploreFollow.deltaW}, 目标宽=${exploreFollow.targetWidth}）`,
  )
  await shot(page, 'nav-fluid-hover-explore.png', false)

  // hover「宠物」
  await petLink.hover()
  const petFollowed = await waitFluidFollow(page, '宠物')
  const afterPet = await readFluid(page)
  const petFollow = fluidFollow(afterPet, '宠物')
  check(
    petFollowed && afterPet.fluidVisible && petFollow.ok,
    `d hover「宠物」滑块跟随目标 ≤2px（visible=${afterPet.fluidVisible}, Δx=${petFollow.deltaX}, Δw=${petFollow.deltaW}）`,
  )

  // 离开导航区：淡出
  await page.mouse.move(720, 620)
  const hiddenAfterLeave = await waitFluidHidden(page)
  const afterLeave = await readFluid(page)
  check(
    hiddenAfterLeave && !afterLeave.fluidVisible && (afterLeave.fluidOpacity ?? 0) === 0,
    `d 指针离开导航区后滑块隐藏/淡出（visible=${afterLeave.fluidVisible}, opacity=${afterLeave.fluidOpacity}）`,
  )

  // 键盘 focus 跟随
  await exploreLink.focus()
  const focusFollowed = await waitFluidFollow(page, '探索')
  const afterFocus = await readFluid(page)
  const focusFollow = fluidFollow(afterFocus, '探索')
  check(
    focusFollowed && afterFocus.fluidVisible && focusFollow.ok,
    `d 键盘 focus「探索」滑块跟随 ≤2px（Δx=${focusFollow.deltaX}, Δw=${focusFollow.deltaW}）`,
  )
  await page.locator('.icon-button').first().focus()
  const hiddenAfterBlur = await waitFluidHidden(page)
  const afterBlur = await readFluid(page)
  check(
    hiddenAfterBlur && !afterBlur.fluidVisible && (afterBlur.fluidOpacity ?? 0) === 0,
    `d focus 移出导航区后滑块隐藏/淡出（visible=${afterBlur.fluidVisible}, opacity=${afterBlur.fluidOpacity}）`,
  )

  // ≤900px 隐藏
  await page.setViewportSize({ width: 880, height: 800 })
  let compactHidden = true
  try {
    await page.waitForFunction(
      () => {
        const nav = document.querySelector('.topnav')
        const fluid = document.querySelector('.topnav__fluid')
        return getComputedStyle(nav).display === 'none' && getComputedStyle(fluid).display === 'none'
      },
      undefined,
      { timeout: 3000 },
    )
  } catch {
    compactHidden = false
  }
  const compact = await readFluid(page)
  check(
    compactHidden && compact.navDisplay === 'none' && compact.fluidDisplay === 'none',
    `d ≤900px（880）时顶栏与 fluid 滑块隐藏（topnav=${compact.navDisplay}, fluid=${compact.fluidDisplay}）`,
  )
  await page.setViewportSize({ width: 1440, height: 1000 })
  await page.waitForTimeout(220)
  return navScope
}

// ---------------------------------------------------------------------------
// e：AppButton variant="bevel"
// ---------------------------------------------------------------------------
async function runBevelButton(page) {
  const bevelLocator = page.locator('button.app-button--bevel')
  const count = await bevelLocator.count()
  check(count > 0, `e /room 找到 variant="bevel" 按钮（${count} 个）`)
  if (count === 0) return

  const info = await bevelLocator.first().evaluate((button) => {
    const style = getComputedStyle(button)
    const rect = button.getBoundingClientRect()
    return {
      text: button.textContent?.trim().slice(0, 20) ?? '',
      visible: rect.width > 0 && rect.height > 0,
      outlineStyle: style.outlineStyle,
      outlineWidth: style.outlineWidth,
      outlineOffset: style.outlineOffset,
      boxShadow: style.boxShadow,
      backgroundColor: style.backgroundColor,
      insetCount: (style.boxShadow.match(/inset/g) ?? []).length,
    }
  })

  check(info.visible, `e bevel 按钮「${info.text}」可见`)
  check(info.outlineStyle === 'dotted', `e bevel 按钮 outline-style=dotted（实际 ${info.outlineStyle}）`)
  check(info.outlineWidth === '1px', `e bevel 按钮 outline-width=1px（实际 ${info.outlineWidth}）`)
  check(info.outlineOffset === '-4px', `e bevel 按钮 outline-offset=-4px（实际 ${info.outlineOffset}）`)
  check(
    info.insetCount >= 4,
    `e bevel 按钮含 4 层 inset box-shadow（实际 ${info.insetCount} 层）`,
  )
  check(
    info.backgroundColor !== 'rgba(0, 0, 0, 0)' && info.backgroundColor !== 'transparent',
    `e bevel 按钮使用 tokens 实色背景（实际 ${info.backgroundColor}）`,
  )
  const actions = page.locator('.room-head__actions')
  if (await actions.count()) await shotEl(actions.first(), 'bevel-room-actions.png')
  else await shot(page, 'bevel-room-actions.png', false)
}

// ---------------------------------------------------------------------------
// f（桌面）：PixelTooltip hover / focus / Esc
// ---------------------------------------------------------------------------
async function runTooltipDesktop(page) {
  const panel = page.locator('#room-inventory-panel')
  await panel.waitFor({ state: 'visible', timeout: 25000 })
  await page.waitForSelector('#room-inventory-panel .inventory__item', { timeout: 25000 })

  const item = panel.locator('.inventory__item').first()
  const itemName = ((await item.locator('.inventory__name').textContent()) ?? '').trim()
  check(Boolean(itemName), `f 库存格子存在（首个：${itemName || '未知'}）`)

  // hover 显示
  await item.hover()
  await page.waitForTimeout(300)
  const tooltipAfterHover = await page.evaluate(() => {
    const tooltips = Array.from(document.querySelectorAll('[role="tooltip"]'))
    const first = tooltips[0] ?? null
    const rect = first ? first.getBoundingClientRect() : null
    return {
      count: tooltips.length,
      text: (first?.textContent ?? '').replace(/\s+/g, ' ').trim(),
      visible: Boolean(rect && rect.width > 0 && rect.height > 0),
      describedBy: document
        .querySelector('#room-inventory-panel .pixel-tooltip .inventory__item')
        ?.getAttribute('aria-describedby') ?? '',
    }
  })
  check(tooltipAfterHover.count === 1 && tooltipAfterHover.visible, `f hover 库存格子显示 [role=tooltip]（count=${tooltipAfterHover.count}）`)
  check(tooltipAfterHover.text.includes(itemName), `f tooltip 文本包含组件名「${itemName}」（实际：${tooltipAfterHover.text}）`)
  check(/占地\s*\d+\s*×\s*\d+/.test(tooltipAfterHover.text), `f tooltip 文本包含占地尺寸（实际：${tooltipAfterHover.text}）`)
  check(tooltipAfterHover.text.includes('图层'), `f tooltip 文本包含图层信息（实际：${tooltipAfterHover.text}）`)
  check(Boolean(tooltipAfterHover.describedBy), `f 触发按钮带 aria-describedby（${tooltipAfterHover.describedBy || '缺失'}）`)
  await shot(page, 'tooltip-inventory-hover.png', false)

  // 移出消失
  await page.mouse.move(640, 620)
  await page.waitForTimeout(220)
  const afterLeave = await page.locator('[role="tooltip"]').count()
  check(afterLeave === 0, `f 移出库存格子后 tooltip 消失（剩余 ${afterLeave}）`)

  // 键盘 focus 显示
  await item.focus()
  await page.waitForTimeout(280)
  const afterFocus = await page.locator('[role="tooltip"]').count()
  check(afterFocus === 1, `f 键盘 focus 库存格子显示 tooltip（count=${afterFocus}）`)

  // Esc 关闭
  await page.keyboard.press('Escape')
  await page.waitForTimeout(200)
  const afterEsc = await page.locator('[role="tooltip"]').count()
  check(afterEsc === 0, `f Esc 后 tooltip 关闭（剩余 ${afterEsc}）`)
}

// ---------------------------------------------------------------------------
// g（桌面）：CRT 404
// ---------------------------------------------------------------------------
async function assertCrt404(page, label) {
  await gotoAndSettle(page, '/this-page-not-exist')
  await page.waitForSelector('.not-found__crt', { timeout: 25000 })
  const structure = await page.evaluate(() => {
    const query = (selector) => Boolean(document.querySelector(selector))
    return {
      crt: query('.not-found__crt'),
      antenna: query('.crt__antenna'),
      body: query('.crt__body'),
      display: query('.crt__display'),
      screen: query('.crt__screen'),
      scanlines: query('.crt__scanlines'),
      controls: query('.crt__controls'),
      stand: query('.crt__stand'),
      code: document.querySelector('.crt__code')?.textContent?.trim() ?? null,
      title: document.querySelector('.crt__title')?.textContent?.trim() ?? null,
      bodyText: document.body.innerText.replace(/\s+/g, ' ').slice(0, 400),
      actionText: Array.from(document.querySelectorAll('.crt__actions button')).map((button) =>
        button.textContent?.trim(),
      ),
    }
  })
  check(structure.crt, `${label} CRT 电视外层 .not-found__crt 存在`)
  check(
    structure.antenna && structure.body && structure.display && structure.screen,
    `${label} CRT 结构完整（天线/机身/显示区/屏幕）`,
  )
  check(structure.scanlines, `${label} CRT 静态扫描线图层存在`)
  check(structure.controls && structure.stand, `${label} CRT 旋钮控制区/底座存在`)
  check(structure.code === '404', `${label} 屏幕显示 404 文案（实际 ${structure.code}）`)
  check(
    Boolean(structure.title && structure.title.includes('这间房不存在')),
    `${label} 404 标题「这间房不存在」存在（实际 ${structure.title}）`,
  )
  check(structure.actionText.length > 0, `${label} 返回按钮存在（${structure.actionText.join('/')}）`)
  await checkOverflow(page, `${label} 404 页`)
  await shot(page, `404-${label.includes('390') ? '390' : '1440'}.png`, false)
  return structure.actionText
}

async function click404Back(page, label) {
  const button = page.locator('.crt__actions button').first()
  const text = ((await button.textContent()) ?? '').trim()
  check(await button.isVisible(), `${label} 返回按钮可见可用（${text}）`)
  await button.click()
  await page.waitForURL('**/room', { timeout: 20000 }).catch(() => undefined)
  check(new URL(page.url()).pathname === '/room', `${label} 点击返回按钮后进入 /room（实际 ${new URL(page.url()).pathname}）`)
}

// ---------------------------------------------------------------------------
// 390×844：三视图 / tooltip / 404 无横向溢出
// ---------------------------------------------------------------------------
// ---------------------------------------------------------------------------
// S 项（390 移动端）：标签叠放触摸展开 + scene loader 无溢出
// ---------------------------------------------------------------------------
async function runMobileTagStack(page) {
  await gotoAndSettle(page, '/me')
  const appeared = await page
    .waitForSelector('.component-card .app-tag-stack', { timeout: 25000 })
    .then(() => true)
    .catch(() => false)
  checkS(appeared, 's a 390 /me 组件卡出现 AppTagStack 叠放')
  if (!appeared) return

  const stack = page.locator('.component-card .app-tag-stack').first()
  await stack.scrollIntoViewIfNeeded()
  await page.waitForTimeout(150)
  await checkOverflowS(page, 's a 390 /me 叠放态')
  await shotS(page, 'tagstack-390-collapsed.png', false)

  const toggle = page.locator('.component-card .app-tag-stack__toggle').first()
  await toggle.tap()
  const opened = await waitTagPanelOpen(page)
  checkS(opened, 's a 390 触摸 tap 开关展开标签')
  const state = await page.evaluate(() => {
    const toggleEl = document.querySelector('.component-card .app-tag-stack__toggle')
    const panel = document.querySelector('.app-tag-stack__panel--open')
    const rect = panel?.getBoundingClientRect() ?? null
    return {
      expanded: toggleEl?.getAttribute('aria-expanded') ?? null,
      rect: rect ? { left: rect.left, right: rect.right, top: rect.top, bottom: rect.bottom } : null,
      viewport: { width: window.innerWidth, height: window.innerHeight },
      label: panel?.querySelectorAll('.app-tag-stack__tag').length ?? 0,
    }
  })
  checkS(state.expanded === 'true', `s a 390 tap 后 aria-expanded=true（实际 ${state.expanded}）`)
  checkS(
    Boolean(
      state.rect &&
        state.rect.left >= -1 &&
        state.rect.right <= state.viewport.width + 1 &&
        state.rect.top >= -1 &&
        state.rect.bottom <= state.viewport.height + 1,
    ),
    `s a 390 展开浮层夹在视口内（${JSON.stringify(state.rect)}）`,
  )
  checkS(state.label >= 2, `s a 390 展开浮层显示 ≥2 个标签（${state.label}）`)
  await checkOverflowS(page, 's a 390 /me 展开态')
  await shotS(page, 'tagstack-390-expanded.png', false)

  // 点外部收起
  await dispatchTouchPointer(page, '.page-head__title', 'pointerdown')
  await page.waitForTimeout(220)
  const collapsedAfter = await page.evaluate(
    () => document.querySelector('.component-card .app-tag-stack__toggle')?.getAttribute('aria-expanded') ?? null,
  )
  checkS(collapsedAfter === 'false', `s a 390 点外部后标签收起（aria-expanded=${collapsedAfter}）`)
}

async function runMobileSceneLoader(page) {
  const reflectionsPattern = '**/api/pet/reflections**'
  await page.route(reflectionsPattern, async (route) => {
    await new Promise((resolve) => setTimeout(resolve, 4000))
    try {
      await route.continue()
    } catch {
      /* route 已失效（导航/unroute）时忽略 */
    }
  })
  await page.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
  const appeared = await page
    .waitForSelector('.scene-loader', { state: 'visible', timeout: 8000 })
    .then(() => true)
    .catch(() => false)
  checkS(appeared, 's b 390 /room 延迟接口后出现 .scene-loader')
  if (appeared) {
    const info = await page.evaluate(() => {
      const loader = document.querySelector('.scene-loader')
      const windowEl = loader?.querySelector('.scene-loader__window')
      const rect = windowEl?.getBoundingClientRect() ?? null
      return {
        role: loader?.getAttribute('role') ?? null,
        width: rect?.width ?? 0,
        borderWidth: windowEl ? getComputedStyle(windowEl).borderTopWidth : null,
      }
    })
    checkS(info.role === 'status' && info.width > 0, `s b 390 scene loader 可见（宽 ${info.width}px）`)
    checkS(info.borderWidth === '2px', `s b 390 scene loader 保持 2px 边框（实际 ${info.borderWidth}）`)
    await page.locator('.scene-loader').scrollIntoViewIfNeeded()
    await page.waitForTimeout(120)
    await checkOverflowS(page, 's b 390 /room scene loader')
    await shotS(page, 'scene-loader-390.png', false)
  }
  await page.unroute(reflectionsPattern).catch(() => undefined)
}

async function runMobile(context) {
  const { page } = await newPage(context, 'mobile-390', false)
  try {
    // /explore 三视图 + 溢出
    await gotoAndSettle(page, '/explore')
    await page.waitForSelector('.explore__viewbar .view-switch', { timeout: 25000 })
    await page.waitForSelector('.feed-grid [data-flip-key]', { timeout: 25000 })
    for (const view of [
      { label: '列表', value: 'list' },
      { label: '叠放', value: 'pack' },
      { label: '卡片', value: 'card' },
    ]) {
      const clicked = await clickSwitch(page, '.explore__viewbar', view.label)
      check(clicked, `h 390 /explore 点击「${view.label}」视图按钮`)
      await page.waitForTimeout(150)
      const gridClass = await page.evaluate(
        () => document.querySelector('.feed-grid')?.className ?? null,
      )
      check(
        Boolean(gridClass && gridClass.includes(`feed-grid--${view.value}`)),
        `h 390 /explore「${view.label}」视图 class 正确（实际 ${gridClass ?? '缺失'}）`,
      )
      await checkOverflow(page, `h 390 /explore「${view.label}」视图`)
    }
    await page.locator('.explore__viewbar').scrollIntoViewIfNeeded()
    await page.waitForTimeout(120)
    await shot(page, 'explore-views-390.png', false)

    // S a：/me 标签叠放触摸展开 + 390 无溢出
    await runMobileTagStack(page)
    // S b：390 scene loader（延迟 reflections 接口）
    await runMobileSceneLoader(page)

    // /room 库存 tooltip（触摸端 = 长按 420ms 显示；快速 tap 不显示浮层、仍执行原业务）
    await gotoAndSettle(page, '/room')
    const inventoryTrigger = page.locator('.room-head__inventory').first()
    if (await inventoryTrigger.isVisible().catch(() => false)) await inventoryTrigger.click()
    else
      await page.evaluate(() => {
        document.querySelector('.room-head__inventory')?.click()
      })
    await page.waitForSelector('.app-drawer .inventory__item', { state: 'visible', timeout: 25000 })
    check((await page.locator('.app-drawer').count()) === 1, 'f 390 /room 库存抽屉已打开')
    const item = page.locator('.app-drawer .inventory__item').first()
    const itemName = ((await item.locator('.inventory__name').textContent()) ?? '').trim()
    check(Boolean(itemName), `f 390 库存格子存在（首个：${itemName || '未知'}）`)

    // 1) 合成长按：pointerdown(touch) → 等 560ms（阈值 420ms）→ 断言浮层出现
    const touchDownSent = await dispatchTouchPointer(page, '.app-drawer .inventory__item', 'pointerdown')
    check(touchDownSent, 'f 390 合成触摸 pointerdown 成功')
    await page.waitForTimeout(560)
    const longPress = await page.evaluate(() => {
      const tooltips = Array.from(document.querySelectorAll('[role="tooltip"]'))
      const first = tooltips[0] ?? null
      const rect = first ? first.getBoundingClientRect() : null
      return {
        count: tooltips.length,
        text: (first?.textContent ?? '').replace(/\s+/g, ' ').trim(),
        visible: Boolean(rect && rect.width > 0 && rect.height > 0),
      }
    })
    check(
      longPress.count === 1 && longPress.visible,
      `f 390 长按 420ms 库存格子显示 tooltip（count=${longPress.count}）`,
    )
    check(
      longPress.text.includes(itemName),
      `f 390 长按 tooltip 文本包含组件名「${itemName}」（实际：${longPress.text}）`,
    )
    check(
      /占地\s*\d+\s*×\s*\d+/.test(longPress.text) && longPress.text.includes('图层'),
      `f 390 长按 tooltip 含占地/图层信息（实际：${longPress.text}）`,
    )
    await checkOverflow(page, 'h 390 /room 库存 tooltip 长按打开时')
    await shot(page, 'tooltip-mobile-longpress.png', false)

    // 2) 点外部关闭（合成长按后 pointerup 只清定时器，浮层保留到点外部）
    await dispatchTouchPointer(page, '.app-drawer .inventory__item', 'pointerup')
    await page.waitForTimeout(120)
    const outsideSent = await dispatchTouchPointer(page, '.app-drawer .inventory__title', 'pointerdown')
    check(outsideSent, 'f 390 合成外部 pointerdown 成功')
    await page.waitForTimeout(220)
    const afterOutsideTap = await page.locator('[role="tooltip"]').count()
    check(afterOutsideTap === 0, `f 390 点按外部后 tooltip 关闭（剩余 ${afterOutsideTap}）`)

    // 3) 快速 tap：不出现浮层，且原业务 click 仍执行（放入房间/进入编辑）、抽屉不卡死
    await item.tap()
    await page.waitForTimeout(500)
    const quickTap = {
      tooltips: await page.locator('[role="tooltip"]').count(),
      editModeEntered: await page.evaluate(() =>
        (document.querySelector('.room-head__actions')?.textContent ?? '').includes('预览房间'),
      ),
    }
    check(quickTap.tooltips === 0, `f 390 快速 tap 不显示 tooltip（剩余 ${quickTap.tooltips}）`)
    check(quickTap.editModeEntered, 'f 390 快速 tap 仍执行原业务 click（已进入编辑模式）')
    let drawerDetached = await page
      .waitForSelector('.app-drawer', { state: 'detached', timeout: 6000 })
      .then(() => true)
      .catch(() => false)
    if (!drawerDetached) {
      // 不同环境业务时序可能未收起抽屉：手动关闭，确保不阻塞后续步骤
      await page.locator('.app-drawer__close').first().click({ timeout: 5000 }).catch(() => undefined)
      drawerDetached = await page
        .waitForSelector('.app-drawer', { state: 'detached', timeout: 6000 })
        .then(() => true)
        .catch(() => false)
    }
    check(drawerDetached, 'f 390 快速 tap 后抽屉未卡死（业务 click 后正常收起/可关闭）')

    // /404 移动端
    const actionTexts = await assertCrt404(page, '390')
    check(actionTexts.length > 0, 'h 390 /404 返回按钮存在')
    await click404Back(page, '390')
  } finally {
    await page.context().close().catch(() => undefined)
  }
}

// ---------------------------------------------------------------------------
// 运行 & 汇总
// ---------------------------------------------------------------------------
console.log(`P1 CHECK @ ${BASE}`)
try {
  browser = await chromium.launch()

  // a + b + c + d + e + f + g（桌面 1440）
  await runGuestHealth()

  const desktop = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  const { page } = await newPage(desktop, 'desktop-1440', false)
  try {
    await loginContext(desktop)
    await runExploreViews(page)
    await runExploreTagStack(page) // S a：/explore PostCard 标签叠放（mock 非 ACTIVE 帖子）
    await runProfileViews(page)
    await runProfileTagStack(page) // S a：/me 组件卡标签叠放
    await runPetTagStackSpotCheck(page) // S a：/pet 记忆标签抽查
    await gotoAndSettle(page, '/room')
    await page.waitForSelector('.room-head', { timeout: 25000 })
    await page.waitForSelector('#room-inventory-panel .inventory__item', { timeout: 25000 })
    await runFluidNav(page)
    await runBevelButton(page)
    await runTooltipDesktop(page)
    await runSceneLoader(page) // S b：PixelSceneLoader + 默认 AppSpinner
    await runStudioTooltip(desktop) // S c：Studio 调色板 tooltip（独立 page）
    await assertCrt404(page, '1440')
    await click404Back(page, '1440')
  } finally {
    await desktop.close().catch(() => undefined)
  }

  // S d：Admin 行内 bevel（admin/admin123；resolve 请求 mock，不改真实数据）
  const adminContext = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
  try {
    await loginAs(adminContext, 'admin', 'admin123')
    await runAdminBevel(adminContext)
  } finally {
    await adminContext.close().catch(() => undefined)
  }

  // g + f + h（390 移动端）
  const mobile = await browser.newContext({
    viewport: { width: 390, height: 844 },
    isMobile: true,
    hasTouch: true,
  })
  await loginContext(mobile)
  await runMobile(mobile)
} catch (error) {
  const message = `脚本异常: ${short(error)}`
  failures.push(message)
  console.log('FAIL', message)
  console.error(error)
} finally {
  await browser?.close().catch(() => undefined)
}

const passed = checks.filter((item) => item.ok).length
const sPassed = sChecks.filter((item) => item.ok).length
console.log('')
console.log('===== 汇总 =====')
console.log(`检查项: ${checks.length}（PASS ${passed} / FAIL ${checks.length - passed}）`)
console.log(`失败: ${failures.length}`)
for (const failure of failures) console.log(' -', failure)
console.log(`警告: ${warnings.length}`)
for (const warning of warnings) console.log(' -', warning)
console.log(`P1 截图目录: ${OUT}`)
console.log(`S 截图目录: ${OUT_S}`)
console.log(`P1 CHECK: ${passed} passed, ${failures.length} failed`)
console.log(`S CHECK: ${sPassed} passed, ${sChecks.length - sPassed} failed`)
process.exit(failures.length === 0 ? 0 : 1)
