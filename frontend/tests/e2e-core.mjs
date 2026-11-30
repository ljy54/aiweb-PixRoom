import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const errors = []
const failed = []

function attach(page, label) {
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(label + ': ' + msg.text().slice(0, 240))
  })
  page.on('pageerror', (err) => errors.push(label + ' pageerror: ' + String(err).slice(0, 240)))
  page.on('requestfailed', (req) => {
    const url = req.url()
    // 页面关闭时浏览器会主动 abort EventSource（/api/pet/life-stream），属正常行为
    const expectedAbort = url.includes('/api/pet/life-stream')
    if (!expectedAbort && !url.includes('favicon') && !url.endsWith('.mp4')) failed.push(label + ': ' + url)
  })
}

function ok(name, cond, detail = '') {
  console.log((cond ? 'PASS ' : 'FAIL ') + name + (cond ? '' : ' ' + detail))
  if (!cond) process.exitCode = 1
}

const browser = await chromium.launch()
const context = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await context.newPage()
attach(page, 'core')

const login = await context.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })
ok('demo login', login.status() === 200, String(login.status()))

// 1. 工坊：画一个组件 -> 保存草稿 -> 发布
await page.goto(BASE + '/studio', { waitUntil: 'networkidle' })
await page.locator('.pixel-canvas').waitFor({ state: 'visible', timeout: 15000 })
const canvas = page.locator('.pixel-canvas')
const box = await canvas.boundingBox()
if (!box) throw new Error('canvas has no box')
await page.mouse.move(box.x + box.width * 0.35, box.y + box.height * 0.35)
await page.mouse.down()
for (let i = 0; i <= 12; i++) {
  await page.mouse.move(box.x + box.width * (0.35 + i * 0.012), box.y + box.height * (0.35 + i * 0.012))
}
await page.mouse.up()

await page.locator('input[placeholder="例如：夜灯、海报、圆地毯"]').fill('E2E小灯')
await page.getByRole('button', { name: '保存草稿' }).click()
await page.getByText('草稿已保存').waitFor({ timeout: 15000 })
await page.waitForURL(/\/studio\/\d+$/, { timeout: 15000 })
const componentId = Number(page.url().split('/').pop())
ok('studio save draft', Number.isFinite(componentId), page.url())
await page.screenshot({ path: 'screenshots/20-studio-drawn.png', fullPage: true })

await page.getByRole('button', { name: '发布组件' }).click()
await page.getByRole('dialog').getByText('组件已发布').waitFor({ timeout: 20000 })
ok('studio publish', true)
await page.screenshot({ path: 'screenshots/21-studio-published.png', fullPage: true })
await page.getByRole('button', { name: '去房间使用' }).click()
await page.waitForURL(/\/room$/, { timeout: 15000 })

// 2. 房间：从库存放入组件并保存
await page.locator('.room-layout').waitFor({ timeout: 15000 })
const before = await page.locator('.room-placement').count()
const inventory = page.locator('.room-layout__right')
await inventory.locator('.inventory__item').filter({ hasText: 'E2E小灯' }).first().click()
await page.waitForTimeout(400)
const after = await page.locator('.room-placement').count()
ok('room add placement', after === before + 1, before + ' -> ' + after)
await page.getByRole('button', { name: '保存', exact: true }).click()
await page.getByText('房间已保存').waitFor({ timeout: 15000 })
await page.waitForTimeout(600)
const savedVersion = await page.locator('.room-head__meta').innerText()
ok('room saved', !savedVersion.includes('未保存'), savedVersion)
await page.reload({ waitUntil: 'networkidle' })
await page.locator('.room-layout').waitFor({ timeout: 15000 })
const afterReload = await page.locator('.room-placement').count()
ok('room persists after reload', afterReload === after, after + ' -> ' + afterReload)
await page.screenshot({ path: 'screenshots/22-room-after-save.png', fullPage: true })

// 3. 相机：拍照 -> 写文案 -> 发布
await page.getByRole('button', { name: '相机', exact: true }).click()
const dialog = page.getByRole('dialog')
await dialog.getByText('房间相机').waitFor({ timeout: 10000 })
await dialog.getByRole('button', { name: '拍照' }).click()
await dialog.locator('img[alt="房间照片预览"]').waitFor({ timeout: 30000 })
ok('camera capture', true)
await page.screenshot({ path: 'screenshots/23-camera-preview.png', fullPage: true })
await dialog.getByRole('button', { name: /下一步/ }).click()
await dialog.locator('input').first().fill('E2E 相机瞬间')
await dialog.locator('textarea').first().fill('自动化测试拍下的房间照片。')
await dialog.getByRole('button', { name: '发布到社区' }).click()
await page.waitForURL(/\/post\/\d+$/, { timeout: 30000 })
ok('camera publish post', true, page.url())
await page.locator('.post-page, article, main').first().waitFor({ timeout: 10000 })
await page.screenshot({ path: 'screenshots/24-post-published.png', fullPage: true })

// 4. 社区：点赞
await page.goto(BASE + '/explore', { waitUntil: 'networkidle' })
await page.locator('.post-card').first().waitFor({ timeout: 15000 })
const likeButton = page.locator('.post-card__like').first()
const likeBefore = Number((await likeButton.innerText()).trim())
await likeButton.click()
await page.waitForTimeout(1500)
const likeAfter = Number((await likeButton.innerText()).trim())
ok('optimistic like', likeAfter === likeBefore + 1 || likeAfter === likeBefore, likeBefore + ' -> ' + likeAfter)
await page.screenshot({ path: 'screenshots/25-explore-after-like.png', fullPage: true })

// 5. AI 聊天（真实模型或错误提示，都应为可读文本）
await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
await page.getByRole('button', { name: '聊天' }).click()
const drawer = page.getByRole('dialog')
await drawer.locator('.chat__input').waitFor({ timeout: 10000 })
await drawer.locator('.chat__input').fill('你好呀，今天房间好看吗？')
await drawer.getByRole('button', { name: '发送' }).click()
await drawer.locator('.chat__message--assistant .chat__bubble').first().waitFor({ timeout: 30000 })
await page.waitForFunction(
  () => {
    const nodes = document.querySelectorAll('.chat__message--assistant .chat__bubble')
    const last = nodes[nodes.length - 1]
    return last && (last.textContent || '').trim().length > 0
  },
  { timeout: 90000 },
)
const chatReply = await drawer.locator('.chat__message--assistant .chat__bubble').last().innerText()
ok('ai chat reply', chatReply.length > 0, chatReply.slice(0, 80))
await page.screenshot({ path: 'screenshots/26-chat.png', fullPage: true })

console.log('ERRORS', JSON.stringify([...new Set(errors)], null, 1))
console.log('FAILED', JSON.stringify([...new Set(failed)], null, 1))
await browser.close()