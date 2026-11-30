import { get, post } from './http'
import type { PageResult } from '@/types/api'
import type { PixelComponent } from '@/types/component'
import type { PostSummary } from '@/types/community'
import type { Report } from '@/types/admin'

export const adminApi = {
  reports: (status = 'OPEN', page = 1, pageSize = 20) =>
    get<PageResult<Report>>('/admin/reports?status=' + status + '&page=' + page + '&pageSize=' + pageSize),
  resolveReport: (id: number, action: 'RESOLVED' | 'REJECTED') =>
    post<Report>('/admin/reports/' + id + '/resolve', { action }),
  posts: (status = 'ALL', page = 1, pageSize = 20) =>
    get<PageResult<PostSummary>>('/admin/posts?status=' + status + '&page=' + page + '&pageSize=' + pageSize),
  hidePost: (id: number) => post<void>('/admin/posts/' + id + '/hide'),
  restorePost: (id: number) => post<void>('/admin/posts/' + id + '/restore'),
  components: (status = 'ALL', page = 1, pageSize = 20) =>
    get<PageResult<PixelComponent>>('/admin/components?status=' + status + '&page=' + page + '&pageSize=' + pageSize),
  hideComponent: (id: number) => post<void>('/admin/components/' + id + '/hide'),
  restoreComponent: (id: number) => post<void>('/admin/components/' + id + '/restore'),
  banUser: (id: number) => post<void>('/admin/users/' + id + '/ban'),
  unbanUser: (id: number) => post<void>('/admin/users/' + id + '/unban'),
}
