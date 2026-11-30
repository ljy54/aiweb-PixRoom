<script setup lang="ts">
import ColorSlotsEditor from '@/features/studio/ColorSlotsEditor.vue'
import { applyColorSlots,type ColorSlots } from '@/features/studio/colorSlots'
import PartsEditor from '@/features/studio/PartsEditor.vue'
import {cloneParts,validateParts,type ComponentPart} from '@/scene/core/parts'

import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter, onBeforeRouteLeave } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import { componentsApi } from '@/api/components'
import { useComponentQuery } from '@/queries/useComponents'
import { queryKeys } from '@/queries/keys'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { clonePixel, emptyPixel, hasContent } from '@/lib/pixel'
import { LAYER_LABELS } from '@/lib/roomStyles'
import { PIXEL_TOOLS, type PixelTool } from '@/types/studio'
import type { PixelData } from '@/types/api'
import type { ComponentCategory, ComponentSaveRequest, PixelComponent } from '@/types/component'
import PixelCanvas from '@/components/pixel/PixelCanvas.vue'
import PixelToolbar from '@/components/pixel/PixelToolbar.vue'
import PalettePicker from '@/components/pixel/PalettePicker.vue'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import PixelPreview from '@/components/pixel/PixelPreview.vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppTag from '@/components/ui/AppTag.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppIcon from '@/components/ui/AppIcon.vue'

const route = useRoute()
const router = useRouter()
const queryClient = useQueryClient()
const auth = useAuthStore()
const ui = useUiStore()

const rawId = computed(()=>route.params.id)
const componentId = computed<number | null>(() => {
  if (!rawId.value) return null
  const value = Array.isArray(rawId.value) ? rawId.value[0] : rawId.value
  const parsed = Number(value)
  return Number.isFinite(parsed) ? parsed : null
})
const componentQuery = useComponentQuery(() => componentId.value)

const isTemplate=ref(false)
const colorSlots=ref<ColorSlots|null>(null)
const paletteSaved=ref('null')
const parts=ref<ComponentPart[]>([])
const pixel = ref<PixelData>(emptyPixel(16, 16))
const tool = ref<PixelTool>('pencil')
const colorIndex = ref(3)
const zoom = ref(20)
const name = ref('')
const category = ref<ComponentCategory>('FURNITURE')
const tagsText = ref('')
const footprintW = ref('1')
const footprintH = ref('1')
const layer = ref('3')
const canvasSize = ref('16')
const savedComponent = ref<PixelComponent | null>(null)
const undoStack = ref<PixelData[]>([])
const redoStack = ref<PixelData[]>([])
const saving = ref(false)
const publishing = ref(false)
const publishOpen = ref(false)
const publishedComponent = ref<PixelComponent | null>(null)

const loadedId = ref<number | null>(null)
const component = computed(() => savedComponent.value ?? componentQuery.data.value ?? null)
const isPublished = computed(() => component.value?.status === 'ACTIVE')
const isMine = computed(() => !component.value || component.value.author.id === auth.user?.id)
const readonly = computed(() => isPublished.value || !isMine.value)
const zoomOptions = computed<number[]>(() => (canvasSize.value === '32' ? [8, 12, 16] : [12, 20, 28]))
const canUndo = computed(() => undoStack.value.length > 0)
const canRedo = computed(() => redoStack.value.length > 0)
const hasDrawing = computed(() => hasContent(pixel.value))
const title = computed(() => (componentId.value ? '编辑像素组件' : '新建像素组件'))
const palette = computed({
  get: () => pixel.value.palette,
  set: (next: string[]) => {
    pixel.value = { ...pixel.value, palette: next }
  },
})

const categoryOptions = [
  { value: 'FURNITURE', label: '家具' },
  { value: 'WALL', label: '墙饰' },
  { value: 'FLOOR', label: '地面' },
  { value: 'TOY', label: '玩具' },
]

const layerOptions = [
  { value: '1', label: '地面层' },
  { value: '2', label: '墙面层' },
  { value: '3', label: '家具层' },
]

const sizeOptions = [
  { value: '16', label: '16 × 16' },
  { value: '32', label: '32 × 32' },
]

const footprintOptions = ['1', '2', '3', '4'].map((value) => ({ value, label: value + ' 格' }))

function loadFrom(componentValue: PixelComponent) {
  parts.value = cloneParts(componentValue.parts)
  pixel.value = clonePixel(componentValue.basePixel??componentValue.pixel)
  isTemplate.value=componentValue.isTemplate??false
  colorSlots.value=componentValue.colorSlots?JSON.parse(JSON.stringify(componentValue.colorSlots)):null
  paletteSaved.value=JSON.stringify(colorSlots.value)
  savedComponent.value=null
  name.value = componentValue.name
  category.value = componentValue.category
  tagsText.value = componentValue.tags.join('，')
  footprintW.value = String(componentValue.footprintW)
  footprintH.value = String(componentValue.footprintH)
  layer.value = String(componentValue.layer)
  canvasSize.value = componentValue.width === 32 ? '32' : '16'
  if (!(componentValue.width === 32 ? [8, 12, 16] : [12, 20, 28]).includes(zoom.value)) {
    zoom.value = componentValue.width === 32 ? 16 : 20
  }
  colorIndex.value = 3
  undoStack.value = []
  redoStack.value = []
  loadedId.value = componentValue.id
}

watch(
  () => componentQuery.data.value,
  (value) => {
    if (value && loadedId.value !== value.id) loadFrom(value)
  },
  { immediate: true },
)

// 发布新组件后会重挂载到 /studio/<id>?published=1：数据就绪后补开「组件已发布」弹窗并清掉参数
function restorePublishResult() {
  if (route.query.published !== '1' || !component.value) return
  publishedComponent.value = component.value
  publishOpen.value = true
  void router.replace({ path: route.path, query: {} })
}
watch([component, () => route.query.published], restorePublishResult)
onMounted(restorePublishResult)

watch(canvasSize, () => {
  if (!zoomOptions.value.includes(zoom.value)) {
    zoom.value = zoomOptions.value[zoomOptions.value.length - 1] ?? 16
  }
})

watch(category, (value) => {
  if (value === 'WALL') layer.value = '2'
  else if (value === 'FLOOR') layer.value = '1'
  else layer.value = '3'
})

function onCanvasUpdate(next: PixelData) {
  pixel.value = next
}

function onStrokeStart() {
  if (readonly.value) return
  undoStack.value.push(clonePixel(pixel.value))
  if (undoStack.value.length > 50) undoStack.value.shift()
  redoStack.value = []
}

function undo() {
  const previous = undoStack.value.pop()
  if (!previous) return
  redoStack.value.push(clonePixel(pixel.value))
  pixel.value = previous
}

function redo() {
  const next = redoStack.value.pop()
  if (!next) return
  undoStack.value.push(clonePixel(pixel.value))
  pixel.value = next
}

function clearCanvas() {
  if (readonly.value) return
  onStrokeStart()
  pixel.value = { ...pixel.value, data: new Array(pixel.value.width * pixel.value.height).fill(0) }
}

function resizeCanvas() {
  if (componentId.value || readonly.value) return
  const size = Number(canvasSize.value)
  const next = emptyPixel(size, size)
  next.palette = [...pixel.value.palette]
  for (let y = 0; y < Math.min(size, pixel.value.height); y++) {
    for (let x = 0; x < Math.min(size, pixel.value.width); x++) {
      next.data[y * size + x] = pixel.value.data[y * pixel.value.width + x] ?? 0
    }
  }
  undoStack.value.push(clonePixel(pixel.value))
  redoStack.value = []
  pixel.value = next
  if (size === 32) {
    footprintW.value = String(Math.min(4, Math.max(Number(footprintW.value), 2)))
    footprintH.value = String(Math.min(4, Math.max(Number(footprintH.value), 2)))
  }
}

function buildRequest(): ComponentSaveRequest {
  const tags = tagsText.value
    .split(/[,，\s]+/)
    .map((tag) => tag.trim())
    .filter(Boolean)
    .slice(0, 5)
  return {
    name: name.value.trim(),
    category: category.value,
    width: pixel.value.width,
    height: pixel.value.height,
    palette: [...pixel.value.palette],
    data: [...pixel.value.data],
    anchorX: Math.floor(pixel.value.width / 2),
    anchorY: pixel.value.height - 1,
    footprintW: Number(footprintW.value),
    footprintH: Number(footprintH.value),
    layer: Number(layer.value),
    tags,
    visibility: 'PUBLIC',
    parts: parts.value,
    isTemplate: isTemplate.value,
    colorSlots: colorSlots.value ?? {version:1,slots:[],values:{}},
  }
}

function validate(): boolean {
  const partError=validateParts(parts.value)
  if(partError){ui.toast(partError,'error');return false}
  if (!name.value.trim()) {
    ui.toast('请填写组件名称', 'error')
    return false
  }
  if (!hasDrawing.value) {
    ui.toast('画布还是空的，先画点什么吧', 'error')
    return false
  }
  return true
}

async function saveDraft(navigate = true): Promise<PixelComponent | null> {
  if (!validate()) return null
  saving.value = true
  try {
    if (componentId.value && component.value && isPublished.value) {
      ui.toast('已发布的组件不能直接修改，请创建 remix', 'error')
      return null
    }
    const request = buildRequest()
    // 刚创建后路由参数可能还没更新，用 savedComponent.id 兜底，避免重复创建草稿
    const existingId = componentId.value ?? savedComponent.value?.id ?? null
    const saved = existingId
      ? await componentsApi.update(existingId, request)
      : await componentsApi.create(request)
    savedComponent.value = saved
    paletteSaved.value=JSON.stringify(colorSlots.value)
    await queryClient.invalidateQueries({ queryKey: queryKeys.myComponents })
    await queryClient.invalidateQueries({ queryKey: queryKeys.inventory })
    ui.toast('草稿已保存', 'success')
    if (!componentId.value && navigate) {
      await router.replace('/studio/' + saved.id)
      await queryClient.invalidateQueries({ queryKey: ['components', 'detail'] })
    }
    return saved
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
    return null
  } finally {
    saving.value = false
  }
}

async function publish() {
  if (isPublished.value) {
    publishedComponent.value = component.value
    publishOpen.value = true
    return
  }
  publishing.value = true
  try {
    const isNewComponent = !componentId.value
    const saved = await saveDraft(false)
    if (!saved) return
    const result = await componentsApi.publish(saved.id)
    publishedComponent.value = result
    savedComponent.value = result
    await queryClient.invalidateQueries({ queryKey: queryKeys.myComponents })
    await queryClient.invalidateQueries({ queryKey: queryKeys.inventory })
    await queryClient.invalidateQueries({ queryKey: ['components', 'detail'] })
    if (isNewComponent) {
      // App.vue 以 route.path 为 key，跳转到 /studio/<id> 会重挂载本页；
      // 用 query 把「发布结果」带到新实例，避免弹窗一闪即逝
      await router.replace({ path: '/studio/' + result.id, query: { published: '1' } })
    } else {
      publishOpen.value = true
    }
    ui.toast('组件已发布', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    publishing.value = false
  }
}

async function createRemix() {
  if (!componentId.value) return
  publishing.value = true
  try {
    const remix = await componentsApi.remix(componentId.value)
    ui.toast('已创建 remix 草稿', 'success')
    await queryClient.invalidateQueries({ queryKey: queryKeys.myComponents })
    await queryClient.invalidateQueries({ queryKey: queryKeys.inventory })
    await router.push('/studio/' + remix.id)
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    publishing.value = false
  }
}

function goRoom() {
  publishOpen.value = false
  void router.push('/room')
}

function onKeydown(event: KeyboardEvent) {
  const target = event.target as HTMLElement | null
  if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) return
  const key = event.key.toLowerCase()
  if ((event.ctrlKey || event.metaKey) && key === 'z') {
    event.preventDefault()
    if (event.shiftKey) redo()
    else undo()
    return
  }
  const shortcuts: Record<string, PixelTool> = { b: 'pencil', e: 'eraser', g: 'fill', i: 'picker' }
  if (shortcuts[key]) tool.value = shortcuts[key]
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onUnmounted(() => window.removeEventListener('keydown', onKeydown))

function defineSlots(){colorSlots.value={version:1,slots:pixel.value.palette.slice(1,7).filter(c=>/^#[0-9a-f]{6}$/i.test(c)).map((color,i)=>({key:'color_'+(i+1),label:'色块 '+(i+1),paletteIndexes:[i+1],defaultColor:color})),values:{}}}
const paletteDirty=computed(()=>JSON.stringify(colorSlots.value)!==paletteSaved.value)
onBeforeRouteLeave(()=>!paletteDirty.value||window.confirm('配色还没有保存，确定离开吗？'))
function beforeUnload(event:BeforeUnloadEvent){if(paletteDirty.value){event.preventDefault();event.returnValue=''}}
onMounted(()=>window.addEventListener('beforeunload',beforeUnload))
onUnmounted(()=>window.removeEventListener('beforeunload',beforeUnload))

</script>

<template>
  <section class="studio">
    <header class="studio-head">
      <div>
        <button class="studio-head__back" type="button" @click="router.push('/room')">← 返回房间</button>
        <h1 class="studio-head__title">{{ title }}</h1>
        <p class="studio-head__meta">
          <span v-if="component" class="studio-head__status" :class="'studio-head__status--' + component.status">
            {{ component.status === 'DRAFT' ? '草稿' : component.status === 'ACTIVE' ? '已发布' : '已隐藏' }}
          </span>
          <span v-if="isPublished">已发布组件不可直接修改；如需调整请创建 remix。</span>
          <span v-else-if="component && !isMine">这不是你的组件，只能查看。</span>
          <span v-else>用铅笔、填充和取色画一个 16×16 的像素小物。</span>
        </p>
      </div>
      <div class="studio-head__actions">
        <AppButton variant="ghost" @click="router.push('/me')">我的组件</AppButton>
        <template v-if="isPublished">
          <AppButton variant="lamp" :loading="publishing" @click="createRemix">基于它创建 remix</AppButton>
        </template>
        <template v-else>
          <AppButton variant="bevel" :loading="saving" :disabled="readonly" @click="saveDraft()">保存草稿</AppButton>
          <AppButton :loading="publishing" :disabled="readonly" @click="publish">发布组件</AppButton>
        </template>
      </div>
    </header>

    <div v-if="componentId && componentQuery.isPending.value" class="studio__state"><AppSpinner label="打开组件" /></div>

    <div v-else class="studio-grid">
      <aside class="studio-panel studio-panel--tools">
        <h2 class="studio-panel__title">工具</h2>
        <PixelToolbar v-model:tool="tool" />
        <div class="studio-tools__history">
          <AppButton size="sm" variant="ghost" :disabled="!canUndo" @click="undo">撤销</AppButton>
          <AppButton size="sm" variant="ghost" :disabled="!canRedo" @click="redo">重做</AppButton>
          <AppButton size="sm" variant="ghost" :disabled="readonly" @click="clearCanvas">清空</AppButton>
        </div>
        <h2 class="studio-panel__title">调色板</h2>
        <PalettePicker v-model:selected="colorIndex" v-model:palette="palette" />
        <div class="studio-tools__size">
          <AppSelect
            v-model="canvasSize"
            label="画布尺寸"
            :options="sizeOptions"
            :disabled="!!componentId || readonly"
            @update:model-value="resizeCanvas"
          />
          <p class="studio-tools__hint">快捷键：B 铅笔 / E 橡皮 / G 填充 / I 取色；Ctrl+Z 撤销。</p>
        </div>
      </aside>

      <div class="studio-stage">
        <div class="studio-stage__canvas">
          <PixelCanvas
            v-model="pixel"
            :tool="tool"
            :color-index="colorIndex"
            :zoom="zoom"
            :readonly="readonly"
            @stroke-start="onStrokeStart"
          />
        </div>
        <div class="studio-stage__footer">
          <div class="studio-stage__zoom">
            <span class="small muted">缩放</span>
            <button
              v-for="value in zoomOptions"
              :key="value"
              class="studio-stage__zoom-button"
              :class="{ 'studio-stage__zoom-button--active': zoom === value }"
              type="button"
              @click="zoom = value"
            >
              {{ value }}
            </button>
          </div>
          <div class="studio-stage__preview">
            <PixelPreview :pixel="applyColorSlots(pixel,colorSlots)" :scale="1" label="1x 预览" size="sm" />
            <PixelPreview :pixel="applyColorSlots(pixel,colorSlots)" :scale="2" label="2x 预览" size="sm" />
            <PixelPreview :pixel="applyColorSlots(pixel,colorSlots)" :scale="4" label="4x 预览" size="sm" />
          </div>
        </div>
        <ColorSlotsEditor v-model="colorSlots" :pixel="pixel" :readonly="readonly" />
      </div>

      <aside class="studio-panel studio-panel--meta">
        <h2 class="studio-panel__title">组件信息</h2>
        <AppInput v-model="name" label="名称" :maxlength="20" placeholder="例如：夜灯、海报、圆地毯" :disabled="readonly" />
        <AppSelect v-model="category" label="类别" :options="categoryOptions" :disabled="readonly" />
        <AppInput v-model="tagsText" label="标签（逗号分隔，最多 5 个）" :disabled="readonly" placeholder="夜灯，暖色" />
        <div class="studio-meta__row">
          <AppSelect v-model.number="footprintW" label="占地宽" :options="footprintOptions" :disabled="readonly" />
          <AppSelect v-model.number="footprintH" label="占地高" :options="footprintOptions" :disabled="readonly" />
        </div>
        <AppSelect v-model.number="layer" label="放置图层" :options="layerOptions" :disabled="readonly" />
        <p class="studio-meta__hint">
          类别决定默认图层：墙饰贴在墙面，地面铺在地板，家具和玩具放在地面。占地范围 1-4 格。
        </p>

        <section class="studio-template-settings"><label><input v-model="isTemplate" type="checkbox" :disabled="readonly" /> 发布为可上色模板</label><AppButton v-if="!colorSlots?.slots.length" size="sm" variant="soft" :disabled="readonly" @click="defineSlots">从调色板定义色槽</AppButton><p v-if="component?.remixOf">源自社区原稿 · 原稿保留在作者的架子上</p></section>
        <PartsEditor v-model="parts" :pixel="pixel" :readonly="readonly" :interactions="component?.interactions" />
        <h2 class="studio-panel__title">房间内预览</h2>
        <div class="studio-room-preview">
          <div class="studio-room-preview__wall" />
          <div class="studio-room-preview__floor" />
          <div class="studio-room-preview__item">
            <PixelSprite :pixel="applyColorSlots(pixel,colorSlots)" :scale="4" />
          </div>
          <span class="studio-room-preview__label">{{ LAYER_LABELS[Number(layer)] }}层</span>
        </div>

        <div class="studio-meta__tags">
          <AppTag v-for="tag in tagsText.split(/[,，\s]+/).filter(Boolean).slice(0, 5)" :key="tag" tone="mint">{{ tag }}</AppTag>
        </div>
      </aside>
    </div>

    <AppDialog v-model:open="publishOpen" title="组件已发布" description="它已经进入你的库存和探索页" width="min(460px, 94vw)">
      <div class="publish-result">
        <div class="publish-result__preview">
          <PixelSprite v-if="publishedComponent" :pixel="publishedComponent.pixel" :scale="6" />
        </div>
        <p>
          <strong>{{ publishedComponent?.name }}</strong>
          已经发布到组件广场，其他用户可以「使用」它放进自己的房间。
        </p>
      </div>
      <template #footer>
        <AppButton variant="ghost" @click="router.push('/me')">查看我的组件</AppButton>
        <AppButton @click="goRoom">去房间使用</AppButton>
      </template>
    </AppDialog>
  </section>
</template>

<style scoped>
.studio-template-settings{display:grid;gap:12px;padding:16px;border:1px dashed var(--pr-line-strong);font-size:13px;color:var(--pr-muted)}

.studio {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
}

.studio-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-4);
  flex-wrap: wrap;
}

.studio-head__back {
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 13px;
}

.studio-head__back:hover {
  color: var(--pr-mint);
}

.studio-head__title {
  margin-top: 4px;
  font-size: clamp(22px, 2.4vw, 30px);
}

.studio-head__meta {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  margin-top: 4px;
  color: var(--pr-muted-2);
  font-size: 13px;
}

.studio-head__status {
  padding: 1px 6px;
  border: 1px solid var(--pr-line-strong);
  font-family: var(--pr-font-display);
  font-size: 12px;
}

.studio-head__status--DRAFT {
  color: var(--pr-lamp);
  border-color: rgba(242, 193, 78, 0.5);
}

.studio-head__status--ACTIVE {
  color: var(--pr-mint);
  border-color: rgba(143, 211, 199, 0.5);
}

.studio-head__actions {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.studio__state {
  padding: var(--pr-space-7);
}

.studio-grid {
  display: grid;
  grid-template-columns: 230px minmax(0, 1fr) 290px;
  gap: var(--pr-space-3);
  align-items: start;
}

.studio-panel {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
}

.studio-panel__title {
  font-size: 14px;
  color: var(--pr-lamp);
  letter-spacing: 0.08em;
}

.studio-tools__history {
  display: flex;
  gap: 4px;
}

.studio-tools__history :deep(.app-button) {
  flex: 1;
  padding: 6px 2px;
}

.studio-tools__size {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding-top: var(--pr-space-2);
  border-top: 2px solid var(--pr-line);
}

.studio-tools__hint {
  color: var(--pr-muted-2);
  font-size: 13px;
}

.studio-stage {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.studio-stage__canvas {
  display: grid;
  place-items: center;
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background:
    radial-gradient(circle at 50% 40%, rgba(242, 193, 78, 0.06), transparent 65%),
    var(--pr-bg-deep);
}

.studio-stage__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
  padding: var(--pr-space-2) var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
}

.studio-stage__zoom {
  display: flex;
  align-items: center;
  gap: 4px;
}

.studio-stage__zoom-button {
  padding: 3px 7px;
  border: 1px solid var(--pr-line);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
}

.studio-stage__zoom-button--active {
  border-color: var(--pr-lamp);
  color: var(--pr-lamp);
}

.studio-stage__preview {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
}

.studio-meta__row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--pr-space-2);
}

.studio-meta__hint {
  color: var(--pr-muted-2);
  font-size: 13px;
}

.studio-room-preview {
  position: relative;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  border: 2px solid var(--pr-bg-deep);
  background: var(--pr-wall-night);
}

.studio-room-preview__wall {
  position: absolute;
  inset: 0 0 38% 0;
  background: var(--pr-wall-night);
}

.studio-room-preview__floor {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 38%;
  background: var(--pr-floor-wood);
  background-image: repeating-linear-gradient(90deg, rgba(0, 0, 0, 0.15) 0 2px, transparent 2px 24px);
}

.studio-room-preview__item {
  position: absolute;
  left: 50%;
  bottom: 18%;
  transform: translateX(-50%);
  z-index: 2;
}

.studio-room-preview__label {
  position: absolute;
  left: 6px;
  bottom: 4px;
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 12px;
}

.studio-meta__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.publish-result {
  display: flex;
  gap: var(--pr-space-4);
  align-items: center;
}

.publish-result__preview {
  display: grid;
  place-items: center;
  min-width: 122px;
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background-color: var(--pr-bg-deep);
  background-image:
    linear-gradient(45deg, var(--pr-surface) 25%, transparent 25%),
    linear-gradient(-45deg, var(--pr-surface) 25%, transparent 25%);
  background-size: 12px 12px;
}

.publish-result p {
  color: var(--pr-muted);
  font-size: 14px;
}

.publish-result strong {
  color: var(--pr-text);
}

@media (max-width: 1100px) {
  .studio-grid {
    grid-template-columns: 220px minmax(0, 1fr);
  }

  .studio-panel--meta {
    grid-column: 1 / -1;
  }
}

@media (max-width: 760px) {
  .studio-grid {
    grid-template-columns: 1fr;
  }

  .studio-stage__canvas {
    padding: var(--pr-space-2);
  }
}
</style>
