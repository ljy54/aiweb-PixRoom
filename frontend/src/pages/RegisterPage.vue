<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { ApiError } from '@/api/http'

const auth = useAuthStore()
const ui = useUiStore()
const router = useRouter()

const username = ref('')
const nickname = ref('')
const password = ref('')
const confirm = ref('')
const loading = ref(false)
const error = ref('')
const fieldErrors = ref<Record<string, string>>({})

async function submit() {
  error.value = ''
  fieldErrors.value = {}
  if (!/^[a-zA-Z0-9_]{3,40}$/.test(username.value.trim())) {
    fieldErrors.value = { username: '用户名需为 3-40 位字母、数字或下划线' }
    return
  }
  if (!nickname.value.trim()) {
    fieldErrors.value = { nickname: '请填写昵称' }
    return
  }
  if (password.value.length < 8) {
    fieldErrors.value = { password: '密码至少 8 位' }
    return
  }
  if (password.value !== confirm.value) {
    fieldErrors.value = { confirm: '两次输入的密码不一致' }
    return
  }
  loading.value = true
  try {
    await auth.register({ username: username.value.trim(), nickname: nickname.value.trim(), password: password.value })
    ui.toast('房间准备好了，欢迎 ' + auth.user?.nickname, 'success')
    await router.push('/room')
  } catch (e) {
    error.value = errorMessage(e)
    if (e instanceof ApiError && e.fieldErrors) fieldErrors.value = e.fieldErrors
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <section>
    <header class="auth-head">
      <p class="auth-head__eyebrow">NEW HOME</p>
      <h1>注册像素小屋</h1>
      <p class="muted">注册后会送一只原创像素鲸和一间空房间。</p>
    </header>

    <form class="auth-form" @submit.prevent="submit">
      <AppInput
        v-model="username"
        label="用户名"
        placeholder="登录用，3-40 位字母/数字/下划线"
        autocomplete="username"
        :error="fieldErrors.username"
        :disabled="loading"
      />
      <AppInput
        v-model="nickname"
        label="昵称"
        placeholder="展示给其他创作者的名字"
        :error="fieldErrors.nickname"
        :disabled="loading"
        :maxlength="20"
      />
      <AppInput
        v-model="password"
        label="密码"
        type="password"
        placeholder="至少 8 位"
        autocomplete="new-password"
        :error="fieldErrors.password"
        :disabled="loading"
      />
      <AppInput
        v-model="confirm"
        label="确认密码"
        type="password"
        placeholder="再输入一次"
        autocomplete="new-password"
        :error="fieldErrors.confirm"
        :disabled="loading"
      />
      <p v-if="error" class="auth-error" role="alert">{{ error }}</p>
      <AppButton type="submit" size="lg" block :loading="loading">创建房间并入住</AppButton>
    </form>

    <div class="auth-actions">
      <RouterLink to="/login" class="auth-link">已经有账号？去登录</RouterLink>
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
  margin-top: var(--pr-space-4);
  padding-top: var(--pr-space-4);
  border-top: 2px solid var(--pr-line);
  font-size: 13px;
}
.auth-link {
  color: var(--pr-mint);
}
</style>