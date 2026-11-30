<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch, type Ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import AppButton from '@/components/ui/AppButton.vue'
import AppConfirm from '@/components/ui/AppConfirm.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppSkeleton from '@/components/ui/AppSkeleton.vue'
import AppTag from '@/components/ui/AppTag.vue'
import AppTagStack from '@/components/ui/AppTagStack.vue'
import AppTextarea from '@/components/ui/AppTextarea.vue'
import RecoveryEmailPanel from '@/features/auth/RecoveryEmailPanel.vue'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import ViewSwitch from '@/components/ui/ViewSwitch.vue'
import { prefersReducedMotion, useFlipMorph, type FlipMorphController } from '@/motion'
import { componentsApi } from '@/api/components'
import { roomApi } from '@/api/room'
import type { PixelComponent } from '@/types/component'
import { ApiError } from '@/api/http'
import { useInventoryQuery, useMyComponentsQuery } from '@/queries/useComponents'
import { queryKeys } from '@/queries/keys'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { formatDate } from '@/lib/format'
import { CATEGORY_LABELS } from '@/lib/roomStyles'

const auth = useAuthStore()
const ui = useUiStore()
const router = useRouter()
const queryClient = useQueryClient()

const nickname = ref(auth.user?.nickname ?? '')
const bio = ref(auth.user?.bio ?? '')
const fieldErrors = ref<Record<string, string>>({})
const saving = ref(false)
const logoutOpen = ref(false)

watch(
  () => auth.user,
  (user) => {
    if (!user) return
    nickname.value = user.nickname
    bio.value = user.bio ?? ''
  },
  { immediate: true },
)

const initial = computed(() => (auth.user?.nickname ?? '?').slice(0, 1))

async function saveProfile() {
  if (saving.value) return
  const trimmed = nickname.value.trim()
  fieldErrors.value = {}
  if (!trimmed) {
    fieldErrors.value = { nickname: '昵称不能为空' }
    return
  }
  saving.value = true
  try {
    await auth.updateMe({ nickname: trimmed, bio: bio.value.trim() })
    ui.toast('资料已更新', 'success')
  } catch (error) {
    if (error instanceof ApiError && error.fieldErrors) fieldErrors.value = error.fieldErrors
    ui.toast(errorMessage(error), 'error')
  } finally {
    saving.value = false
  }
}

const {
  data: myComponentsData,
  isPending: minePending,
  isError: mineError,
  error: mineErrorObj,
  refetch: refetchMine,
} = useMyComponentsQuery()
const {
  data: inventoryData,
  isPending: inventoryPending,
  isError: inventoryError,
  error: inventoryErrorObj,
  refetch: refetchInventory,
} = useInventoryQuery()

const myComponents = computed(() => myComponentsData.value?.records ?? [])
const myTotal = computed(() => myComponentsData.value?.total ?? 0)
const inventory = computed(() => inventoryData.value ?? [])
const mineErrorText = computed(() => errorMessage(mineErrorObj.value))
const inventoryErrorText = computed(() => errorMessage(inventoryErrorObj.value))

/* ---------- 我的组件 / 我的库存：卡片（默认）/ 紧凑 两视图，各自独立 FLIP + 350ms 锁 ---------- */
type GridView = 'card' | 'compact'

const gridViewOptions: Array<{ value: GridView; label: string }> = [
  { value: 'card', label: '卡片' },
  { value: 'compact', label: '紧凑' },
]

const mineView = ref<GridView>('card')
const mineSwitching = ref(false)
const mineGridEl = ref<HTMLElement | null>(null)
const mineFlip = useFlipMorph(mineGridEl)

const inventoryView = ref<GridView>('card')
const inventorySwitching = ref(false)
const inventoryGridEl = ref<HTMLElement | null>(null)
const inventoryFlip = useFlipMorph(inventoryGridEl)

const gridLockTimers: Array<ReturnType<typeof window.setTimeout>> = []

function isCompactViewport(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
  return window.matchMedia('(max-width: 639px)').matches
}

/** 通用视图切换：capture → 改 view → play（320ms steps(5)）→ 350ms 锁；reduced-motion / 小屏直接切换 */
async function switchGridView(
  next: GridView,
  current: Ref<GridView>,
  switching: Ref<boolean>,
  flip: FlipMorphController,
): Promise<void> {
  if (next === current.value || switching.value) return
  if (prefersReducedMotion() || isCompactViewport()) {
    current.value = next
    return
  }
  switching.value = true
  const startedAt = performance.now()
  flip.capture()
  current.value = next
  // try/finally：WAAPI 异常也释放切换锁
  try {
    await flip.play()
  } finally {
    const remaining = Math.max(0, 350 - (performance.now() - startedAt))
    gridLockTimers.push(
      window.setTimeout(() => {
        switching.value = false
      }, remaining),
    )
  }
}

function onMineViewChange(value: string): void {
  void switchGridView(value as GridView, mineView, mineSwitching, mineFlip)
}

function onInventoryViewChange(value: string): void {
  void switchGridView(value as GridView, inventoryView, inventorySwitching, inventoryFlip)
}

onBeforeUnmount(() => {
  for (const timer of gridLockTimers) window.clearTimeout(timer)
})

const publishingId = ref<number | null>(null)
const removal = ref<PixelComponent | null>(null)
const removalOpen = ref(false)
const removing = ref(false)
const inventoryRemoval = ref<PixelComponent | null>(null)
const inventoryRemovalOpen = ref(false)
const removingInventory = ref(false)
async function removeInventory() {
  if (!inventoryRemoval.value || removingInventory.value) return
  removingInventory.value = true
  try {
    await componentsApi.removeInventory(inventoryRemoval.value.id)
    await queryClient.invalidateQueries({ queryKey: queryKeys.inventory })
    inventoryRemovalOpen.value = false
    ui.toast('已从库存移除', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    removingInventory.value = false
  }
}
function requestRemoval(component: PixelComponent) {
  removal.value = component
  removalOpen.value = true
}
async function removeComponent() {
  const component = removal.value
  if (!component || removing.value) return
  removing.value = true
  try {
    if (component.status === 'DRAFT') {
      const room = await roomApi.get()
      if (room.placements.some((p) => p.componentId === component.id)) {
        ui.toast('这个组件还在小屋中，请先从房间移除并保存，再删除组件', 'info')
        return
      }
    }
    await componentsApi.remove(component.id)
    removalOpen.value = false
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.myComponents }),
      queryClient.invalidateQueries({ queryKey: queryKeys.inventory }),
      queryClient.invalidateQueries({ queryKey: ['components', 'list'] }),
    ])
    ui.toast(component.status === 'DRAFT' ? '组件已删除' : '组件已下架', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    removing.value = false
  }
}
const statusLabels: Record<string, string> = {
  DRAFT: '草稿',
  ACTIVE: '已发布',
  HIDDEN: '已隐藏',
}

function statusTone(status: string): 'lamp' | 'mint' | 'danger' {
  if (status === 'DRAFT') return 'lamp'
  if (status === 'ACTIVE') return 'mint'
  return 'danger'
}

/** 组件卡标签 → AppTagStack 数据；沿用原先「最多展示 3 个标签」的语义 */
function tagStack(tags: string[]): Array<{ text: string }> {
  return tags.slice(0, 3).map((text) => ({ text }))
}

async function publishComponent(id: number) {
  if (publishingId.value !== null) return
  publishingId.value = id
  try {
    await componentsApi.publish(id)
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.myComponents }),
      queryClient.invalidateQueries({ queryKey: queryKeys.inventory }),
    ])
    ui.toast('组件已发布到社区广场', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    publishingId.value = null
  }
}

function goRoom() {
  ui.toast('到房间的库存里拖入组件就能使用', 'info')
  void router.push('/room')
}

async function logout() {
  logoutOpen.value = false
  await auth.logout()
  ui.toast('已退出登录', 'success')
  await router.push('/login')
}
</script>

<template>
  <section class="page profile-page">
    <header class="page-head">
      <div>
        <p class="page-head__eyebrow">MY SPACE</p>
        <h1 class="page-head__title">我的像素小屋</h1>
        <p class="page-head__desc">管理个人资料、自己创作的组件，以及从社区带回的库存。</p>
      </div>
      <RouterLink class="page-head__back" to="/room">← 返回房间</RouterLink>
    </header>

    <div class="profile-layout">
      <section class="profile-card pixel-frame" aria-label="个人资料">
        <div class="profile-card__avatar">
          <img
            v-if="auth.user?.avatarUrl"
            class="profile-card__avatar-image pixelated"
            :src="auth.user.avatarUrl"
            :alt="auth.user.nickname + ' 的头像'"
            width="72"
            height="72"
          />
          <span v-else class="profile-card__avatar-initial" aria-hidden="true">{{ initial }}</span>
        </div>

        <div class="profile-card__head">
          <h2 class="profile-card__name">{{ auth.user?.nickname }}</h2>
          <p class="profile-card__username">
            @{{ auth.user?.username }}
            <AppTag v-if="auth.isAdmin" tone="coral">ADMIN</AppTag>
          </p>
        </div>

        <form class="profile-form" @submit.prevent="saveProfile">
          <AppInput
            v-model="nickname"
            label="昵称"
            :maxlength="20"
            :error="fieldErrors.nickname"
            :disabled="saving"
          />
          <AppTextarea
            v-model="bio"
            label="简介"
            placeholder="介绍一下你的像素小屋和宠物"
            :rows="3"
            :maxlength="160"
            :error="fieldErrors.bio"
            :disabled="saving"
          />
          <div class="profile-form__foot">
            <span class="profile-form__counter">{{ bio.length }} / 160</span>
            <AppButton type="submit" :loading="saving">保存资料</AppButton>
          </div>
        </form>

        <RecoveryEmailPanel v-if="auth.user && auth.user.username.toLowerCase() !== 'demo'" />
        <div class="profile-card__actions">
          <RouterLink v-if="auth.isAdmin" class="profile-card__link" to="/admin">进入管理端 →</RouterLink>
          <AppButton variant="danger" size="sm" @click="logoutOpen = true">
            <AppIcon name="logout" :size="14" />
            退出登录
          </AppButton>
        </div>
      </section>

      <div class="profile-side">
        <section class="panel pixel-frame" aria-labelledby="my-components-title">
          <header v-reveal class="panel__head">
            <h2 id="my-components-title" class="panel__title">我的组件</h2>
            <div class="panel__tools">
              <span class="panel__count">共 {{ myTotal }} 个</span>
              <ViewSwitch
                :model-value="mineView"
                :options="gridViewOptions"
                label="切换我的组件视图"
                :disabled="mineSwitching"
                @update:model-value="onMineViewChange"
              />
            </div>
            <p class="sr-only" role="status">我的组件当前视图：{{ mineView === 'card' ? '卡片' : '紧凑' }}</p>
          </header>

          <!-- loading：与真实网格同栅格的卡片骨架，加载完成后不跳动 -->
          <div v-if="minePending" role="status">
            <span class="sr-only">组件加载中</span>
            <div class="component-grid" aria-hidden="true">
              <div v-for="index in 6" :key="index" class="component-card component-card--skeleton">
                <AppSkeleton variant="block" height="88px" />
                <AppSkeleton variant="line" :lines="2" />
                <AppSkeleton variant="line" width="62%" />
              </div>
            </div>
          </div>
          <div v-else-if="mineError" class="panel__error" role="alert">
            <p>{{ mineErrorText }}</p>
            <AppButton variant="ghost" size="sm" @click="refetchMine()">重试</AppButton>
          </div>
          <AppEmpty
            v-else-if="myComponents.length === 0"
            title="还没有自己的组件"
            description="去工坊画一个 16×16 的小物件，发布后就会出现在这里。"
          >
            <template #icon><AppIcon name="brush" :size="22" /></template>
            <template #action>
              <RouterLink class="panel__cta" to="/studio">去工坊创作 →</RouterLink>
            </template>
          </AppEmpty>
          <ul
            v-else
            ref="mineGridEl"
            class="component-grid"
            :class="{
              'component-grid--compact': mineView === 'compact',
              'is-switching': mineSwitching,
            }"
          >
            <li
              v-for="component in myComponents"
              :key="component.id"
              class="component-card"
              :data-flip-key="component.id"
            >
              <div class="component-card__preview pixel-dots" aria-hidden="true">
                <PixelSprite :pixel="component.pixel" :scale="4" />
              </div>
              <div class="component-card__body">
                <div class="component-card__title-row">
                  <h3 class="component-card__name">{{ component.name }}</h3>
                  <AppTag :tone="statusTone(component.status)">
                    {{ statusLabels[component.status] ?? component.status }}
                  </AppTag>
                </div>
                <p class="component-card__meta">
                  {{ CATEGORY_LABELS[component.category] ?? component.category }} · 使用
                  {{ component.usageCount }} 次 · {{ formatDate(component.createdAt) }}
                </p>
                <div class="component-card__tags">
                  <AppTagStack :tags="tagStack(component.tags)" :max="2" label="组件标签" />
                </div>
              </div>
              <div class="component-card__actions">
                <template v-if="component.status === 'DRAFT'">
                  <AppButton
                    size="sm"
                    :loading="publishingId === component.id"
                    :disabled="publishingId !== null"
                    @click="publishComponent(component.id)"
                  >
                    发布
                  </AppButton>
                  <RouterLink class="component-card__edit" :to="'/studio/' + component.id">
                    编辑
                  </RouterLink>
                </template>
                <RouterLink
                  v-else-if="component.status === 'ACTIVE'"
                  class="component-card__edit"
                  to="/explore"
                >
                  去社区看看
                </RouterLink>
                <span v-else class="component-card__note">已下架或隐藏</span>
                <AppButton v-if="component.status !== 'HIDDEN'" size="sm" variant="danger"
                  :disabled="publishingId !== null || removing" @click="requestRemoval(component)">
                  {{ component.status === 'DRAFT' ? '删除组件' : '下架组件' }}
                </AppButton>
              </div>
            </li>
          </ul>
        </section>

        <section class="panel pixel-frame" aria-labelledby="inventory-title">
          <header v-reveal class="panel__head">
            <h2 id="inventory-title" class="panel__title">我的库存</h2>
            <div class="panel__tools">
              <span class="panel__count">共 {{ inventory.length }} 个</span>
              <ViewSwitch
                :model-value="inventoryView"
                :options="gridViewOptions"
                label="切换我的库存视图"
                :disabled="inventorySwitching"
                @update:model-value="onInventoryViewChange"
              />
            </div>
            <p class="sr-only" role="status">我的库存当前视图：{{ inventoryView === 'card' ? '卡片' : '紧凑' }}</p>
          </header>

          <div v-if="inventoryPending" role="status">
            <span class="sr-only">库存加载中</span>
            <div class="component-grid" aria-hidden="true">
              <div v-for="index in 6" :key="index" class="component-card component-card--skeleton">
                <AppSkeleton variant="block" height="88px" />
                <AppSkeleton variant="line" :lines="2" />
                <AppSkeleton variant="line" width="62%" />
              </div>
            </div>
          </div>
          <div v-else-if="inventoryError" class="panel__error" role="alert">
            <p>{{ inventoryErrorText }}</p>
            <AppButton variant="ghost" size="sm" @click="refetchInventory()">重试</AppButton>
          </div>
          <AppEmpty
            v-else-if="inventory.length === 0"
            title="库存还是空的"
            description="去社区逛逛，使用别人分享的组件，它们会出现在你的库存里。"
          >
            <template #icon><AppIcon name="grid" :size="22" /></template>
            <template #action>
              <RouterLink class="panel__cta" to="/explore">去社区逛逛 →</RouterLink>
            </template>
          </AppEmpty>
          <ul
            v-else
            ref="inventoryGridEl"
            class="component-grid"
            :class="{
              'component-grid--compact': inventoryView === 'compact',
              'is-switching': inventorySwitching,
            }"
          >
            <li
              v-for="component in inventory"
              :key="component.id"
              class="component-card"
              :data-flip-key="component.id"
            >
              <div class="component-card__preview pixel-dots" aria-hidden="true">
                <PixelSprite :pixel="component.pixel" :scale="4" />
              </div>
              <div class="component-card__body">
                <h3 class="component-card__name">{{ component.name }}</h3>
                <p class="component-card__meta">
                  {{ CATEGORY_LABELS[component.category] ?? component.category }} · 作者
                  {{ component.author.nickname }}
                </p>
                <div class="component-card__tags">
                  <AppTagStack :tags="tagStack(component.tags)" :max="2" label="组件标签" />
                </div>
              </div>
              <div class="component-card__actions">
                <AppButton size="sm" variant="soft" @click="goRoom">去房间使用</AppButton>
                <AppButton size="sm" variant="danger" :disabled="removingInventory"
                  @click="inventoryRemoval = component; inventoryRemovalOpen = true">移出库存</AppButton>
              </div>
            </li>
          </ul>
        </section>
      </div>
    </div>

    <AppConfirm v-model:open="removalOpen" :title="removal?.status === 'DRAFT' ? '删除组件' : '下架组件'"
      :message="removal?.status === 'DRAFT' ? `确定删除「${removal?.name}」吗？删除后无法恢复。` : `确定下架「${removal?.name}」吗？社区将不再展示，已有房间里的摆放会保留。`"
      :confirm-text="removal?.status === 'DRAFT' ? '确认删除' : '确认下架'" danger :loading="removing" @confirm="removeComponent" />
    <AppConfirm
      v-model:open="inventoryRemovalOpen"
      title="移出库存"
      :message="`确定将「${inventoryRemoval?.name}」移出库存吗？已摆在房间里的组件会保留，组件原作和其他人的库存不受影响。`"
      confirm-text="确认移出" danger :loading="removingInventory" @confirm="removeInventory"
    />
    <AppConfirm
      v-model:open="logoutOpen"
      title="退出登录"
      message="退出后需要重新登录才能继续布置房间。确认退出吗？"
      confirm-text="退出"
      danger
      @confirm="logout"
    />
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
  color: var(--pr-muted);
  font-size: 14px;
}

.page-head__back {
  color: var(--pr-mint);
  font-size: 13px;
}

.profile-layout {
  display: grid;
  grid-template-columns: minmax(280px, 0.85fr) minmax(0, 1.5fr);
  gap: var(--pr-space-4);
  align-items: start;
}

.profile-card {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
}

.profile-card__avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 72px;
  height: 72px;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  overflow: hidden;
}

.profile-card__avatar-image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  image-rendering: pixelated;
}

.profile-card__avatar-initial {
  font-family: var(--pr-font-display);
  font-size: 30px;
  color: var(--pr-lamp);
}

.profile-card__head {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
}

.profile-card__name {
  font-size: 22px;
  overflow-wrap: anywhere;
}

.profile-card__username {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 13px;
}

.profile-form {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding-top: var(--pr-space-3);
  border-top: 2px dashed var(--pr-line);
}

.profile-form__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
}

.profile-form__counter {
  color: var(--pr-muted-2);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.profile-card__actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-top: var(--pr-space-3);
  border-top: 2px dashed var(--pr-line);
}

.profile-card__link {
  color: var(--pr-mint);
  font-size: 13px;
}

.profile-side {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
  min-width: 0;
}

.panel {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
}

.panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.panel__tools {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.panel__title {
  font-size: 18px;
}

.panel__count {
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 13px;
}

.panel__error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 2px dashed var(--pr-danger);
  color: var(--pr-danger);
  font-size: 14px;
}

.panel__cta {
  color: var(--pr-mint);
  font-size: 14px;
}

.panel__cta:hover {
  color: var(--pr-lamp);
}

/* 组件与库存会持续变多：网格自己滚动，页面高度不被列表拖长。 */
.component-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
  gap: var(--pr-space-3);
  max-height: min(54vh, 520px);
  overflow-y: auto;
  overscroll-behavior: contain;
  padding-right: 4px;
}

.component-card {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg);
  border-radius: var(--pr-radius);
  min-width: 0;
}

.component-card__preview {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 88px;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  overflow: hidden;
}

.component-card__body {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  flex: 1;
  min-width: 0;
}

.component-card__title-row {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  justify-content: space-between;
  flex-wrap: wrap;
}

.component-card__name {
  font-size: 15px;
  overflow-wrap: anywhere;
}

.component-card__meta {
  color: var(--pr-muted);
  font-size: 12px;
  overflow-wrap: anywhere;
}

.component-card__tags {
  display: flex;
  align-items: center;
  gap: var(--pr-space-1);
  flex-wrap: wrap;
}

.component-card__actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-top: var(--pr-space-2);
  border-top: 1px dashed var(--pr-line);
}

.component-card__edit {
  color: var(--pr-mint);
  font-size: 13px;
}

.component-card__note {
  color: var(--pr-muted-2);
  font-size: 12px;
}

/*
 * 切换锁期间（350ms）：网格不接收指针 + 裁剪飞行中的卡片，
 * 避免 FLIP 中途误点发布/删除等操作按钮。
 */
.component-grid.is-switching {
  pointer-events: none;
  overflow: clip;
}

/* ---------- 紧凑视图：单列横排（左预览 + 中信息 + 右操作） ---------- */
.component-grid--compact {
  grid-template-columns: minmax(0, 1fr);
  gap: var(--pr-space-2);
}

.component-grid--compact > li.component-card {
  display: grid;
  grid-template-columns: 88px minmax(0, 1fr) auto;
  align-items: center;
  gap: var(--pr-space-3);
  padding: var(--pr-space-2) var(--pr-space-3);
}

.component-grid--compact .component-card__preview {
  height: 64px;
}

.component-grid--compact .component-card__body {
  gap: var(--pr-space-1);
}

.component-grid--compact .component-card__title-row {
  justify-content: flex-start;
}

.component-grid--compact .component-card__actions {
  flex-direction: column;
  align-items: stretch;
  gap: var(--pr-space-1);
  padding-top: 0;
  border-top: none;
}

@media (max-width: 900px) {
  .profile-layout {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 390px) {
  .profile-card,
  .panel {
    padding: var(--pr-space-3);
  }

  .component-grid {
    grid-template-columns: 1fr;
  }
}

/* 紧凑视图窄屏：预览缩到 64px，操作区换到第二行，390px 不横向溢出 */
@media (max-width: 480px) {
  .component-grid--compact > li.component-card {
    grid-template-columns: 64px minmax(0, 1fr);
    gap: var(--pr-space-2) var(--pr-space-3);
  }

  .component-grid--compact .component-card__preview {
    height: 56px;
  }

  .component-grid--compact .component-card__actions {
    grid-column: 1 / -1;
    flex-direction: row;
    flex-wrap: wrap;
    padding-top: var(--pr-space-2);
    border-top: 1px dashed var(--pr-line);
  }
}
</style>
