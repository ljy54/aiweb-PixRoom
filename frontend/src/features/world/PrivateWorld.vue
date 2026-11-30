<script setup lang="ts">
import { useMediaQuery } from '@vueuse/core'
import AppDrawer from '@/components/ui/AppDrawer.vue'
import PetFormButton from '@/features/pet/components/PetFormButton.vue'
import WeatherPicker from '@/features/weather/WeatherPicker.vue'
import {legacyPhase} from '@/features/weather/options'
import { homeFurnitureActivity } from '@/lib/worldHome'
import type { PetPose } from '@/lib/petPose'
import type { ReadingScene } from '@/api/activities'
import { useActivityWalk } from '@/features/room/useActivityWalk'
import { findNearestWalkable, findPath, WALK_STEP_MS } from '@/features/room/usePetLife'
import { activityLabel } from '@/lib/activities'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import type { Pet } from '@/types/pet'
import type { Room } from '@/types/room'
import type { Cell, ProposalDecision, SceneCode, WorldProposal, WorldSnapshot } from '@/types/world'
import type { DayPhase } from '@/lib/dayPhase'
import AppButton from '@/components/ui/AppButton.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import RoomStage from '@/components/room/RoomStage.vue'
import RoomStagePixi from '@/scene/integrations/RoomStagePixi.vue'
import OutdoorStagePixi from '@/scene/integrations/OutdoorStagePixi.vue'
import { currentPixiScene } from '@/scene/pixiFlag'
import { HOME_GRID } from '@/scene/manifests/home'
import OutdoorStage from './OutdoorStage.vue'
import SceneTransition from './SceneTransition.vue'
import DecorationPanel from './DecorationPanel.vue'
import ProposalDialog from './ProposalDialog.vue'
import StargazingPanel from './StargazingPanel.vue'
import WorldAsset from './WorldAsset.vue'
import { useWorld } from './useWorld'
import { worldActorPerformance } from './lib/actor'
import { publishWorldPhoto } from './lib/photo'

const props = defineProps<{
  pet: Pet | null; homeRoom: Room | null; phase?: DayPhase
  readingScene?: ReadingScene | null; readingSpeech?: string | null; readingSpeaking?: boolean
}>()
const emit = defineEmits<{ snapshot: [WorldSnapshot]; visitHome: []; read: [ReadingScene]; sharedSaved: [] }>()
const world = useWorld((value) => emit('snapshot', value))
const { snapshot, browsing, scene, loading, busy, error, receivedAt } = world
/** M2：默认渲染器为 Pixi；私有世界 HOME/GARDEN/BEACH 跟随全局开关，legacy 回退保持。 */
const pixiRendererActive = currentPixiScene() && import.meta.env.MODE !== 'test'

/**
 * M1c 场景优先：右侧概览栏可收起，默认展开；状态记在 localStorage。
 * 收起后世界舞台吃满整行，动过的选择在刷新后仍保留。
 */
const SIDEBAR_COLLAPSED_KEY = 'pixroom.world.sidebarCollapsed'

function readSidebarCollapsed(): boolean {
  try {
    return window.localStorage.getItem(SIDEBAR_COLLAPSED_KEY) === '1'
  } catch {
    return false
  }
}

function rememberSidebarCollapsed(collapsed: boolean): void {
  try {
    if (collapsed) window.localStorage.setItem(SIDEBAR_COLLAPSED_KEY, '1')
    else window.localStorage.removeItem(SIDEBAR_COLLAPSED_KEY)
  } catch {
    // 隐私模式 / 禁用 localStorage 时只保留内存状态
  }
}

const smallScreen=useMediaQuery('(max-width: 850px)')
const mobileSidebarOpen=ref(false)
const sidebarCollapsed = ref(readSidebarCollapsed())
watch(sidebarCollapsed, (value) => rememberSidebarCollapsed(value))
const names: Record<SceneCode, string> = { HOME: '我的小屋', GARDEN: '小花园', BEACH: '海边' }
const descriptions: Record<SceneCode, string> = {
  HOME: '灯光留给归来的你们',
  GARDEN: '让日常，慢慢开出小花',
  BEACH: '沿着海风，走慢一点',
}
const sceneCodes: SceneCode[] = ['HOME', 'GARDEN', 'BEACH']
const iconNames: Record<SceneCode, string> = { HOME: 'home', GARDEN: 'brush', BEACH: 'compass' }
const now = ref(Date.now())
let animationTimer: ReturnType<typeof setInterval> | undefined
onMounted(() => {
  animationTimer = setInterval(() => {
    if (document.visibilityState !== 'hidden') now.value = Date.now()
  }, 100)
})
onUnmounted(() => clearInterval(animationTimer))
const serverNow = computed(() =>
  snapshot.value
    ? snapshot.value.serverTime + Math.max(0, now.value - receivedAt.value)
    : now.value,
)
const serverPhase = computed<DayPhase>(() => {
  const hour = new Date(serverNow.value + 8 * 3600000).getUTCHours()
  return hour >= 21 || hour < 6 ? 'NIGHT' : hour >= 18 ? 'DUSK' : 'DAY'
})
// 与小屋共用服务端环境覆盖；服务器真实时间仍决定活动资格。
const phase = computed<DayPhase>(() => snapshot.value?.environment?legacyPhase(snapshot.value.environment.phase):props.phase??serverPhase.value)
const starOpen = ref(false)
const starActive = ref(false)
const clock = computed(() =>
  new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(serverNow.value),
)
const performance = computed(() => {
  const value = snapshot.value
  if (!value) return null
  return worldActorPerformance(value.actor, value.serverTime, serverNow.value, {
    room: props.homeRoom,
    hotspots: value.scenes.find((item) => item.code === value.actor.scene)?.hotspots,
    form: props.pet?.form,
    reducedMotion: window.matchMedia?.('(prefers-reduced-motion: reduce)').matches,
  })
})
const sharedWalk = useActivityWalk()
const sharedScene = computed(() => starActive.value ? 'GARDEN' : props.readingScene)
watch(sharedScene, code => { if (code) world.browse(code) }, { immediate: true })
watch([sharedScene, starActive, () => scene.value?.code], ([code, stars, visible]) => {
  sharedWalk.clear()
  const layout = scene.value
  if (!code || code !== visible || !layout) return
  const grid = { ...layout, floorRow: 0 }
  const base = snapshot.value?.actor.scene === code ? performance.value?.pose : null
  const from = findNearestWalkable(grid, base ? { x: Math.round(base.x), y: Math.round(base.y) } : layout.entry)
  if (!from) return
  const spot = stars ? layout.hotspots.filter(item => item.type === 'STARGAZE').at(-1)
    : layout.hotspots.find(item => item.type === 'READ')
  const target = spot ? findNearestWalkable(grid, spot) : null
  const path = target ? findPath(grid, from, target) ?? [] : []
  sharedWalk.approach({ ...from, form: props.pet?.form, facing: base?.facing ?? 'down', state: 'IDLE', bubble: null },
    path, 'up', path.length ? Math.min(WALK_STEP_MS, 3000 / path.length) : WALK_STEP_MS)
}, { immediate: true })
const pose = computed<PetPose | null>(() => {
  const shared = sharedWalk.pose.value
  if (shared && sharedScene.value === browsing.value) {
    const walking = shared.state === 'WALK'
    if (starActive.value) return { ...shared, performing: !walking, state: walking ? 'WALK' : 'LOOK', clip: walking ? 'walk' : 'look_up' }
    const thinking = props.readingSpeech === '· · ·'
    return {
      ...shared, bubble: props.readingSpeech ?? null,
      state: walking ? 'WALK' : props.readingSpeaking ? 'TALK' : thinking ? 'LOOK' : 'IDLE',
      clip: walking ? 'walk' : props.readingSpeaking ? 'talk' : thinking ? 'look_up' : 'sit',
    }
  }
  return snapshot.value?.actor.scene === browsing.value ? performance.value?.pose ?? null : null
})
const atScene = computed(
  () =>
    snapshot.value?.actor.scene === browsing.value &&
    snapshot.value.actor.travelPhase !== 'CROSS_SCENE',
)
const actualScene = computed(() =>
  snapshot.value?.scenes.find((s) => s.code === snapshot.value?.actor.scene),
)

const availableActivities = computed(() => {
  const grouped = new Map<string, {type:string;name:string;count:number}>()
  for (const spot of scene.value?.hotspots ?? []) {
    const existing = grouped.get(spot.type)
    if (existing) existing.count++
    else grouped.set(spot.type, {...spot,count:1})
  }
  return [...grouped.values()]
})
const stargazeDayBlocked = computed(() =>
  phase.value !== 'NIGHT' && availableActivities.value.some((spot) => spot.type === 'STARGAZE'),
)
const travelBlocked = computed(
  () =>
    busy.value ||
    snapshot.value?.actor.state === 'SLEEPING' ||
    snapshot.value?.actor.state === 'TRAVELING' ||
    snapshot.value?.actor.state === 'ACTING',
)
const activityRemaining = computed(() => {
  const actor = snapshot.value?.actor
  if (actor?.state !== 'ACTING' || !actor.endsAt) return 0
  return Math.max(0, Math.ceil((actor.endsAt - serverNow.value) / 1000))
})
const savedPlacements = computed(
  () => props.homeRoom?.placements.map((p) => ({ ...p, key: String(p.id) })) ?? [],
)
/** pixi 舞台（HOME/户外）由子组件自己按相机视口定比例，frame 不再写死；legacy 保持原比例。 */
const stageFrameStyle = computed(() => {
  if (pixiRendererActive) return {}
  const size =
    browsing.value === 'HOME'
      ? {
          width: props.homeRoom?.width ?? HOME_GRID.width,
          height: props.homeRoom?.height ?? HOME_GRID.height,
        }
      : { width: 20, height: 14 }
  return { aspectRatio: size.width + ' / ' + size.height }
})
const selectedId = ref<string | null>(null)
watch(browsing, () => {
  selectedId.value = null
})
const garden = computed(() => snapshot.value?.scenes.find((s) => s.code === 'GARDEN') ?? null)
const proposalId = ref<string | null>(null)
const proposalOpen = ref(false)
const viewedProposal = computed(
  () => snapshot.value?.proposals.find((p) => p.id === proposalId.value) ?? null,
)
const pending = computed(
  () =>
    snapshot.value?.proposals.filter((p) => p.status === 'PENDING' || p.status === 'DEFERRED') ??
    [],
)
const completedBuildings = computed(
  () =>
    snapshot.value?.scenes.flatMap((s) =>
      s.placements
        .filter((p) => p.active && p.kind === 'BUILDING')
        .map((p) => ({ ...p, scene: s.code })),
    ) ?? [],
)
const notice = ref('')
function openProposal(proposal: WorldProposal) {
  proposalId.value = proposal.id
  proposalOpen.value = true
}
async function respond(proposal: WorldProposal, decision: ProposalDecision) {
  if (await world.respond(proposal, decision)) {
    if (decision === 'ACCEPT') {
      notice.value = `${proposal.name}已经建好，去花园坐一会吧。`
      world.browse('GARDEN')
    }
    proposalOpen.value = false
  }
}
function visitPet() {
  if (snapshot.value) world.browse(snapshot.value.actor.scene)
}
async function travelTogether(code: SceneCode) {
  if (await world.travel(code)) {
    world.browse(code)
    notice.value = '她会沿着小路过来，一起等一小会儿。'
  }
}
function floorClick(cell: Cell) {
  if (!atScene.value) {
    notice.value = '她正在别处。可以先去找她，或邀请她过来。'
    return
  }
  if (!scene.value?.walkable[cell.y]?.[cell.x]) {
    notice.value = '那里不是能走的地面，换一块试试。'
    return
  }
  if (snapshot.value?.actor.state === 'ACTING') {
    notice.value = '她正在' + snapshot.value.actor.activityLabel + '，先让她停下再走动吧。'
    return
  }
  void world.move(cell)
}

async function homePlacementClick(key: string | null) {
  if (!key || !props.homeRoom) return
  const placement = props.homeRoom.placements.find((item) => String(item.id) === key)
  if (!placement) return
  const component = props.homeRoom.components.find((item) => item.id === placement.componentId)
  if (!component) return
  if (/书架|书柜|bookshelf|bookcase/i.test([component.name, ...component.tags].join(' '))) {
    emit('read', 'HOME')
    return
  }
  const action = homeFurnitureActivity(component)
  const actor = snapshot.value?.actor
  if (!actor || actor.scene !== 'HOME') {
    notice.value = '她正在别处，先去找她，再一起看看这件家具。'
    return
  }
  if (actor.state === 'SLEEPING') {
    notice.value = '她正在睡觉，可以轻轻唤她一下。'
    return
  }
  if (actor.state !== 'IDLE') {
    notice.value = '她正在' + actor.activityLabel + '，等这一会儿结束再看吧。'
    return
  }
  if (await world.activity(action, component.id)) {
    notice.value = action === 'LOOK_UP'
      ? `她会走到墙下，抬头看看「${component.name}」。`
      : `她会走到「${component.name}」旁边。`
  }
}
function activity(type: string) {
  if (type === 'STARGAZE' && phase.value !== 'NIGHT') {
    notice.value = '夜幕降下后，才能一起看星星。'
    return
  }
  if (!atScene.value) {
    notice.value = '先邀请她来到这里，再一起活动吧。'
    return
  }
  if (type === 'READ' && browsing.value === 'GARDEN'
      && scene.value?.placements.some(item => item.active && item.template === 'reading_pavilion')) {
    emit('read', 'GARDEN')
    return
  }
  if (type === 'STARGAZE' && browsing.value === 'GARDEN') {
    if (!busy.value && snapshot.value?.actor.state !== 'SLEEPING') starOpen.value = true
    return
  }
  void world.activity(type)
}
function selectedPlacement(id: string) {
  selectedId.value = id
  notice.value = '已选中摆设，在下方「布置与收藏」里调整。'
}
function visitBuilding(sceneCode: SceneCode, id: string) {
  world.browse(sceneCode)
  selectedId.value = id
}
const sourceLabel = (origin: string) =>
  ({ SYSTEM: '世界小记', WORLD: '世界小记', AI: '小鲸的小事', ACTION: '一起做的事', CLIENT: '共同记录' })[origin] ??
  '世界记录'
const eventDate = (date: string) =>
  new Date(date).toLocaleString('zh-CN', {
    month: 'numeric',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })

const stageElement = ref<HTMLElement | null>(null)
/** M2：HOME pixi 舞台的引用（拍照走 SceneSurface.capture/extract）。 */
const homePixiStageRef = ref<InstanceType<typeof RoomStagePixi> | null>(null)
/** M2：GARDEN/BEACH pixi 舞台的引用（拍照走 extract）。 */
const outdoorPixiStageRef = ref<InstanceType<typeof OutdoorStagePixi> | null>(null)
const capturing = ref(false)
const cameraMode = ref(false)
const photoOpen = ref(false)
const photoBlob = ref<Blob | null>(null)
const photoUrl = ref('')
const photoTitle = ref('')
const photoCaption = ref('')
const photoBusy = ref(false)
const photoError = ref('')
const photoPublished = ref(false)
async function takePhoto() {
  if (!stageElement.value || capturing.value) return
  capturing.value = true
  cameraMode.value = true
  photoError.value = ''
  try {
    await nextTick()
    let blob: Blob | null
    if (pixiRendererActive) {
      // M2：三个场景的 pixi 路径统一用渲染器 extract（相机取景），不用 html-to-image；
      // cameraMode 先让相机手势停用，再等一帧让 props 生效后取景。
      await nextTick()
      const stageRef =
        browsing.value === 'HOME' ? homePixiStageRef.value : outdoorPixiStageRef.value
      blob = (await stageRef?.capture()) ?? null
    } else {
      const { toBlob } = await import('html-to-image')
      blob = await toBlob(stageElement.value, { pixelRatio: 2, cacheBust: true })
    }
    if (!blob) throw new Error('照片没拍好，再试一次吧。')
    if (photoUrl.value) URL.revokeObjectURL(photoUrl.value)
    photoBlob.value = blob
    photoUrl.value = URL.createObjectURL(blob)
    photoTitle.value = names[browsing.value] + '的一刻'
    photoCaption.value = ''
    photoPublished.value = false
    photoOpen.value = true
  } catch (cause) {
    notice.value = cause instanceof Error ? cause.message : '照片没拍好，再试一次吧。'
  } finally {
    capturing.value = false
    cameraMode.value = false
  }
}
async function publishPhoto() {
  if (!photoBlob.value || !photoTitle.value.trim() || photoBusy.value || photoPublished.value)
    return
  photoBusy.value = true
  photoError.value = ''
  try {
    await publishWorldPhoto(photoBlob.value, photoTitle.value, photoCaption.value)
    photoPublished.value = true
    notice.value = '照片已发布到社区动态。'
  } catch (cause) {
    photoError.value = cause instanceof Error ? cause.message : '照片暂时没发出去，请稍后重试。'
  } finally {
    photoBusy.value = false
  }
}
onUnmounted(() => {
  if (photoUrl.value) URL.revokeObjectURL(photoUrl.value)
})
</script>

<template>
  <section class="private-world" aria-label="我的私人世界">
    <header class="world-heading">
      <div>
        <p class="world-eyebrow">OUR LITTLE CORNER</p>
        <h2>我的世界<span>每一天，都多一点共同生活</span></h2>
      </div>
      <span class="world-clock"
        ><i :class="{ 'world-clock__night': phase === 'NIGHT' }" aria-hidden="true" />{{ clock
        }}<small>{{ { DAY: '日光正好', DUSK: '天色渐暖', NIGHT: '晚风轻轻' }[phase] }}</small></span
      >
    </header>

    <div v-if="loading && !snapshot" class="world-empty" role="status">
      <div class="world-empty__pixels" aria-hidden="true" />
      <p>沿着小路，回到你们的世界……</p>
    </div>
    <div v-if="error" class="world-error" role="alert">
      <span>{{ error }}</span
      ><AppButton size="sm" variant="ghost" :disabled="busy || loading" @click="world.retry"
        >再试一次</AppButton
      >
    </div>
    <template v-if="snapshot && scene">
      <WeatherPicker :environment="snapshot.environment" :legacy="!pixiRendererActive" @saved="world.apply" />
      <nav class="world-map" aria-label="世界场景">
        <button
          v-for="(code, index) in sceneCodes"
          :key="code"
          :data-scene-tab="code"
          :aria-pressed="browsing === code"
          :class="['world-map__scene', 'world-map__scene--' + code.toLowerCase()]"
          @click="world.browse(code)"
        >
          <span class="world-map__number">0{{ index + 1 }}</span
          ><AppIcon :name="iconNames[code]" :size="24" /><span class="world-map__name"
            >{{ names[code] }}<small>{{ descriptions[code] }}</small></span
          ><span class="world-map__pet" v-if="snapshot.actor.scene === code"
            ><i />{{ snapshot.actor.travelPhase === 'CROSS_SCENE' ? '在路上' : '她在这里' }}</span
          ><span v-else class="world-map__arrow" aria-hidden="true">↗</span>
        </button>
      </nav>
      <div v-if="snapshot.offlineNote" class="world-offline">
        <AppIcon name="comment" :size="16" /><span>{{ snapshot.offlineNote }}</span>
      </div>
      <p v-if="notice" class="world-notice" role="status">
        <span>{{ notice }}</span
        ><button aria-label="收起提示" @click="notice = ''">×</button>
      </p>

      <div
        class="world-layout"
        :class="{ 'world-layout--sidebar-collapsed': sidebarCollapsed }"
      >
        <div class="world-main">
          <div class="world-stage-heading">
            <div>
              <span class="world-eyebrow">{{
                browsing === 'HOME'
                  ? 'HOME SWEET HOME'
                  : browsing === 'GARDEN'
                    ? 'THE LITTLE GARDEN'
                    : 'A QUIET SHORE'
              }}</span>
              <h3>{{ names[browsing] }}</h3>
            </div>
            <div class="world-stage-heading__side">
              <PetFormButton v-if="pet" :form="pet.form" compact />
              <span>{{ atScene ? '和她在一起' : '正在看这里的风景' }}</span>
              <button
                type="button"
                class="world-sidebar-toggle"
                :aria-expanded="smallScreen ? mobileSidebarOpen : !sidebarCollapsed"
                aria-controls="world-sidebar"
                :aria-label="smallScreen ? '打开世界概览' : sidebarCollapsed ? '展开侧栏' : '收起侧栏'"
                :title="sidebarCollapsed ? '展开侧栏' : '收起侧栏'"
                @click="smallScreen ? mobileSidebarOpen=true : sidebarCollapsed = !sidebarCollapsed"
              >
                <span class="world-sidebar-toggle__chevron" aria-hidden="true" />
                <span>{{ sidebarCollapsed ? '展开侧栏' : '收起侧栏' }}</span>
              </button>
            </div>
          </div>
          <div
            ref="stageElement"
            class="world-stage-frame"
            :data-current-scene="browsing"
            :data-day-phase="phase"
            :style="stageFrameStyle"
          >
            <RoomStagePixi
              :data-performance-phase="performance?.phase ?? 'IDLE'"
              v-if="browsing === 'HOME' && homeRoom && pixiRendererActive"
              ref="homePixiStageRef"
              :width="homeRoom.width"
              :height="homeRoom.height"
              :wall-style="homeRoom.wallStyle"
              :floor-style="homeRoom.floorStyle"
              :placements="savedPlacements"
              :components="homeRoom.components"
              :editable="false"
              :show-pet="!!pose"
              :pet-pose="pose"
              :pet-name="pet?.name ?? '小鲸'"
              :pet-mood="pet?.mood ?? 70"
              :day-phase="phase"
              :environment="snapshot?.environment ?? null"
              :camera-mode="cameraMode"
              @floor-click="floorClick"
              @select="homePlacementClick"
            />
            <RoomStage
              v-else-if="browsing === 'HOME' && homeRoom"
              :width="homeRoom.width"
              :height="homeRoom.height"
              :wall-style="homeRoom.wallStyle"
              :floor-style="homeRoom.floorStyle"
              :placements="savedPlacements"
              :components="homeRoom.components"
              :editable="false"
              :show-pet="!!pose"
              :pet-pose="pose"
              :pet-name="pet?.name ?? '小鲸'"
              :pet-mood="pet?.mood ?? 70"
              :day-phase="phase"
              :camera-mode="cameraMode"
              @floor-click="floorClick"
              @select="homePlacementClick"
            />
            <div v-else-if="browsing === 'HOME'" class="world-home-empty">
              <AppIcon name="home" :size="40" />
              <p>小屋的灯光正等着你们。</p>
              <AppButton variant="soft" @click="emit('visitHome')">回到小屋</AppButton>
            </div>
            <OutdoorStagePixi
              :data-performance-phase="performance?.phase ?? 'IDLE'"
              v-else-if="pixiRendererActive"
              ref="outdoorPixiStageRef"
              :scene="scene"
              :pose="pose"
              :pet-name="pet?.name ?? '小鲸'"
              :pet-mood="pet?.mood ?? 70"
              :phase="phase"
              :selected-id="selectedId"
              :camera="cameraMode"
              :environment="snapshot?.environment ?? null"
              @cell="floorClick"
              @placement="selectedPlacement"
              @activity="activity"
              :stargazing-enabled="phase === 'NIGHT'"
              @portal="travelTogether($event as SceneCode)"
            />
            <OutdoorStage
              v-else
              :scene="scene"
              :pose="pose"
              :pet-name="pet?.name ?? '小鲸'"
              :pet-mood="pet?.mood ?? 70"
              :phase="phase"
              :selected-id="selectedId"
              :camera="cameraMode"
              @cell="floorClick"
              @placement="selectedPlacement"
              @activity="activity"
              :stargazing-enabled="phase === 'NIGHT'"
              @portal="travelTogether($event as SceneCode)"
            />
            <SceneTransition :key="browsing" :scene-key="browsing" />
          </div>
          <div class="world-stage-footer">
            <p>
              {{
                browsing === 'HOME'
                  ? '灯亮着，就有回家的方向。'
                  : browsing === 'GARDEN'
                    ? '这里的一草一木，都慢慢长成你们的日常。'
                    : '浪会再来，共同看海的这一刻只有一次。'
              }}
            </p>
            <div>
              <AppButton
                v-if="browsing === 'HOME'"
                size="sm"
                variant="soft"
                @click="emit('visitHome')"
                ><AppIcon name="home" :size="15" />回到小屋</AppButton
              ><AppButton
                size="sm"
                variant="soft"
                :loading="capturing"
                :disabled="!homeRoom && browsing === 'HOME'"
                @click="takePhoto"
                ><AppIcon name="camera" :size="15" />拍照</AppButton
              >
            </div>
          </div>
          <div v-if="!atScene" class="world-away">
            <div>
              <AppIcon name="whale" :size="22" />
              <p>
                {{ pet?.name ?? '小鲸'
                }}{{
                  snapshot.actor.travelPhase === 'CROSS_SCENE'
                    ? '正在去' +
                      names[snapshot.actor.targetScene ?? snapshot.actor.scene] +
                      '的路上'
                    : '在' + names[snapshot.actor.scene] + ' · ' + snapshot.actor.activityLabel
                }}<small>{{
                  snapshot.actor.state === 'SLEEPING'
                    ? '她睡着了，让她好好休息一会。'
                    : '看看风景，也可以去找她。'
                }}</small>
              </p>
            </div>
            <div>
              <AppButton size="sm" variant="soft" @click="visitPet">去找她</AppButton
              ><AppButton
                size="sm"
                variant="ghost"
                :disabled="travelBlocked || snapshot.actor.scene === browsing"
                @click="world.travel(browsing)"
                >邀请到这里</AppButton
              >
            </div>
          </div>

          <DecorationPanel
            :scene="scene"
            :enabled="snapshot.decorationsEnabled"
            :busy="busy"
            :selected-id="selectedId"
            @settings="world.settings"
            @add="world.addPlacement"
            @move="world.movePlacement"
            @remove="world.removePlacement"
            @undo="world.undo"
            @restore="world.restore"
            @select="selectedId = $event"
            @activity="activity"
          />
          <details class="world-panel world-records" open>
            <summary>
              <span>共同生活的记录</span><span>{{ snapshot.events.length }} 则小事</span>
            </summary>
            <ol v-if="snapshot.events.length">
              <li v-for="event in snapshot.events" :key="event.id">
                <span class="world-records__dot" />
                <div>
                  <div class="world-records__meta">
                    <time :datetime="event.occurredAt">{{ eventDate(event.occurredAt) }}</time
                    ><span
                      >{{ names[event.scene as SceneCode] ?? event.scene }} ·
                      {{ sourceLabel(event.origin) }}</span
                    >
                  </div>
                  <h4>{{ event.title }}</h4>
                  <p v-if="event.detail">{{ event.detail }}</p>
                </div>
              </li>
            </ol>
            <p v-else class="world-records__empty">第一则小事，正在日常里慢慢发生。</p>
          </details>
        </div>

        <component :is="smallScreen ? AppDrawer : 'aside'" v-model:open="mobileSidebarOpen" :title="smallScreen?'小鲸与世界概览':undefined"
          id="world-sidebar"
          v-if="smallScreen || !sidebarCollapsed"
          class="world-sidebar"
          aria-label="小鲸与世界概览"
        >
          <section class="world-panel world-status">
            <div class="world-status__top">
              <span class="world-eyebrow">RIGHT NOW</span
              ><i class="world-live" aria-hidden="true" />
            </div>
            <h3>{{ pet?.name ?? '小鲸' }}的小日常</h3>
            <p class="world-status__location">
              <AppIcon :name="iconNames[snapshot.actor.scene]" :size="17" />{{
                names[snapshot.actor.scene]
              }}
            </p>
            <p class="world-status__activity">{{ snapshot.actor.activityLabel }}</p>
            <p v-if="snapshot.actor.bubble" class="world-status__bubble">
              “{{ snapshot.actor.bubble }}”
            </p>
            <p v-if="snapshot.actor.state === 'TRAVELING'" class="world-hint">
              {{
                snapshot.actor.travelPhase === 'APPROACH_EXIT'
                  ? '正沿着小路走向出口。'
                  : '穿过小路后，她会出现在目的地。'
              }}
            </p>
            <p v-if="snapshot.actor.state === 'SLEEPING'" class="world-hint">
              她正睡着。休息也是生活的一部分。
            </p>
            <p v-if="snapshot.actor.state === 'ACTING'" class="world-hint" role="status">
              正在{{ snapshot.actor.activityLabel
              }}<template v-if="activityRemaining"> · 还有 {{ activityRemaining }} 秒</template
              >。可以让她停下。
            </p>
            <div class="world-status__buttons">
              <AppButton size="sm" variant="soft" @click="visitPet">去找她</AppButton
              ><AppButton
                size="sm"
                variant="ghost"
                :disabled="busy || snapshot.actor.state === 'TRAVELING'"
                @click="world.poke"
                >{{ snapshot.actor.state === 'ACTING' ? '让她停下' : '逗她一下' }}</AppButton
              >
            </div>
          </section>
          <section class="world-panel world-activities">
            <h3>在这里做点什么</h3>
            <p class="world-hint">
              {{
                atScene
                  ? snapshot.actor.state === 'ACTING'
                    ? '她正在' + snapshot.actor.activityLabel + '，可以让她停下再选别的。'
                    : '选择一个地方，陪她停留一会。'
                  : '她还在别处，等她到了再一起。'
              }}
            </p>
            <p v-if="stargazeDayBlocked" id="world-stargaze-day-hint" class="world-hint" role="status">
              现在是{{ phase === 'DUSK' ? '黄昏' : '白天' }}，夜幕降下后才能一起看星星。
            </p>
            <div class="world-activities__list">
              <AppButton
                v-for="spot in availableActivities"
                :key="spot.type"
                variant="ghost"
                size="sm"
                :disabled="
                  busy ||
                  !atScene ||
                  snapshot.actor.state === 'SLEEPING' ||
                  snapshot.actor.state === 'TRAVELING'
                "
                :aria-disabled="spot.type === 'STARGAZE' && phase !== 'NIGHT' ? 'true' : undefined"
                :aria-describedby="spot.type === 'STARGAZE' && phase !== 'NIGHT' ? 'world-stargaze-day-hint' : undefined"
                :title="spot.type === 'STARGAZE' && phase !== 'NIGHT' ? '夜幕降下后才能一起看星星' : undefined"
                @click="activity(spot.type)"
                ><span v-if="spot.type === 'STARGAZE'">一起看星星 · {{ phase === 'NIGHT' ? spot.count > 1 ? '观星平台' : '花园观星点' : '夜晚开放' }}</span>
                <span v-else>{{ activityLabel(spot.type) }} · {{ spot.count > 1 ? spot.count+'处可停留' : spot.name }}</span
                ><span aria-hidden="true">↗</span></AppButton
              >
            </div>
            <div class="world-activities__travel">
              <span class="world-eyebrow">一起出门</span>
              <div>
                <AppButton
                  v-for="portal in actualScene?.portals ?? []"
                  :key="portal.target"
                  size="sm"
                  variant="soft"
                  :disabled="travelBlocked"
                  @click="travelTogether(portal.target)"
                  >陪她去{{ names[portal.target] }}</AppButton
                >
              </div>
            </div>
          </section>
          <section class="world-panel world-buildings">
            <div class="world-section-heading">
              <h3>让世界长大一点</h3>
              <AppIcon name="grid" :size="16" />
            </div>
            <button
              v-for="proposal in pending"
              :key="proposal.id"
              class="world-proposal-card"
              @click="openProposal(proposal)"
            >
              <WorldAsset :template="proposal.template" /><span
                ><strong>{{ proposal.name }}</strong
                ><small>{{
                  proposal.status === 'DEFERRED' ? '晚一点再聊' : '她有一个新想法'
                }}</small></span
              ><span aria-hidden="true">↗</span>
            </button>
            <p v-if="!pending.length" class="world-hint">
              读过的书、看过的星星，会慢慢变成新的想法。
            </p>
            <div class="world-buildings__requests">
              <div>
                <span>阅读亭 <small>3 × 3</small></span>
                <p>完成三次阅读后，一起聊聊。</p>
                <AppButton
                  size="sm"
                  variant="ghost"
                  :disabled="busy"
                  @click="world.propose('reading_pavilion')"
                  >聊聊阅读亭</AppButton
                >
              </div>
              <div>
                <span>观星平台 <small>3 × 2</small></span>
                <p>在三个不同的真实夜晚看星星。</p>
                <AppButton
                  size="sm"
                  variant="ghost"
                  :disabled="busy"
                  @click="world.propose('stargazing_deck')"
                  >聊聊观星平台</AppButton
                >
              </div>
            </div>
            <template v-if="completedBuildings.length"
              ><h4>一起建成的地方</h4>
              <button
                v-for="building in completedBuildings"
                :key="building.id"
                class="world-built"
                @click="visitBuilding(building.scene, building.id)"
              >
                <WorldAsset :template="building.template" /><span
                  >{{ building.name }}<small>去坐坐，或调整布置</small></span
                ><span aria-hidden="true">↗</span>
              </button></template
            >
            <details
              v-if="
                snapshot.proposals.some((p) => p.status !== 'PENDING' && p.status !== 'DEFERRED')
              "
              class="world-proposal-history"
            >
              <summary>之前的想法</summary>
              <button
                v-for="proposal in snapshot.proposals.filter(
                  (p) => p.status !== 'PENDING' && p.status !== 'DEFERRED',
                )"
                :key="proposal.id"
                @click="openProposal(proposal)"
              >
                {{ proposal.name }} ·
                {{
                  proposal.status === 'COMPLETED'
                    ? '已建成'
                    : proposal.status === 'REJECTED'
                      ? '暂时不建'
                      : '已取消'
                }}<span aria-hidden="true">↗</span>
              </button>
            </details>
          </section>
          <section v-if="snapshot.collection?.length" class="world-panel world-keepsakes">
            <h3>带回的小收藏</h3>
            <ul>
              <li v-for="item in snapshot.collection" :key="item">
                <WorldAsset :template="item" /><span>{{
                  { shell: '海边的贝壳', flowers: '小花束', pebbles: '鹅卵石', flag: '小旗' }[
                    item
                  ] ?? '旅途中的小物件'
                }}</span>
              </li>
            </ul>
            <p class="world-hint">已经收进小屋库存，可以把她带回的发现摆在家里。</p>
            <AppButton size="sm" variant="soft" @click="emit('visitHome')">去小屋布置</AppButton>
          </section>
          <p class="world-private-note">
            <AppIcon name="shield" :size="14" />这个小世界，只属于你和她。
          </p>
        </component>
      </div>
    </template>
    <div v-else-if="!loading && !snapshot && !error" class="world-empty">
      <p>世界还没连接好。</p>
      <AppButton variant="soft" @click="world.refresh">刷新世界</AppButton>
    </div>
    <StargazingPanel v-model:open="starOpen" @active="starActive = $event" @saved="emit('sharedSaved')" />
    <ProposalDialog
      v-model:open="proposalOpen"
      :proposal="viewedProposal"
      :garden="garden"
      :busy="busy"
      :server-time="serverNow"
      :phase="phase"
      :error="error"
      @respond="respond"
      @relocate="world.relocate"
    />
    <AppDialog
      v-model:open="photoOpen"
      title="把这一刻留下来"
      description="照片先留给自己。只有点击发布，你选的照片和文字才会出现在社区。"
      width="min(680px, 94vw)"
      ><img v-if="photoUrl" :src="photoUrl" class="world-photo" alt="你刚拍下的场景照片" />
      <div v-if="!photoPublished" class="world-photo-fields">
        <label>给照片起个名字<input v-model="photoTitle" maxlength="80" /></label
        ><label
          >想写的话<textarea
            v-model="photoCaption"
            maxlength="1000"
            rows="3"
            placeholder="写一点此刻的心情……"
          />
        </label>
      </div>
      <p v-if="photoError" class="world-error" role="alert">{{ photoError }}</p>
      <p v-if="photoPublished" class="world-photo-success" role="status">
        这张照片已经发布到社区动态。
      </p>
      <template #footer
        ><a v-if="photoUrl" class="world-download" :href="photoUrl" download="pixroom-world.png"
          >保存照片</a
        ><AppButton
          v-if="!photoPublished"
          :disabled="!photoTitle.trim()"
          :loading="photoBusy"
          @click="publishPhoto"
          >发布为社区动态</AppButton
        ><AppButton v-else variant="soft" @click="photoOpen = false">完成</AppButton></template
      ></AppDialog
    >
  </section>
</template>

<style scoped>
.private-world {
  min-width: 0;
  color: var(--pr-text);
  font-family: var(--pr-font-body);
  padding: 8px 0 24px;
}
.world-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 24px;
}
.world-eyebrow {
  display: block;
  margin: 0;
  font: 12px var(--pr-font-display);
  letter-spacing: 0.12em;
  color: var(--pr-muted-2);
}
.world-heading h2 {
  margin: 10px 0 0;
  font: 26px var(--pr-font-display);
  color: var(--pr-lamp);
}
.world-heading h2 span {
  display: block;
  margin-top: 10px;
  font: 12px var(--pr-font-body);
  color: var(--pr-muted);
}
.world-clock {
  display: grid;
  grid-template-columns: 14px 1fr;
  align-items: center;
  gap: 7px;
  font: 18px var(--pr-font-display);
  color: var(--pr-mint);
  flex: none;
}
.world-clock > i {
  display: block;
  width: 10px;
  height: 10px;
  background: var(--pr-lamp);
  box-shadow: 0 0 0 3px #f2c14e18;
}
.world-clock > i.world-clock__night {
  background: var(--pr-mint);
  box-shadow: 3px 0 0 var(--pr-bg);
}
.world-clock small {
  grid-column: 2;
  font: 12px var(--pr-font-body);
  color: var(--pr-muted);
}
.world-map {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 24px;
}
.world-map__scene {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  position: relative;
  padding: 20px 16px;
  background: var(--pr-surface);
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  text-align: left;
  cursor: pointer;
  transition: border-color 140ms;
}
.world-map__scene[aria-pressed='true'] {
  border-color: var(--pr-mint);
  background: #243632;
  box-shadow: 3px 3px 0 #0003;
  color: var(--pr-mint);
}
.world-map__number {
  position: absolute;
  top: 7px;
  right: 9px;
  font: 12px var(--pr-font-display);
  opacity: 0.4;
}
.world-map__scene > .app-icon {
  flex: none;
}
.world-map__name {
  font: 16px var(--pr-font-display);
}
.world-map__name small {
  display: block;
  margin-top: 8px;
  font: 12px var(--pr-font-body);
  color: var(--pr-muted);
}
.world-map__pet {
  display: flex;
  align-items: center;
  gap: 5px;
  font: 12px var(--pr-font-display);
  margin-left: auto;
  color: var(--pr-lamp);
  white-space: nowrap;
}
.world-map__pet i {
  width: 5px;
  height: 5px;
  background: var(--pr-lamp);
}
.world-map__arrow {
  margin-left: auto;
  font-size: 20px;
  color: var(--pr-muted-2);
}
.world-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 270px;
  gap: 24px;
  align-items: start;
}
.world-layout.world-layout--sidebar-collapsed {
  grid-template-columns: minmax(0, 1fr);
}
.world-main,
.world-sidebar {
  min-width: 0;
}
.world-sidebar {
  display: grid;
  gap: 16px;
}
.world-panel {
  background: var(--pr-surface);
  border: 2px solid var(--pr-line);
}
.world-stage-heading {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  align-items: center;
  margin: 0 0 14px;
}
.world-stage-heading h3 {
  margin: 6px 0 0;
  font: 20px var(--pr-font-display);
}
.world-stage-heading__side {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  flex-wrap: wrap;
}
.world-stage-heading__side > span:not(.form-switch) {
  font-size: 12px;
  color: var(--pr-muted);
  text-align: right;
}
.world-sidebar-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex: none;
  padding: 6px 9px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  color: var(--pr-muted);
  font: 12px var(--pr-font-display);
  letter-spacing: 0.04em;
  white-space: nowrap;
  cursor: pointer;
  transition:
    color var(--pr-transition),
    border-color var(--pr-transition),
    background-color var(--pr-transition);
}
.world-sidebar-toggle:hover {
  color: var(--pr-lamp);
  border-color: var(--pr-lamp);
  background: var(--pr-surface-2);
}
.world-sidebar-toggle[aria-expanded='false'] {
  color: var(--pr-lamp);
  border-color: rgba(242, 193, 78, 0.55);
}
.world-sidebar-toggle__chevron {
  width: 6px;
  height: 6px;
  border-top: 2px solid currentColor;
  border-right: 2px solid currentColor;
  transform: rotate(45deg);
}
.world-sidebar-toggle[aria-expanded='false'] .world-sidebar-toggle__chevron {
  transform: rotate(-135deg);
}
.world-stage-frame {
  position: relative;
  min-width: 0;
}
.world-home-empty {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 12px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
}
.world-stage-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin: 16px 0 20px;
}
.world-stage-footer > p {
  font-size: 12px;
  color: var(--pr-muted-2);
  line-height: 1.8;
  margin: 0;
}
.world-stage-footer > div {
  display: flex;
  gap: 8px;
  flex: none;
}
.world-away {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 14px;
  margin-bottom: 16px;
  background: var(--pr-bg-deep);
  border: 1px dashed var(--pr-line-strong);
}
.world-away > div:first-child {
  display: flex;
  align-items: center;
  gap: 12px;
}
.world-away .app-icon {
  color: var(--pr-mint);
  flex: none;
}
.world-away p {
  margin: 0;
  font-size: 13px;
  line-height: 1.8;
}
.world-away small {
  display: block;
  font-size: 12px;
  color: var(--pr-muted);
}
.world-away > div:last-child {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  flex: none;
}
.world-status,
.world-activities,
.world-buildings {
  padding: 18px;
}
.world-status__top {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.world-live {
  display: block;
  width: 5px;
  height: 5px;
  background: var(--pr-mint);
  box-shadow: 0 0 0 3px #8fd3c715;
}
.world-sidebar h3 {
  margin: 10px 0 16px;
  font: 16px var(--pr-font-display);
}
.world-status__location {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: var(--pr-mint);
  font-size: 13px;
}
.world-status__activity {
  margin: 12px 0;
  font: 22px var(--pr-font-display);
  color: var(--pr-lamp-soft);
  line-height: 1.5;
}
.world-status__bubble {
  font-size: 13px;
  color: var(--pr-muted);
  line-height: 1.8;
  border-left: 2px solid var(--pr-line-strong);
  padding-left: 12px;
}
.world-status__buttons {
  display: flex;
  gap: 8px;
  margin-top: 18px;
  flex-wrap: wrap;
}
.world-hint {
  color: var(--pr-muted);
  font-size: 12px;
  line-height: 1.9;
  margin: 10px 0;
}
.world-activities h3 {
  margin-top: 0;
}
.world-activities__list {
  display: grid;
  gap: 7px;
}
.world-activities__list :deep(.app-button) {
  justify-content: space-between;
  white-space: normal;
  line-height: 1.5;
  text-align: left;
}
.world-activities__travel {
  border-top: 1px solid var(--pr-line);
  padding-top: 16px;
  margin-top: 18px;
}
.world-activities__travel > div {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 12px;
}
.world-section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  color: var(--pr-mint);
}
.world-section-heading h3 {
  margin: 0;
}
.world-proposal-card {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 16px 0;
  width: 100%;
  padding: 10px;
  background: #f2c14e0b;
  border: 1px solid #f2c14e75;
  cursor: pointer;
  text-align: left;
  color: var(--pr-lamp);
}
.world-proposal-card svg {
  width: 56px;
  height: 56px;
  flex: none;
}
.world-proposal-card > span:nth-child(2) {
  flex: 1;
}
.world-proposal-card strong {
  display: block;
  font: 15px var(--pr-font-display);
}
.world-proposal-card small {
  display: block;
  font-size: 12px;
  margin-top: 6px;
  color: var(--pr-muted);
}
.world-buildings__requests {
  display: grid;
  gap: 14px;
  margin-top: 16px;
}
.world-buildings__requests > div + div {
  border-top: 1px solid var(--pr-line);
  padding-top: 14px;
}
.world-buildings__requests > div > span {
  display: block;
  font: 14px var(--pr-font-display);
}
.world-buildings__requests small {
  font-size: 12px;
  color: var(--pr-muted-2);
  margin-left: 6px;
}
.world-buildings__requests p {
  font-size: 12px;
  color: var(--pr-muted);
  line-height: 1.8;
  margin: 6px 0 10px;
}
.world-buildings h4 {
  font: 13px var(--pr-font-display);
  color: var(--pr-mint);
  margin: 20px 0 8px;
}
.world-built {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  background: var(--pr-bg-deep);
  color: var(--pr-text);
  border: 1px solid var(--pr-line);
  padding: 8px;
  margin: 8px 0;
  cursor: pointer;
  text-align: left;
}
.world-built svg {
  width: 44px;
  height: 44px;
  flex: none;
}
.world-built > span:nth-child(2) {
  flex: 1;
  font: 13px var(--pr-font-display);
}
.world-built small {
  display: block;
  color: var(--pr-muted);
  font: 12px var(--pr-font-body);
  margin-top: 5px;
}
.world-proposal-history {
  margin-top: 20px;
  color: var(--pr-muted);
  font-size: 12px;
}
.world-proposal-history summary {
  cursor: pointer;
}
.world-proposal-history button {
  display: flex;
  justify-content: space-between;
  width: 100%;
  padding: 10px 0;
  border: 0;
  border-bottom: 1px solid var(--pr-line);
  background: none;
  color: var(--pr-muted);
  text-align: left;
  cursor: pointer;
}
.world-private-note {
  display: flex;
  justify-content: center;
  align-items: center;
  gap: 6px;
  margin: 0;
  font-size: 12px;
  color: var(--pr-muted-2);
}
.world-records {
  margin-top: 16px;
}
.world-records summary {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 16px;
  font: 15px var(--pr-font-display);
  cursor: pointer;
}
.world-records summary span:last-child {
  font-size: 12px;
  color: var(--pr-muted);
}
.world-records ol {
  list-style: none;
  padding: 0 18px;
  margin: 0 0 16px;
  max-height: 420px;
  overflow: auto;
}
.world-records li {
  position: relative;
  display: flex;
  gap: 14px;
  padding: 10px 0 14px;
}
.world-records li + li {
  border-top: 1px solid var(--pr-line);
}
.world-records__dot {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
  margin-top: 5px;
  flex: none;
}
.world-records__meta {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--pr-muted-2);
  line-height: 1.6;
}
.world-records h4 {
  font-size: 13px;
  font-weight: 400;
  line-height: 1.8;
  margin: 6px 0 0;
}
.world-records li p {
  font-size: 12px;
  color: var(--pr-muted);
  line-height: 1.8;
  margin: 4px 0 0;
}
.world-records__empty {
  padding: 0 16px 16px;
  margin: 0;
  color: var(--pr-muted-2);
  font-size: 13px;
  line-height: 1.8;
}
.world-error,
.world-notice,
.world-offline {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  font-size: 13px;
  line-height: 1.8;
  padding: 12px 14px;
  margin: 0 0 16px;
  border: 1px solid #ef6b6b88;
  color: var(--pr-coral);
  background: #ef6b6b09;
}
.world-notice,
.world-offline {
  border-color: var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: var(--pr-mint);
}
.world-offline {
  justify-content: flex-start;
}
.world-offline svg {
  flex: none;
}
.world-notice button {
  background: none;
  border: 0;
  color: var(--pr-muted);
  font-size: 18px;
  cursor: pointer;
}
.world-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  min-height: 240px;
  border: 2px dashed var(--pr-line);
  font: 14px var(--pr-font-display);
  color: var(--pr-muted);
  text-align: center;
  padding: 24px;
}
.world-empty__pixels {
  width: 12px;
  height: 12px;
  background: var(--pr-mint);
  box-shadow:
    18px 0 0 #8fd3c766,
    36px 0 0 #8fd3c733;
  transform: translateX(-18px);
}
.world-photo {
  display: block;
  width: 100%;
  border: 2px solid var(--pr-line-strong);
  image-rendering: pixelated;
}
.world-photo-fields {
  display: grid;
  gap: 16px;
  margin-top: 20px;
}
.world-photo-fields label {
  display: grid;
  gap: 8px;
  font-size: 13px;
  color: var(--pr-muted);
}
.world-photo-fields input,
.world-photo-fields textarea {
  width: 100%;
  padding: 10px;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line-strong);
  color: var(--pr-text);
  font: 14px var(--pr-font-body);
  resize: vertical;
  box-sizing: border-box;
}
.world-download {
  display: inline-flex;
  align-items: center;
  padding: 8px 12px;
  color: var(--pr-mint);
  font: 13px var(--pr-font-display);
  text-decoration: underline;
}
.world-photo-success {
  font-size: 13px;
  color: var(--pr-mint);
  line-height: 1.8;
}
button:focus-visible,
summary:focus-visible,
a:focus-visible,
input:focus-visible,
textarea:focus-visible {
  outline: 2px solid var(--pr-lamp);
  outline-offset: 3px;
}
@media (min-width: 1400px) {
  .world-layout {
    grid-template-columns: minmax(0, 1fr) 294px;
    gap: 28px;
  }
  .world-map__scene {
    padding: 24px 20px;
  }
}
@media (max-width: 1100px) {
  .world-layout {
    grid-template-columns: minmax(0, 1fr) 240px;
    gap: 16px;
  }
  .world-map__scene {
    padding: 22px 12px 16px;
    gap: 8px;
  }
  .world-map__pet {
    position: absolute;
    bottom: 6px;
    right: 8px;
    font-size: 12px;
  }
  .world-map__name small {
    font-size: 12px;
    margin-bottom: 8px;
  }
  .world-away {
    flex-wrap: wrap;
  }
  .world-status,
  .world-activities,
  .world-buildings {
    padding: 14px;
  }
  .world-stage-footer {
    flex-wrap: wrap;
  }
}
@media (max-width: 850px) {
  .world-layout {
    grid-template-columns: minmax(0, 1fr);
  }
  .world-sidebar {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .world-buildings {
    grid-column: 1/-1;
  }
  .world-private-note {
    grid-column: 1/-1;
  }
  .world-buildings__requests {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 20px;
  }
  .world-buildings__requests > div + div {
    border-top: 0;
    border-left: 1px solid var(--pr-line);
    padding: 0 0 0 20px;
  }
  .world-map__name small {
    font-size: 12px;
  }
}
@media (max-width: 520px) {
  .private-world {
    padding-top: 4px;
  }
  .world-heading {
    margin-bottom: 20px;
    gap: 10px;
  }
  .world-heading h2 {
    font-size: 22px;
  }
  .world-heading h2 span {
    font-size: 12px;
    line-height: 1.7;
  }
  .world-eyebrow {
    font-size: 12px;
    letter-spacing: 0.06em;
  }
  .world-clock {
    font-size: 16px;
    gap: 5px;
  }
  .world-clock small {
    font-size: 12px;
  }
  .world-map {
    gap: 6px;
    margin-bottom: 20px;
  }
  .world-map__scene {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: 7px;
    padding: 17px 9px 25px;
  }
  .world-map__name {
    font-size: 14px;
  }
  .world-map__name small {
    display: none;
  }
  .world-map__scene > .app-icon {
    width: 20px;
    height: 20px;
  }
  .world-map__pet {
    left: 9px;
    right: auto;
    bottom: 8px;
    font-size: 12px;
    gap: 4px;
  }
  .world-map__arrow {
    position: absolute;
    bottom: 5px;
    right: 9px;
    font-size: 16px;
  }
  .world-map__number {
    top: 5px;
    right: 6px;
    font-size: 12px;
  }
  .world-stage-heading h3 {
    font-size: 18px;
  }
  .world-stage-heading__side {
    flex-direction: column;
    align-items: flex-end;
    gap: 6px;
  }
  .world-stage-heading__side > span:not(.form-switch) {
    display: none;
  }
  .world-sidebar-toggle {
    padding: 5px 7px;
    font-size: 12px;
  }
  .world-stage-footer {
    gap: 10px;
    margin: 12px 0 16px;
  }
  .world-stage-footer > p {
    font-size: 12px;
  }
  .world-stage-footer > div {
    margin-left: auto;
  }
  .world-away {
    padding: 12px;
  }
  .world-away > div:last-child {
    width: 100%;
    justify-content: flex-end;
  }
  .world-sidebar {
    grid-template-columns: minmax(0, 1fr);
  }
  .world-status__activity {
    font-size: 20px;
  }
  .world-buildings__requests {
    gap: 12px;
  }
  .world-buildings__requests > div + div {
    padding-left: 12px;
  }
  .world-status__buttons {
    margin-top: 12px;
  }
  .world-records__meta {
    gap: 4px 10px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .world-map__scene {
    transition: none;
  }
}
.world-keepsakes {
  padding: 18px;
}
.world-keepsakes h3 {
  margin-top: 0;
}
.world-keepsakes ul {
  list-style: none;
  padding: 0;
  margin: 8px 0;
}
.world-keepsakes li {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}
.world-keepsakes svg {
  width: 36px;
  height: 36px;
}
</style>
