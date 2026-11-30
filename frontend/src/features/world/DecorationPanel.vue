<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { Cell, WorldPlacement, WorldScene } from '@/types/world'
import AppButton from '@/components/ui/AppButton.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import WorldAsset from './WorldAsset.vue'

const props = defineProps<{
  scene: WorldScene
  enabled: boolean
  busy: boolean
  selectedId: string | null
}>()
const emit = defineEmits<{
  settings: [boolean]
  add: [string, Cell]
  move: [string, Cell]
  remove: [string]
  undo: [string]
  restore: [string]
  select: [string | null]
  activity: [string]
}>()
const templates = [
  { code: 'shell', name: '贝壳' },
  { code: 'flowers', name: '小花束' },
  { code: 'pebbles', name: '鹅卵石' },
  { code: 'flag', name: '小旗' },
]
const template = ref('shell')
const x = ref(3)
const y = ref(7)
const removeTarget = ref<WorldPlacement | null>(null)
const confirmRemove = computed({
  get: () => !!removeTarget.value,
  set: (value: boolean) => {
    if (!value) removeTarget.value = null
  },
})
const active = computed(() => props.scene.placements.filter((p) => p.active))
const withdrawn = computed(() =>
  props.scene.placements.filter((p) => !p.active && p.source === 'PET' && p.kind === 'DECORATION'),
)
const selected = computed(() => active.value.find((p) => p.id === props.selectedId) ?? null)
watch(selected, (item) => {
  if (item) {
    x.value = item.x
    y.value = item.y
  }
})
function remove() {
  if (removeTarget.value) {
    emit('remove', removeTarget.value.id)
    removeTarget.value = null
  }
}
function pickTemplate(code: string) {
  template.value = code
  emit('select', null)
}
</script>

<template>
  <details class="world-panel decorations" :open="!!selectedId">
    <summary>
      <span>布置与收藏</span><span class="decorations__count">{{ active.length }} 件摆设</span>
    </summary>
    <div class="decorations__body">
      <label class="decorations__switch"
        ><input
          type="checkbox"
          :checked="enabled"
          :disabled="busy"
          @change="emit('settings', ($event.target as HTMLInputElement).checked)"
        /><span>让她为花园添一点小装饰</span></label
      >
      <p class="decorations__hint">每天最多两件，花园同时最多六件。你摆好的东西会一直保留。</p>
      <template v-if="scene.code === 'GARDEN'">
        <div class="decorations__picker" aria-label="可摆放的小装饰">
          <button
            v-for="item in templates"
            :key="item.code"
            :aria-pressed="template === item.code"
            :disabled="busy"
            @click="pickTemplate(item.code)"
          >
            <WorldAsset :template="item.code" /><span>{{ item.name }}</span>
          </button>
        </div>
        <div class="decorations__position">
          <label
            >横格<input
              v-model.number="x"
              type="number"
              min="0"
              :max="scene.width - (selected?.width ?? 1)" /></label
          ><label
            >纵格<input
              v-model.number="y"
              type="number"
              min="0"
              :max="scene.height - (selected?.height ?? 1)" /></label
          ><AppButton
            v-if="selected"
            size="sm"
            variant="lamp"
            :disabled="busy"
            @click="emit('move', selected.id, { x, y })"
            >{{
              selected.source === 'PET' && !selected.takenOver ? '接管并移动' : '移动到这里'
            }}</AppButton
          ><AppButton v-else size="sm" :disabled="busy" @click="emit('add', template, { x, y })"
            >放在这里</AppButton
          >
        </div>
        <p v-if="selected" class="decorations__hint">
          正在调整「{{ selected.name }}」。<button
            class="decorations__text"
            @click="emit('select', null)"
          >
            取消选择</button
          ><template v-if="selected.source === 'PET' && !selected.takenOver"
            >接管后，她不会再自动调整它。</template
          >
        </p>
        <AppButton
          v-if="selected?.kind === 'BUILDING'"
          size="sm"
          variant="soft"
          :disabled="busy"
          @click="emit('activity', selected.template === 'reading_pavilion' ? 'READ' : 'STARGAZE')"
          >{{
            selected.template === 'reading_pavilion' ? '在阅读亭读书' : '在平台看星星'
          }}</AppButton
        >
      </template>
      <p v-else class="decorations__hint">小装饰放在花园里。小屋里的家具请回到小屋布置。</p>
      <ul v-if="active.length" class="decorations__list">
        <li v-for="item in active" :key="item.id">
          <WorldAsset :template="item.template" />
          <div>
            <strong>{{ item.name }}</strong
            ><small
              >{{
                item.kind === 'BUILDING'
                  ? '一起建成'
                  : item.source === 'PET'
                    ? '她带来的'
                    : '你布置的'
              }}{{ item.takenOver ? ' · 已接管' : '' }}</small
            >
          </div>
          <div class="decorations__actions">
            <AppButton
              v-if="scene.code === 'GARDEN'"
              size="sm"
              variant="ghost"
              :disabled="busy"
              @click="emit('select', item.id)"
              >调整</AppButton
            ><AppButton
              v-if="item.source === 'PET' && item.kind === 'DECORATION' && !item.takenOver"
              size="sm"
              variant="ghost"
              :disabled="busy"
              @click="emit('undo', item.id)"
              >撤销</AppButton
            ><AppButton
              v-else
              size="sm"
              variant="danger"
              :disabled="busy"
              @click="removeTarget = item"
              >{{ item.kind === 'BUILDING' ? '拆除' : '移除' }}</AppButton
            >
          </div>
        </li>
      </ul>
      <p v-else class="decorations__empty">这里还没有摆设，留一点空间给以后的发现。</p>
      <template v-if="withdrawn.length"
        ><h4>收起来的小物件</h4>
        <ul class="decorations__list">
          <li v-for="item in withdrawn" :key="item.id">
            <WorldAsset :template="item.template" />
            <div>
              <strong>{{ item.name }}</strong
              ><small>{{ item.takenOver ? '接管后移除' : '已收起' }}</small>
            </div>
            <AppButton v-if="!item.takenOver" size="sm" variant="soft" :disabled="busy" @click="emit('restore', item.id)"
              >恢复</AppButton
            >
          </li>
        </ul></template
      >
    </div>
  </details>
  <AppDialog
    v-model:open="confirmRemove"
    :title="removeTarget?.kind === 'BUILDING' ? '拆除这座建筑？' : '收走这个摆设？'"
    :description="removeTarget?.name"
    ><p class="decorations__hint">
      {{
        removeTarget?.kind === 'BUILDING'
          ? '拆除后，这七天里她不会再提出同一座建筑。一起建造的记录仍会保留。'
          : '只会移除这一件摆设，其他布置会保留。'
      }}
    </p>
    <template #footer
      ><AppButton variant="ghost" @click="removeTarget = null">保留</AppButton
      ><AppButton variant="danger" :disabled="busy" @click="remove"
        >确认{{ removeTarget?.kind === 'BUILDING' ? '拆除' : '移除' }}</AppButton
      ></template
    ></AppDialog
  >
</template>

<style scoped>
.decorations {
  font-size: 13px;
}
.decorations summary {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 16px;
  cursor: pointer;
  font-family: var(--pr-font-display);
  color: var(--pr-text);
}
.decorations__count {
  color: var(--pr-muted);
}
.decorations__body {
  padding: 0 16px 16px;
}
.decorations__switch {
  display: flex;
  gap: 10px;
  align-items: center;
  line-height: 1.6;
  color: var(--pr-text);
}
.decorations__switch input {
  accent-color: var(--pr-mint);
  width: 16px;
  height: 16px;
}
.decorations__hint {
  color: var(--pr-muted);
  font-size: 13px;
  line-height: 1.8;
  margin: 8px 0 12px;
}
.decorations__picker {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
  margin: 16px 0;
}
.decorations__picker button {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
  padding: 8px 4px;
  color: var(--pr-muted);
  cursor: pointer;
}
.decorations__picker button[aria-pressed='true'] {
  border-color: var(--pr-mint);
  color: var(--pr-mint);
}
.decorations__picker svg {
  width: 40px;
  height: 40px;
}
.decorations__position {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  flex-wrap: wrap;
}
.decorations__position label {
  display: grid;
  gap: 5px;
  color: var(--pr-muted);
}
.decorations__position input {
  width: 72px;
  min-height: 32px;
  padding: 5px;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line-strong);
  color: var(--pr-text);
}
.decorations__text {
  border: 0;
  background: none;
  padding: 0;
  color: var(--pr-mint);
  text-decoration: underline;
  cursor: pointer;
}
.decorations__list {
  list-style: none;
  margin: 12px 0 0;
  padding: 0;
}
.decorations__list li {
  display: flex;
  align-items: center;
  gap: 10px;
  border-top: 1px solid var(--pr-line);
  padding: 10px 0;
}
.decorations__list svg {
  flex: none;
  width: 36px;
  height: 36px;
}
.decorations__list li > div:first-of-type {
  flex: 1;
  min-width: 0;
}
.decorations__list strong {
  display: block;
  font-weight: 400;
  color: var(--pr-text);
  line-height: 1.5;
}
.decorations__list small {
  display: block;
  font-size: 12px;
  line-height: 1.6;
  color: var(--pr-muted);
}
.decorations__actions {
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
  justify-content: flex-end;
}
.decorations__empty {
  color: var(--pr-muted-2);
  line-height: 1.8;
}
.decorations h4 {
  margin: 20px 0 6px;
  font: 14px var(--pr-font-display);
  color: var(--pr-mint);
}
@media (max-width: 480px) {
  .decorations__list li {
    flex-wrap: wrap;
  }
  .decorations__actions {
    width: 100%;
    justify-content: flex-start;
    padding-left: 46px;
  }
}
</style>
