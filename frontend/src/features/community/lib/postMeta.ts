import type { PixelData } from '@/types/api'
import type { PostType } from '@/types/community'
import { DEFAULT_PALETTE } from '@/lib/pixel'

export const POST_TYPE_LABELS: Record<PostType, string> = {
  ROOM: '房间',
  COMPONENT: '组件',
  MOMENT: '瞬间',
}

const CHAR_INDEX: Record<string, number> = {
  '.': 0,
  k: 1,
  w: 2,
  l: 3,
  c: 4,
  m: 5,
  b: 6,
  s: 7,
}

const ROOM_ROWS = [
  '................',
  '................',
  '.......kk.......',
  '......kllk......',
  '.....kllllk.....',
  '....kllllllk....',
  '...kllllllllk...',
  '..kllllllllllk..',
  '.kkkkkkkkkkkkkk.',
  '.kwwwwwwwwwwwwk.',
  '.kwwwwkkkkwwwwk.',
  '.kwwwwkllkwwwwk.',
  '.kwwwwkllkwwwwk.',
  '.kwwwwkkkkwwwwk.',
  '.kwwwwwwwwwwwwk.',
  '.kkkkkkkkkkkkkk.',
]

const COMPONENT_ROWS = [
  '................',
  '................',
  '.......k........',
  '......kllk......',
  '......kllk......',
  '.....kllllk.....',
  '..kkkkllllllkk..',
  '.kllllllllllllk.',
  '..kkkkllllllkk..',
  '.....kllllk.....',
  '......kllk......',
  '......kllk......',
  '.......k........',
  '................',
  '................',
  '................',
]

const MOMENT_ROWS = [
  '................',
  '................',
  '................',
  '....kkk..kkk....',
  '...klllklllk....',
  '..kllllllllllk..',
  '.kkkkkkkkkkkkkk.',
  '.kwwwwwwwwwwwwk.',
  '.kwkkwwwwwwkkwk.',
  '.kwkkwwmmwwkkwk.',
  '.kwwwwwmmwwwwwk.',
  '.kwkkwwwwwwkkwk.',
  '.kwkkwwwwwwkkwk.',
  '.kwwwwwwwwwwwwk.',
  '.kkkkkkkkkkkkkk.',
  '................',
]

function patternToPixel(rows: string[]): PixelData {
  const width = rows[0]?.length ?? 16
  const height = rows.length
  const data: number[] = []
  for (let y = 0; y < height; y++) {
    const row = rows[y] ?? ''
    for (let x = 0; x < width; x++) {
      data.push(CHAR_INDEX[row[x] ?? '.'] ?? 0)
    }
  }
  return { width, height, palette: [...DEFAULT_PALETTE], data }
}

/** 帖子无封面图时的像素占位图：按类型区分，不伪造接口数据。 */
export function postTypePixel(type: PostType): PixelData {
  if (type === 'COMPONENT') return patternToPixel(COMPONENT_ROWS)
  if (type === 'MOMENT') return patternToPixel(MOMENT_ROWS)
  return patternToPixel(ROOM_ROWS)
}
