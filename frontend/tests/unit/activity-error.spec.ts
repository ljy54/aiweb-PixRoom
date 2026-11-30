import { describe, expect, it } from 'vitest'
import {
  activityErrorCode,
  activityErrorFrom,
  activityErrorMessage,
  isActivityQuotaCode,
} from '@/features/room/activityError'
import { ApiError } from '@/api/http'

describe('activityError 共同活动错误码文案', () => {
  it.each([
    [40901, '这次活动已经结束或不在了，可以重新开始。'],
    [40902, '她正在和你进行另一次共同活动，先结束那次吧。'],
    [40903, '她还在回应上一次，稍等一下再试。'],
    [42200, '文件格式不正确，请换一个文件再试。'],
    [42201, '小鲸没能生成合适的内容，可以再试一次。'],
    [42202, '书籍解析失败，请另存为 UTF-8 后重新上传。'],
    [42401, '小鲸现在看不清，暂时没能理解图片。'],
    [42402, '语音服务暂时不可用，文字会继续显示。'],
    [42403, '语音朗读暂时不可用，文字会继续显示。'],
    [40801, '这次等得有点久，可以再试一次。'],
    [42901, '今天的额度已经用完了，明天再来找她吧。'],
    [42902, '这个活动的反应次数已经用完，可以先休息一下。'],
  ])('错误码 %i 映射到固定文案', (code, expected) => {
    expect(activityErrorMessage(code, '后端文案')).toBe(expected)
  })

  it('40904 保留后端更具体的白天观星说明', () => {
    expect(activityErrorMessage(40904, '夜幕降下后才能一起看星星')).toBe('夜幕降下后才能一起看星星')
    expect(activityErrorMessage(40904)).toContain('现在还不能进行这个活动')
  })

  it('未知错误码回退后端文案，再回退默认文案', () => {
    expect(activityErrorMessage(500, '服务器开小差了')).toBe('服务器开小差了')
    expect(activityErrorMessage(500, '')).toBe('操作失败，请稍后再试')
    expect(activityErrorMessage(null, '  ')).toBe('操作失败，请稍后再试')
  })

  it('42901/42902 标记为不可重试', () => {
    expect(isActivityQuotaCode(42901)).toBe(true)
    expect(isActivityQuotaCode(42902)).toBe(true)
    expect(isActivityQuotaCode(40903)).toBe(false)
    expect(isActivityQuotaCode(null)).toBe(false)
  })

  it('从 ApiError / 普通 Error 提取文案与错误码', () => {
    const api = new ApiError(409, 40902, '后端原文')
    expect(activityErrorCode(api)).toBe(40902)
    expect(activityErrorFrom(api)).toBe('她正在和你进行另一次共同活动，先结束那次吧。')
    expect(activityErrorCode(new Error('network'))).toBeNull()
    expect(activityErrorFrom(new Error('网络断了'))).toBe('网络断了')
    expect(activityErrorFrom('oops')).toBe('操作失败，请稍后再试')
  })
})
