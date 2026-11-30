import type { ComponentPart } from '@/scene/core/parts'
import type { Author, PixelData } from './api'

export type ComponentCategory = 'FURNITURE' | 'WALL' | 'FLOOR' | 'TOY'
export type ComponentStatus = 'DRAFT' | 'ACTIVE' | 'HIDDEN'

export interface PixelComponent {
  isTemplate?: boolean
  colorSlots?: import('@/features/studio/colorSlots').ColorSlots | null
  basePixel?: PixelData
  parts?: ComponentPart[]
  interactions?: {type:string;partKey:string|null;anchorDx:number;anchorDy:number}[]
  id: number
  name: string
  category: ComponentCategory
  width: number
  height: number
  pixel: PixelData
  author: Author
  anchorX: number
  anchorY: number
  footprintW: number
  footprintH: number
  layer: number
  tags: string[]
  visibility: 'PRIVATE' | 'PUBLIC'
  status: ComponentStatus
  usageCount: number
  remixOf: number | null
  createdAt: string
}

export interface ComponentSaveRequest {
  isTemplate?: boolean
  colorSlots?: import('@/features/studio/colorSlots').ColorSlots | null
  parts?: ComponentPart[]
  name: string
  category: ComponentCategory
  width: number
  height: number
  palette: string[]
  data: number[]
  anchorX: number
  anchorY: number
  footprintW: number
  footprintH: number
  layer: number
  tags: string[]
  visibility: 'PRIVATE' | 'PUBLIC'
}
