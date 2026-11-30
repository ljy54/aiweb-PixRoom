import { get, post, put } from './http'
import type { Room, RoomUpdateRequest } from '@/types/room'

export interface SaveLayoutPayload {
  version: number
  placements: Array<{
    componentId: number
    x: number
    y: number
    layer: number
    rotation: number
    zIndex: number
    paletteOverride?: Record<string,string>
  }>
}

export const roomApi = {
  get: () => get<Room>('/room'),
  update: (payload: RoomUpdateRequest) => put<Room>('/room', payload),
  saveLayout: (payload: SaveLayoutPayload) => put<Room>('/room/placements', payload),
  getPublic: (id: number) => get<Room>('/rooms/' + id),
  remix: (id: number) => post<Room>('/rooms/' + id + '/remix'),
}
