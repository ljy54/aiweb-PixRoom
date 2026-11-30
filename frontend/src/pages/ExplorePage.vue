<script setup lang="ts">
import TemplateLibrary from '@/features/studio/TemplateLibrary.vue'
import { computed, onBeforeUnmount, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import AppButton from '@/components/ui/AppButton.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppSkeleton from '@/components/ui/AppSkeleton.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import PostCard from '@/features/community/components/PostCard.vue'
import ViewSwitch from '@/components/ui/ViewSwitch.vue'
import { prefersReducedMotion, useFlipMorph } from '@/motion'
import { useFeedInfinite } from '@/features/community/composables/useFeed'
import { useComponentSearch } from '@/features/community/composables/useComponentSearch'
import { componentsApi } from '@/api/components'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { CATEGORY_LABELS } from '@/lib/roomStyles'
import type { PostType } from '@/types/community'

const router = useRouter()
const ui = useUiStore()
const queryClient = useQueryClient()

const tabs: Array<{ value: PostType | 'ALL'; label: string }> = [
  { value: 'ALL', label: '全部' },
  { value: 'ROOM', label: '房间' },
  { value: 'COMPONENT', label: '组件' },
  { value: 'MOMENT', label: '瞬间' },
]

const activeType = ref<PostType | 'ALL'>('ALL')
const { items, isPending, isError, error, refetch, fetchNextPage, hasNextPage, isFetchingNextPage } =
  useFeedInfinite(() => activeType.value)

/* ---------- Feed 三视图：卡片（默认）/ 列表 / 叠放 ---------- */
type FeedView = 'card' | 'list' | 'pack'

const feedViewOptions: Array<{ value: FeedView; label: string }> = [
  { value: 'card', label: '卡片' },
  { value: 'list', label: '列表' },
  { value: 'pack', label: '叠放' },
]

const feedView = ref<FeedView>('card')
const feedViewSwitching = ref(false)
const feedEl = ref<HTMLElement | null>(null)
const { capture: captureFeed, play: playFeed } = useFlipMorph(feedEl)
const feedViewLabel = computed(
  () => feedViewOptions.find((option) => option.value === feedView.value)?.label ?? '卡片',
)

let feedLockTimer: number | undefined

function isCompactViewport(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
  return window.matchMedia('(max-width: 639px)').matches
}

/**
 * 切换 Feed 视图：capture 旧 rect → 改 view → play() 连续形变（320ms steps(5)）。
 * 期间 `feedViewSwitching` 锁 350ms（try/finally 保证释放）；reduced-motion 或 <640px 直接切换。
 * 注意：分页追加数据不调用 capture/play，因此「加载更多」不会触发 morph。
 */
async function switchFeedView(next: FeedView): Promise<void> {
  if (next === feedView.value || feedViewSwitching.value) return
  if (prefersReducedMotion() || isCompactViewport()) {
    feedView.value = next
    return
  }
  feedViewSwitching.value = true
  const startedAt = performance.now()
  captureFeed()
  feedView.value = next
  // try/finally：WAAPI/HMR 中途异常也一定释放切换锁，避免容器 pointer-events 永久卡死
  try {
    await playFeed()
  } finally {
    const remaining = Math.max(0, 350 - (performance.now() - startedAt))
    feedLockTimer = window.setTimeout(() => {
      feedViewSwitching.value = false
    }, remaining)
  }
}

function onFeedViewChange(value: string): void {
  void switchFeedView(value as FeedView)
}

onBeforeUnmount(() => {
  if (feedLockTimer !== undefined) window.clearTimeout(feedLockTimer)
})

const searchInput = ref('')
const activeSearch = ref('')
const searchPage = ref(1)
const {
  records: searchRecords,
  total: searchTotal,
  pageSize: searchPageSize,
  isPending: searchPending,
  isFetching: searchFetching,
  isError: searchError,
  error: searchErrorObj,
  refetch: refetchSearch,
} = useComponentSearch(() => activeSearch.value, () => searchPage.value)

const searchMode = computed(() => activeSearch.value.length > 0)
const searchTotalPages = computed(() =>
  Math.max(1, Math.ceil(searchTotal.value / Math.max(1, searchPageSize))),
)
const feedErrorText = computed(() => errorMessage(error.value))
const searchErrorText = computed(() => errorMessage(searchErrorObj.value))
const usingId = ref<number | null>(null)
const usedComponents = ref<Set<number>>(new Set())

function selectType(type: PostType | 'ALL') {
  activeType.value = type
}

function submitSearch() {
  const keyword = searchInput.value.trim()
  if (!keyword) {
    clearSearch()
    return
  }
  activeSearch.value = keyword
  searchPage.value = 1
}

function clearSearch() {
  searchInput.value = ''
  activeSearch.value = ''
  searchPage.value = 1
}

function changeSearchPage(next: number) {
  searchPage.value = Math.min(searchTotalPages.value, Math.max(1, next))
}

async function useComponent(id: number) {
  if (usingId.value !== null) return
  usingId.value = id
  try {
    await componentsApi.use(id)
    usedComponents.value = new Set(usedComponents.value).add(id)
    await queryClient.invalidateQueries({ queryKey: queryKeys.inventory })
    ui.toast('组件已加入我的库存，回房间即可使用', 'success')
  } catch (err) {
    ui.toast(errorMessage(err), 'error')
  } finally {
    usingId.value = null
  }
}
</script>

<template>
  <section class="page explore">
    <header class="page-head">
      <div>
        <p class="page-head__eyebrow">COMMUNITY</p>
        <h1 class="page-head__title">探索别人的小屋</h1>
        <p class="page-head__desc">
          看看大家布置的房间、画的组件和拍下的瞬间；喜欢的话，就带回自己的房间。
        </p>
      </div>
      <div class="page-head__actions">
        <AppButton variant="soft" @click="router.push('/room')">
          <AppIcon name="home" :size="15" />
          回我的房间
        </AppButton>
        <AppButton @click="router.push('/studio')">
          <AppIcon name="brush" :size="15" />
          去工坊
        </AppButton>
      </div>
    </header>

    <TemplateLibrary v-reveal />
    <div class="explore__toolbar">
      <div v-if="!searchMode" class="explore__tabs" role="tablist" aria-label="内容类型筛选">
        <button
          v-for="tab in tabs"
          :key="tab.value"
          type="button"
          role="tab"
          class="explore__tab"
          :class="{ 'explore__tab--active': activeType === tab.value }"
          :aria-selected="activeType === tab.value"
          @click="selectType(tab.value)"
        >
          {{ tab.label }}
        </button>
      </div>
      <form class="explore__search" role="search" @submit.prevent="submitSearch">
        <AppInput
          v-model="searchInput"
          class="explore__search-input"
          placeholder="搜索组件名称，例如：夜灯"
          aria-label="搜索组件"
        />
        <AppButton type="submit" variant="soft" :loading="searchFetching && searchMode">
          <AppIcon name="compass" :size="15" />
          搜索
        </AppButton>
        <AppButton v-if="searchMode" type="button" variant="ghost" @click="clearSearch">返回 Feed</AppButton>
      </form>
    </div>

    <template v-if="searchMode">
      <div v-reveal class="explore__section-title">
        <h2>组件搜索结果</h2>
        <span class="explore__hint">关键词「{{ activeSearch }}」· {{ searchTotal }} 个结果</span>
      </div>

      <AppSpinner v-if="searchPending" label="组件搜索中" variant="scene" />
      <div v-else-if="searchError" class="state-panel" role="alert">
        <p class="state-panel__text">{{ searchErrorText }}</p>
        <AppButton variant="ghost" size="sm" @click="refetchSearch()">重试</AppButton>
      </div>
      <AppEmpty
        v-else-if="searchRecords.length === 0"
        title="没有找到相关组件"
        description="换个关键词试试，或者回 Feed 逛逛。"
      >
        <template #icon><AppIcon name="grid" :size="22" /></template>
        <template #action>
          <AppButton variant="soft" @click="clearSearch">返回 Feed</AppButton>
        </template>
      </AppEmpty>
      <ul v-else class="search-grid">
        <li v-for="component in searchRecords" :key="component.id" class="search-card pixel-frame">
          <div class="search-card__preview pixel-dots" aria-hidden="true">
            <PixelSprite :pixel="component.pixel" :scale="4" />
          </div>
          <div class="search-card__body">
            <h3 class="search-card__name">{{ component.name }}</h3>
            <p class="search-card__meta">
              {{ CATEGORY_LABELS[component.category] ?? component.category }} ·
              {{ component.author.nickname }}
            </p>
            <div class="search-card__tags">
              <AppTag v-for="tag in component.tags.slice(0, 3)" :key="tag">{{ tag }}</AppTag>
              <AppTag tone="mint">使用 {{ component.usageCount }}</AppTag>
            </div>
          </div>
          <AppButton
            size="sm"
            variant="soft"
            block
            :disabled="usedComponents.has(component.id) || (usingId !== null && usingId !== component.id)"
            :loading="usingId === component.id"
            @click="useComponent(component.id)"
          >
            {{ usedComponents.has(component.id) ? '已在库存' : '使用组件' }}
          </AppButton>
        </li>
      </ul>

      <div v-if="!searchPending && !searchError && searchTotalPages > 1" class="explore__pager">
        <AppButton
          variant="ghost"
          size="sm"
          :disabled="searchPage <= 1"
          @click="changeSearchPage(searchPage - 1)"
        >
          上一页
        </AppButton>
        <span class="explore__hint">第 {{ searchPage }} / {{ searchTotalPages }} 页</span>
        <AppButton
          variant="ghost"
          size="sm"
          :disabled="searchPage >= searchTotalPages"
          @click="changeSearchPage(searchPage + 1)"
        >
          下一页
        </AppButton>
      </div>
    </template>

    <template v-else>
      <!-- loading：Feed 网格 6 张卡片骨架，保留 AppSpinner 作为搜索等次要加载态兜底 -->
      <div v-if="isPending" class="feed-skeleton" role="status">
        <span class="sr-only">社区内容加载中</span>
        <ul class="feed-grid" aria-hidden="true">
          <li v-for="index in 6" :key="index">
            <AppSkeleton variant="card" />
          </li>
        </ul>
      </div>
      <div v-else-if="isError" class="state-panel" role="alert">
        <p class="state-panel__text">{{ feedErrorText }}</p>
        <AppButton variant="ghost" size="sm" @click="refetch()">重新加载</AppButton>
      </div>
      <AppEmpty
        v-else-if="items.length === 0"
        title="这里还没有内容"
        description="社区还很安静。回房间布置一下，拍张照发布第一条吧。"
      >
        <template #icon><AppIcon name="compass" :size="22" /></template>
        <template #action>
          <div class="explore__empty-actions">
            <AppButton @click="router.push('/room')">去布置房间</AppButton>
            <AppButton variant="ghost" @click="router.push('/studio')">去工坊创作</AppButton>
          </div>
        </template>
      </AppEmpty>
      <template v-else>
        <div class="explore__viewbar">
          <div class="explore__viewbar-info">
            <h2 class="explore__viewbar-title">社区 Feed</h2>
            <span class="explore__hint">{{ items.length }} 条 · 「{{ feedViewLabel }}」视图</span>
          </div>
          <ViewSwitch
            :model-value="feedView"
            :options="feedViewOptions"
            label="切换 Feed 视图"
            :disabled="feedViewSwitching"
            @update:model-value="onFeedViewChange"
          />
          <p class="sr-only" role="status">当前视图：{{ feedViewLabel }}</p>
        </div>
        <ul
          ref="feedEl"
          v-reveal
          class="feed-grid"
          :class="['feed-grid--' + feedView, { 'is-switching': feedViewSwitching }]"
        >
          <li
            v-for="(post, index) in items"
            :key="post.id"
            :data-flip-key="post.id"
            :style="{ '--card-index': index % 3 }"
          >
            <PostCard :post="post" :layout="feedView === 'list' ? 'row' : 'card'" />
          </li>
        </ul>
        <div class="explore__more">
          <AppButton
            v-if="hasNextPage"
            variant="soft"
            :loading="isFetchingNextPage"
            @click="fetchNextPage()"
          >
            加载更多
          </AppButton>
          <p v-else class="explore__hint">已经看到全部内容啦</p>
        </div>
      </template>
    </template>

    <footer class="explore__foot">
      <RouterLink to="/room">← 回我的房间</RouterLink>
      <RouterLink to="/pet">看看我的宠物</RouterLink>
    </footer>
  </section>
</template>

<style scoped>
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
  max-width: 560px;
  color: var(--pr-muted);
  font-size: 14px;
}

.page-head__actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.explore__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
}

.explore__tabs {
  display: flex;
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  flex-wrap: wrap;
}

.explore__tab {
  padding: var(--pr-space-2) var(--pr-space-4);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
  border-right: 2px solid var(--pr-line);
  letter-spacing: 0.06em;
}

.explore__tab:last-child {
  border-right: none;
}

.explore__tab:hover {
  color: var(--pr-text);
}

.explore__tab--active {
  background: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

.explore__search {
  display: flex;
  align-items: flex-end;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  min-width: min(420px, 100%);
}

.explore__search-input {
  flex: 1 1 200px;
  min-width: 160px;
}

.explore__section-title {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.explore__section-title h2 {
  font-size: 18px;
}

.explore__hint {
  color: var(--pr-muted-2);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.explore__viewbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
}

.explore__viewbar-info {
  display: flex;
  align-items: baseline;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
  min-width: 0;
}

.explore__viewbar-title {
  font-size: 16px;
}

.feed-grid,
.search-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: var(--pr-space-4);
  min-width: 0;
}

.feed-grid > li {
  display: flex;
  min-width: 0;
}

.feed-grid > li > * {
  width: 100%;
}

/*
 * 切换锁期间（350ms）：容器不接收指针 + 裁剪飞行中的卡片，
 * 避免 FLIP 飞行中的卡片被快速连点误命中跳转帖子详情。
 */
.feed-grid.is-switching {
  pointer-events: none;
  overflow: clip;
}

/* ---------- 列表视图：单列横条（PostCard layout="row"） ---------- */
.feed-grid--list {
  grid-template-columns: minmax(0, 1fr);
  gap: var(--pr-space-2);
}

/* ---------- 叠放视图：三列错位卡墙 ---------- */
.feed-grid--pack {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pr-space-4);
  padding: var(--pr-space-2);
}

/*
 * 位移/旋转放在卡片（<li> 的子元素）上，<li> 只作为 FLIP 的身份/几何锚点：
 * WAAPI 动画的 transform 与这里的 translate/rotate 长属性互不抢值，形变结束不跳帧；
 * --card-index = index % 3（按行 0/4/8px 阶梯 + 0/1.5°/3° 旋转）。
 */
.feed-grid--pack > li {
  position: relative;
  z-index: 0;
}

.feed-grid--pack > li > .post-card {
  translate: calc(var(--card-index, 0) * 4px) 0;
  rotate: calc(var(--card-index, 0) * 1.5deg);
  transition:
    translate var(--pr-dur-slow) var(--pr-ease-step-2),
    rotate var(--pr-dur-slow) var(--pr-ease-step-2);
}

/* hover / 键盘焦点：该卡归位并压到邻卡上方 */
.feed-grid--pack > li:hover,
.feed-grid--pack > li:focus-within {
  z-index: 1;
}

.feed-grid--pack > li:hover > .post-card,
.feed-grid--pack > li:focus-within > .post-card {
  translate: 0 0;
  rotate: 0deg;
}

.search-grid > li {
  min-width: 0;
}

.search-card {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  height: 100%;
}

.search-card__preview {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 96px;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  overflow: hidden;
}

.search-card__body {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  flex: 1;
}

.search-card__name {
  font-size: 16px;
  overflow-wrap: anywhere;
}

.search-card__meta {
  color: var(--pr-muted);
  font-size: 13px;
}

.search-card__tags {
  display: flex;
  align-items: center;
  gap: var(--pr-space-1);
  flex-wrap: wrap;
  margin-top: var(--pr-space-1);
}

.state-panel {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-3);
  padding: var(--pr-space-6);
  border: 2px dashed var(--pr-danger);
  text-align: center;
}

.state-panel__text {
  color: var(--pr-danger);
  font-size: 14px;
}

.explore__empty-actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  justify-content: center;
}

.explore__more {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-2);
  padding: var(--pr-space-4) 0;
}

.explore__pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
  padding: var(--pr-space-3) 0;
}

.explore__foot {
  display: flex;
  align-items: center;
  gap: var(--pr-space-4);
  flex-wrap: wrap;
  padding-top: var(--pr-space-3);
  border-top: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
}

/* 减少动效：静态叠放偏移保留（不是动画），取消 hover 归位与过渡 */
@media (prefers-reduced-motion: reduce) {
  .feed-grid--pack > li > .post-card {
    transition: none;
  }

  .feed-grid--pack > li:hover > .post-card,
  .feed-grid--pack > li:focus-within > .post-card {
    translate: calc(var(--card-index, 0) * 4px) 0;
    rotate: calc(var(--card-index, 0) * 1.5deg);
  }
}

@media (max-width: 900px) {
  .feed-grid--pack {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .page-head {
    align-items: flex-start;
  }

  .page-head__actions {
    width: 100%;
  }

  .page-head__actions > * {
    flex: 1;
  }

  .explore__search {
    min-width: 0;
    width: 100%;
  }

  .explore__viewbar {
    align-items: flex-start;
  }

  .feed-grid,
  .search-grid {
    grid-template-columns: 1fr;
  }

  .feed-grid--pack {
    grid-template-columns: 1fr;
    padding: 0;
  }

  /* 小屏直接切换视图（不做 FLIP）：叠放退化为顺序列表，取消静态错位与过渡，避免 4px 横向溢出 */
  .feed-grid--pack > li > .post-card {
    translate: none;
    rotate: none;
    transition: none;
  }

  .feed-grid--pack > li:hover > .post-card,
  .feed-grid--pack > li:focus-within > .post-card {
    translate: none;
    rotate: none;
  }
}
</style>