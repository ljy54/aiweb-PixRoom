<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppTag from '@/components/ui/AppTag.vue'
import AppTagStack from '@/components/ui/AppTagStack.vue'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import type { PostSummary } from '@/types/community'
import { relativeTime } from '@/lib/format'
import { POST_TYPE_LABELS, postTypePixel } from '../lib/postMeta'
import { usePostLike } from '../composables/usePostLike'

const props = withDefaults(
  defineProps<{
    post: PostSummary
    /** card：常规纵向卡片（默认，保持既有行为）；row：探索页列表视图用的紧凑横条 */
    layout?: 'card' | 'row'
  }>(),
  { layout: 'card' },
)

const { toggleLike, isPending } = usePostLike()
const coverFailed = ref(false)
const typeLabel = computed(() => POST_TYPE_LABELS[props.post.type])
const fallbackPixel = computed(() => postTypePixel(props.post.type))
const typeTone = computed<'lamp' | 'mint' | 'blue'>(() => {
  if (props.post.type === 'ROOM') return 'lamp'
  if (props.post.type === 'COMPONENT') return 'mint'
  return 'blue'
})
const pending = computed(() => isPending(props.post.id))

/** 底部只保留状态提醒：类型已在封面左上角标展示，避免同一张卡片重复类型标签 */
const postTags = computed<Array<{ text: string; tone: 'lamp' | 'mint' | 'blue' | 'danger' }>>(() => {
  if (props.post.status === 'ACTIVE') return []
  return [{ text: '已下架', tone: 'danger' }]
})

watch(
  () => props.post.coverUrl,
  () => {
    coverFailed.value = false
  },
)

function onLike() {
  void toggleLike({ id: props.post.id, liked: props.post.liked, likeCount: props.post.likeCount })
}
</script>

<template>
  <article class="post-card pixel-frame" :class="{ 'post-card--row': layout === 'row' }">
    <RouterLink class="post-card__link" :to="'/post/' + post.id" :aria-label="'查看帖子：' + post.title">
      <div class="post-card__cover">
        <img
          v-if="post.coverUrl && !coverFailed"
          class="post-card__image pixelated"
          :src="post.coverUrl"
          :alt="post.title + ' 的封面图'"
          loading="lazy"
          @error="coverFailed = true"
        />
        <div v-else class="post-card__fallback pixel-dots" aria-hidden="true">
          <PixelSprite :pixel="fallbackPixel" :scale="5" />
        </div>
        <span class="post-card__type">
          <AppTag :tone="typeTone">{{ typeLabel }}</AppTag>
        </span>
      </div>
      <div class="post-card__body">
        <h3 class="post-card__title">{{ post.title }}</h3>
        <p class="post-card__meta">
          <span class="post-card__author">{{ post.author.nickname }}</span>
          <span class="post-card__dot" aria-hidden="true">·</span>
          <time>{{ relativeTime(post.createdAt) }}</time>
        </p>
      </div>
    </RouterLink>

    <footer class="post-card__foot">
      <div class="post-card__tags">
        <AppTagStack :tags="postTags" :max="1" label="帖子标签" />
      </div>
      <div class="post-card__stats">
        <span class="post-card__comment">
          <AppIcon name="comment" :size="14" />
          <span>{{ post.commentCount }}</span>
        </span>
        <button
          type="button"
          class="post-card__like"
          :class="{ 'post-card__like--on': post.liked }"
          :aria-pressed="post.liked"
          :aria-label="post.liked ? '取消点赞，当前 ' + post.likeCount + ' 个赞' : '点赞，当前 ' + post.likeCount + ' 个赞'"
          :disabled="pending"
          @click="onLike"
        >
          <AppIcon name="heart" :size="15" />
          <span>{{ post.likeCount }}</span>
        </button>
      </div>
    </footer>
  </article>
</template>

<style scoped>
.post-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  transition:
    transform var(--pr-transition),
    border-color var(--pr-transition);
}

.post-card:hover {
  transform: translate(-1px, -1px);
  border-color: var(--pr-line-strong);
}

.post-card__link {
  display: block;
  min-width: 0;
}

.post-card__cover {
  position: relative;
  aspect-ratio: 16 / 10;
  overflow: hidden;
  border-bottom: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.post-card__image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  image-rendering: pixelated;
}

.post-card__fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  background-color: var(--pr-bg-deep);
}

.post-card__type {
  position: absolute;
  top: var(--pr-space-2);
  left: var(--pr-space-2);
  padding: var(--pr-space-1);
  background: var(--pr-bg-deep);
}

.post-card__body {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3) var(--pr-space-3) 0;
}

.post-card__title {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  font-size: 16px;
  color: var(--pr-text);
  overflow-wrap: anywhere;
}

.post-card__meta {
  display: flex;
  align-items: center;
  gap: var(--pr-space-1);
  color: var(--pr-muted);
  font-size: 13px;
}

.post-card__author {
  max-width: 40%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--pr-mint);
}

.post-card__dot {
  color: var(--pr-muted-2);
}

.post-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  margin-top: auto;
  padding: var(--pr-space-2) var(--pr-space-3) var(--pr-space-3);
}

.post-card__tags {
  display: flex;
  align-items: center;
  gap: var(--pr-space-1);
  flex-wrap: wrap;
  min-width: 0;
}

.post-card__stats {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 13px;
}

.post-card__comment {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-1);
}

.post-card__like {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-1);
  padding: var(--pr-space-1);
  border: 1px solid var(--pr-line);
  border-radius: var(--pr-radius);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
  transition:
    color var(--pr-transition),
    border-color var(--pr-transition);
}

.post-card__like:hover:not(:disabled) {
  color: var(--pr-coral);
  border-color: var(--pr-coral);
}

.post-card__like--on {
  color: var(--pr-coral);
  border-color: var(--pr-coral);
}

.post-card__like:disabled {
  opacity: 0.5;
  cursor: wait;
}

/* ---------- 列表视图：紧凑横条（layout="row"，探索页列表视图用） ---------- */
.post-card--row {
  flex-direction: row;
  align-items: stretch;
}

.post-card--row .post-card__link {
  display: flex;
  flex: 1 1 auto;
  flex-direction: row;
  align-items: stretch;
}

.post-card--row .post-card__cover {
  flex: none;
  width: 176px;
  aspect-ratio: auto;
  border-right: 2px solid var(--pr-line);
  border-bottom: none;
}

.post-card--row .post-card__body {
  flex: 1 1 auto;
  justify-content: center;
  min-width: 0;
  padding: var(--pr-space-3) var(--pr-space-4);
}

.post-card--row .post-card__foot {
  flex: none;
  flex-direction: column;
  align-items: flex-end;
  justify-content: center;
  gap: var(--pr-space-2);
  margin-top: 0;
  padding: var(--pr-space-3);
  border-left: 1px dashed var(--pr-line);
}

.post-card--row .post-card__tags {
  justify-content: flex-end;
}

@media (max-width: 640px) {
  .post-card__cover {
    aspect-ratio: 16 / 9;
  }

  .post-card--row .post-card__cover {
    width: 104px;
    aspect-ratio: auto;
  }

  .post-card--row .post-card__body {
    padding: var(--pr-space-2) var(--pr-space-3);
  }

  .post-card--row .post-card__title {
    font-size: 15px;
  }

  .post-card--row .post-card__meta {
    flex-wrap: wrap;
  }

  .post-card--row .post-card__author {
    max-width: 100%;
  }

  .post-card--row .post-card__foot {
    gap: var(--pr-space-1);
    padding: var(--pr-space-2);
  }

  /* 行内横条空间有限：类型标签在封面上已有角标，底部标签区在窄屏隐藏 */
  .post-card--row .post-card__tags {
    display: none;
  }
}
</style>
