<script setup lang="ts">
import { computed, ref } from 'vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'
import AppTextarea from '@/components/ui/AppTextarea.vue'
import { errorMessage } from '@/lib/errors'
import { relativeTime } from '@/lib/format'
import { usePostComments } from '../composables/usePostComments'

const props = defineProps<{ postId: number }>()

const { comments, isPending, isError, error, refetch, submitting, submit } = usePostComments(
  () => props.postId,
)
const content = ref('')
const errorText = computed(() => errorMessage(error.value))
const canSubmit = computed(() => content.value.trim().length > 0 && !submitting.value)

async function onSubmit() {
  if (!canSubmit.value) return
  const ok = await submit(content.value)
  if (ok) content.value = ''
}
</script>

<template>
  <section class="comments" aria-labelledby="post-comments-title">
    <h2 id="post-comments-title" class="comments__title">
      评论
      <span class="comments__count">{{ comments.length }}</span>
    </h2>

    <form class="comments__form" @submit.prevent="onSubmit">
      <AppTextarea
        v-model="content"
        label="写下你的评论"
        placeholder="友善交流，说说你喜欢哪一点"
        :rows="3"
        :maxlength="500"
        :disabled="submitting"
      />
      <div class="comments__form-foot">
        <span class="comments__counter">{{ content.length }} / 500</span>
        <AppButton type="submit" size="sm" :loading="submitting" :disabled="!canSubmit">发表评论</AppButton>
      </div>
    </form>

    <AppSpinner v-if="isPending" label="评论加载中" />
    <div v-else-if="isError" class="comments__state" role="alert">
      <p class="comments__error">{{ errorText }}</p>
      <AppButton variant="ghost" size="sm" @click="refetch()">重新加载评论</AppButton>
    </div>
    <AppEmpty
      v-else-if="comments.length === 0"
      title="还没有评论"
      description="做第一个和作者聊聊这间小屋的人吧。"
    >
      <template #icon><AppIcon name="comment" :size="22" /></template>
    </AppEmpty>
    <ul v-else class="comments__list">
      <li v-for="comment in comments" :key="comment.id" class="comment">
        <div class="comment__head">
          <span class="comment__author">{{ comment.author.nickname }}</span>
          <AppTag v-if="comment.mine" tone="mint">我</AppTag>
          <time class="comment__time">{{ relativeTime(comment.createdAt) }}</time>
        </div>
        <p class="comment__content">{{ comment.content }}</p>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.comments {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
}

.comments__title {
  display: flex;
  align-items: baseline;
  gap: var(--pr-space-2);
  font-size: 18px;
  color: var(--pr-text);
}

.comments__count {
  color: var(--pr-lamp);
  font-size: 14px;
}

.comments__form {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding-bottom: var(--pr-space-3);
  border-bottom: 2px dashed var(--pr-line);
}

.comments__form-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
}

.comments__counter {
  color: var(--pr-muted-2);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.comments__state {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--pr-space-2);
  padding: var(--pr-space-4);
  border: 2px dashed var(--pr-danger);
}

.comments__error {
  color: var(--pr-danger);
  font-size: 14px;
}

.comments__list {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.comment {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  padding: var(--pr-space-3);
  border: 1px solid var(--pr-line);
  background: var(--pr-bg);
}

.comment__head {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
}

.comment__author {
  color: var(--pr-mint);
  font-size: 14px;
}

.comment__time {
  margin-left: auto;
  color: var(--pr-muted-2);
  font-size: 13px;
}

.comment__content {
  color: var(--pr-text);
  font-size: 15px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
