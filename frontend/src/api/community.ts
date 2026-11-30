import { del, get, post } from './http'
import type { PageResult } from '@/types/api'
import type { Feed, PostComment, PostCreateRequest, PostDetail, PostSummary, PostType } from '@/types/community'

export const communityApi = {
  feed: (type: PostType | 'ALL' = 'ALL', cursor?: number | null, limit = 20) => {
    const params = new URLSearchParams()
    params.set('type', type)
    params.set('limit', String(limit))
    if (cursor) params.set('cursor', String(cursor))
    return get<Feed>('/feed?' + params.toString())
  },
  myPosts: (type: PostType | 'ALL' = 'ALL', page = 1, pageSize = 20) => {
    const params = new URLSearchParams()
    params.set('type', type)
    params.set('page', String(page))
    params.set('pageSize', String(pageSize))
    return get<PageResult<PostSummary>>('/me/posts?' + params.toString())
  },
  post: (id: number) => get<PostDetail>('/posts/' + id),
  create: (payload: PostCreateRequest) => post<PostDetail>('/posts', payload),
  remove: (id: number) => del<void>('/posts/' + id),
  like: (id: number) => post<void>('/posts/' + id + '/like'),
  unlike: (id: number) => del<void>('/posts/' + id + '/like'),
  comments: (id: number) => get<PostComment[]>('/posts/' + id + '/comments'),
  comment: (id: number, content: string) => post<PostComment>('/posts/' + id + '/comments', { content }),
  collect: (id: number) => post<void>('/posts/' + id + '/collect'),
  uncollect: (id: number) => del<void>('/posts/' + id + '/collect'),
  report: (payload: { targetType: 'POST' | 'COMPONENT' | 'USER'; targetId: number; reason: string; detail?: string }) =>
    post<void>('/reports', payload),
}