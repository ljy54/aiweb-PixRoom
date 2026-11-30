import { chromium } from 'playwright'

const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const errors = []
const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 1100 } })
const page = await ctx.newPage()
page.on('console', (m) => { if (m.type() === 'error') errors.push(m.text().slice(0, 200)) })
page.on('pageerror', (e) => errors.push('pageerror: ' + String(e).slice(0, 200)))
const ok = (name, cond, detail = '') => { console.log((cond ? 'PASS ' : 'FAIL ') + name + (cond ? '' : ' ' + detail)); if (!cond) process.exitCode = 1 }

await ctx.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })

// 1) 相机发布一个瞬间，供日记引用
await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
await page.locator('.room-layout').waitFor()
ok('room diary section visible', await page.locator('.diary').count() > 0)
await page.getByRole('button', { name: '相机', exact: true }).click()
const camera = page.getByRole('dialog')
await camera.getByText('房间相机').waitFor()
await camera.getByRole('button', { name: '拍照' }).click()
await camera.locator('img[alt="房间照片预览"]').waitFor({ timeout: 30000 })
await camera.getByRole('button', { name: /下一步/ }).click()
await camera.locator('input').first().fill('日记测试瞬间')
await camera.locator('textarea').first().fill('用于养宠日记测试的房间照片。')
await camera.getByRole('button', { name: '发布到社区' }).click()
await page.waitForURL(/\/post\/\d+$/, { timeout: 30000 })
const postId = Number(page.url().split('/').pop())
ok('moment published for diary', Number.isFinite(postId), page.url())

// 2) 养宠日记：放入瞬间
await page.goto(BASE + '/room', { waitUntil: 'networkidle' })
await page.locator('.diary').waitFor()
await page.locator('.diary').getByRole('button', { name: '写日记' }).click()
const diaryDialog = page.getByRole('dialog')
await diaryDialog.getByText('写一篇养宠日记').waitFor()
await diaryDialog.locator('.diary-form input[placeholder*="窗边的角落"]').fill('窗边的午后')
await diaryDialog.locator('.diary-form textarea').first().fill('今天把窗边的角落重新布置了一下，小鲸很喜欢。')
await diaryDialog.getByRole('tab', { name: '放入我的瞬间' }).click()
await diaryDialog.locator('.diary-form__moment').first().waitFor({ timeout: 15000 })
await diaryDialog.locator('.diary-form__moment').first().click()
await diaryDialog.getByRole('button', { name: '保存日记' }).click()
await page.getByText('日记已保存').first().waitFor({ timeout: 15000 })
await page.waitForTimeout(800)
const diaryCards = page.locator('.diary-card')
ok('diary created', await diaryCards.count() >= 1)
const firstCardText = await diaryCards.first().innerText()
ok('diary shows moment link', firstCardText.includes('来自瞬间') || firstCardText.includes('窗边的午后'), firstCardText.slice(0, 120))
ok('diary shows photo', await diaryCards.first().locator('img').count() > 0)
await page.screenshot({ path: 'screenshots/60-room-diary.png', fullPage: true })

// 3) 养宠日记：上传照片
await page.locator('.diary').getByRole('button', { name: '写日记' }).click()
await page.getByRole('dialog').getByText('写一篇养宠日记').waitFor()
await page.getByRole('dialog').locator('.diary-form textarea').first().fill('今天喂了小鲸最喜欢的零食。')
await page.getByRole('dialog').getByRole('tab', { name: '上传照片' }).click()
await page.getByRole('dialog').locator('input[type=file]').setInputFiles('tests/fixtures/diary-test.png')
await page.getByRole('dialog').locator('.diary-form__photo-img').waitFor({ timeout: 15000 })
await page.getByRole('dialog').getByRole('button', { name: '保存日记' }).click()
await page.getByText('日记已保存').first().waitFor({ timeout: 15000 })
await page.waitForTimeout(600)
ok('diary with upload created', await page.locator('.diary-card').count() >= 2)

// 4) AI 设置：保存用户 Key -> 掩码 -> 状态来源 -> 清除
await page.getByRole('button', { name: '聊天' }).click()
const chat = page.getByRole('dialog')
await chat.locator('.chat__input').waitFor()
await chat.getByRole('button', { name: '模型设置' }).click()
const aiDialog = page.getByRole('dialog').filter({ hasText: 'AI 接入设置' })
await aiDialog.getByText('AI 接入设置').waitFor()
await aiDialog.locator('select').first().selectOption('CUSTOM')
await aiDialog.getByPlaceholder('https://open.bigmodel.cn/api/paas').fill('https://example.com')
await aiDialog.getByPlaceholder('/v4/chat/completions').fill('/v1/chat/completions')
await aiDialog.getByPlaceholder('glm-4.7-flash').fill('test-model')
// 已保存过 Key 时占位符会变成「留空则保持已保存的 Key」，两种状态都允许
const aiKeyInput = aiDialog.locator(
  'input[placeholder="粘贴你的 API Key"], input[placeholder="留空则保持已保存的 Key"]',
)
await aiKeyInput.fill('sk-test-12345678')
await aiDialog.getByRole('button', { name: '保存配置' }).click()
await aiDialog.getByText('正在使用我的模型').waitFor({ timeout: 15000 })
const aiText = await aiDialog.innerText()
ok('ai key masked', aiText.includes('****5678') && !aiText.includes('sk-test-12345678'), aiText.slice(0, 240))
const statusRes = await ctx.request.get(BASE + '/api/ai/status')
const statusJson = await statusRes.json()
ok('ai status source USER', statusJson.data.source === 'USER', JSON.stringify(statusJson.data))
await page.screenshot({ path: 'screenshots/61-ai-setting.png', fullPage: true })
await aiDialog.getByRole('button', { name: '清除我的 Key' }).click()
await page.waitForTimeout(1000)
const cleared = await ctx.request.get(BASE + '/api/ai/status')
const clearedJson = await cleared.json()
ok('ai key cleared', clearedJson.data.source !== 'USER', JSON.stringify(clearedJson.data))
await page.keyboard.press('Escape')
await page.keyboard.press('Escape')

// 5) 宠物页：日记 + 模型设置入口
await page.goto(BASE + '/pet', { waitUntil: 'networkidle' })
await page.locator('.pet-diary').waitFor()
ok('pet page diary', await page.locator('.pet-diary .diary-card').count() >= 2)
ok('pet page ai setting button', await page.getByRole('button', { name: '模型设置' }).count() > 0)
await page.screenshot({ path: 'screenshots/62-pet-diary.png', fullPage: true })

console.log('ERRORS', JSON.stringify([...new Set(errors)]))
await browser.close()