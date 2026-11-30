<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import AppConfirm from '@/components/ui/AppConfirm.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppSkeleton from '@/components/ui/AppSkeleton.vue'
import AppTag from '@/components/ui/AppTag.vue'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import PostComments from '@/features/community/components/PostComments.vue'
import ReportDialog from '@/features/community/components/ReportDialog.vue'
import { usePostLike } from '@/features/community/composables/usePostLike'
import { usePostActions } from '@/features/community/composables/usePostActions'
import { POST_TYPE_LABELS, postTypePixel } from '@/features/community/lib/postMeta'
import { usePostQuery } from '@/queries/useFeed'
import { errorMessage } from '@/lib/errors'
import { formatDate } from '@/lib/format'
import { CATEGORY_LABELS, floorStyleMeta, wallStyleMeta } from '@/lib/roomStyles'

const route = useRoute()
const postId = computed(() => Number(route.params.id))
const { data: post, isPending, isError, error, refetch } = usePostQuery(() => postId.value)

const detail = computed(() => post.value ?? null)
const errorText = computed(() => errorMessage(error.value))
const typeLabel = computed(() => (detail.value ? POST_TYPE_LABELS[detail.value.type] : '帖子'))
const typeTone = computed<'lamp' | 'mint' | 'blue'>(() => {
  const type = detail.value?.type
  if (type === 'ROOM') return 'lamp'
  if (type === 'COMPONENT') return 'mint'
  return 'blue'
})
const fallbackPixel = computed(() => postTypePixel(detail.value?.type ?? 'ROOM'))
const mediaPixelScale = computed(() => {
  const component = detail.value?.component
  if (!component) return 20
  const longest = Math.max(component.width, component.height, 1)
  return Math.max(4, Math.floor(320 / longest))
})
const authorInitial = computed(() => (detail.value?.author.nickname ?? '?').slice(0, 1))
const isHiddenStatus = computed(() => detail.value !== null && detail.value.status !== 'ACTIVE')

const coverFailed = ref(false)
const componentAdded = ref(false)
const reportOpen = ref(false)
const confirmDeleteOpen = ref(false)

const { toggleLike, isPending: isLikePending } = usePostLike()
const {
  collectPending,
  usingComponent,
  remixing,
  removing,
  toggleCollect,
  useComponent,
  remixRoom,
  removePost,
} = usePostActions(() => postId.value)

function onLike() {
  const current = detail.value
  if (!current) return
  void toggleLike({ id: current.id, liked: current.liked, likeCount: current.likeCount })
}

function onCollect() {
  const current = detail.value
  if (!current) return
  void toggleCollect(current)
}

async function onUseComponent() {
  const componentId = detail.value?.componentId
  if (componentId === null || componentId === undefined) return
  componentAdded.value = await useComponent(componentId)
}

async function onRemix() {
  const roomId = detail.value?.roomId
  if (roomId === null || roomId === undefined) return
  await remixRoom(roomId)
}

async function onDelete() {
  await removePost()
  confirmDeleteOpen.value = false
}
</script>

<template>
  <section class="page post-page">
    <nav class="post-page__crumbs" aria-label="面包屑">
      <RouterLink to="/explore">← 返回社区</RouterLink>
    </nav>

    <!-- loading：按真实详情页栅格给出骨架，加载完成后布局不跳动 -->
    <div v-if="isPending" class="post-layout" role="status">
      <span class="sr-only">帖子加载中</span>
      <div class="post-media pixel-frame post-media--skeleton" aria-hidden="true">
        <AppSkeleton variant="block" height="100%" />
      </div>
      <div class="post-info" aria-hidden="true">
        <AppSkeleton variant="line" :lines="2" />
        <AppSkeleton variant="line" width="62%" />
        <AppSkeleton variant="line" :lines="3" />
        <AppSkeleton variant="block" height="120px" />
      </div>
    </div>

    <AppEmpty
      v-else-if="isError"
      title="帖子加载失败"
      :description="errorText"
    >
      <template #icon><AppIcon name="close" :size="22" /></template>
      <template #action>
        <div class="post-page__state-actions">
          <AppButton @click="refetch()">重新加载</AppButton>
          <AppButton variant="ghost" @click="$router.push('/explore')">返回社区</AppButton>
        </div>
      </template>
    </AppEmpty>

    <template v-else-if="detail">
      <div v-reveal class="post-layout">
        <div class="post-media pixel-frame">
          <img
            v-if="detail.coverUrl && !coverFailed"
            class="post-media__image pixelated"
            :src="detail.coverUrl"
            :alt="detail.title + ' 的封面图'"
            @error="coverFailed = true"
          />
          <div v-else-if="detail.component" class="post-media__pixel pixel-dots">
            <PixelSprite :pixel="detail.component.pixel" :scale="mediaPixelScale" />
          </div>
          <div v-else class="post-media__pixel pixel-dots">
            <PixelSprite :pixel="fallbackPixel" :scale="20" />
          </div>
        </div>

        <div class="post-info">
          <header class="post-info__head">
            <div class="post-info__tags">
              <AppTag :tone="typeTone">{{ typeLabel }}</AppTag>
              <AppTag v-if="isHiddenStatus" tone="danger">已下架 · 仅作者可见</AppTag>
            </div>
            <h1 class="post-info__title">{{ detail.title }}</h1>
            <div class="post-info__meta">
              <img
                v-if="detail.author.avatarUrl"
                class="post-info__avatar pixelated"
                :src="detail.author.avatarUrl"
                :alt="detail.author.nickname + ' 的头像'"
                width="28"
                height="28"
              />
              <span v-else class="post-info__avatar post-info__avatar--initial" aria-hidden="true">
                {{ authorInitial }}
              </span>
              <span class="post-info__author">{{ detail.author.nickname }}</span>
              <span class="post-info__dot" aria-hidden="true">·</span>
              <time>{{ formatDate(detail.createdAt) }}</time>
            </div>
          </header>

          <div class="post-info__actions" aria-label="帖子操作">
            <AppButton
              variant="soft"
              size="sm"
              :loading="isLikePending(detail.id)"
              @click="onLike"
            >
              <AppIcon name="heart" :size="14" />
              {{ detail.liked ? '已点赞' : '点赞' }}
              <span class="post-info__count">{{ detail.likeCount }}</span>
            </AppButton>
            <AppButton variant="soft" size="sm" :loading="collectPending" @click="onCollect">
              <AppIcon name="star" :size="14" />
              {{ detail.collected ? '已收藏' : '收藏' }}
              <span class="post-info__count">{{ detail.collectCount }}</span>
            </AppButton>
          </div>

          <p v-if="detail.caption" class="post-info__caption">{{ detail.caption }}</p>
          <p v-else class="post-info__caption post-info__caption--empty">作者没有留下文字说明。</p>

          <section v-if="detail.room" class="info-card" aria-label="关联房间">
            <h2 class="info-card__title">房间信息</h2>
            <p class="info-card__line">
              <strong>{{ detail.room.name }}</strong> · 屋主 {{ detail.room.ownerNickname }}
            </p>
            <p class="info-card__line info-card__line--muted">
              墙纸 {{ wallStyleMeta(detail.room.wallStyle).name }} ·
              地板 {{ floorStyleMeta(detail.room.floorStyle).name }}
            </p>
            <AppButton variant="lamp" size="sm" :loading="remixing" @click="onRemix">
              复刻这间房间
            </AppButton>
          </section>

          <section v-if="detail.component" class="info-card" aria-label="关联组件">
            <h2 class="info-card__title">关联组件</h2>
            <div class="component-row">
              <div class="component-row__preview pixel-dots">
                <PixelSprite :pixel="detail.component.pixel" :scale="3" />
              </div>
              <div class="component-row__body">
                <p class="info-card__line"><strong>{{ detail.component.name }}</strong></p>
                <p class="info-card__line info-card__line--muted">
                  {{ CATEGORY_LABELS[detail.component.category] ?? detail.component.category }} ·
                  使用 {{ detail.component.usageCount }} 次 · 作者 {{ detail.component.author.nickname }}
                </p>
                <AppButton
                  size="sm"
                  variant="soft"
                  :loading="usingComponent"
                  :disabled="componentAdded"
                  @click="onUseComponent"
                >
                  {{ componentAdded ? '已加入库存' : '使用这个组件' }}
                </AppButton>
              </div>
            </div>
          </section>

          <footer class="post-info__foot">
            <AppButton v-if="!detail.mine" variant="ghost" size="sm" @click="reportOpen = true">
              举报内容
            </AppButton>
            <AppButton
              v-if="detail.mine"
              variant="danger"
              size="sm"
              @click="confirmDeleteOpen = true"
            >
              <AppIcon name="trash" :size="14" />
              删除帖子
            </AppButton>
          </footer>
        </div>
      </div>

      <PostComments v-reveal :post-id="detail.id" />

      <ReportDialog v-model:open="reportOpen" :target-id="detail.id" target-type="POST" />
      <AppConfirm
        v-model:open="confirmDeleteOpen"
        title="删除帖子"
        message="删除后帖子会从社区消失，且无法恢复。确认删除吗？"
        confirm-text="删除"
        danger
        :loading="removing"
        @confirm="onDelete"
      />
    </template>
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

.post-page__crumbs {
  font-size: 13px;
  color: var(--pr-muted);
}

.post-page__crumbs a:hover {
  color: var(--pr-lamp);
}

.post-page__state-actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  justify-content: center;
}

.post-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(340px, 0.85fr);
  gap: var(--pr-space-4);
  align-items: start;
}

.post-media {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 320px;
  overflow: hidden;
  background: var(--pr-bg-deep);
}

.post-media__image {
  width: 100%;
  height: auto;
  max-height: 560px;
  object-fit: contain;
  image-rendering: pixelated;
  background: var(--pr-bg-deep);
}

/* 骨架态：媒体块撑满同高，避免内容替换时页面跳动 */
.post-media--skeleton {
  align-items: stretch;
}

.post-media--skeleton :deep(.app-skeleton) {
  height: 100%;
  min-height: 320px;
}

.post-media__pixel {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  min-height: 320px;
  padding: var(--pr-space-5);
}

.post-info {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
}

.post-info__head {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
}

.post-info__tags {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.post-info__title {
  font-size: clamp(22px, 2.6vw, 30px);
  overflow-wrap: anywhere;
}

.post-info__meta {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 13px;
  flex-wrap: wrap;
}

.post-info__avatar {
  width: 28px;
  height: 28px;
  border: 2px solid var(--pr-line);
  object-fit: cover;
  image-rendering: pixelated;
}

.post-info__avatar--initial {
  display: grid;
  place-items: center;
  background: var(--pr-mint);
  color: var(--pr-bg-deep);
  font-family: var(--pr-font-display);
}

.post-info__author {
  color: var(--pr-mint);
}

.post-info__dot {
  color: var(--pr-muted-2);
}

.post-info__actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-bottom: var(--pr-space-3);
  border-bottom: 2px dashed var(--pr-line);
}

.post-info__count {
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
}

.post-info__caption {
  color: var(--pr-text);
  font-size: 15px;
  line-height: 1.8;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.post-info__caption--empty {
  color: var(--pr-muted-2);
}

.info-card {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg);
  border-radius: var(--pr-radius);
}

.info-card__title {
  font-size: 16px;
  color: var(--pr-lamp);
}

.info-card__line {
  color: var(--pr-text);
  font-size: 14px;
  overflow-wrap: anywhere;
}

.info-card__line--muted {
  color: var(--pr-muted);
  font-size: 13px;
}

.component-row {
  display: flex;
  align-items: flex-start;
  gap: var(--pr-space-3);
}

.component-row__preview {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 72px;
  height: 72px;
  flex: none;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  overflow: hidden;
}

.component-row__body {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  min-width: 0;
}

.post-info__foot {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
  padding-top: var(--pr-space-2);
  border-top: 2px dashed var(--pr-line);
}

@media (max-width: 900px) {
  .post-layout {
    grid-template-columns: 1fr;
  }

  .post-media__image {
    max-height: 420px;
  }
}

@media (max-width: 390px) {
  .post-info {
    padding: var(--pr-space-3);
  }

  .component-row {
    flex-direction: column;
  }
}
</style>
