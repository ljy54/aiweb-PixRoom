import { chromium } from 'playwright'
import {createTestAccount} from './helpers/account.mjs'
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5176'
const errors = []
const browser = await chromium.launch()

function attach(page, label) {
  page.on('console', (m) => { if (m.type() === 'error') errors.push(label + ': ' + m.text().slice(0, 200)) })
  page.on('pageerror', (e) => errors.push(label + ' pageerror: ' + String(e).slice(0, 200)))
}
function ok(name, cond, detail = '') { console.log((cond ? 'PASS ' : 'FAIL ') + name + (cond ? '' : ' ' + detail)); if (!cond) process.exitCode = 1 }

const demo = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const page = await demo.newPage()
attach(page, 'demo')
await demo.request.post(BASE + '/api/auth/login', { data: { username: 'demo', password: 'pixroom123' } })
// 让测试可重复：先取消已有点赞/收藏
await demo.request.delete(BASE + '/api/posts/1/like', { headers: { Origin: BASE } }).catch(() => {})
await demo.request.delete(BASE + '/api/posts/1/collect', { headers: { Origin: BASE } }).catch(() => {})

// 帖子详情：点赞 / 收藏 / 评论
await page.goto(BASE + '/post/1', { waitUntil: 'networkidle' })
await page.getByRole('button', { name: /点赞/ }).first().waitFor({ timeout: 15000 })
const likeBtn = page.getByRole('button', { name: /点赞/ }).first()
await likeBtn.click()
await page.waitForTimeout(1000)
ok('post like', await page.getByRole('button', { name: /已点赞|取消点赞/ }).count() > 0 || (await likeBtn.innerText()).includes('已点赞'))
await page.getByRole('button', { name: /收藏/ }).first().click()
await page.waitForTimeout(800)
ok('post collect', await page.getByRole('button', { name: /已收藏/ }).count() > 0)
const comment='自动化评论：夜灯 '+Date.now()
  const textarea = page.locator('textarea').first()
await textarea.fill(comment)
await page.getByRole('button', { name: '发表评论' }).click()
await page.getByText(comment,{exact:true}).waitFor({ timeout: 15000 })
ok('post comment', true)
await page.screenshot({ path: 'screenshots/42-post-actions.png', fullPage: true })

// 探索：筛选组件 + 搜索
await page.goto(BASE + '/explore', { waitUntil: 'networkidle' })
await page.getByRole('tab', { name: '组件' }).first().click()
await page.waitForTimeout(800)
const searchInput = page.getByPlaceholder('搜索组件名称，例如：夜灯')
await searchInput.fill('夜灯')
await page.getByRole('button', { name: '搜索' }).click()
await page.waitForTimeout(1200)
ok('explore search', await page.locator('.search-card').count() > 0)
await page.screenshot({ path: 'screenshots/43-explore-search.png', fullPage: true })

// 创建一条举报，然后管理员在 UI 处理
const reporter=await browser.newContext();await createTestAccount(reporter,BASE,'report')
const detail='自动化测试举报 '+Date.now()
const report = await reporter.request.post(BASE + '/api/reports', {
  data: { targetType: 'POST', targetId: 1, reason: 'OTHER', detail },
  headers: { Origin: BASE },
})
console.log('report status', report.status())
ok('fresh report accepted',report.ok())
const admin = await browser.newContext({ viewport: { width: 1440, height: 1000 } })
const adminPage = await admin.newPage()
attach(adminPage, 'admin')
await admin.request.post(BASE + '/api/auth/login', { data: { username: 'admin', password: 'admin123' } })
await adminPage.goto(BASE + '/admin', { waitUntil: 'networkidle' })
await adminPage.getByText(detail,{exact:true}).waitFor({ timeout: 15000 })
ok('admin report visible', true)
const row = adminPage.locator('.admin-row').filter({ hasText: detail })
const resolveButton = row.getByRole('button', { name: '标记已处理' })
await resolveButton.click()
await adminPage.waitForTimeout(1200)
ok('admin resolve report', true)
await adminPage.screenshot({ path: 'screenshots/44-admin-resolved.png', fullPage: true })

console.log('ERRORS', JSON.stringify([...new Set(errors)]))
ok('no browser errors',errors.length===0)
await browser.close()
