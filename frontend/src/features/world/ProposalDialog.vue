<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppButton from '@/components/ui/AppButton.vue'
import OutdoorStage from './OutdoorStage.vue'
import WorldAsset from './WorldAsset.vue'
import type { DayPhase } from '@/lib/dayPhase'
import type { Cell, ProposalDecision, WorldProposal, WorldScene } from '@/types/world'
const props = defineProps<{
  proposal: WorldProposal | null
  garden: WorldScene | null
  busy: boolean
  serverTime: number
  phase: DayPhase
  error: string
}>()
const emit = defineEmits<{
  respond: [WorldProposal, ProposalDecision]
  relocate: [WorldProposal, Cell]
}>()
const open = defineModel<boolean>('open', { default: false })
const relocating = ref(false)
const x = ref(0),
  y = ref(0)
watch(
  () => props.proposal,
  (proposal) => {
    if (proposal) {
      x.value = proposal.x
      y.value = proposal.y
    }
  },
  { immediate: true },
)
const actionable = computed(
  () =>
    props.proposal &&
    (props.proposal.status === 'PENDING' ||
      (props.proposal.status === 'DEFERRED' && props.serverTime >= props.proposal.availableAt)),
)
const statusLabels = {
  PENDING: '等你一起决定',
  DEFERRED: '晚一点再聊',
  COMPLETED: '已经一起建好',
  REJECTED: '这次没有建造',
  CANCELLED: '提案已取消',
}
function relocate(cell: Cell) {
  if (props.proposal && !props.busy && actionable.value) {
    emit('relocate', props.proposal, cell)
    relocating.value = false
  }
}
</script>

<template>
  <AppDialog
    v-model:open="open"
    :title="proposal?.name ?? '一个建造想法'"
    description="这是属于你们的花园，每一座建筑都由你来决定。"
    width="min(720px, 94vw)"
  >
    <template v-if="proposal">
      <div class="proposal__intro">
        <div class="proposal__asset"><WorldAsset :template="proposal.template" /></div>
        <div>
          <span class="proposal__eyebrow">{{ statusLabels[proposal.status] }}</span>
          <p class="proposal__reason">{{ proposal.reason }}</p>
        </div>
      </div>
      <div class="proposal__facts">
        <span
          >地点<strong>小花园</strong></span
        ><span
          >占地<strong>{{ proposal.width }} × {{ proposal.height }} 格</strong></span
        ><span>费用<strong>免费 · 不扣物品</strong></span>
      </div>
      <p class="proposal__benefit">建好后：{{ proposal.benefit }}</p>
      <p class="proposal__parts">
        {{
          proposal.template === 'reading_pavilion'
            ? '由顶棚、书架、矮桌和木台组成。'
            : '由木质平台、护栏和望远镜组成。'
        }}虚线框是实际占地，现有摆设与小路会被保留。
      </p>
      <OutdoorStage
        v-if="garden"
        :scene="garden"
        :pose="null"
        pet-name="小鲸"
        :pet-mood="70"
        :phase="phase"
        :preview="proposal"
        :choosing="relocating"
        :camera="!relocating"
        @cell="relocating && relocate($event)"
      />
      <template v-if="actionable"
        ><div class="proposal__relocate">
          <AppButton size="sm" variant="soft" :disabled="busy" @click="relocating = !relocating">{{
            relocating ? '取消点选' : '换个位置'
          }}</AppButton
          ><label
            >横格<input
              v-model.number="x"
              type="number"
              min="0"
              :max="(garden?.width ?? 20) - proposal.width" /></label
          ><label
            >纵格<input
              v-model.number="y"
              type="number"
              min="0"
              :max="(garden?.height ?? 14) - proposal.height" /></label
          ><AppButton size="sm" variant="ghost" :disabled="busy" @click="relocate({ x, y })"
            >更新位置</AppButton
          >
        </div>
        <p v-if="relocating" class="proposal__parts" role="status">
          点击地图选择左上角，或输入格子坐标。位置更新后，请重新看一眼方案再决定。
        </p></template
      >
      <p v-if="proposal.status === 'DEFERRED' && !actionable" class="proposal__parts">
        她会在 {{ new Date(proposal.availableAt).toLocaleString('zh-CN') }} 之后再和你聊这个想法。
      </p>
      <p v-if="error" class="proposal__error" role="alert">{{ error }}</p>
    </template>
    <template #footer
      ><div v-if="proposal && actionable" class="proposal__decisions">
        <AppButton :loading="busy" @click="emit('respond', proposal, 'ACCEPT')">一起建吧</AppButton
        ><AppButton variant="soft" :disabled="busy" @click="emit('respond', proposal, 'DEFER')"
          >以后再说</AppButton
        ><AppButton variant="ghost" :disabled="busy" @click="emit('respond', proposal, 'REJECT')"
          >暂时不建</AppButton
        ><AppButton variant="ghost" :disabled="busy" @click="emit('respond', proposal, 'CANCEL')"
          >取消提案</AppButton
        >
      </div>
      <AppButton v-else variant="soft" @click="open = false">知道了</AppButton></template
    >
  </AppDialog>
</template>

<style scoped>
.proposal__intro {
  display: flex;
  align-items: center;
  gap: 20px;
  margin-bottom: 20px;
}
.proposal__asset {
  width: 100px;
  height: 100px;
  flex: none;
  border: 1px solid var(--pr-line);
  background: var(--pr-bg-deep);
  padding: 8px;
}
.proposal__eyebrow {
  font: 13px var(--pr-font-display);
  color: var(--pr-mint);
}
.proposal__reason {
  margin: 8px 0 0;
  font-size: 14px;
  color: var(--pr-text);
  line-height: 1.9;
}
.proposal__facts {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  border: 1px solid var(--pr-line);
  margin-bottom: 16px;
}
.proposal__facts > span {
  display: grid;
  gap: 6px;
  padding: 12px;
  color: var(--pr-muted);
  font-size: 12px;
}
.proposal__facts > span + span {
  border-left: 1px solid var(--pr-line);
}
.proposal__facts strong {
  font: 13px var(--pr-font-display);
  color: var(--pr-lamp);
}
.proposal__benefit {
  font-size: 14px;
  line-height: 1.8;
  color: var(--pr-text);
}
.proposal__parts {
  font-size: 12px;
  color: var(--pr-muted);
  line-height: 1.9;
}
.proposal__relocate {
  display: flex;
  gap: 10px;
  align-items: flex-end;
  flex-wrap: wrap;
  margin-top: 16px;
}
.proposal__relocate label {
  display: grid;
  gap: 5px;
  font-size: 12px;
  color: var(--pr-muted);
}
.proposal__relocate input {
  width: 60px;
  min-height: 32px;
  padding: 5px;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line-strong);
  color: var(--pr-text);
}
.proposal__decisions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.proposal__error {
  padding: 10px;
  border: 1px solid var(--pr-coral);
  color: var(--pr-coral);
  font-size: 13px;
  line-height: 1.8;
}
@media (max-width: 480px) {
  .proposal__intro {
    gap: 12px;
  }
  .proposal__asset {
    width: 72px;
    height: 72px;
  }
  .proposal__facts {
    grid-template-columns: 1fr;
  }
  .proposal__facts > span {
    grid-template-columns: 54px 1fr;
    gap: 6px;
    padding: 9px;
  }
  .proposal__facts > span + span {
    border-left: 0;
    border-top: 1px solid var(--pr-line);
  }
  .proposal__decisions {
    width: 100%;
  }
  .proposal__decisions > * {
    flex: 1;
  }
}
</style>
