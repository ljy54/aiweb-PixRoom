import { get, patch, post } from './http'
import type { LoginRequest, RegisterRequest, User } from '@/types/auth'

export const authApi = {
  login: (payload: LoginRequest) => post<User>('/auth/login', payload),
  register: (payload: RegisterRequest) => post<User>('/auth/register', payload),
  logout: () => post<void>('/auth/logout'),
  me: () => get<User>('/auth/me'),
  updateMe: (payload: { nickname?: string; bio?: string }) => patch<User>('/me', payload),
  recoveryEmail: () => get<{ email?: string }>('/auth/recovery-email'),
  requestRecoveryEmail: (email: string, password: string) => post<void>('/auth/recovery-email/request', { email, password }),
  confirmRecoveryEmail: (token: string) => post<void>('/auth/recovery-email/confirm', { token }),
  requestPasswordReset: (email: string) => post<void>('/auth/password-reset/request', { email }),
  confirmPasswordReset: (token: string, password: string) => post<void>('/auth/password-reset/confirm', { token, password }),
}
