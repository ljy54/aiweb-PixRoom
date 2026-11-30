import type { PixelData } from '@/types/api'
import { DEFAULT_PALETTE } from '@/lib/pixel'

const WHALE_ROWS = [
  '................',
  '................',
  '..kk............',
  '.kbbk...........',
  '.kbbbk..........',
  '.kbbbbk.........',
  '.kbbbbbk....kk..',
  '.kbwbbbk..kbbk..',
  '.kbbbbbbbk.kbbk.',
  '.kbbbbbbbbkbbk..',
  '..kbbbbbbbbbbk..',
  '...kbbbbbbbbk...',
  '....kkbbbbkk....',
  '......kkkk......',
  '.......ww.......',
  '................',
]

const CHAR_INDEX: Record<string, number> = {
  '.': 0,
  k: 1,
  w: 2,
  l: 3,
  m: 5,
  b: 6,
}

/** /sprites/pet-whale.png 加载失败时的像素占位鲸鱼。 */
export function petSpritePixel(): PixelData {
  const width = WHALE_ROWS[0]?.length ?? 16
  const data: number[] = []
  for (const row of WHALE_ROWS) {
    for (let x = 0; x < width; x++) {
      data.push(CHAR_INDEX[row[x] ?? '.'] ?? 0)
    }
  }
  return { width, height: WHALE_ROWS.length, palette: [...DEFAULT_PALETTE], data }
}
