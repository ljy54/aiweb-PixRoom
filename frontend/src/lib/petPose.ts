/** 房间宠物的展示状态与姿态，供 RoomStage / PetActor / usePetLife 共用。 */
export type PetState = 'SLEEP' | 'IDLE' | 'WALK' | 'LOOK' | 'TALK'
export type PetFacing = 'left' | 'right' | 'up' | 'down'
export type PetBubbleTone = 'default' | 'lamp'

export const PET_STATE_LABELS: Record<PetState, string> = {
  SLEEP: '睡觉',
  IDLE: '发呆',
  WALK: '散步',
  LOOK: '张望',
  TALK: '说话',
}

export const PET_FACING_LABELS: Record<PetFacing, string> = {
  left: '朝左',
  right: '朝右',
  up: '朝上',
  down: '朝下',
}

export interface PetPose {
  form?: import('@/scene/core/petAtlas').PetForm
  clip?: string | null
  performing?: boolean
  musicEnergy?: number
  /** 网格列，可为小数；以格子中心/底部换算成舞台百分比。 */
  x: number
  /** 网格行，脚底所在格。 */
  y: number
  facing: PetFacing
  state: PetState
  bubble: string | null
  /** 气泡语气：lamp 用于夜间彩蛋，金色描边更醒目。 */
  bubbleTone?: PetBubbleTone
}
