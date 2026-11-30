<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import PetGreeting from '@/components/landing/live/PetGreeting.vue'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'

const auth = useAuthStore()
const ui = useUiStore()
const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  if (!username.value.trim() || !password.value) {
    error.value = '请输入用户名和密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    await auth.login({ username: username.value.trim(), password: password.value })
    ui.toast('欢迎回来，' + auth.user?.nickname, 'success')
    const returnTo = typeof route.query.returnTo === 'string' ? route.query.returnTo : '/room'
    await router.push(returnTo)
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <section>
    <header class="auth-head">
      <p class="auth-head__eyebrow">WELCOME BACK</p>
      <h1>登录像素小屋</h1>
      <p class="muted">账号密码登录，房间还是你走时的样子。</p>
    </header>

    <PetGreeting />

    <form class="auth-form" @submit.prevent="submit">
      <AppInput
        v-model="username"
        label="用户名"
        placeholder="3-40 位字母、数字或下划线"
        autocomplete="username"
        :disabled="loading"
      />
      <AppInput
        v-model="password"
        label="密码"
        type="password"
        placeholder="至少 8 位"
        autocomplete="current-password"
        :disabled="loading"
      />
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <AppButton type="submit" size="lg" block :loading="loading">进入房间</AppButton>
    </form>

    <div class="auth-actions">
      <RouterLink to="/forgot-password" class="auth-link">忘记密码？</RouterLink>
      <RouterLink to="/register" class="auth-link">还没有房间？注册一个</RouterLink>
    </div>
  </section>
</template>

<style scoped>
.auth-head {
  margin-bottom: var(--pr-space-5);
}

.auth-head__eyebrow {
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.24em;
  color: var(--pr-mint);
}

.auth-head h1 {
  margin-top: var(--pr-space-2);
  font-size: 26px;
}

.auth-head p {
  margin-top: var(--pr-space-2);
  font-size: 14px;
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
}

.auth-error {
  padding: 8px 10px;
  border: 2px solid rgba(239, 107, 107, 0.45);
  background: rgba(239, 107, 107, 0.08);
  color: var(--pr-danger);
  font-size: 13px;
}

.auth-actions {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  margin-top: var(--pr-space-4);
  padding-top: var(--pr-space-4);
  border-top: 2px solid var(--pr-line);
  font-size: 13px;
}

.auth-link {
  color: var(--pr-mint);
}
</style>
