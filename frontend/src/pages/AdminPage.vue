<script setup lang="ts">
import { ref } from 'vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppTag from '@/components/ui/AppTag.vue'
import ReportsPanel from '@/features/admin/components/ReportsPanel.vue'
import PostsPanel from '@/features/admin/components/PostsPanel.vue'
import ComponentsPanel from '@/features/admin/components/ComponentsPanel.vue'

const tabs = [
  { id: 'reports', label: '举报处理', icon: 'shield' },
  { id: 'posts', label: '帖子管理', icon: 'comment' },
  { id: 'components', label: '组件管理', icon: 'brush' },
] as const

type TabId = (typeof tabs)[number]['id']
const activeTab = ref<TabId>('reports')
</script>

<template>
  <section class="page admin-page">
    <header class="page-head">
      <div>
        <p class="page-head__eyebrow">ADMIN</p>
        <h1 class="page-head__title">内容审核</h1>
        <p class="page-head__desc">处理社区举报，隐藏或恢复帖子与组件；所有操作都会写入审计日志。</p>
      </div>
      <AppTag tone="coral" size="md">仅管理员可见</AppTag>
    </header>

    <div class="admin-tabs" role="tablist" aria-label="管理端功能">
      <button
        v-for="tab in tabs"
        :id="'admin-tab-' + tab.id"
        :key="tab.id"
        type="button"
        role="tab"
        class="admin-tabs__tab"
        :class="{ 'admin-tabs__tab--active': activeTab === tab.id }"
        :aria-selected="activeTab === tab.id"
        :aria-controls="'admin-panel-' + tab.id"
        @click="activeTab = tab.id"
      >
        <AppIcon :name="tab.icon" :size="15" />
        {{ tab.label }}
      </button>
    </div>

    <div
      v-if="activeTab === 'reports'"
      id="admin-panel-reports"
      role="tabpanel"
      aria-labelledby="admin-tab-reports"
    >
      <ReportsPanel />
    </div>
    <div
      v-else-if="activeTab === 'posts'"
      id="admin-panel-posts"
      role="tabpanel"
      aria-labelledby="admin-tab-posts"
    >
      <PostsPanel />
    </div>
    <div
      v-else
      id="admin-panel-components"
      role="tabpanel"
      aria-labelledby="admin-tab-components"
    >
      <ComponentsPanel />
    </div>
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
  color: var(--pr-coral);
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
  max-width: 620px;
  color: var(--pr-muted);
  font-size: 14px;
}

.admin-tabs {
  display: flex;
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  flex-wrap: wrap;
}

.admin-tabs__tab {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-1);
  padding: var(--pr-space-2) var(--pr-space-4);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 14px;
  border-right: 2px solid var(--pr-line);
  letter-spacing: 0.04em;
}

.admin-tabs__tab:last-child {
  border-right: none;
}

.admin-tabs__tab:hover {
  color: var(--pr-text);
}

.admin-tabs__tab--active {
  background: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

@media (max-width: 640px) {
  .admin-tabs__tab {
    flex: 1 1 auto;
    justify-content: center;
  }
}
</style>
