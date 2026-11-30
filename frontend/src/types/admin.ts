export interface Report {
  id: number
  targetType: 'POST' | 'COMPONENT' | 'USER'
  targetId: number
  reason: string
  detail: string | null
  status: 'OPEN' | 'RESOLVED' | 'REJECTED'
  reporterId: number
  reporterNickname: string
  createdAt: string
}
