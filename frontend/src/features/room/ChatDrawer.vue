<script setup lang="ts">
import { usePetQuery } from '@/queries/usePet'

import { nextTick, ref, watch } from 'vue'
import AppDrawer from '@/components/ui/AppDrawer.vue'
import AppButton from '@/components/ui/AppButton.vue'
import PixelMatrixLoader from '@/components/ui/PixelMatrixLoader.vue'
import AiSettingDialog from '@/features/pet/AiSettingDialog.vue'
import { aiApi } from '@/api/ai'
import { useQueryClient } from '@tanstack/vue-query'
import { queryKeys } from '@/queries/keys'
import { errorMessage } from '@/lib/errors'
import type { AiStatus } from '@/types/ai'

const {data:pet}=usePetQuery()
const props = withDefaults(defineProps<{ status?: AiStatus | null }>(), { status: null })

const open = defineModel<boolean>('open', { default: false })

interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  failed?: boolean
}

const messages = ref<ChatMessage[]>([])
const input = ref('')
const sending = ref(false)
const conversationId = ref<number | null>(null)
const offline = ref(props.status?.mode === 'offline')
const errorText = ref('')
const fallbackNotice = ref('')
const aiSettingOpen = ref(false)
const queryClient = useQueryClient()

function onAiSaved() {
  offline.value = false
  fallbackNotice.value = ''
  void queryClient.invalidateQueries({ queryKey: queryKeys.aiStatus })
}
const listRef = ref<HTMLElement | null>(null)

const quickPrompts = ['今天有点累，陪我待一会儿', '房间里还缺什么？', '夸夸我的房间']

async function scrollToBottom() {
  await nextTick()
  const element = listRef.value
  if (element) element.scrollTop = element.scrollHeight
}

watch(() => messages.value.length, scrollToBottom)
watch(
  () => messages.value[messages.value.length - 1]?.content,
  scrollToBottom,
)
watch(
  () => props.status?.mode,
  (mode) => {
    offline.value = mode === 'offline'
  },
)

async function send(textOverride?: string) {
  const text = (textOverride ?? input.value).trim()
  if (!text || sending.value) return
  input.value = ''
  errorText.value = ''
  messages.value.push({ role: 'user', content: text })
  messages.value.push({ role: 'assistant', content: '' })
  sending.value = true
  try {
    await aiApi.chat(
      { message: text, conversationId: conversationId.value },
      {
        onMeta: (meta) => {
          conversationId.value = meta.conversationId
          offline.value = meta.offline
        },
        onDelta: (delta) => {
          const last = messages.value[messages.value.length - 1]
          if (last) last.content += delta
        },
        onDone: () => {
          void queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
          sending.value = false
        },
        onPlanAccepted: () => {
          // 计划已被服务端接收，侧边“她在想/正在做”应立即刷新，不必等本轮回复结束。
          void queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
        },
        onPlanRejected: (notice) => {
          errorText.value = notice.message
        },
        onFallback: (notice) => {
          offline.value = true
          fallbackNotice.value = notice.message
        },
        onError: (error) => {
          errorText.value = error.message
          const last = messages.value[messages.value.length - 1]
          if (last) {
            last.failed = true
            if (!last.content) last.content = error.message
          }
          sending.value = false
        },
      },
    )
  } catch (error) {
    errorText.value = errorMessage(error)
    const last = messages.value[messages.value.length - 1]
    if (last) {
      last.failed = true
      if (!last.content) last.content = '暂时没有收到回复，请稍后再试。'
    }
  } finally {
    sending.value = false
  }
}

function resetConversation() {
  messages.value = []
  conversationId.value = null
  errorText.value = ''
}
</script>

<template>
  <AppDrawer v-model:open="open" title="和小鲸说说话" description="宠物会记得你的房间与共同记忆" side="right" width="min(420px, 100vw)">
    <img class="chat-portrait" :src="pet?.form==='HUMANOID'?'/pet/avatar-human.png':'/pet/whale-avatar.png'" alt="小鲸的头像" />
    <div class="chat">
      <div class="chat__status">
        <span class="chat__dot" :class="{ 'chat__dot--online': !offline }" />
        <span>{{ offline
          ? '离线陪伴模式：本地规则回复'
          : 'AI 在线' + (status?.supportsVision ? ' · 可看图片' : '') + (status?.source === 'USER' ? '（我的 Key · 不限次数）' : status?.source === 'SERVER' ? '（服务器默认 · 每日额度）' : '') }}</span>
        <button class="chat__setting" type="button" @click="aiSettingOpen = true">模型设置</button>
        <button v-if="messages.length" class="chat__reset" type="button" @click="resetConversation">新对话</button>
      </div>

      <div ref="listRef" class="chat__list" aria-live="polite">
        <div v-if="messages.length === 0" class="chat__empty">
          <p>小鲸正趴在夜灯旁边。想聊点什么？</p>
          <div class="chat__prompts">
            <button v-for="prompt in quickPrompts" :key="prompt" type="button" class="chat__prompt" @click="send(prompt)">
              {{ prompt }}
            </button>
          </div>
        </div>
        <div
          v-for="(message, index) in messages"
          :key="index"
          class="chat__message"
          :class="'chat__message--' + message.role"
        >
          <span class="chat__who">{{ message.role === 'user' ? '我' : '小鲸' }}</span>
          <!-- 等待回复时用点阵加载器；文字「正在想……」保留为无内容时的兜底 -->
          <div
            v-if="sending && index === messages.length - 1 && !message.content"
            class="chat__bubble chat__bubble--thinking"
          >
            <PixelMatrixLoader :size="48" label="小鲸正在想…" />
          </div>
          <p v-else class="chat__bubble" :class="{ 'chat__bubble--failed': message.failed }">
            {{ message.content || (sending && index === messages.length - 1 ? '正在想……' : '') }}
          </p>
        </div>
      </div>

      <p v-if="fallbackNotice" class="chat__notice" role="status">{{ fallbackNotice }}</p>
      <p v-if="errorText" class="chat__error" role="alert">{{ errorText }}</p>
    </div>

    <template #footer>
      <form class="chat__form" @submit.prevent="send()">
        <textarea
          v-model="input"
          class="chat__input"
          rows="2"
          maxlength="800"
          placeholder="说点什么……（最多 800 字）"
          :disabled="sending"
          @keydown.enter.exact.prevent="send()"
        />
        <AppButton type="submit" :loading="sending" :disabled="!input.trim()">发送</AppButton>
      </form>
    </template>
  </AppDrawer>
  <AiSettingDialog v-model:open="aiSettingOpen" @saved="onAiSaved" />
</template>

<style scoped>
.chat-portrait{width:50px;height:50px;box-sizing:border-box;object-fit:contain;object-position:top;image-rendering:pixelated;border:1px solid var(--pr-line-strong);margin-bottom:12px}

.chat {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  height: 100%;
  min-height: 0;
}

.chat__status {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 8px;
  border: 1px solid var(--pr-line);
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font-size: 12px;
}

.chat__dot {
  width: 8px;
  height: 8px;
  background: var(--pr-coral);
  flex: none;
}

.chat__dot--online {
  background: var(--pr-success);
}

.chat__setting {
  margin-left: auto;
  color: var(--pr-lamp);
  font-size: 12px;
}

.chat__reset {
  color: var(--pr-mint);
  font-size: 12px;
}

.chat__list {
  flex: 1;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-2);
  min-height: 240px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
}

.chat__empty {
  padding: var(--pr-space-3);
  color: var(--pr-muted);
  font-size: 14px;
}

.chat__prompts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: var(--pr-space-3);
}

.chat__prompt {
  padding: 4px 8px;
  border: 1px dashed var(--pr-line-strong);
  color: var(--pr-mint);
  font-size: 12px;
}
.chat__prompt:hover {
  border-color: var(--pr-mint);
}

.chat__message {
  display: flex;
  flex-direction: column;
  gap: 3px;
  max-width: 92%;
}

.chat__message--user {
  align-self: flex-end;
  align-items: flex-end;
}

.chat__who {
  font-family: var(--pr-font-display);
  font-size: 12px;
  color: var(--pr-muted-2);
}

.chat__bubble {
  padding: 8px 10px;
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  font-size: 14px;
  white-space: pre-wrap;
  word-break: break-word;
}

.chat__message--user .chat__bubble {
  background: rgba(143, 211, 199, 0.12);
  border-color: rgba(143, 211, 199, 0.5);
}

.chat__bubble--failed {
  border-color: rgba(239, 107, 107, 0.55);
  color: var(--pr-danger);
}

/* 思考中：点阵加载器放在气泡内，尺寸稳定不撑跳 */
.chat__bubble--thinking {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 72px;
  min-height: 58px;
  padding: 4px;
}

.chat__notice {
  padding: 6px 8px;
  border: 1px solid rgba(242, 193, 78, 0.45);
  color: var(--pr-lamp);
  font-size: 12px;
}

.chat__error {
  padding: 6px 8px;
  border: 1px solid rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
  font-size: 12px;
}

.chat__form {
  display: flex;
  gap: var(--pr-space-2);
  align-items: flex-end;
}

.chat__input {
  flex: 1;
  padding: 8px 10px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
  color: var(--pr-text);
  resize: none;
  font-size: 14px;
}
.chat__input:focus {
  border-color: var(--pr-lamp);
  outline: none;
}
</style>
