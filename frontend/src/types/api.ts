export interface ApiResult<T> {
  code: number
  message: string
  data: T
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  pageSize: number
}

export interface Author {
  id: number
  nickname: string
  avatarUrl: string | null
}

export interface PixelData {
  width: number
  height: number
  palette: string[]
  data: number[]
}
