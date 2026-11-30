export interface User {
  id: number
  username: string
  nickname: string
  avatarUrl: string | null
  role: 'USER' | 'ADMIN'
  bio: string | null
}

export interface LoginRequest {
  username: string
  password: string
}

export interface RegisterRequest {
  username: string
  nickname: string
  password: string
}
