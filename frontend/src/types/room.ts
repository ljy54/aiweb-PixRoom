import type { PixelComponent } from './component'

export interface Placement {
  id: number
  componentId: number
  x: number
  y: number
  layer: number
  rotation: number
  zIndex: number
  paletteOverride?: Record<string,string>
}

export interface Room {
  id: number
  name: string
  width: number
  height: number
  wallStyle: string
  floorStyle: string
  version: number
  visibility: 'PRIVATE' | 'PUBLIC'
  sourceRoomId: number | null
  sourceUserId: number | null
  sourceAuthorNickname: string | null
  ownerId: number
  ownerNickname: string
  placements: Placement[]
  components: PixelComponent[]
  updatedAt: string
}

export interface PlacementDraft {
  key: string
  componentId: number
  x: number
  y: number
  layer: number
  rotation: number
  zIndex: number
  paletteOverride?: Record<string,string>
}

export interface RoomUpdateRequest {
  name?: string
  wallStyle?: string
  floorStyle?: string
}
