import type { ApiResult } from '@/types/api'

const BASE = '/api'
const DEFAULT_TIMEOUT = 20_000

export class ApiError extends Error {
  readonly status: number
  readonly code: number
  readonly fieldErrors?: Record<string, string>

  constructor(status: number, code: number, message: string, fieldErrors?: Record<string, string>) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }
}

interface RequestOptions extends RequestInit {
  timeoutMs?: number
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const controller = new AbortController()
  const timeout = window.setTimeout(() => controller.abort(), options.timeoutMs ?? DEFAULT_TIMEOUT)
  const body = options.body
  try {
    const response = await fetch(BASE + path, {
      credentials: 'include',
      ...options,
      signal: options.signal ?? controller.signal,
      headers: {
        ...(typeof body === 'string' ? { 'Content-Type': 'application/json' } : {}),
        ...(options.headers ?? {}),
      },
    })
    const text = await response.text()
    let payload: ApiResult<unknown> | null = null
    try {
      payload = text ? (JSON.parse(text) as ApiResult<unknown>) : null
    } catch {
      payload = null
    }
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent('pixroom:unauthorized'))
    }
    if (!response.ok || (payload && payload.code !== 0)) {
      const data = payload?.data as { fieldErrors?: Record<string, string> } | null
      throw new ApiError(
        response.status,
        payload?.code ?? response.status,
        payload?.message ?? '请求失败，请稍后再试',
        data?.fieldErrors,
      )
    }
    return (payload?.data ?? null) as T
  } catch (error) {
    if (error instanceof ApiError) throw error
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw new ApiError(0, 0, '请求超时，请检查网络后重试')
    }
    throw new ApiError(0, 0, error instanceof Error ? error.message : '网络异常')
  } finally {
    window.clearTimeout(timeout)
  }
}

export function get<T>(path: string): Promise<T> {
  return request<T>(path)
}

export function post<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })
}

export function put<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, { method: 'PUT', body: body === undefined ? undefined : JSON.stringify(body) })
}

export function patch<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, { method: 'PATCH', body: body === undefined ? undefined : JSON.stringify(body) })
}

export function del<T>(path: string): Promise<T> {
  return request<T>(path, { method: 'DELETE' })
}

export function upload<T>(path: string, form: FormData): Promise<T> {
  return request<T>(path, { method: 'POST', body: form, timeoutMs: 60_000 })
}
