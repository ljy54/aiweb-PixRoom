<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppTag from '@/components/ui/AppTag.vue'
import { aiApi } from '@/api/ai'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import type { AiModelInfo, AiTestResult, UserAiSetting } from '@/types/ai'

const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const ui = useUiStore()

type Provider = UserAiSetting['provider']
type VisionMode = 'auto' | 'on' | 'off'

const PROVIDERS = [
  {
    value: 'ZHIPU',
    label: '智谱 GLM',
    baseUrl: 'https://open.bigmodel.cn/api/paas',
    completionsPath: '/v4/chat/completions',
    model: '',
    hint: '智谱开放平台 Key，形如 xxxxxx.xxxxxx',
  },
  {
    value: 'DEEPSEEK',
    label: 'DeepSeek',
    baseUrl: 'https://api.deepseek.com',
    completionsPath: '/chat/completions',
    model: '',
    hint: 'DeepSeek 开放平台 Key；模型名建议先点「自动识别模型」',
  },
  {
    value: 'OPENAI',
    label: 'OpenAI',
    baseUrl: 'https://api.openai.com',
    completionsPath: '/v1/chat/completions',
    model: '',
    hint: 'OpenAI Key（需可访问的网络环境）',
  },
  {
    value: 'OLLAMA',
    label: 'Ollama 本地',
    baseUrl: 'http://127.0.0.1:11434',
    completionsPath: '/v1/chat/completions',
    model: '',
    hint: '本地 Ollama：Key 可填任意占位符（如 ollama）',
  },
  {
    value: 'CUSTOM',
    label: '自定义 OpenAI 兼容',
    baseUrl: '',
    completionsPath: '/v1/chat/completions',
    model: '',
    hint: '任何兼容 /chat/completions 的服务',
  },
] as const

const VISION_OPTIONS = [
  { value: 'auto', label: '自动判断（按模型名）' },
  { value: 'on', label: '支持图片输入' },
  { value: 'off', label: '仅文字' },
]

/** 与后端 ModelCatalog 保持同一套名称启发式；仅作界面提示，最终以后端为准。 */
function looksVisionCapable(id: string): boolean {
  return /vision|vl|glm-4(?:\.\d+)?v|glm-4v|gpt-4o|gpt-4\.1|gpt-5|gemini|claude-3|claude-(sonnet|opus|haiku)-4|qwen[^/]*-vl|llava|pixtral|internvl|minicpm-v|deepseek-vl|deepseek[^/]*vision/i.test(
    id,
  )
}

const provider = ref<Provider>('ZHIPU')
const baseUrl = ref('')
const completionsPath = ref('')
const model = ref('')
const apiKey = ref('')
const maskedKey = ref('')
const configured = ref(false)
const source = ref<'USER' | 'SERVER' | 'OFFLINE'>('OFFLINE')
const visionMode = ref<VisionMode>('auto')
const loading = ref(false)
const saving = ref(false)
const testing = ref(false)
const detecting = ref(false)
const error = ref('')
const modelsError = ref('')
const testResult = ref<AiTestResult | null>(null)
const detectedModels = ref<AiModelInfo[]>([])
const detectedModelsPath = ref('')

const providerOptions = PROVIDERS.map((item) => ({ value: item.value, label: item.label }))
const visionOptions = VISION_OPTIONS
const currentProvider = () => PROVIDERS.find((item) => item.value === provider.value) ?? PROVIDERS[0]
const modelOptions = computed(() =>
  detectedModels.value.map((item) => ({
    value: item.id,
    label: item.vision ? item.id + '（可看图片）' : item.id,
  })),
)
const visionModelCount = computed(() => detectedModels.value.filter((item) => item.vision).length)
const autoVision = computed(() => looksVisionCapable(model.value))
/** 模型列表若声明了能力，优先信列表；否则按名称启发式。 */
const detectedModel = computed(() => detectedModels.value.find((item) => item.id === model.value.trim()))
const effectiveVision = computed(() =>
  visionMode.value === 'auto'
    ? (detectedModel.value?.vision ?? autoVision.value)
    : visionMode.value === 'on',
)
const modelInDetectedList = computed(
  () => !detectedModels.value.length || detectedModels.value.some((item) => item.id === model.value.trim()),
)
const keyRequiredForDetect = computed(
  () => !configured.value && !apiKey.value.trim(),
)

function onProviderChange(value: string) {
  provider.value = value as Provider
  const preset = PROVIDERS.find((item) => item.value === value)
  if (preset) {
    baseUrl.value = preset.baseUrl
    completionsPath.value = preset.completionsPath
  }
  // 不再把模板模型写死；模型由「自动识别」或手动填写决定。
  model.value = ''
  detectedModels.value = []
  detectedModelsPath.value = ''
  modelsError.value = ''
}

async function load() {
  loading.value = true
  error.value = ''
  testResult.value = null
  detectedModels.value = []
  detectedModelsPath.value = ''
  modelsError.value = ''
  try {
    const setting = await aiApi.setting()
    provider.value = setting.provider
    baseUrl.value = setting.baseUrl
    completionsPath.value = setting.completionsPath
    model.value = setting.model
    maskedKey.value = setting.maskedKey
    configured.value = setting.configured
    source.value = setting.source
    visionMode.value = setting.supportsVision === true ? 'on' : setting.supportsVision === false ? 'off' : 'auto'
    apiKey.value = ''
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

/** 读取 Key 下的模型列表；silent 用于打开对话框后的自动识别，不弹错误。 */
async function detectModels(silent = false) {
  if (detecting.value) return
  detecting.value = true
  modelsError.value = ''
  if (!silent) testResult.value = null
  try {
    const result = await aiApi.models({
      provider: provider.value,
      baseUrl: baseUrl.value.trim(),
      completionsPath: completionsPath.value.trim(),
      apiKey: apiKey.value.trim() || undefined,
    })
    detectedModels.value = result.models
    detectedModelsPath.value = result.modelsPath
    if (!result.models.length) {
      modelsError.value = '没有读取到模型；可以手动填写模型名称。'
      return
    }
    if (!model.value.trim()) {
      const preferred = result.models.find((item) => item.vision) ?? result.models[0]
      if (preferred) model.value = preferred.id
    }
  } catch (e) {
    if (!silent) modelsError.value = errorMessage(e)
  } finally {
    detecting.value = false
  }
}

async function save(): Promise<boolean> {
  if (!baseUrl.value.trim() || !completionsPath.value.trim() || !model.value.trim()) {
    error.value = '请填写接口地址、补全路径和模型名称；不知道模型名时可以先点「自动识别模型」'
    return false
  }
  if (!configured.value && !apiKey.value.trim()) {
    error.value = '首次配置需要填写 API Key'
    return false
  }
  saving.value = true
  error.value = ''
  try {
    const setting = await aiApi.saveSetting({
      provider: provider.value,
      baseUrl: baseUrl.value.trim(),
      completionsPath: completionsPath.value.trim(),
      model: model.value.trim(),
      apiKey: apiKey.value.trim(),
      // auto 保持 null：后端会用模型列表能力探测，避免把一次识别结果固化成手动覆盖。
      supportsVision: visionMode.value === 'auto' ? null : visionMode.value === 'on',
    })
    maskedKey.value = setting.maskedKey
    configured.value = setting.configured
    source.value = setting.source
    visionMode.value = setting.supportsVision === true ? 'on' : setting.supportsVision === false ? 'off' : 'auto'
    apiKey.value = ''
    ui.toast('模型配置已保存', 'success')
    emit('saved')
    return true
  } catch (e) {
    error.value = errorMessage(e)
    return false
  } finally {
    saving.value = false
  }
}

async function testConnection() {
  testing.value = true
  testResult.value = null
  error.value = ''
  try {
    if (apiKey.value.trim() || !configured.value) {
      const saved = await save()
      if (!saved) return
    }
    testResult.value = await aiApi.test()
    ui.toast(testResult.value.message, testResult.value.ok ? 'success' : 'error')
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    testing.value = false
  }
}

async function clearSetting() {
  saving.value = true
  error.value = ''
  try {
    await aiApi.clearSetting()
    configured.value = false
    maskedKey.value = ''
    apiKey.value = ''
    source.value = 'OFFLINE'
    detectedModels.value = []
    detectedModelsPath.value = ''
    modelsError.value = ''
    ui.toast('已清除自定义模型，将使用服务器配置或离线模式', 'success')
    emit('saved')
    await load()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    saving.value = false
  }
}

watch(open, async (value) => {
  if (!value) return
  applyZhipuPresetForEmptyForm()
  await load()
  // 已保存过 Key 时自动识别一次，让用户直接看到可用模型；失败时静默保留手填入口。
  if (configured.value) void detectModels(true)
})

function applyZhipuPresetForEmptyForm() {
  const preset = PROVIDERS[0]
  if (!baseUrl.value) baseUrl.value = preset.baseUrl
  if (!completionsPath.value) completionsPath.value = preset.completionsPath
}
</script>

<template>
  <AppDialog v-model:open="open" title="AI 接入设置" description="填写你自己的模型 Key；只加密保存在服务端，不会回传浏览器" width="min(640px, 94vw)">
    <div v-if="loading" class="ai-setting__loading">读取配置中……</div>
    <div v-else class="ai-setting">
      <div class="ai-setting__source">
        <AppTag :tone="source === 'USER' ? 'mint' : source === 'SERVER' ? 'blue' : 'coral'">
          {{ source === 'USER' ? '正在使用我的模型' : source === 'SERVER' ? '正在使用服务器默认模型' : '当前为离线陪伴模式' }}
        </AppTag>
        <AppTag :tone="effectiveVision ? 'mint' : 'default'">
          {{ effectiveVision ? '可看图片' : '仅文字' }}
        </AppTag>
        <span v-if="maskedKey" class="small muted">已保存 Key：{{ maskedKey }}（留空表示不修改）</span>
      </div>

      <AppSelect
        :model-value="provider"
        label="服务商"
        :options="providerOptions"
        @update:model-value="onProviderChange"
      />
      <p class="ai-setting__hint">{{ currentProvider()?.hint }}</p>

      <AppInput v-model="baseUrl" label="接口地址 Base URL" placeholder="https://open.bigmodel.cn/api/paas" />
      <AppInput v-model="completionsPath" label="补全路径" placeholder="/v4/chat/completions" />
      <AppInput
        v-model="apiKey"
        type="password"
        label="API Key"
        :placeholder="configured ? '留空则保持已保存的 Key' : '粘贴你的 API Key'"
        autocomplete="off"
      />

      <div class="ai-setting__detect-row">
        <AppButton
          size="sm"
          variant="soft"
          :loading="detecting"
          :disabled="keyRequiredForDetect"
          @click="detectModels(false)"
        >
          自动识别模型
        </AppButton>
        <span class="ai-setting__hint">
          读取这个 Key 可用的模型列表，不会保存配置
        </span>
      </div>
      <p v-if="detectedModels.length" class="ai-setting__ok" role="status">识别到 {{ detectedModels.length }} 个模型<template v-if="visionModelCount">，其中 {{ visionModelCount }} 个可看图片</template> · 列表路径 {{ detectedModelsPath }}</p>
      <p v-if="modelsError" class="ai-setting__warn" role="status">{{ modelsError }}</p>

      <AppSelect
        v-if="modelOptions.length"
        v-model="model"
        label="识别到的模型（选择后填入模型名称）"
        :options="modelOptions"
      />
      <AppInput
        v-model="model"
        label="模型名称"
        :placeholder="currentProvider()?.model || '点「自动识别模型」或手动填写'"
      />
      <p v-if="detectedModels.length && !modelInDetectedList" class="ai-setting__warn">
        当前模型名不在识别到的列表中；仍可手动使用，或从上方列表选择。
      </p>

      <AppSelect v-model="visionMode" label="图片能力" :options="visionOptions" />
      <p class="ai-setting__hint">
        <template v-if="visionMode === 'auto'">
          <template v-if="detectedModel">
            自动判断：模型列表显示这个模型{{ detectedModel.vision ? '支持' : '不支持' }}图片输入。
          </template>
          <template v-else>
            自动判断：{{ autoVision ? '这个模型名通常支持图片输入' : '按模型名判断为仅文字' }}。部分服务商不返回能力信息，可手动设为「支持图片输入」。
          </template>
        </template>
        <template v-else>
          已手动指定：{{ effectiveVision ? '支持图片输入' : '仅文字' }}。
        </template>
      </p>

      <p v-if="error" class="ai-setting__error" role="alert">{{ error }}</p>
      <p v-if="testResult" class="ai-setting__test" :class="{ 'ai-setting__test--fail': !testResult.ok }" role="status">
        {{ testResult.ok ? '✓ ' : '✗ ' }}{{ testResult.message }}
        <span v-if="testResult.ok" class="muted">（{{ testResult.model }} · {{ testResult.latencyMs }}ms）</span>
      </p>
      <details class="ai-setting__notes">
        <summary>安全与额度说明</summary>
        <p class="ai-setting__note">
          安全：Key 使用 AES-GCM 加密后存库，接口只返回末四位掩码；不会写入日志或前端存储。
          未配置时自动回退服务器配置，仍不可用则进入离线陪伴模式。
        </p>
        <p class="ai-setting__note">
          额度：服务器默认免费模型每天有次数限制；使用自己的 Key 不占用每日免费额度（服务商自身的限流或计费仍适用）。
        </p>
      </details>
    </div>

    <template #footer>
      <AppButton v-if="configured" variant="danger" :loading="saving" @click="clearSetting">清除我的 Key</AppButton>
      <AppButton variant="ghost" :loading="testing" @click="testConnection">测试连接</AppButton>
      <AppButton :loading="saving" @click="save">保存配置</AppButton>
    </template>
  </AppDialog>
</template>

<style scoped>
.ai-setting {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.ai-setting__loading {
  padding: var(--pr-space-5);
  color: var(--pr-muted);
  text-align: center;
}

.ai-setting__source {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-bottom: var(--pr-space-2);
  border-bottom: 2px solid var(--pr-line);
}

.ai-setting__hint {
  color: var(--pr-muted-2);
  font-size: 12px;
  line-height: 1.7;
}

.ai-setting__detect-row {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.ai-setting__ok,
.ai-setting__warn {
  padding: 8px 10px;
  border: 1px solid rgba(143, 211, 199, 0.45);
  color: var(--pr-mint);
  font-size: 13px;
}

.ai-setting__warn {
  border-color: rgba(242, 193, 78, 0.5);
  color: var(--pr-lamp-soft);
}

.ai-setting__error {
  padding: 8px 10px;
  border: 2px solid rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
  font-size: 13px;
}

.ai-setting__test {
  padding: 8px 10px;
  border: 1px solid rgba(143, 211, 167, 0.5);
  color: var(--pr-success);
  font-size: 13px;
}

.ai-setting__test--fail {
  border-color: rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
}

.ai-setting__note {
  color: var(--pr-muted-2);
  font-size: 13px;
  line-height: 1.7;
}

.ai-setting__notes {
  border-top: 1px solid var(--pr-line);
  padding-top: var(--pr-space-2);
}

.ai-setting__notes summary {
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-2xs);
  cursor: pointer;
}

.ai-setting__notes[open] summary {
  margin-bottom: var(--pr-space-2);
}
</style>
