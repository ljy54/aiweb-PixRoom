/**
 * placement 的 zIndex 计算，沿用 legacy `RoomStage.vue` 公式：
 * `100 + layer * 100 + y * 2 + (zIndex % 2)`。
 */
export function placementZIndex(layer: number, y: number, zIndex: number): number {
  return 100 + layer * 100 + y * 2 + (zIndex % 2)
}
