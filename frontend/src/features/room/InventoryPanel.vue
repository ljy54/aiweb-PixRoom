<script setup lang="ts">
import { computed, ref } from 'vue'
import type { PixelComponent } from '@/types/component'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import PixelTooltip from '@/components/ui/PixelTooltip.vue'
import { CATEGORY_LABELS, LAYER_LABELS } from '@/lib/roomStyles'

const props = withDefaults(defineProps<{ components: PixelComponent[]; loading?: boolean; disabled?: boolean }>(), {
  loading: false,
  disabled: false,
})

const emit = defineEmits<{ use: [component: PixelComponent] }>()

const categories = ['ALL', 'FURNITURE', 'WALL', 'FLOOR', 'TOY'] as const
const activeCategory = ref<(typeof categories)[number]>('ALL')
const keyword = ref('')

const filtered = computed(() => {
  const list = activeCategory.value === 'ALL'
    ? props.components
    : props.components.filter((item) => item.category === activeCategory.value)
  const q = keyword.value.trim()
  if (!q) return list
  return list.filter((item) => item.name.includes(q) || item.tags.some((tag) => tag.includes(q)))
})

/** 库存格子的像素 tooltip 文案：组件名 / 占地 / 图层（替代原生 title） */
function tooltipText(component: PixelComponent): string {
  const layerLabel = LAYER_LABELS[component.layer] ?? `L${component.layer}`
  return `${component.name}\n占地 ${component.footprintW}×${component.footprintH} · 图层 ${layerLabel}`
}
</script>

<template>
  <section class="inventory" aria-label="我的组件库存">
    <header class="inventory__head">
      <div>
        <h2 class="inventory__title">我的库存</h2>
        <p class="inventory__sub">{{ components.length }} 个组件</p>
      </div>
      <RouterLink to="/studio" class="inventory__studio">＋ 去工坊</RouterLink>
    </header>

    <div class="inventory__filters" role="tablist" aria-label="组件类别">
      <button
        v-for="category in categories"
        :key="category"
        class="inventory__filter"
        :class="{ 'inventory__filter--active': activeCategory === category }"
        :aria-selected="activeCategory === category"
        role="tab"
        @click="activeCategory = category"
      >
        {{ category === 'ALL' ? '全部' : CATEGORY_LABELS[category] }}
      </button>
    </div>

    <input v-model="keyword" class="inventory__search" type="search" placeholder="搜索组件 / 标签" aria-label="搜索我的组件" />

    <div v-if="loading" class="inventory__state"><AppSpinner label="加载库存" /></div>
    <AppEmpty
      v-else-if="filtered.length === 0"
      title="这里还空空的"
      description="去像素工坊画一个家具，或到探索页使用别人的组件。"
    >
      <template #action>
        <RouterLink to="/studio" class="inventory__link">打开像素工坊</RouterLink>
      </template>
    </AppEmpty>
    <div v-else class="inventory__grid" role="region" aria-label="库存组件列表" tabindex="0">
      <PixelTooltip
        v-for="component in filtered"
        :key="component.id"
        :text="tooltipText(component)"
      >
        <button
          class="inventory__item"
          :disabled="disabled"
          @click="emit('use', component)"
        >
          <span class="inventory__thumb">
            <PixelSprite :pixel="component.pixel" :scale="2" />
          </span>
          <span class="inventory__name">{{ component.name }}</span>
          <span class="inventory__meta">{{ component.footprintW }}×{{ component.footprintH }}</span>
          <span class="inventory__add" aria-hidden="true">＋</span>
        </button>
      </PixelTooltip>
    </div>
  </section>
</template>

<style scoped>
.inventory {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  min-height: 0;
}

.inventory__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-2);
}

.inventory__title {
  font-size: 16px;
  color: var(--pr-text);
}

.inventory__sub {
  color: var(--pr-muted-2);
  font-size: 13px;
}

.inventory__studio {
  font-family: var(--pr-font-display);
  font-size: 12px;
  color: var(--pr-lamp);
  white-space: nowrap;
}

.inventory__filters {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.inventory__filter {
  padding: 4px 7px;
  border: 1px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.inventory__filter--active {
  color: var(--pr-bg-deep);
  background: var(--pr-mint);
  border-color: var(--pr-mint);
}

.inventory__search {
  width: 100%;
  padding: 6px 8px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
  color: var(--pr-text);
  font-size: 13px;
}

.inventory__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(72px, 1fr));
  gap: 6px;
  max-height: min(320px, 38vh);
  overflow-y: auto;
  overscroll-behavior-y: contain;
  scrollbar-gutter: stable;
  padding-right: 2px;
}

.inventory__grid:focus-visible {
  outline: 2px solid var(--pr-mint);
  outline-offset: 2px;
}

/* tooltip 包装作为网格项：可收缩，按钮撑满格子，保持原网格视觉 */
.inventory__grid > .pixel-tooltip {
  min-width: 0;
}

.inventory__item {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 8px 4px 6px;
  width: 100%;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  transition:
    border-color var(--pr-transition),
    transform var(--pr-transition);
}

.inventory__item:hover:not(:disabled) {
  border-color: var(--pr-lamp);
  transform: translateY(-2px);
}

.inventory__item:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.inventory__thumb {
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
}

.inventory__name {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  max-width: 100%;
  overflow: hidden;
  overflow-wrap: anywhere;
  font-size: 13px;
  line-height: 1.35;
  color: var(--pr-text);
}

.inventory__meta {
  font-size: 12px;
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
}

.inventory__add {
  position: absolute;
  top: 2px;
  right: 4px;
  color: var(--pr-lamp);
  font-size: 13px;
}

.inventory__state {
  padding: var(--pr-space-4);
}

.inventory__link {
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 13px;
}
</style>
