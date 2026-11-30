/**
 * 默认渲染器为 Pixi；`?renderer=legacy` 或 `VITE_SCENE_RENDERER=legacy` 回退 legacy，
 * `?renderer=pixi` 强制 pixi。非法 query 值回退 env，env 未配置时默认 pixi（M1c 起）。
 */
export function isPixiScene(search = '', envFlag?: string): boolean {
  const mode = new URLSearchParams(search).get('renderer')
  if (mode === 'legacy') return false
  if (mode === 'pixi') return true
  return envFlag !== 'legacy'
}

export function currentPixiScene(): boolean {
  if (typeof window === 'undefined') return false
  return isPixiScene(window.location.search, import.meta.env.VITE_SCENE_RENDERER)
}
