import type { Author } from './api'
import type { PixelComponent } from './component'

export type PostType = 'ROOM' | 'COMPONENT' | 'MOMENT'

export interface PostSummary {
  id: number
  type: PostType
  title: string
  coverUrl: string | null
  author: Author
  likeCount: number
  commentCount: number
  liked: boolean
  status: string
  createdAt: string
}

export interface Feed {
  items: PostSummary[]
  nextCursor: number | null
  hasMore: boolean
}

export interface PostComment {
  id: number
  content: string
  author: Author
  mine: boolean
  createdAt: string
}

export interface RoomBrief {
  id: number
  name: string
  ownerId: number
  ownerNickname: string
  wallStyle: string
  floorStyle: string
  version: number
}

export interface PostDetail {
  id: number
  type: PostType
  title: string
  caption: string | null
  coverUrl: string | null
  author: Author
  likeCount: number
  commentCount: number
  collectCount: number
  liked: boolean
  collected: boolean
  mine: boolean
  roomId: number | null
  componentId: number | null
  mediaId: number | null
  petId: number | null
  sourcePostId: number | null
  component: PixelComponent | null
  room: RoomBrief | null
  comments: PostComment[]
  status: string
  createdAt: string
}

export interface PostCreateRequest {
  type: PostType
  title: string
  caption?: string
  roomId?: number | null
  componentId?: number | null
  mediaId?: number | null
  petId?: number | null
  sourcePostId?: number | null
}
