import { get, post, put } from './http'
import type { LifeActivityLevel, LifeState } from '@/types/life'

export interface AutonomySettingsPayload {
  /** 缺省表示不改变自主开关；只切档时不要携带，避免重放暂停/恢复副作用。 */
  enabled?: boolean
  backgroundWindowHours?: number
  /** 缺省表示保持当前档位，避免旧客户端/局部更新重置用户选择。 */
  activityLevel?: LifeActivityLevel
}

export const lifeApi = {
  budget: () => get<{ planningAttempts: number; planningLimit: number; reflectionAttempts: number; inputTokens: number | null; outputTokens: number | null; unreportedCalls: number; consecutiveFailures: number }>('/pet/life-budget'),
  reflections: () => get<Array<{ day: string; summary: string; interest: string; shareText: string }>>('/pet/reflections'),
  /** 只读当前生活状态；userId 由 HttpOnly cookie 决定。 */
  getState: () => get<LifeState>('/pet/life-state'),
  /** 暂停/恢复自主生活；返回更新后的完整状态。 */
  updateSettings: (payload: AutonomySettingsPayload) =>
    put<LifeState>('/pet/autonomy-settings', payload),
  /** 取消本人当前计划；幂等，成功返回完整状态。 */
  cancelPlan: (id: number) => post<LifeState>(`/pet/plans/${id}/cancel`),
  /** 用户明确请求，进入同一规划通道；规划异步发生，返回当前快照。 */
  request: (text: string) => post<LifeState>('/pet/life/request', { request: text }),
}
