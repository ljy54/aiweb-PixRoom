import { ApiError } from '@/api/http'

type ActivityCode = 40901 | 40902 | 40903 | 40904 | 40801 | 42200 | 42201 | 42202 | 42401 | 42402 | 42403 | 42901 | 42902

const MESSAGES: Record<ActivityCode, string> = {
  40901: '这次活动已经结束或不在了，可以重新开始。',
  40902: '她正在和你进行另一次共同活动，先结束那次吧。',
  40903: '她还在回应上一次，稍等一下再试。',
  40904: '现在还不能进行这个活动，换个时间再试试。',
  40801: '这次等得有点久，可以再试一次。',
  42200: '文件格式不正确，请换一个文件再试。',
  42201: '小鲸没能生成合适的内容，可以再试一次。',
  42202: '书籍解析失败，请另存为 UTF-8 后重新上传。',
  42401: '小鲸现在看不清，暂时没能理解图片。',
  42402: '语音服务暂时不可用，文字会继续显示。',
  42403: '语音朗读暂时不可用，文字会继续显示。',
  42901: '今天的额度已经用完了，明天再来找她吧。',
  42902: '这个活动的反应次数已经用完，可以先休息一下。',
}

/**
 * 共同活动统一错误文案：优先使用固定、可操作的说明；
 * 40904（例如白天观星）保留后端更具体的上下文，例如“夜幕降下后才能一起看星星”。
 */
export function activityErrorMessage(code: number | null | undefined, message?: string | null): string {
  const text = message?.trim()
  if (code !== null && code !== undefined && code in MESSAGES) {
    if (code === 40904 && text) return text
    return MESSAGES[code as ActivityCode]
  }
  return text || '操作失败，请稍后再试'
}

/** 42901/42902 表示后端不会因为重试而成功，界面不再展示“再试一次”。 */
export function isActivityQuotaCode(code: number | null | undefined): boolean {
  return code === 42901 || code === 42902
}

export function activityErrorCode(error: unknown): number | null {
  if (error instanceof ApiError) return error.code
  return null
}

export function activityErrorFrom(error: unknown): string {
  if (error instanceof ApiError) return activityErrorMessage(error.code, error.message)
  if (error instanceof Error) return error.message || '操作失败，请稍后再试'
  return '操作失败，请稍后再试'
}
