import './styles/index.css'

import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { VueQueryPlugin } from '@tanstack/vue-query'

import App from './App.vue'
import router from './app/router'
import { queryClient } from './app/queryClient'
import { vReveal } from './motion'
import { useAuthStore } from './stores/auth'

const app = createApp(App)
app.directive('reveal', vReveal)
app.use(createPinia())
app.use(VueQueryPlugin, { queryClient })
app.use(router)

void router.isReady().then(() => {
  app.mount('#app')
})

window.addEventListener('pixroom:unauthorized', () => {
  const auth = useAuthStore()
  auth.clear()
  if (router.currentRoute.value.meta.requiresAuth) {
    void router.push({ name: 'login', query: { returnTo: router.currentRoute.value.fullPath } })
  }
})
