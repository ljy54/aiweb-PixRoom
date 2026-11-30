/**
 * 动效原语统一出口。
 * 这里同时给模板里的全局指令 v-reveal 补类型（main.ts 中 app.directive('reveal', vReveal)）。
 */
import { vReveal } from './reveal'

export { prefersReducedMotion, onReducedMotionChange } from './reduced'
export { markMotionSettled, resetMotionSettled, whenMotionSettled } from './settle'
export { vReveal, revealNow } from './reveal'
export type { RevealOptions, RevealValue } from './reveal'
export { useFlipMorph } from './flip'
export type { FlipMorphController, FlipMorphOptions } from './flip'

declare module 'vue' {
  interface GlobalDirectives {
    vReveal: typeof vReveal
  }
}
