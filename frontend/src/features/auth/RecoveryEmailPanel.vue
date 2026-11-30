<script setup lang="ts">
import { onMounted, ref } from 'vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import { authApi } from '@/api/auth'
import { errorMessage } from '@/lib/errors'

const bound = ref<string | null>(null)
const email = ref('')
const password = ref('')
const loading = ref(true)
const busy = ref(false)
const loadError = ref('')
const error = ref('')
const sent = ref(false)

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    bound.value = (await authApi.recoveryEmail()).email ?? null
  } catch (failure) {
    loadError.value = errorMessage(failure)
  } finally {
    loading.value = false
  }
}

async function request() {
  if (busy.value) return
  error.value = ''
  sent.value = false
  if (!email.value.trim() || !password.value) {
    error.value = '请输入邮箱和当前密码'
    return
  }
  busy.value = true
  try {
    await authApi.requestRecoveryEmail(email.value.trim(), password.value)
    sent.value = true
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    password.value = ''
    busy.value = false
  }
}

onMounted(load)
</script>

<template>
  <section class="email-recovery" aria-label="找回密码邮箱">
    <h3>找回密码邮箱</h3>
    <p v-if="loading" class="muted" role="status">正在读取邮箱状态…</p>
    <template v-else-if="loadError">
      <p class="email-recovery__error" role="alert">{{ loadError }}</p>
      <AppButton size="sm" variant="soft" @click="load">重试</AppButton>
    </template>
    <template v-else>
      <p v-if="bound" class="email-recovery__address">已验证 {{ bound }}</p>
      <p v-else class="muted">验证邮箱后，可以用它找回密码。</p>
      <details class="email-recovery__details">
        <summary>{{ bound ? '更换找回邮箱' : '绑定找回邮箱' }}</summary>
        <form class="email-recovery__form" @submit.prevent="request">
          <AppInput v-model="email" label="邮箱地址" type="email" autocomplete="email" :maxlength="254" :disabled="busy" />
          <AppInput v-model="password" label="当前密码" type="password" autocomplete="current-password" :maxlength="40" :disabled="busy" />
          <p v-if="error" class="email-recovery__error" role="alert">{{ error }}</p>
          <p v-if="sent" class="email-recovery__address" role="status">请查看收件箱，打开邮件链接并确认绑定。</p>
          <AppButton type="submit" size="sm" variant="lamp" :loading="busy">发送验证邮件</AppButton>
        </form>
      </details>
    </template>
  </section>
</template>

<style scoped>
.email-recovery { display: grid; gap: var(--pr-space-2); padding-top: var(--pr-space-3); border-top: 2px solid var(--pr-line); font-size: 13px; }
.email-recovery h3 { font-family: var(--pr-font-display); font-size: 15px; }
.email-recovery__details summary { color: var(--pr-lamp); cursor: pointer; }
.email-recovery__form { display: grid; gap: var(--pr-space-3); margin-top: var(--pr-space-3); }
.email-recovery__address { color: var(--pr-mint); overflow-wrap: anywhere; }
.email-recovery__error { color: var(--pr-danger); }
</style>
