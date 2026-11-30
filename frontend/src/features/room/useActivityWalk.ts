import { onBeforeUnmount, shallowRef } from 'vue'
import type { PetFacing, PetPose } from '@/lib/petPose'
import type { Cell } from '@/types/world'
import { facingToward, WALK_STEP_MS } from './usePetLife'

export function useActivityWalk() {
  const pose = shallowRef<PetPose | null>(null)
  let timer: number | undefined

  function clear() {
    window.clearInterval(timer)
    pose.value = null
  }

  function approach(initial: PetPose, path: readonly Cell[], facing = initial.facing, stepMs = WALK_STEP_MS) {
    clear()
    const rest = (at: Cell, direction: PetFacing) => {
      pose.value = { ...initial, ...at, state: 'IDLE', facing: direction }
    }
    if (!path.length || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      rest(path.at(-1) ?? initial, facing)
      return
    }
    rest(initial, initial.facing)
    let index = 0
    timer = window.setInterval(() => {
      const previous = pose.value!
      const step = path[index++]
      if (step) pose.value = { ...previous, ...step, state: 'WALK', facing: facingToward(previous, step) }
      else {
        rest(previous, facing)
        window.clearInterval(timer)
      }
    }, stepMs)
  }

  onBeforeUnmount(clear)
  return { pose, approach, clear }
}
