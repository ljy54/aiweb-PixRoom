export interface RoomStyleMeta {
  id: string
  name: string
  color: string
  pattern: string
}

export const WALL_STYLES: RoomStyleMeta[] = [
  { id: 'night', name: '深夜蓝', color: '#232c3d', pattern: 'dots' },
  { id: 'dawn', name: '暮色粉', color: '#3a3040', pattern: 'stripes' },
  { id: 'garden', name: '林间绿', color: '#24382f', pattern: 'leaves' },
  { id: 'star', name: '星空黑', color: '#1b2130', pattern: 'stars' },
]

export const FLOOR_STYLES: RoomStyleMeta[] = [
  { id: 'wood', name: '暖木地板', color: '#4a382c', pattern: 'planks' },
  { id: 'tile', name: '灰蓝瓷砖', color: '#39404e', pattern: 'tiles' },
  { id: 'carpet', name: '莓色地毯', color: '#423540', pattern: 'carpet' },
  { id: 'grass', name: '苔藓草地', color: '#2f3b2c', pattern: 'grass' },
]

export function wallStyleMeta(id: string): RoomStyleMeta {
  return WALL_STYLES.find((item) => item.id === id) ?? WALL_STYLES[0]!
}

export function floorStyleMeta(id: string): RoomStyleMeta {
  return FLOOR_STYLES.find((item) => item.id === id) ?? FLOOR_STYLES[0]!
}

export const CATEGORY_LABELS: Record<string, string> = {
  FURNITURE: '家具',
  WALL: '墙饰',
  FLOOR: '地面',
  TOY: '玩具',
}

export const CATEGORY_EMOJI: Record<string, string> = {
  FURNITURE: '🪑',
  WALL: '🖼️',
  FLOOR: '🧶',
  TOY: '🧸',
}

export const LAYER_LABELS: Record<number, string> = {
  0: '背景',
  1: '地面',
  2: '墙面',
  3: '家具',
}

export const REPORT_REASONS = [
  { id: 'SPAM', label: '垃圾广告' },
  { id: 'ABUSE', label: '辱骂或攻击' },
  { id: 'COPYRIGHT', label: '侵权内容' },
  { id: 'OTHER', label: '其他问题' },
]
