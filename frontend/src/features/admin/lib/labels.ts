export type TagTone = 'default' | 'lamp' | 'mint' | 'coral' | 'blue' | 'danger'

export const POST_TYPE_LABELS: Record<string, string> = {
  ROOM: '房间',
  COMPONENT: '组件',
  MOMENT: '瞬间',
}

export const POST_STATUS_LABELS: Record<string, string> = {
  ACTIVE: '正常',
  HIDDEN: '已隐藏',
  REMOVED: '已删除',
}

export const COMPONENT_STATUS_LABELS: Record<string, string> = {
  DRAFT: '草稿',
  ACTIVE: '已发布',
  HIDDEN: '已隐藏',
}

export const REPORT_STATUS_LABELS: Record<string, string> = {
  OPEN: '待处理',
  RESOLVED: '已处理',
  REJECTED: '已驳回',
}

export const REPORT_REASON_LABELS: Record<string, string> = {
  SPAM: '垃圾广告',
  ABUSE: '辱骂或攻击',
  COPYRIGHT: '侵权内容',
  OTHER: '其他问题',
}

export const TARGET_TYPE_LABELS: Record<string, string> = {
  POST: '帖子',
  COMPONENT: '组件',
  USER: '用户',
}

export function statusTone(status: string): TagTone {
  if (status === 'OPEN') return 'lamp'
  if (status === 'DRAFT') return 'blue'
  if (status === 'ACTIVE') return 'mint'
  if (status === 'RESOLVED') return 'mint'
  if (status === 'HIDDEN') return 'danger'
  if (status === 'REMOVED') return 'danger'
  if (status === 'REJECTED') return 'coral'
  return 'default'
}