<script setup lang="ts">
import PersonaEditor from '@/features/pet/PersonaEditor.vue'
import PetFormButton from '@/features/pet/components/PetFormButton.vue'
import { portraitFor } from '@/scene/core/petAtlas'
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppSkeleton from '@/components/ui/AppSkeleton.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTagStack from '@/components/ui/AppTagStack.vue'
import AppTextarea from '@/components/ui/AppTextarea.vue'
import PetStatBar from '@/features/pet/components/PetStatBar.vue'
import AiSettingDialog from '@/features/pet/AiSettingDialog.vue'
import { SPEECH_VOICES, useSpeechEnabled, useSpeechEngine, useSpeechVoice, useTtsQueue } from '@/features/room/useTtsQueue'
import PetDiarySection from '@/features/pet/PetDiarySection.vue'
import PetLifeTimeline from '@/features/pet/PetLifeTimeline.vue'
import { PET_ACTIONS, usePetActions, usePetMemoryActions } from '@/features/pet/composables/usePetActions'
import type { PetActionId } from '@/features/pet/composables/usePetActions'
import { useAiStatusQuery } from '@/queries/useAi'
import { queryKeys } from '@/queries/keys'
import { useQuery, useQueryClient } from '@tanstack/vue-query'
import { usePetLifeQuery, usePetMemoryPages, usePetMemorySummary, usePetQuery } from '@/queries/usePet'
import { useLifeStateQuery } from '@/queries/useLife'
import { lifeApi } from '@/api/life'
import { petApi } from '@/api/pet'
import { ApiError } from '@/api/http'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { clamp, relativeTime } from '@/lib/format'
import {
  LIFE_ACTIVITY_LEVELS,
  PLAN_STEP_STATUS_LABELS,
  activeThoughtText,
  connectionNotice,
  lifeActivityLevelLabel,
  lifeLocationText,
  lifeModeLabel,
  lifeRhythmText,
  visiblePlanSteps,
} from '@/lib/life'
import type { LifeActivityLevel } from '@/types/life'
import type { PetMemory, PetMemoryFilters } from '@/types/pet'

const {
  data: pet,
  isPending: petPending,
  isError: petError,
  error: petErrorObj,
  refetch: refetchPet,
} = usePetQuery()
const memoryFilters = {
  active: { status: 'ACTIVE' },
  core: { tier: 'CORE', status: 'ACTIVE' },
  pinned: { pinned: true },
  long: { tier: 'LONG_TERM', status: 'ACTIVE' },
  recent: { tier: 'RECENT', status: 'ACTIVE' },
  private: { visibility: 'PRIVATE' },
  archived: { status: 'ARCHIVED' },
  invalid: { status: 'INVALID' },
} satisfies Record<string, PetMemoryFilters>
const memoryFilter = ref<keyof typeof memoryFilters>('active')
const memoryFilterOptions = [
  { value: 'active', label: '保存中' },
  { value: 'core', label: '核心' },
  { value: 'pinned', label: '已收藏' },
  { value: 'long', label: '长期' },
  { value: 'recent', label: '近期' },
  { value: 'private', label: '私密' },
  { value: 'archived', label: '已归档' },
  { value: 'invalid', label: '已失效' },
]
const {
  data: memories,
  isPending: memoriesPending,
  isError: memoriesError,
  error: memoriesErrorObj,
  refetch: refetchMemories,
  hasNextPage: moreMemories,
  fetchNextPage: fetchMoreMemories,
  isFetching: loadingMemories,
} = usePetMemoryPages(() => memoryFilters[memoryFilter.value])
const { data: memorySummary } = usePetMemorySummary()
const {
  data: lifeEvents,
  isPending: lifePending,
  isError: lifeError,
  error: lifeErrorObj,
  refetch: refetchLife,
} = usePetLifeQuery(100)
const { data: aiStatus, isPending: aiPending } = useAiStatusQuery()
const { data: lifeStateData } = useLifeStateQuery()

const petData = computed(() => pet.value ?? null)
const ai = computed(() => aiStatus.value ?? null)
const life = computed(() => lifeStateData.value ?? null)
const lifeThought = computed(() => activeThoughtText(life.value))
const lifePlan = computed(() => life.value?.plan ?? null)
const lifePlanSteps = computed(() => visiblePlanSteps(lifePlan.value))
const lifeNotice = computed(() => connectionNotice(life.value?.connection))
const lifePlace = computed(() => lifeLocationText(life.value))
const aiSettingOpen = ref(false)
const speechEnabled = useSpeechEnabled()
const speechEngine = useSpeechEngine()
const speechVoice = useSpeechVoice()
const speechOpen = ref(false)
const preview = useTtsQueue()
const { state: previewState, source: previewSource, error: previewError, notice: previewNotice } = preview
const speechEngines = [
  { value: 'auto', label: 'MeloTTS（默认）' },
  { value: 'browser', label: '浏览器朗读' },
  { value: 'glm', label: '智谱语音（实验）' },
]
watch(speechOpen, open => { if (!open) preview.cancel() })

function previewSpeech() {
  preview.speak('把灯调暗一点吧，今晚我们慢慢听。', {
    rate: .95, pitch: 1.02, voiceStyle: 'soft', source: 'browser',
  })
}
const autonomySaving = ref(false)
const levelSaving = ref(false)
const lifeRequestText = ref('')
const lifeRequesting = ref(false)
const queryClient = useQueryClient()
const { data: lifeBudget } = useQuery({ queryKey: ['pet', 'life-budget'], queryFn: lifeApi.budget, refetchInterval: 60000 })
const ui = useUiStore()

/** 暂停/恢复自主生活；只发送 enabled，服务端保留档位与后台窗口等其它设置。 */
async function toggleAutonomy() {
  const current = life.value?.settings?.enabled ?? true
  autonomySaving.value = true
  try {
    const updated = await lifeApi.updateSettings({ enabled: !current })
    queryClient.setQueryData(queryKeys.lifeState, updated)
    await queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
    ui.toast(
      (updated.settings?.enabled ?? !current) ? '自主生活已恢复' : '自主生活已暂停',
      'success',
    )
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    autonomySaving.value = false
  }
}

/** 切换活跃度：只发送 activityLevel，服务端只改思考节奏，不重放暂停/恢复副作用。 */
async function changeActivityLevel(level: LifeActivityLevel) {
  const current = life.value?.settings
  if (!current || levelSaving.value || current.activityLevel === level) return
  levelSaving.value = true
  try {
    const updated = await lifeApi.updateSettings({ activityLevel: level })
    queryClient.setQueryData(queryKeys.lifeState, updated)
    await queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
    ui.toast(`已切换到${lifeActivityLevelLabel(level)}模式`, 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    levelSaving.value = false
  }
}

/** 用户的明确请求走同一规划通道；服务端异步成念/计划，这里只负责提交与刷新。 */
async function sendLifeRequest() {
  const text = lifeRequestText.value.trim()
  if (!text || lifeRequesting.value) return
  lifeRequesting.value = true
  try {
    const updated = await lifeApi.request(text)
    queryClient.setQueryData(queryKeys.lifeState, updated)
    await queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
    lifeRequestText.value = ''
    ui.toast('已经告诉她了，她正在想怎么做。', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    lifeRequesting.value = false
  }
}

function onAiSaved() {
  void queryClient.invalidateQueries({ queryKey: queryKeys.aiStatus })
}
const memoryList = computed(() => memories.value?.pages.flatMap(page => page.items) ?? [])
const permissionBusy = ref<number | null>(null)
const editingMemory = ref<number | null>(null)
const correctionText = ref('')
const correctionValidTo = ref('')
const editingRetention = ref<number | null>(null)
const retentionText = ref('')
watch(memoryFilter, () => {
  editingMemory.value = null
  editingRetention.value = null
})

async function updateMemory(memory: PetMemory, request: () => Promise<PetMemory>, message: string) {
  if (permissionBusy.value !== null) return
  permissionBusy.value = memory.id
  try {
    await request()
    editingMemory.value = null
    editingRetention.value = null
    await queryClient.invalidateQueries({ queryKey: queryKeys.petMemories })
    await queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
    ui.toast(message, 'success')
  } catch (error) {
    if (error instanceof ApiError && error.status === 409) {
      await queryClient.invalidateQueries({ queryKey: queryKeys.petMemories })
    }
    ui.toast(errorMessage(error), 'error')
  }
  finally { permissionBusy.value = null }
}

const memoryDate = new Intl.DateTimeFormat('zh-CN', {
  dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Shanghai',
})
const shanghaiTime = (value: string) => new Date(value + '+08:00')
const canRecover = (memory: PetMemory) => memory.status === 'ARCHIVED' && !!memory.recoverUntil
  && shanghaiTime(memory.recoverUntil).getTime() > Date.now()
const tierLabel: Record<PetMemory['tier'], string> = { CORE: '核心', LONG_TERM: '长期', RECENT: '近期' }

function memoryRetentionLabel(memory: PetMemory) {
  if (memory.status === 'INVALID') return '已失效 · 小鲸不会主动提起'
  if (memory.status === 'ARCHIVED') {
    return canRecover(memory) && memory.recoverUntil
      ? `已归档 · 可恢复至 ${memoryDate.format(shanghaiTime(memory.recoverUntil))}`
      : '已归档 · 恢复期限已结束'
  }
  if (memory.validTo) return `事实有效至 ${memoryDate.format(shanghaiTime(memory.validTo))}`
  if (memory.pinnedAt || memory.tier === 'CORE' || !memory.expiresAt) return '持续保留'
  return `保存至 ${memoryDate.format(shanghaiTime(memory.expiresAt))}`
}

function editMemoryContent(memory: PetMemory) {
  editingMemory.value = memory.id
  editingRetention.value = null
  correctionText.value = memory.content
  correctionValidTo.value = memory.validTo?.slice(0, 16) ?? ''
}
const lifeEventList = computed(() => lifeEvents.value ?? [])
const petErrorText = computed(() => errorMessage(petErrorObj.value))
const memoriesErrorText = computed(() => errorMessage(memoriesErrorObj.value))
const lifeErrorText = computed(() => errorMessage(lifeErrorObj.value))
const expProgress = computed(() => {
  const current = petData.value
  if (!current) return 0
  return clamp(100 - current.expToNext, 0, 100)
})

const { pendingAction, remaining, act } = usePetActions()
const {
  submitting: memorySubmitting,
  deletingId,
  addMemory,
  deleteMemory,
} = usePetMemoryActions()

const memoryType = ref<PetMemory['type']>('FACT')
const memoryContent = ref('')
const memoryExpiry = ref('')
const memoryTypeOptions = [
  { value: 'GOAL', label: '目标' },
  { value: 'PREFERENCE', label: '偏好' },
  { value: 'EVENT', label: '事件' },
  { value: 'FACT', label: '事实' },
]
const memoryTypeLabels: Record<PetMemory['type'], string> = {
  GOAL: '目标',
  PREFERENCE: '偏好',
  EVENT: '事件',
  FACT: '事实',
}
const memoryTypeTones: Record<PetMemory['type'], 'lamp' | 'mint' | 'coral' | 'blue'> = {
  GOAL: 'lamp',
  PREFERENCE: 'mint',
  EVENT: 'coral',
  FACT: 'blue',
}

/** 记忆来源标签：与后端 sourceRef 约定保持一致。 */
const sourceRefLabels: Record<string, string> = {
  CHAT: '来自聊天',
  'ACTION:FEED': '来自喂食',
  'ACTION:PET': '来自摸头',
  'ACTION:PLAY': '来自玩耍',
  DIARY: '来自日记',
  WORLD: '来自生活',
}

function sourceRefLabel(ref?: string | null): string | null {
  if (!ref) return null
  if (ref === 'CHAT') return '来源未关联'
  if (ref.startsWith('CHAT:')) return '来自聊天'
  if (ref.startsWith('WORLD:')) return '来自私人世界'
  if (/^(LISTEN|READ|STARGAZE):/.test(ref)) return '来自共同活动'
  return sourceRefLabels[ref] ?? null
}

/** 记忆条目头部标签 → AppTagStack 数据（保留原 2–4 个 AppTag 的文案与 tone，节省头部宽度） */
function memoryTags(memory: PetMemory): Array<{ text: string; tone?: 'lamp' | 'mint' | 'coral' | 'blue' }> {
  const tags: Array<{ text: string; tone?: 'lamp' | 'mint' | 'coral' | 'blue' }> = [
    { text: memoryTypeLabels[memory.type] ?? memory.type, tone: memoryTypeTones[memory.type] },
    {
      text:
        memory.source === 'WORLD'
          ? '世界经历'
          : memory.source === 'AI'
            ? 'AI 记忆'
            : memory.source === 'SYSTEM'
              ? '生活记录'
              : '我写的',
    },
  ]
  if ((memory.importance ?? 3) >= 4) tags.push({ text: '重要', tone: 'lamp' })
  const refLabel = sourceRefLabel(memory.sourceRef)
  if (refLabel) tags.push({ text: refLabel })
  return tags
}

async function submitMemory() {
  const content = memoryContent.value.trim()
  if (!content) return
  const ok = await addMemory(memoryType.value, content, memoryExpiry.value || undefined)
  if (ok) {
    memoryContent.value = ''
    memoryExpiry.value = ''
    memoryFilter.value = 'active'
  }
}

/** 喂食/摸头/玩耍后刷新时间线（互动本身逻辑仍在 usePetActions 内，不改动）。 */
async function onAct(action: PetActionId) {
  await act(action)
  void queryClient.invalidateQueries({ queryKey: queryKeys.petLife })
}
</script>

<template>
  <section class="page pet-page">
    <header class="page-head">
      <div>
        <p class="page-head__eyebrow">MY PET</p>
        <h1 class="page-head__title">宠物档案</h1>
        <p class="page-head__desc">喂食、摸头、玩耍，看看它记得你写下的哪句话。</p>
      </div>
      <RouterLink class="page-head__back" to="/room">← 返回房间</RouterLink>
    </header>

    <section v-if="petData && life" class="life-now pixel-frame" aria-label="现在的她">
      <header class="life-now__head">
        <div>
          <p class="life-now__eyebrow">RIGHT NOW</p>
          <h2 class="life-now__title">{{ lifePlace }}</h2>
        </div>
        <span class="life-now__mode">{{ lifeModeLabel(life.mode) }}</span>
      </header>

      <div v-if="lifeThought" class="life-now__row">
        <span class="life-now__label">她在想</span>
        <p class="life-now__text">{{ lifeThought }}</p>
      </div>

      <div v-if="lifePlan" class="life-now__row">
        <span class="life-now__label">计划</span>
        <p class="life-now__text life-now__plan">{{ lifePlan.statusText }}</p>
        <ol v-if="lifePlanSteps.length > 0" class="life-now__steps" :aria-label="'计划步骤：' + lifePlan.goal">
          <li
            v-for="step in lifePlanSteps"
            :key="step.index"
            class="life-now__step"
            :class="'life-now__step--' + step.status.toLowerCase()"
          >
            <span class="life-now__step-dot" aria-hidden="true" />
            <span class="life-now__step-label">{{ step.label }}</span>
            <span class="life-now__step-state">{{ PLAN_STEP_STATUS_LABELS[step.status] }}</span>
          </li>
        </ol>
      </div>

      <div class="life-now__request">
        <AppInput
          v-model="lifeRequestText"
          :disabled="life.mode === 'LEGACY'"
          :maxlength="160"
          placeholder="例如：回家看看新摆的灯"
          aria-label="给她一个明确请求"
          @keyup.enter="sendLifeRequest"
        />
        <AppButton
          size="sm"
          variant="soft"
          :loading="lifeRequesting"
          :disabled="life.mode === 'LEGACY' || !lifeRequestText.trim()"
          @click="sendLifeRequest"
        >
          让她去做
        </AppButton>
      </div>
      <p v-if="life.mode === 'LEGACY'" class="life-now__hint">
        自主生活已由部署方关闭，当前使用原有规则生活。
      </p>

      <p v-if="lifeNotice" class="life-now__system" role="status">
        <span>系统状态</span>{{ lifeNotice }}
      </p>

      <div class="life-now__level-row">
        <div class="life-now__level-head">
          <span class="life-now__label">活跃度</span>
          <p class="life-now__rhythm">{{ lifeRhythmText(life.settings) }}</p>
        </div>
        <div class="life-now__level-options" role="group" aria-label="小鲸活跃度">
          <button
            v-for="option in LIFE_ACTIVITY_LEVELS"
            :key="option.value"
            type="button"
            class="life-now__level-option"
            :class="{ 'is-active': life.settings?.activityLevel === option.value }"
            :aria-pressed="life.settings?.activityLevel === option.value"
            :disabled="levelSaving || life.mode === 'LEGACY'"
            @click="changeActivityLevel(option.value)"
          >
            {{ option.label }}
          </button>
        </div>
      </div>

      <div class="life-now__foot">
        <p class="life-now__hint">
          自主生活{{ life.settings?.enabled ? '已开启' : '已暂停' }}
          <template v-if="life.settings?.backgroundWindowHours">
            · 后台窗口 {{ life.settings.backgroundWindowHours }} 小时
          </template>
        </p>
        <AppButton
          size="sm"
          :variant="life.settings?.enabled ? 'ghost' : 'primary'"
          :loading="autonomySaving"
          @click="toggleAutonomy"
        >
          {{ life.settings?.enabled ? '暂停自主生活' : '恢复自主生活' }}
        </AppButton>
      </div>
    </section>

    <!-- loading：按真实 pet-layout 栅格给骨架，加载完成后无布局跳动 -->
    <div v-if="petPending" class="pet-layout" role="status">
      <span class="sr-only">宠物加载中</span>
      <section class="pet-card pixel-frame" aria-hidden="true">
        <AppSkeleton variant="line" :lines="2" />
        <AppSkeleton variant="block" height="216px" />
        <AppSkeleton variant="line" :lines="4" />
        <AppSkeleton variant="block" height="40px" />
      </section>
      <div class="pet-side" aria-hidden="true">
        <section class="ai-banner">
          <AppSkeleton variant="line" :lines="2" />
        </section>
        <section class="memory-panel pixel-frame">
          <AppSkeleton variant="line" :lines="4" />
        </section>
      </div>
    </div>

    <AppEmpty
      v-else-if="petError"
      title="暂时找不到你的宠物"
      :description="petErrorText"
    >
      <template #icon><AppIcon name="whale" :size="22" /></template>
      <template #action>
        <div class="pet-page__state-actions">
          <AppButton @click="refetchPet()">重新加载</AppButton>
          <AppButton variant="ghost" @click="$router.push('/room')">返回房间</AppButton>
        </div>
      </template>
    </AppEmpty>

    <div v-else-if="petData" class="pet-layout">
      <section v-reveal class="pet-card pixel-frame" aria-label="宠物状态">
        <div class="pet-card__head">
          <p class="pet-card__eyebrow">PIXEL WHALE</p>
          <h2 class="pet-card__name">{{ petData.name }}</h2>
          <p class="pet-card__species">Lv.{{ petData.level }}</p>
        </div>

        <div class="pet-card__portrait pixel-dots">
          <div
            class="pet-card__image pixelated"
            :style="{backgroundImage:`url(${portraitFor(petData.form)})`}"
            :data-pet-form="petData.form ?? 'WHALE'"
            role="img"
            :aria-label="petData.name + ' 的像素形象'"
          />
        </div>

        <PetFormButton :form="petData.form" />
        <div class="pet-card__stats">
          <PetStatBar
            label="等级经验"
            :value="expProgress"
            tone="lamp"
            :hint="'距离下一级还需 ' + petData.expToNext + ' 点经验'"
          />
          <PetStatBar label="饥饿" :value="petData.hunger" tone="coral" hint="喂食可以降低饥饿度" />
          <PetStatBar label="精力" :value="petData.energy" tone="blue" hint="休息、睡觉恢复，玩耍消耗" />
          <PetStatBar label="心情" :value="petData.mood" tone="mint" hint="摸头和玩耍会让它更开心" />
        </div>

        <div class="pet-card__actions">
          <AppButton
            v-for="item in PET_ACTIONS"
            :key="item.id"
            class="pet-action"
            variant="soft"
            :loading="pendingAction === item.id"
            :disabled="pendingAction !== null || remaining(item.id) > 0"
            @click="onAct(item.id)"
          >
            <span class="pet-action__label">
              <span aria-hidden="true">{{ item.emoji }}</span>
              {{ item.label }}
            </span>
            <span class="pet-card__note">
              {{ remaining(item.id) > 0 ? '冷却 ' + remaining(item.id) + 's' : item.note }}
            </span>
          </AppButton>
        </div>

        <p class="pet-card__foot">
          <RouterLink to="/room">← 回房间陪它待着</RouterLink>
        </p>
      </section>

      <div class="pet-side">
        <PersonaEditor :persona="petData.persona" />
        <section v-reveal class="ai-banner" :class="ai ? 'ai-banner--' + ai.mode : 'ai-banner--loading'" aria-label="AI 陪伴状态">
          <AppIcon name="wand" :size="20" />
          <div class="ai-banner__body">
            <p class="ai-banner__title">
              <template v-if="aiPending">AI 状态读取中…</template>
              <template v-else-if="ai">{{ ai.mode === 'online' ? 'AI 在线陪伴' : '离线陪伴模式' }}</template>
              <template v-else>AI 状态不可用</template>
            </p>
            <p v-if="ai" class="ai-banner__desc">
              <template v-if="ai.mode === 'online'">
                <template v-if="ai.source === 'USER'">
                  使用我的 Key，不限应用次数
                </template>
                <template v-else>
                  今日已用 {{ ai.usedToday }} / {{ ai.dailyLimit }} 次
                </template>
              </template>
              <template v-else>
                AI 暂不可用，小鲸会用本地规则回复，不会中断陪伴。
              </template>
            </p>
            <p v-else class="ai-banner__desc">暂时读不到 AI 状态，不影响喂食和摸头。</p>
          </div>
          <div class="ai-banner__actions">
            <AppButton size="sm" variant="ghost" @click="aiSettingOpen = true">模型设置</AppButton>
            <AppButton size="sm" variant="ghost" @click="speechOpen = true">朗读设置</AppButton>
          </div>
        </section>

        <section v-reveal class="memory-panel pixel-frame" aria-labelledby="memory-title">
          <header class="memory-panel__head">
            <h2 id="memory-title" class="memory-panel__title">宠物记忆</h2>
          </header>
          <dl v-if="memorySummary" class="memory-stats" aria-label="记忆总数">
            <div><dt>保存中</dt><dd>{{ memorySummary.active }}</dd></div>
            <div><dt>已归档</dt><dd>{{ memorySummary.archived }}</dd></div>
            <div><dt>AI 可读取</dt><dd>{{ memorySummary.aiReadable }}</dd></div>
          </dl>

          <form class="memory-form" @submit.prevent="submitMemory">
            <AppSelect v-model="memoryType" label="记忆类型" :options="memoryTypeOptions" />
            <AppTextarea
              v-model="memoryContent"
              label="写一条记忆"
              placeholder="例如：喜欢在窗边看雨；目标是把房间布置成深海风"
              :rows="3"
              :maxlength="500"
              :disabled="memorySubmitting"
            />
            <details class="memory-retention">
              <summary>设置保存期限</summary>
              <AppInput v-model="memoryExpiry" type="datetime-local" label="保存至（北京时间）"
                hint="留空会持续保留这条手写记忆。" :disabled="memorySubmitting" />
            </details>
            <div class="memory-form__foot">
              <span v-if="memoryContent.length" class="memory-form__counter">{{ memoryContent.length }} / 500</span>
              <AppButton
                type="submit"
                size="sm"
                :loading="memorySubmitting"
                :disabled="!memoryContent.trim()"
              >
                添加记忆
              </AppButton>
            </div>
          </form>

          <AppSelect v-model="memoryFilter" label="查看记忆" :options="memoryFilterOptions" />
          <p v-if="memoryFilter === 'archived'" class="memory__hint">小鲸已经停止主动想起这些记忆。卡片会显示还能恢复或收藏到哪天。</p>
          <p v-else-if="memoryFilter === 'core'" class="memory__hint">核心记忆会优先进入聊天。最多 6 条，合计 600 字。</p>
          <AppSpinner v-if="memoriesPending" label="记忆加载中" />
          <div v-else-if="memoriesError && !memoryList.length" class="memory-panel__error" role="alert">
            <p>{{ memoriesErrorText }}</p>
            <AppButton variant="ghost" size="sm" @click="refetchMemories()">重试</AppButton>
          </div>
          <AppEmpty
            v-else-if="memoryList.length === 0"
            title="这里还没有记忆"
            :description="memoryFilter === 'active' ? '写一句它应该记住的话，之后聊天时它会更懂你。' : '可以切换到其他分类继续查看。'"
          />
          <ul v-else class="memory-list">
            <li v-for="memory in memoryList" :key="memory.id" class="memory" :data-tier="memory.tier">
              <div class="memory__head">
                <AppTagStack :tags="memoryTags(memory)" :max="2" label="记忆标签" />
                <time class="memory__time">{{ relativeTime(memory.createdAt) }}</time>
              </div>
              <p class="memory__hint">
                {{ tierLabel[memory.tier] }}<template v-if="memory.pinnedAt"> · 已收藏</template>
                · {{ memory.status === 'ACTIVE' && memory.visibility === 'AI' ? 'AI 可读取' : memory.visibility === 'PRIVATE' ? '私密' : 'AI 已停止读取' }}
                · {{ memoryRetentionLabel(memory) }}
              </p>
              <p class="memory__content">{{ memory.content }}</p>
              <div v-if="editingMemory === memory.id">
                <AppTextarea v-model="correctionText" :maxlength="500" aria-label="纠正这条记忆" />
                <details class="memory-retention" :open="!!memory.validTo">
                  <summary>设置事实截止时间</summary>
                  <AppInput v-model="correctionValidTo" type="datetime-local" label="事实有效至（北京时间）"
                    hint="截止后，小鲸会停止把这条记忆当成当前事实。" />
                </details>
                <AppButton size="sm" :disabled="permissionBusy !== null || !correctionText.trim()"
                  @click="updateMemory(memory, () => petApi.correctMemory(memory.id, correctionText.trim(), memory.rowVersion, correctionValidTo || null), '已纠正记忆')">
                  保存纠正
                </AppButton>
                <AppButton size="sm" variant="soft" @click="editingMemory = null">取消</AppButton>
              </div>
              <div v-if="editingRetention === memory.id">
                <AppInput v-model="retentionText" type="datetime-local" label="保存至（北京时间）" />
                <AppButton size="sm" :disabled="permissionBusy !== null || (!retentionText && memory.source !== 'USER')"
                  @click="updateMemory(memory, () => petApi.setMemoryRetention(memory.id, retentionText || null, memory.rowVersion), '已更新保存期限')">
                  保存期限
                </AppButton>
                <AppButton size="sm" variant="soft" @click="editingRetention = null">取消</AppButton>
              </div>
              <div class="memory__foot">
                <AppButton v-if="memory.pinnedAt || memory.status === 'ACTIVE' || canRecover(memory)"
                  size="sm" variant="soft" :disabled="permissionBusy !== null || deletingId !== null"
                  @click="updateMemory(memory, () => petApi.pinMemory(memory.id, !memory.pinnedAt, memory.rowVersion), memory.pinnedAt ? '已取消收藏' : '已收藏记忆')">
                  {{ memory.pinnedAt ? '取消收藏' : '收藏' }}
                </AppButton>
                <AppButton v-if="canRecover(memory)" size="sm" :disabled="permissionBusy !== null || deletingId !== null"
                  @click="updateMemory(memory, () => petApi.restoreMemory(memory.id, memory.rowVersion), '已恢复记忆')">恢复</AppButton>
                <AppButton v-if="memory.status === 'ACTIVE'" size="sm" variant="soft" :disabled="permissionBusy !== null"
                  @click="updateMemory(memory, () => petApi.changeMemoryTier(memory.id, memory.tier === 'CORE' ? 'DEFAULT' : 'CORE', memory.rowVersion), '已更新记忆层级')">
                  {{ memory.tier === 'CORE' ? '移出核心' : '设为核心' }}
                </AppButton>
                <AppButton v-if="memory.status === 'ACTIVE'" size="sm" variant="soft"
                  @click="editMemoryContent(memory)">纠正</AppButton>
                <AppButton v-if="memory.status === 'ACTIVE'" size="sm" variant="soft"
                  @click="editingRetention = memory.id; editingMemory = null; retentionText = memory.expiresAt?.slice(0, 16) ?? ''">调整期限</AppButton>
                <AppButton v-if="memory.status === 'ACTIVE'" size="sm" variant="soft" :disabled="permissionBusy !== null"
                  @click="updateMemory(memory, () => petApi.setMemoryPermission(memory.id, memory.visibility !== 'AI', memory.rowVersion), '记忆使用权限已更新')">
                  {{ memory.visibility === 'AI' ? '禁止 AI 读取' : '允许 AI 读取' }}
                </AppButton>
                <AppButton
                  variant="danger"
                  size="sm"
                  :loading="deletingId === memory.id"
                  :disabled="deletingId !== null || permissionBusy !== null"
                  @click="deleteMemory(memory.id)"
                >
                  删除
                </AppButton>
              </div>
            </li>
          </ul>
          <p v-if="memoriesError && memoryList.length" class="memory__hint" role="alert">{{ memoriesErrorText }}</p>
          <AppButton v-if="moreMemories" size="sm" variant="ghost" :loading="loadingMemories"
            @click="fetchMoreMemories()">加载更多记忆</AppButton>
        </section>
      </div>
    </div>

    <section v-if="lifeBudget" class="panel">
      <h2>自主生活用量</h2>
      <p>今日思考 {{ lifeBudget.planningAttempts }} / {{ lifeBudget.planningLimit }} 次 · 每日回顾 {{ lifeBudget.reflectionAttempts }} / 1 次</p>
      <p v-if="lifeBudget.consecutiveFailures >= 5">连续思考失败，已暂缓调用，稍后再试。</p>
    </section>
    <PetLifeTimeline
      v-if="petData"
      :events="lifeEventList"
      :loading="lifePending"
      :error="lifeError ? lifeErrorText : null"
      @retry="refetchLife()"
    />

    <PetDiarySection v-if="petData" class="pet-diary" />
    <AiSettingDialog v-model:open="aiSettingOpen" @saved="onAiSaved" />
    <AppDialog v-model:open="speechOpen" title="小鲸的声音"
      description="默认使用本机 MeloTTS；本机模型不可用或未安装时会自动回退浏览器音色。智谱语音需要单独的服务端配置。">
      <div class="speech-settings" :data-tts-state="previewState" :data-tts-source="previewSource">
        <label><input v-model="speechEnabled" type="checkbox" /> 让她说话</label>
        <AppSelect v-model="speechEngine" label="朗读方式" :options="speechEngines" :disabled="!speechEnabled" />
        <AppSelect v-if="speechEngine === 'glm'" v-model="speechVoice" label="智谱音色"
          :options="SPEECH_VOICES" :disabled="!speechEnabled" />
        <p v-if="previewError" role="status">{{ previewError }}</p>
        <p v-else-if="previewNotice" role="status">{{ previewNotice }}</p>
        <p v-else-if="previewSource" role="status">
          {{ previewSource === 'melo' ? 'MeloTTS 本机音色' : previewSource === 'server' ? '智谱音色' : '浏览器音色' }}
        </p>
        <div>
          <AppButton v-if="previewState !== 'idle'" size="sm" variant="soft" @click="preview.cancel">停止试听</AppButton>
          <AppButton v-else size="sm" variant="lamp" :disabled="!speechEnabled" @click="previewSpeech">试听声音</AppButton>
        </div>
      </div>
    </AppDialog>
  </section>
</template>

<style scoped>
.panel {
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  display: grid;
  gap: var(--pr-space-3);
}
.panel article + article { border-top: 1px solid var(--pr-line); padding-top: var(--pr-space-3); }
.panel p { color: var(--pr-muted); line-height: 1.7; overflow-wrap: anywhere; }
.panel h2 { font-size: 18px; }
.panel article { display: grid; gap: var(--pr-space-2); }
.page {
  width: 100%;
  max-width: 1200px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
}

.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--pr-space-4);
  flex-wrap: wrap;
  padding-bottom: var(--pr-space-3);
  border-bottom: 2px solid var(--pr-line);
}

.page-head__eyebrow {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 13px;
  letter-spacing: 0.18em;
}

.page-head__title {
  margin-top: var(--pr-space-1);
  font-size: clamp(24px, 3vw, 34px);
}

.page-head__desc {
  margin-top: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 14px;
}

.page-head__back {
  color: var(--pr-mint);
  font-size: 13px;
}

.pet-page__state-actions {
  display: flex;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  justify-content: center;
}

.life-now {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
}

.life-now__request {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.life-now__request :deep(.app-input) {
  flex: 1 1 220px;
  min-width: 0;
}

.life-now__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
}

.life-now__eyebrow {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.18em;
}

.life-now__title {
  margin-top: var(--pr-space-1);
  color: var(--pr-text);
  font-size: clamp(18px, 2.2vw, 22px);
  overflow-wrap: anywhere;
}

.life-now__mode {
  padding: 2px 7px;
  border: 1px solid rgba(143, 211, 199, 0.5);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: 12px;
  white-space: nowrap;
}

.life-now__row {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  padding-top: var(--pr-space-2);
  border-top: 2px dashed var(--pr-line);
}

.life-now__label {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.life-now__text {
  color: var(--pr-muted);
  font-size: 13px;
  line-height: 1.7;
  overflow-wrap: anywhere;
}

.life-now__plan {
  color: var(--pr-lamp-soft);
  font-family: var(--pr-font-display);
  font-size: 16px;
}

.life-now__steps {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin: 2px 0 0;
  padding: 0;
  list-style: none;
  min-width: 0;
}

.life-now__step {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  color: var(--pr-muted);
  font-size: 12px;
}

.life-now__step-dot {
  width: 5px;
  height: 5px;
  flex: none;
  background: var(--pr-muted-2);
}

.life-now__step--running .life-now__step-dot {
  background: var(--pr-lamp);
}

.life-now__step--succeeded .life-now__step-dot {
  background: var(--pr-mint);
}

.life-now__step--failed .life-now__step-dot {
  background: var(--pr-coral);
}

.life-now__step--cancelled {
  opacity: 0.55;
}

.life-now__step-label {
  min-width: 0;
  overflow-wrap: anywhere;
}

.life-now__step-state {
  margin-left: auto;
  flex: none;
  color: var(--pr-muted-2);
  font-size: 12px;
}

.life-now__system {
  padding: 8px 10px;
  border: 1px dashed var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font-size: 13px;
  line-height: 1.7;
  overflow-wrap: anywhere;
}

.life-now__system > span {
  margin-right: 8px;
  color: var(--pr-coral);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.life-now__rhythm {
  color: var(--pr-muted-2);
  font-size: 12px;
  line-height: 1.6;
}

.life-now__level-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-top: var(--pr-space-2);
}

.life-now__level-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.life-now__level-options {
  display: inline-flex;
  flex: none;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
}

.life-now__level-option {
  padding: 4px 10px;
  border: 0;
  background: transparent;
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 13px;
  letter-spacing: 0.06em;
  cursor: pointer;
}

.life-now__level-option + .life-now__level-option {
  border-left: 2px solid var(--pr-line-strong);
}

.life-now__level-option.is-active {
  color: var(--pr-bg-deep);
  background: var(--pr-coral);
}

.life-now__level-option:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}

.life-now__level-option:focus-visible {
  outline: 2px solid var(--pr-coral);
  outline-offset: 2px;
}

.life-now__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-top: var(--pr-space-2);
  border-top: 2px dashed var(--pr-line);
}

.life-now__hint {
  color: var(--pr-muted-2);
  font-size: 12px;
  line-height: 1.6;
}

.pet-layout {
  display: grid;
  grid-template-columns: minmax(300px, 0.9fr) minmax(320px, 1.1fr);
  gap: var(--pr-space-4);
  align-items: start;
}

.pet-card {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
}

.pet-card__eyebrow {
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.2em;
}

.pet-card__name {
  font-size: 26px;
  color: var(--pr-text);
}

.pet-card__species {
  margin-top: var(--pr-space-1);
  color: var(--pr-muted);
  font-size: 13px;
}

.pet-card__portrait {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 216px;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  overflow: hidden;
}

.pet-card__image {
  width: 256px;
  height: 384px;
  background-image: url('/sprites/pet-whale.png');
  background-repeat: no-repeat;
  background-size: contain;
  background-position: center;
  image-rendering: pixelated;

}

@keyframes pet-card-frames {
  0%,
  24% {
    background-position: 0% 0%;
  }
  25%,
  49% {
    background-position: 33.333% 0%;
  }
  50%,
  74% {
    background-position: 66.667% 0%;
  }
  75%,
  100% {
    background-position: 100% 0%;
  }
}

.pet-card__stats {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg);
}

.pet-card__actions {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pr-space-2);
  align-items: stretch;
}

/* 说明文字放到按钮第二行：字号放大后按钮仍能一行三个，不会掉成 2+1 */
.pet-action {
  flex-direction: column;
  gap: 3px;
}

.pet-action__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.pet-card__note {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.pet-card__foot {
  padding-top: var(--pr-space-2);
  border-top: 2px dashed var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
}

.pet-side {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
  min-width: 0;
}

.speech-settings {
  display: grid;
  gap: 12px;
}

.speech-settings p {
  margin: 0;
  color: var(--pr-muted);
  font-size: 13px;
}

.ai-banner {
  display: flex;
  align-items: flex-start;
  gap: var(--pr-space-3);
  padding: var(--pr-space-3) var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
}

.ai-banner--online {
  border-color: var(--pr-mint);
}

.ai-banner--offline {
  border-color: var(--pr-lamp);
}

.ai-banner__actions {
  display: flex;
  flex: none;
  gap: var(--pr-space-2);
  margin-left: auto;
}

@media (max-width: 620px) {
  /* 窄屏：按钮换到第二行，避免说明文字被挤成三行 */
  .ai-banner {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    align-items: start;
  }

  .ai-banner__body {
    grid-column: 2;
  }

  .ai-banner__actions {
    grid-column: 1 / -1;
    margin-left: 0;
  }
}

.ai-banner__body {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  min-width: 0;
}

.ai-banner__title {
  color: var(--pr-text);
  font-family: var(--pr-font-display);
  font-size: 15px;
}

.ai-banner--online .ai-banner__title {
  color: var(--pr-mint);
}

.ai-banner--offline .ai-banner__title {
  color: var(--pr-lamp);
}

.ai-banner__desc {
  color: var(--pr-muted);
  font-size: 13px;
  overflow-wrap: anywhere;
}

.pet-diary {
  margin-top: var(--pr-space-5);
}

.memory-panel {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
}

.memory-panel__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pr-space-2);
}

.memory-panel__title {
  font-size: 18px;
}

.memory-stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pr-space-2);
  margin: 0;
}

.memory-stats > div {
  padding: var(--pr-space-2);
  border-top: 2px solid var(--pr-line);
  background: var(--pr-bg);
}

.memory-stats dt,
.memory__hint {
  color: var(--pr-muted);
  font-size: 13px;
  line-height: 1.5;
}

.memory-stats dd {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 18px;
  margin: 4px 0 0;
}

.memory-retention summary {
  cursor: pointer;
  color: var(--pr-muted);
  font-size: 13px;
  padding-block: 4px;
}

.memory-form {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding-bottom: var(--pr-space-3);
  border-bottom: 2px dashed var(--pr-line);
}

.memory-form__foot {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--pr-space-2);
}

.memory-form__counter {
  margin-right: auto;
  color: var(--pr-muted-2);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.memory-panel__error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 2px dashed var(--pr-danger);
  color: var(--pr-danger);
  font-size: 14px;
}

/* 记忆可能长期累积：列表自己滚动，避免整页被越撑越长。 */
.memory-list {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  max-height: min(56vh, 480px);
  overflow-y: auto;
  overscroll-behavior: contain;
  padding-right: 4px;
}

.memory {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 1px solid var(--pr-line);
  background: var(--pr-bg);
}

.memory[data-tier='CORE'] {
  border-inline-start: 3px solid var(--pr-lamp);
}

.memory__head {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  /* 叠放标签的遮挡底色与记忆面板底色一致（叠压处不露底） */
  --tag-stack-bg: var(--pr-surface);
}

.memory__time {
  margin-left: auto;
  color: var(--pr-muted-2);
  font-size: 12px;
}

.memory__content {
  color: var(--pr-text);
  font-size: 14px;
  line-height: 1.7;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.memory__foot {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  justify-content: flex-end;
}

@media (max-width: 900px) {
  .pet-layout {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 390px) {
  .pet-card,
  .memory-panel,
  .life-now {
    padding: var(--pr-space-3);
  }

  .pet-card__actions {
    grid-template-columns: 1fr;
  }

  .life-now__foot {
    align-items: flex-start;
  }
}
</style>
