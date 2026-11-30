import { chromium } from 'playwright'
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await ctx.newPage()
await ctx.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })
await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
await page.getByRole('button', { name: '聊天' }).click()
const drawer = page.getByRole('dialog')
await drawer.locator('.chat__input').waitFor()
await drawer.locator('.chat__input').fill('今天有点累，陪我待一会儿')
await drawer.getByRole('button', { name: '发送' }).click()
// 等发送按钮恢复可用，说明流式结束（成功或失败）
await drawer.getByRole('button', { name: '发送' }).waitFor({ state: 'visible' })
await page.waitForFunction(() => {
  const btns = [...document.querySelectorAll('.chat__form .app-button')]
  return btns.length === 0 || !btns[0].hasAttribute('disabled')
}, { timeout: 120000 }).catch(() => {})
await page.waitForTimeout(1500)
const last = await drawer.locator('.chat__message--assistant .chat__bubble').last().innerText()
const status = await drawer.locator('.chat__status').innerText()
const err = await drawer.locator('.chat__error').count()
console.log('AI_STATUS', status.replace(/\n/g, ' | '))
console.log('AI_REPLY', last.slice(0, 300).replace(/\n/g, ' / '))
console.log('ERROR_BOX', err)
await page.screenshot({ path: 'screenshots/50-ai-chat-final.png', fullPage: true })
await browser.close()
