import type { Graphics } from 'pixi.js'
import { floorStyleMeta, wallStyleMeta } from '@/lib/roomStyles'

/** 颜色明暗微调：delta 为 -1..1 的比例（允许跨通道简单截断）。 */
export function shade(color: string, delta: number): number {
  const hex = color.replace('#', '')
  const clamp = (value: number) => Math.max(0, Math.min(255, Math.round(value)))
  const r = clamp(parseInt(hex.slice(0, 2), 16) * (1 + delta))
  const g = clamp(parseInt(hex.slice(2, 4), 16) * (1 + delta))
  const b = clamp(parseInt(hex.slice(4, 6), 16) * (1 + delta))
  return (r << 16) | (g << 8) | b
}

/** 简单的确定分布，不依赖 Math.random（截图可复现）。 */
function scattered(index: number, width: number, height: number, seed: number): [number, number] {
  const x = (index * 73 + seed * 37) % Math.max(1, width)
  const y = (index * 131 + seed * 17) % Math.max(1, height)
  return [x, y]
}

/** 墙面底纹：对应 legacy CSS 的 dots/stripes/leaves/stars。 */
export function drawWallPattern(
  graphics: Graphics,
  styleId: string,
  width: number,
  height: number,
): void {
  const meta = wallStyleMeta(styleId)
  const light = shade(meta.color, 0.28)
  const lighter = shade(meta.color, 0.5)
  graphics.rect(0, 0, width, height).fill(meta.color)

  if (meta.pattern === 'dots') {
    for (let y = 12; y < height; y += 24) {
      for (let x = 12; x < width; x += 24) {
        graphics.rect(x, y, 1, 1).fill({ color: light, alpha: 0.5 })
      }
    }
  } else if (meta.pattern === 'stripes') {
    for (let x = 0; x < width; x += 26) {
      graphics.rect(x, 0, 6, height).fill({ color: light, alpha: 0.12 })
    }
  } else if (meta.pattern === 'leaves') {
    for (let i = 0; i < 26; i++) {
      const [x, y] = scattered(i, width, height - 2, 3)
      graphics.rect(x, y, 2, 2).fill({ color: light, alpha: 0.35 })
      graphics.rect(x + 1, y + 2, 1, 1).fill({ color: lighter, alpha: 0.4 })
    }
  } else if (meta.pattern === 'stars') {
    for (let i = 0; i < 42; i++) {
      const [x, y] = scattered(i, width, height - 2, 7)
      const bright = i % 7 === 0
      graphics
        .rect(x, y, bright ? 2 : 1, bright ? 2 : 1)
        .fill({ color: bright ? 0xf2c14e : 0xf4f1e8, alpha: bright ? 0.5 : 0.42 })
    }
  }
}

/** 地面底纹：对应 legacy CSS 的 planks/tiles/carpet/grass。 */
export function drawFloorPattern(
  graphics: Graphics,
  styleId: string,
  top: number,
  width: number,
  height: number,
): void {
  const meta = floorStyleMeta(styleId)
  const dark = shade(meta.color, -0.25)
  const light = shade(meta.color, 0.14)
  graphics.rect(0, top, width, height).fill(meta.color)

  if (meta.pattern === 'planks') {
    for (let y = top + 11; y < top + height; y += 22) {
      graphics.rect(0, y, width, 1).fill({ color: dark, alpha: 0.55 })
    }
    for (let row = 0; row * 22 + top < top + height; row++) {
      const offset = row % 2 === 0 ? 0 : 38
      for (let x = offset; x < width; x += 78) {
        graphics.rect(x, top + row * 22, 1, 22).fill({ color: dark, alpha: 0.45 })
        graphics.rect(x + 3, top + row * 22 + 3, 16, 1).fill({ color: light, alpha: 0.3 })
      }
    }
  } else if (meta.pattern === 'tiles') {
    for (let y = top; y < top + height; y += 32) {
      graphics.rect(0, y, width, 1).fill({ color: light, alpha: 0.22 })
    }
    for (let x = 0; x < width; x += 32) {
      graphics.rect(x, top, 1, height).fill({ color: light, alpha: 0.22 })
    }
  } else if (meta.pattern === 'carpet') {
    for (let y = top + 6; y < top + height; y += 10) {
      for (let x = 6; x < width; x += 10) {
        graphics.rect(x, y, 1, 1).fill({ color: light, alpha: 0.18 })
      }
    }
  } else if (meta.pattern === 'grass') {
    for (let i = 0; i < 220; i++) {
      const [x, y] = scattered(i, width, height - 1, 5)
      graphics.rect(x, top + y, 1, 1).fill({ color: light, alpha: 0.25 })
      if (i % 3 === 0) graphics.rect(x + 1, top + y + 1, 1, 1).fill({ color: 0x8fd3c7, alpha: 0.16 })
    }
  }

  // 踢脚线
  graphics.rect(0, top - 3, width, 3).fill(shade('#6a4d38', -0.2))
  graphics.rect(0, top - 3, width, 1).fill({ color: shade('#6a4d38', 0.2), alpha: 0.8 })
}
