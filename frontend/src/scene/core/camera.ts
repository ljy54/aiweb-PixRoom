/** 相机：zoom 为整数倍，x/y 是虚拟像素坐标下可见区域左上角。 */
export interface CameraState {
  zoom: number
  x: number
  y: number
}

const MIN_ZOOM = 1
const MAX_ZOOM = 4

function clamp(value: number, min: number, max: number): number {
  return Math.min(Math.max(value, min), max)
}

/**
 * 可见区域大于场景时居中（x/y 可为负），小于场景时限制在场景边界内。
 * 两种轴分别计算。
 */
function axisClamp(offset: number, sceneSize: number, visibleSize: number): number {
  if (visibleSize >= sceneSize) return (sceneSize - visibleSize) / 2
  return clamp(offset, 0, sceneSize - visibleSize)
}

/** 让整个场景以最大整数倍完整放进视口，并居中。 */
export function fitCamera(
  sceneW: number,
  sceneH: number,
  viewW: number,
  viewH: number,
  maxZoom = MAX_ZOOM,
): CameraState {
  const fit = Math.min(viewW / sceneW, viewH / sceneH)
  const zoom = clamp(Math.floor(fit), MIN_ZOOM, Math.max(MIN_ZOOM, maxZoom))
  return {
    zoom,
    x: (sceneW - viewW / zoom) / 2,
    y: (sceneH - viewH / zoom) / 2,
  }
}

/** 把相机钳制在场景边界内；可见区域大于场景时居中。 */
export function clampCamera(
  camera: CameraState,
  sceneW: number,
  sceneH: number,
  viewW: number,
  viewH: number,
): CameraState {
  const zoom = clamp(Math.round(camera.zoom), MIN_ZOOM, MAX_ZOOM)
  return {
    zoom,
    x: axisClamp(camera.x, sceneW, viewW / zoom),
    y: axisClamp(camera.y, sceneH, viewH / zoom),
  }
}

/** 视口像素坐标 → 虚拟像素坐标。 */
export function screenToVirtual(
  camera: CameraState,
  _viewW: number,
  _viewH: number,
  px: number,
  py: number,
): { x: number; y: number } {
  return { x: camera.x + px / camera.zoom, y: camera.y + py / camera.zoom }
}

/** 以屏幕点 (px, py) 为锚点做整数倍缩放，锚点下的虚拟内容保持不动。 */
export function zoomAt(
  camera: CameraState,
  sceneW: number,
  sceneH: number,
  viewW: number,
  viewH: number,
  px: number,
  py: number,
  delta: number,
): CameraState {
  const before = screenToVirtual(camera, viewW, viewH, px, py)
  const zoom = clamp(Math.round(camera.zoom) + delta, MIN_ZOOM, MAX_ZOOM)
  const next: CameraState = {
    zoom,
    x: before.x - px / zoom,
    y: before.y - py / zoom,
  }
  return clampCamera(next, sceneW, sceneH, viewW, viewH)
}

// ---------------------------------------------------------------- 视口相机
// M1c 小屋相机：视口是场景内一块固定大小的可见窗口（layers.json.camera），
// zoom 是整数渲染放大档；屏幕像素位移按 zoom 换算回场景像素。

/** 小屋相机的取景规格：viewport 是可见窗口（场景像素），scene 是全场景尺寸。 */
export interface CameraViewport {
  viewportWidth: number
  viewportHeight: number
  sceneWidth: number
  sceneHeight: number
  /** 允许的整数缩放档（升序）。默认 [2,3,4]。 */
  zooms?: readonly number[]
  defaultZoom?: number
  defaultX?: number
  defaultY?: number
}

const VIEWPORT_ZOOMS: readonly number[] = [2, 3, 4]

function zoomSteps(spec: CameraViewport): number[] {
  const list = (spec.zooms ?? VIEWPORT_ZOOMS).filter((zoom) => Number.isFinite(zoom) && zoom > 0)
  if (list.length === 0) return [1]
  return [...new Set(list)].sort((a, b) => a - b)
}

/** 把任意 zoom 吸附到最近的允许档位。 */
function nearestZoom(zoom: number, steps: number[]): number {
  let best = steps[0]!
  let bestDistance = Number.POSITIVE_INFINITY
  for (const step of steps) {
    const distance = Math.abs(step - zoom)
    if (distance < bestDistance) {
      bestDistance = distance
      best = step
    }
  }
  return best
}

function clampOffset(value: number, sceneSize: number, viewSize: number): number {
  const max = Math.max(0, sceneSize - viewSize)
  if (!Number.isFinite(value)) return 0
  return clamp(value, 0, max)
}

/** 相机初始位置与缩放档：默认取景居中（layers.json camera.default / defaultScale）。 */
export function viewportCameraDefaults(spec: CameraViewport): CameraState {
  const steps = zoomSteps(spec)
  const fallbackZoom = steps[Math.floor(steps.length / 2)]!
  return {
    zoom: nearestZoom(spec.defaultZoom ?? fallbackZoom, steps),
    x: clampOffset(
      spec.defaultX ?? (spec.sceneWidth - spec.viewportWidth) / 2,
      spec.sceneWidth,
      spec.viewportWidth,
    ),
    y: clampOffset(
      spec.defaultY ?? (spec.sceneHeight - spec.viewportHeight) / 2,
      spec.sceneHeight,
      spec.viewportHeight,
    ),
  }
}

/** 钳制相机：平移在 [0, scene - viewport] 内，缩放吸附到允许的整数档。 */
export function clampViewportCamera(camera: CameraState, spec: CameraViewport): CameraState {
  return {
    zoom: nearestZoom(camera.zoom, zoomSteps(spec)),
    x: clampOffset(camera.x, spec.sceneWidth, spec.viewportWidth),
    y: clampOffset(camera.y, spec.sceneHeight, spec.viewportHeight),
  }
}

/** 屏幕像素位移 -> 相机平移（内容跟随指针：向左拖视野右移），再钳制边界。 */
export function panViewportCamera(
  camera: CameraState,
  spec: CameraViewport,
  dxPx: number,
  dyPx: number,
): CameraState {
  const next: CameraState = {
    zoom: camera.zoom,
    x: camera.x - dxPx / camera.zoom,
    y: camera.y - dyPx / camera.zoom,
  }
  return clampViewportCamera(next, spec)
}

/** 以屏幕锚点（默认视口中心）缩放一档，锚点下的场景坐标保持不动。 */
export function zoomViewportCamera(
  camera: CameraState,
  spec: CameraViewport,
  delta: number,
  anchorX = spec.viewportWidth / 2,
  anchorY = spec.viewportHeight / 2,
): CameraState {
  const steps = zoomSteps(spec)
  const current = nearestZoom(camera.zoom, steps)
  const index = steps.indexOf(current)
  const direction = delta === 0 ? 0 : delta > 0 ? 1 : -1
  const nextIndex = Math.min(steps.length - 1, Math.max(0, index + direction))
  const zoom = steps[nextIndex]!
  const before = { x: camera.x + anchorX / current, y: camera.y + anchorY / current }
  return clampViewportCamera(
    { zoom, x: before.x - anchorX / zoom, y: before.y - anchorY / zoom },
    spec,
  )
}

/** canvas 渲染尺寸：视口像素 × 整数缩放。 */
export function cameraCanvasSize(
  camera: CameraState,
  spec: CameraViewport,
): { width: number; height: number } {
  const zoom = Math.max(1, Math.round(camera.zoom))
  return {
    width: Math.round(spec.viewportWidth * zoom),
    height: Math.round(spec.viewportHeight * zoom),
  }
}
