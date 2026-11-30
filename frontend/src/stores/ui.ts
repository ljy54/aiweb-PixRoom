import { ref } from 'vue'
import { defineStore } from 'pinia'

export type ToastType = 'info' | 'success' | 'error'

export interface ToastItem {
  id: number
  message: string
  type: ToastType
}

let seq = 0

export const useUiStore = defineStore('ui', () => {
  const toasts = ref<ToastItem[]>([])

  function toast(message: string, type: ToastType = 'info', duration = 3200) {
    const id = ++seq
    toasts.value.push({ id, message, type })
    window.setTimeout(() => remove(id), duration)
  }

  function remove(id: number) {
    toasts.value = toasts.value.filter((item) => item.id !== id)
  }

  return { toasts, toast, remove }
})
