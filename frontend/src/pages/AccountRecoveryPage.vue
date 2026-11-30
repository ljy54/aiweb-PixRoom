<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import { authApi } from '@/api/auth'
import { errorMessage } from '@/lib/errors'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{ mode: 'request' | 'reset' | 'verify' }>()
const route = useRoute()
const auth = useAuthStore()
const email = ref('')
const password = ref('')
const confirm = ref('')
const busy = ref(false)
const error = ref('')
const complete = ref(false)

const content = {
  request: { title: '找回密码', detail: '输入你在「我的」页面验证过的邮箱。', button: '发送重置链接', success: '如果该邮箱已绑定账号，重置链接将发到你的邮箱。请查看收件箱和垃圾邮件。' },
  reset: { title: '设置新密码', detail: '设置完成后，其他设备需要重新登录。', button: '重置密码', success: '密码已更新。请使用新密码登录。' },
  verify: { title: '验证找回邮箱', detail: '确认后，这个邮箱可用于找回 PixRoom 密码。', button: '确认绑定', success: '找回邮箱已验证。' },
}
const copy = computed(() => content[props.mode])
const token = computed(() => new URLSearchParams(route.hash.slice(1)).get('token') ?? '')
const canSubmit = computed(() => props.mode === 'request' || /^[A-Za-z0-9_-]{43}$/.test(token.value))

watch([() => props.mode, token], () => {
  complete.value = false
  error.value = ''
  password.value = ''
  confirm.value = ''
})

async function submit() {
  if (busy.value || !canSubmit.value) return
  error.value = ''
  if (props.mode === 'request' && !email.value.trim()) {
    error.value = '请输入已绑定的邮箱'
    return
  }
  if (props.mode === 'reset') {
    if (password.value.trim().length === 0 || password.value.length < 8 || new TextEncoder().encode(password.value).length > 72) {
      error.value = '密码需为 8–40 位，且不超过 72 字节'
      return
    }
    if (password.value !== confirm.value) {
      error.value = '两次输入的密码不一致'
      return
    }
  }

  busy.value = true
  try {
    if (props.mode === 'request') await authApi.requestPasswordReset(email.value.trim())
    else if (props.mode === 'verify') await authApi.confirmRecoveryEmail(token.value)
    else {
      await authApi.confirmPasswordReset(token.value, password.value)
      auth.clear()
    }
    complete.value = true
    password.value = ''
    confirm.value = ''
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <section class="recovery">
    <header>
      <p class="recovery__eyebrow">PIXROOM · ACCOUNT</p>
      <h1>{{ copy.title }}</h1>
      <p class="muted">{{ copy.detail }}</p>
    </header>

    <p v-if="complete" class="recovery__success" role="status">{{ copy.success }}</p>
    <p v-else-if="!canSubmit" class="recovery__error" role="alert">链接不完整，请重新申请邮件。</p>
    <form v-else class="recovery__form" @submit.prevent="submit">
      <AppInput v-if="mode === 'request'" v-model="email" label="找回邮箱" type="email"
        autocomplete="email" :maxlength="254" :disabled="busy" />
      <template v-if="mode === 'reset'">
        <AppInput v-model="password" label="新密码" type="password" autocomplete="new-password"
          :maxlength="40" :disabled="busy" />
        <AppInput v-model="confirm" label="确认新密码" type="password" autocomplete="new-password"
          :maxlength="40" :disabled="busy" />
      </template>
      <p v-if="error" class="recovery__error" role="alert">{{ error }}</p>
      <AppButton type="submit" size="lg" block :loading="busy">{{ copy.button }}</AppButton>
    </form>

    <nav class="recovery__links" aria-label="账号导航">
      <RouterLink v-if="mode === 'verify'" to="/me">前往「我的」</RouterLink>
      <RouterLink v-else to="/login">返回登录</RouterLink>
      <RouterLink v-if="mode === 'reset' && !complete" to="/forgot-password">重新申请链接</RouterLink>
    </nav>
  </section>
</template>

<style scoped>
.recovery, .recovery__form { display: grid; gap: var(--pr-space-4); }
.recovery h1 { margin: var(--pr-space-2) 0; font-size: 26px; }
.recovery header > .muted, .recovery__links { font-size: 14px; }
.recovery__eyebrow { color: var(--pr-mint); font: 12px var(--pr-font-display); letter-spacing: 0.2em; }
.recovery__success, .recovery__error { padding: 10px 12px; border: 2px solid var(--pr-line); font-size: 14px; }
.recovery__success { color: var(--pr-mint); background: var(--pr-bg-deep); }
.recovery__error { color: var(--pr-danger); }
.recovery__links { display: flex; flex-wrap: wrap; gap: var(--pr-space-4); color: var(--pr-lamp); }
.recovery__links a:hover { text-decoration: underline; }
</style>
