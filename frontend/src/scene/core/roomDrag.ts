/** 拖拽所需的舞台几何：网格尺寸 + 舞台像素尺寸。 */
export interface DragGeometry {
  gridW: number
  gridH: number
  rectW: number
  rectH: number
}

/**
 * 拖拽位移（像素）→ 新网格坐标，与 legacy `RoomStage.vue` 完全一致：
 * 按格子宽高取整、旋转时 footprint 宽高交换、四边 clamp 在房间内。
 */
export function dragMove(
  start: { x: number; y: number },
  deltaPx: { dx: number; dy: number },
  geo: DragGeometry,
  footprint: { w: number; h: number },
  rotated: boolean,
): { x: number; y: number } {
  const cellW = geo.rectW / geo.gridW
  const cellH = geo.rectH / geo.gridH
  const dx = Math.round(deltaPx.dx / cellW)
  const dy = Math.round(deltaPx.dy / cellH)
  const w = rotated ? footprint.h : footprint.w
  const h = rotated ? footprint.w : footprint.h
  const x = Math.max(0, Math.min(geo.gridW - w, start.x + dx))
  const y = Math.max(0, Math.min(geo.gridH - h, start.y + dy))
  return { x, y }
}

/**
 * 舞台相对坐标（0..1）→ 地板格子；出界返回 null。
 * 与 legacy 一致用 floor，避免边界正好落在房间外。
 */
export function floorCellFromPoint(
  fx: number,
  fy: number,
  gridW: number,
  gridH: number,
): { x: number; y: number } | null {
  const x = Math.floor(fx * gridW)
  const y = Math.floor(fy * gridH)
  if (x < 0 || y < 0 || x >= gridW || y >= gridH) return null
  return { x, y }
}

/** 摆放物的舞台百分比几何（与 legacy `RoomStage` 的 left/top/width/height 一致）。 */
export function placementPercent(
  x: number,
  y: number,
  w: number,
  h: number,
  gridW: number,
  gridH: number,
): { left: number; top: number; width: number; height: number } {
  return {
    left: (x / gridW) * 100,
    top: (y / gridH) * 100,
    width: (w / gridW) * 100,
    height: (h / gridH) * 100,
  }
}
