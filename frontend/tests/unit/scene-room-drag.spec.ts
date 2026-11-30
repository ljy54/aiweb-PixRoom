import { describe, expect, it } from 'vitest'
import { dragMove, floorCellFromPoint, placementPercent } from '@/scene/core/roomDrag'

const geo = { gridW: 20, gridH: 14, rectW: 1000, rectH: 700 }

describe('room drag', () => {
  it('像素位移按格子取整', () => {
    expect(dragMove({ x: 5, y: 5 }, { dx: 99, dy: 49 }, geo, { w: 2, h: 1 }, false)).toEqual({ x: 7, y: 6 })
  })
  it('旋转时 footprint 交换并 clamp', () => {
    expect(dragMove({ x: 18, y: 12 }, { dx: 500, dy: 500 }, geo, { w: 2, h: 1 }, true)).toEqual({ x: 19, y: 12 })
    expect(dragMove({ x: 1, y: 1 }, { dx: -500, dy: -500 }, geo, { w: 2, h: 1 }, false)).toEqual({ x: 0, y: 0 })
  })
  it('相对坐标转格子，越界返回 null', () => {
    expect(floorCellFromPoint(0.5, 0.5, 20, 14)).toEqual({ x: 10, y: 7 })
    expect(floorCellFromPoint(1, 0, 20, 14)).toBeNull()
    expect(floorCellFromPoint(-0.1, 0.5, 20, 14)).toBeNull()
  })
  it('百分比几何与 legacy 一致', () => {
    expect(placementPercent(3, 9, 2, 1, 20, 14)).toEqual({ left: 15, top: 64.28571428571429, width: 10, height: 7.142857142857142 })
  })
})
