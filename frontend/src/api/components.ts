import { del, get, post, put } from './http'
import type { PageResult } from '@/types/api'
import type { ComponentSaveRequest, PixelComponent } from '@/types/component'

export interface ComponentQuery {
  category?: string
  q?: string
  sort?: string
  page?: number
  pageSize?: number
}

export const componentsApi = {
  templates: (query:ComponentQuery={}) => get<PageResult<PixelComponent>>('/components/templates?'+new URLSearchParams(Object.entries(query).filter(([,v])=>v!=null).map(([k,v])=>[k,String(v)]))),
  useTemplate: (id:number) => post<PixelComponent>(`/components/${id}/use-template`),
  palette: (id:number,values:Record<string,string>) => put<PixelComponent>(`/components/${id}/palette`,values),
  list: (query: ComponentQuery = {}) => {
    const params = new URLSearchParams()
    params.set('category', query.category ?? 'ALL')
    params.set('sort', query.sort ?? 'latest')
    params.set('page', String(query.page ?? 1))
    params.set('pageSize', String(query.pageSize ?? 20))
    if (query.q) params.set('q', query.q)
    return get<PageResult<PixelComponent>>('/components?' + params.toString())
  },
  get: (id: number) => get<PixelComponent>('/components/' + id),
  create: (payload: ComponentSaveRequest) => post<PixelComponent>('/components', payload),
  update: (id: number, payload: ComponentSaveRequest) => put<PixelComponent>('/components/' + id, payload),
  publish: (id: number) => post<PixelComponent>('/components/' + id + '/publish'),
  remix: (id: number) => post<PixelComponent>('/components/' + id + '/remix'),
  use: (id: number) => post<void>('/components/' + id + '/use'),
  remove: (id: number) => del<void>('/components/' + id),
  mine: (page = 1, pageSize = 20) =>
    get<PageResult<PixelComponent>>('/me/components?page=' + page + '&pageSize=' + pageSize),
  inventory: () => get<PixelComponent[]>('/me/components/inventory'),
  removeInventory: (id: number) => del<void>('/me/components/inventory/' + id),
}
