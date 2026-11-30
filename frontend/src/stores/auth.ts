import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import type { LoginRequest, RegisterRequest, User } from '@/types/auth'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<User | null>(null)
  const initialized = ref(false)
  let loadingPromise: Promise<void> | null = null

  const isAuthed = computed(() => user.value !== null)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')

  function clear() {
    user.value = null
    initialized.value = true
  }

  async function fetchMe(): Promise<void> {
    try {
      user.value = await authApi.me()
    } catch {
      user.value = null
    }
  }

  async function ensureLoaded(): Promise<void> {
    if (initialized.value) return
    if (!loadingPromise) {
      loadingPromise = fetchMe().finally(() => {
        initialized.value = true
        loadingPromise = null
      })
    }
    await loadingPromise
  }

  async function login(payload: LoginRequest): Promise<User> {
    user.value = await authApi.login(payload)
    initialized.value = true
    return user.value
  }

  async function register(payload: RegisterRequest): Promise<User> {
    user.value = await authApi.register(payload)
    initialized.value = true
    return user.value
  }

  async function logout(): Promise<void> {
    try {
      await authApi.logout()
    } finally {
      clear()
    }
  }

  async function updateMe(payload: { nickname?: string; bio?: string }): Promise<User> {
    user.value = await authApi.updateMe(payload)
    return user.value
  }

  return { user, initialized, isAuthed, isAdmin, ensureLoaded, fetchMe, login, register, logout, updateMe, clear }
})
