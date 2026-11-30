<script setup lang="ts">
import { useMediaQuery } from '@vueuse/core'
import ColorSlotsEditor from '@/features/studio/ColorSlotsEditor.vue'
import type { ColorSlots } from '@/features/studio/colorSlots'
import PetFormButton from '@/features/pet/components/PetFormButton.vue'
import { computed, defineAsyncComponent, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue'
import { useRouter } from 'vue-router'
import { useQuery, useQueryClient } from '@tanstack/vue-query'
import { useRoomQuery } from '@/queries/useRoom'
import { usePetLifeQuery, usePetQuery } from '@/queries/usePet'
import { useLifeStateQuery } from '@/queries/useLife'
import { useInventoryQuery } from '@/queries/useComponents'
import { useAiStatusQuery } from '@/queries/useAi'
import { queryKeys } from '@/queries/keys'
import { useEditorStore } from '@/stores/editor'
import { useUiStore } from '@/stores/ui'
import { roomApi } from '@/api/room'
import { petApi } from '@/api/pet'
import { worldApi } from '@/api/world'
import { lifeApi } from '@/api/life'
import type { WorldSnapshot } from '@/types/world'
import type { PetPose } from '@/lib/petPose'
import { homeFurnitureActivity, homePetVisible, homeWorldPose } from '@/lib/worldHome'
import { sceneName } from '@/lib/life'
import PrivateWorld from '@/features/world/PrivateWorld.vue'
import { ApiError } from '@/api/http'
import { errorMessage } from '@/lib/errors'
import { FLOOR_STYLES, WALL_STYLES } from '@/lib/roomStyles'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft, Room } from '@/types/room'
import RoomStage from '@/components/room/RoomStage.vue'
import RoomStagePixi from '@/scene/integrations/RoomStagePixi.vue'
import { currentPixiScene } from '@/scene/pixiFlag'
import RoomSidePanel from '@/features/room/RoomSidePanel.vue'
import RoomActivityCard from '@/features/room/RoomActivityCard.vue'
import { roomMusicTracks, useRoomMusic } from '@/features/room/useRoomMusic'
import InventoryPanel from '@/features/room/InventoryPanel.vue'
import ChatDrawer from '@/features/room/ChatDrawer.vue'
import CameraDialog from '@/features/room/CameraDialog.vue'
// 共同活动面板体积较大且只在用户打开时才会渲染，按需加载可让房间首屏 chunk 降到 500KB 以下。
const ListeningPanel = defineAsyncComponent(() => import('@/features/room/ListeningPanel.vue'))
const ReadingPanel = defineAsyncComponent(() => import('@/features/room/ReadingPanel.vue'))
import { isRecordPlayer, roomJpeg, type ListeningVisual } from '@/features/room/listeningVisual'
const VisionPanel = defineAsyncComponent(() => import('@/features/room/VisionPanel.vue'))
import PhotoAlbumSection from '@/features/room/PhotoAlbumSection.vue'
import { useActivityWalk } from '@/features/room/useActivityWalk'
import type { ReadingScene } from '@/api/activities'
import { activitiesApi } from '@/api/activities'
import { buildWalkableGrid, findExploreTargets, findNearestWalkable, findPath, localDateKey, pickLineForTags, usePetLife, WALK_STEP_MS } from '@/features/room/usePetLife'
import PetDiarySection from '@/features/pet/PetDiarySection.vue'
import WeatherPicker from '@/features/weather/WeatherPicker.vue'
import {legacyPhase,PHASE_LABELS} from '@/features/weather/options'
import type { DayPhase } from '@/lib/dayPhase'
import AppButton from '@/components/ui/AppButton.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppDrawer from '@/components/ui/AppDrawer.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppSkeleton from '@/components/ui/AppSkeleton.vue'

const smallScreen=useMediaQuery('(max-width: 960px)')
const petPanelOpen=ref(false)
const selectedPaletteComponent=computed(()=>editor.components.find(c=>c.id===editor.selected?.componentId))
const selectedSlots=computed<ColorSlots|null>(()=>selectedPaletteComponent.value?.colorSlots?{...selectedPaletteComponent.value.colorSlots,values:{...selectedPaletteComponent.value.colorSlots.values,...editor.selected?.paletteOverride}}:null)
const roomQuery = useRoomQuery()
const petQuery = usePetQuery()
const lifeQuery = usePetLifeQuery(50)
const lifeStateQuery = useLifeStateQuery()
const inventoryQuery = useInventoryQuery()
const aiStatusQuery = useAiStatusQuery()
const editor = useEditorStore()
const ui = useUiStore()
const router = useRouter()
const queryClient = useQueryClient()

/** 默认走 Pixi；`?renderer=legacy` 或 `VITE_SCENE_RENDERER=legacy` 时回退 legacy DOM 渲染。 */
const pixiRendererActive = currentPixiScene()
const sceneRenderer = pixiRendererActive ? RoomStagePixi : RoomStage

const lifeState = computed(() => lifeStateQuery.data.value ?? null)

const editMode = ref(true)
const worldOpen = ref(false)
const environmentQuery=useQuery({queryKey:['world','environment'],queryFn:worldApi.environment,enabled:computed(()=>!worldOpen.value),refetchInterval:5000})
const reflectionsQuery = useQuery({
  queryKey: ['pet', 'reflections'],
  queryFn: lifeApi.reflections,
  enabled: computed(() => !worldOpen.value),
  refetchInterval: 60000,
})

/**
 * M1c 场景优先布局：左右栏可收起，默认展开，保证旧操作习惯与 e2e 不变。
 * 状态记在 localStorage，隐私模式下退回内存状态。
 */
const LEFT_COLLAPSED_KEY = 'pixroom.room.leftCollapsed'
const RIGHT_COLLAPSED_KEY = 'pixroom.room.rightCollapsed'

function readCollapsed(key: string): boolean {
  try {
    return window.localStorage.getItem(key) === '1'
  } catch {
    return false
  }
}

function rememberCollapsed(key: string, collapsed: boolean): void {
  try {
    if (collapsed) window.localStorage.setItem(key, '1')
    else window.localStorage.removeItem(key)
  } catch {
    // 隐私模式 / 禁用 localStorage 时只保留内存状态
  }
}

const leftPanelCollapsed = ref(readCollapsed(LEFT_COLLAPSED_KEY))
const rightPanelCollapsed = ref(readCollapsed(RIGHT_COLLAPSED_KEY))
watch(leftPanelCollapsed, (value) => rememberCollapsed(LEFT_COLLAPSED_KEY, value))
watch(rightPanelCollapsed, (value) => rememberCollapsed(RIGHT_COLLAPSED_KEY, value))

const worldSnapshot = shallowRef<WorldSnapshot | null>(null)
/** 环境/天气（M1c）：世界快照里附带；缺失时渲染器按 dayPhase + 晴天兜底。 */
const environment = computed(() => {
  const fromWorld=worldSnapshot.value?.environment,fromQuery=environmentQuery.data.value
  return fromQuery&&(!fromWorld||fromQuery.serverTime>=fromWorld.serverTime)?fromQuery:fromWorld??null
})
const worldReceivedAt = ref(Date.now())
const worldTick = ref(Date.now())
let worldClockTimer: ReturnType<typeof setInterval> | undefined
const cameraPose = ref<PetPose | null>(null)
const cameraHasPet = ref(true)

let worldSnapshotLoading = false

/** 以服务端为准：进小屋先读世界位置；没有世界时初始化一次。 */
async function loadWorldSnapshot() {
  if (worldSnapshot.value || worldSnapshotLoading) return
  worldSnapshotLoading = true
  try {
    applyWorldSnapshot(await worldApi.get())
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      try {
        applyWorldSnapshot(await worldApi.reconcile())
      } catch {
        // 服务端暂时不可用时仍保留旧小屋的离线表现
      }
    }
  } finally {
    worldSnapshotLoading = false
  }
}

function applyWorldSnapshot(value: WorldSnapshot) {
  if (worldSnapshot.value && value.version < worldSnapshot.value.version) return
  const lastEvent = worldSnapshot.value?.events[0]?.id
  worldSnapshot.value = value
  if(value.environment)queryClient.setQueryData(['world','environment'],value.environment)
  worldReceivedAt.value = Date.now()
  if (value.events[0]?.id !== lastEvent) void queryClient.invalidateQueries({ queryKey: queryKeys.petLife })
}

async function worldAction(request: Promise<WorldSnapshot>) {
  try {
    applyWorldSnapshot(await request)
    // 用户操作会改变生活上下文；立即取一次生活状态，让位置/计划不用等下一轮轮询。
    void queryClient.invalidateQueries({ queryKey: queryKeys.lifeState })
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  }
}
const saving = ref(false)
const stoppingActivity = ref(false)
const chatOpen = ref(false)
const cameraOpen = ref(false)
const inventoryOpen = ref(false)
const settingsOpen = ref(false)
const conflictOpen = ref(false)
const leaveDialogOpen = ref(false)
const busyAction = ref<string | null>(null)
const settingsName = ref('')
const settingsWall = ref('night')
const settingsFloor = ref('wood')

const room = computed<Room | null>(() => roomQuery.data.value ?? null)
const pet = computed(() => petQuery.data.value ?? null)
const lifeEvents = computed(() => lifeQuery.data.value ?? [])
const todayLifeEvents = computed(() => {
  const today = localDateKey(new Date())
  return lifeEvents.value.filter((event) => event.occurredAt.slice(0, 10) === today)
})
const greeting = ref<string | null>(null)
let greetingRequested = false
const inventory = computed<PixelComponent[]>(() => inventoryQuery.data.value ?? [])
const aiStatus = computed(() => aiStatusQuery.data.value ?? null)

const draftPlacements = computed<PlacementDraft[]>(() => editor.placements)
const stagePlacements = computed<PlacementDraft[]>(() => {
  if (editMode.value) return draftPlacements.value
  const value = room.value
  if (!value) return []
  return value.placements.map((placement) => ({
    key: 's' + placement.id,
    componentId: placement.componentId,
    x: placement.x,
    y: placement.y,
    layer: placement.layer,
    rotation: placement.rotation,
    zIndex: placement.zIndex,
    paletteOverride: placement.paletteOverride,
  }))
})
const stageComponents = computed<PixelComponent[]>(() =>
  editMode.value ? editor.components : (room.value?.components ?? []),
)
const stageWall = computed(() => (editMode.value ? editor.wallStyle : (room.value?.wallStyle ?? 'night')))
const stageFloor = computed(() => (editMode.value ? editor.floorStyle : (room.value?.floorStyle ?? 'wood')))
const selectedComponent = computed<PixelComponent | null>(() => {
  const placement = editor.selected
  return placement ? (editor.componentMap.get(placement.componentId) ?? null) : null
})

const phase=computed<DayPhase>(()=>legacyPhase(environment.value?.phase))
const phaseLabelText=computed(()=>environment.value?PHASE_LABELS[environment.value.phase]:'自动')
const clock=computed(()=>{
  const received=environment.value===environmentQuery.data.value?environmentQuery.dataUpdatedAt.value:worldReceivedAt.value
  const time=environment.value?environment.value.serverTime+Math.max(0,worldTick.value-received):worldTick.value
  return new Intl.DateTimeFormat('zh-CN',{timeZone:'Asia/Shanghai',hour:'2-digit',minute:'2-digit',hour12:false}).format(time)
})
const cameraPhase = ref<DayPhase>('NIGHT')
const audioOpen = ref(false)
const readOpen = ref(false)
const readingEntry = ref<ReadingScene>('HOME')
const readingScene = ref<ReadingScene | null>(null)
const readingSpeech = ref<string | null>(null)
const readingSpeaking = ref(false)
const bookshelfKey = ref<string | null>(null)
const roomStage = ref<{ capture?: () => Promise<Blob | null> } | null>(null)
const recordPlayerKey = ref<string | null>(null)
const listening = shallowRef<ListeningVisual>({ active: false, playing: false, speaking: false, speech: null, energy: 0 })
const roomMusicSuspended = computed(() => audioOpen.value || listening.value.active || readOpen.value || Boolean(readingScene.value))
const {
  audio: roomMusicAudio, track: roomMusicTrack, volume: roomMusicVolume, active: roomMusicActive,
  playing: roomMusicPlaying, waitingForGesture: roomMusicWaitingForGesture,
  error: roomMusicError, toggle: toggleRoomMusic, playbackFailed: roomMusicFailed,
} = useRoomMusic(roomMusicSuspended)
const { pose: activityPose, approach: activityApproach, clear: clearActivityPose } = useActivityWalk()
const seeOpen = ref(false)
const seeSpeech = ref<string | null>(null)

/** 聊天/相机/设置/未保存弹窗打开时，宠物自主行为暂停；编辑模式下仍会自己活动。 */
const petPaused = computed(
  () =>
    chatOpen.value ||
    cameraOpen.value ||
    settingsOpen.value ||
    leaveDialogOpen.value ||
    conflictOpen.value ||
    listening.value.active || audioOpen.value || readOpen.value || seeOpen.value,
)

async function loadGreeting() {
  try {
    const result = await petApi.greeting()
    if (result.shown && result.line) greeting.value = result.line
  } catch {
    // 问候失败不阻塞房间
  }
}

watch(
  pet,
  (value) => {
    if (value && !greetingRequested) {
      greetingRequested = true
      void loadGreeting()
    }
  },
  { immediate: true },
)

const interactionLineCache = new Map<number, { line: string | null; at: number }>()
const INTERACTION_RETRY_MS = 10 * 60 * 1000

/** 首次遇到组件时请求 AI 台词；失败/超时返回 null，宠物回退标签模板。失败结果缓存 10 分钟，避免反复等待。 */
async function generateInteractionLine(componentId: number): Promise<string | null> {
  const now = Date.now()
  const cached = interactionLineCache.get(componentId)
  if (cached && (cached.line || now - cached.at < INTERACTION_RETRY_MS)) {
    return cached.line
  }
  try {
    const result = await petApi.interactionLine(componentId, phase.value)
    const line = result.line && result.line.trim() ? result.line.trim() : null
    interactionLineCache.set(componentId, { line, at: Date.now() })
    return line
  } catch {
    interactionLineCache.set(componentId, { line: null, at: Date.now() })
    return null
  }
}

const petLife = usePetLife({
  width: () => editor.width,
  height: () => editor.height,
  placements: () => stagePlacements.value,
  components: () => stageComponents.value,
  phase: () => phase.value,
  paused: () => petPaused.value,
  enabled: () => Boolean(pet.value) && !worldSnapshot.value,
  generateLine: generateInteractionLine,
  onExplore: (target) => {
    // 编辑草稿里的物件没有保存到服务端，只演出、不记事实
    if (editMode.value && editor.dirty) return
    void petApi
      .reportExplore(target.componentId)
      .then(() => queryClient.invalidateQueries({ queryKey: queryKeys.petLife }))
      .catch(() => {
        // 上报失败不影响宠物继续活动
      })
  },
})
const { pose: legacyPose, poke: legacyPoke, state: legacyState, moveTo: legacyMove } = petLife

/** 两个接口都返回世界角色。用较新的快照，避免切回小屋时旧的生活状态覆盖正在播放的动作。 */
const homeSource = computed(() => {
  const state = lifeState.value
  const world = worldSnapshot.value
  if (state?.actor && Number.isFinite(state.actor.x) && Number.isFinite(state.actor.y) && (
    !world || state.worldVersion > world.version || (state.worldVersion === world.version && state.serverTime > world.serverTime)
  )) {
    return { actor: state.actor, serverTime: state.serverTime, receivedAt: lifeStateQuery.dataUpdatedAt.value }
  }
  return world ? { actor: world.actor, serverTime: world.serverTime, receivedAt: worldReceivedAt.value } : null
})
const homeActor = computed(() => homeSource.value?.actor ?? null)
const homeNow = computed(() => {
  const source = homeSource.value
  return source ? source.serverTime + Math.max(0, worldTick.value - source.receivedAt) : worldTick.value
})
const explorationComponent = computed(() =>
  room.value?.components.find((item) => item.id === homeActor.value?.targetComponentId),
)
const explorationKey = computed(() => {
  const actor = homeActor.value
  const component = explorationComponent.value
  if (!component || worldOpen.value || petPaused.value || editor.dirty || actor?.scene !== 'HOME' || actor.state !== 'ACTING') return null
  if (actor.activity !== 'EXPLORE' && actor.activity !== 'LOOK_UP') return null
  if (homeNow.value < (actor.pathEndsAt ?? actor.startedAt) || (actor.endsAt != null && homeNow.value >= actor.endsAt)) return null
  return `${actor.startedAt}:${component.id}`
})
const explorationReaction = shallowRef<{ key: string; line: string } | null>(null)
watch(explorationKey, async (key) => {
  const component = explorationComponent.value
  if (!key || !component || explorationReaction.value?.key === key) return
  const fallback = pickLineForTags(component.tags, component.name)
  explorationReaction.value = {
    key,
    line: fallback.includes(component.name) ? fallback : `我想凑近看看「${component.name}」。`,
  }
  const line = await generateInteractionLine(component.id)
  if (line && explorationReaction.value?.key === key) explorationReaction.value = { key, line }
})
const regularPetPose = computed(() => {
  const source = homeSource.value
  if (!source) return legacyPose.value ? { ...legacyPose.value, form: pet.value?.form } : null
  return homeWorldPose(source.actor, source.serverTime, homeNow.value, {
    room: room.value,
    form: pet.value?.form,
    reducedMotion: window.matchMedia?.('(prefers-reduced-motion: reduce)').matches,
  })
})
const petPose = computed<PetPose | null>(() => {
  if (!activityPose.value) {
    const pose = regularPetPose.value
    const reaction = explorationReaction.value
    const bubble = seeOpen.value ? seeSpeech.value : reaction?.key === explorationKey.value ? reaction?.line : null
    return pose && bubble ? { ...pose, bubble, state: 'TALK' } : pose
  }
  const visual = listening.value
  const walking = activityPose.value.state === 'WALK'
  const reading = readingScene.value === 'HOME'
  const bubble = reading ? readingSpeech.value : visual.speech
  const talking = reading ? readingSpeaking.value : visual.speaking
  const thinking = reading && bubble === '· · ·'
  return {
    ...activityPose.value,
    bubble,
    state: walking ? 'WALK' : talking ? 'TALK' : thinking ? 'LOOK' : 'IDLE',
    clip: walking ? 'walk' : talking ? 'talk' : thinking ? 'look_up' : 'sit',
    musicEnergy: reading || walking || !visual.playing ? 0 : visual.energy,
  }
})
const showHomePet = computed(() => {
  if (activityPose.value) return true
  const serverBacked = Boolean(homeSource.value)
  return homePetVisible(homeActor.value) && !(serverBacked && editor.dirty)
})

const MAX_APPROACH_MS = 3_000
const MIN_APPROACH_STEP_MS = 24

function activityKindLabel(kind: 'LISTEN' | 'READ' | 'STARGAZE'): string {
  return kind === 'LISTEN' ? '听歌' : kind === 'READ' ? '读书' : '看星星'
}

/**
 * 同一用户同一时刻只能有一个 RUNNING 活动。打开入口前先查 `/activities/active`，
 * 已在进行另一类活动时给出提示，而不是发请求等后端 40902。
 * 同类活动（例如刷新后的听歌）允许打开面板继续。
 */
async function canOpenActivity(kind: 'LISTEN' | 'READ'): Promise<boolean> {
  try {
    const active = await activitiesApi.active()
    if (active && active.kind !== kind) {
      ui.toast(`她正在和你${activityKindLabel(active.kind)}，先结束那次再来吧。`, 'error')
      return false
    }
  } catch {
    // 预检失败不阻塞入口，后端仍会做并发约束。
  }
  return true
}

async function openAudio(key?: string) {
  if (!(await canOpenActivity('LISTEN'))) return
  seeOpen.value = false
  recordPlayerKey.value = key ?? null
  audioOpen.value = true
}

function isBookshelf(component: PixelComponent) {
  return /书架|书柜|bookshelf|bookcase/i.test([component.name, ...component.tags].join(' '))
}

async function openReading(scene: ReadingScene = 'HOME', key?: string) {
  if (!(await canOpenActivity('READ'))) return
  seeOpen.value = false
  readingEntry.value = scene
  bookshelfKey.value = key ?? null
  readOpen.value = true
}

function onStageSelect(key: string | null) {
  editor.select(key)
  if (editMode.value || !key) return
  const placement = stagePlacements.value.find(item => item.key === key)
  const component = stageComponents.value.find(item => item.id === placement?.componentId)
  if (component && isRecordPlayer(component.name, component.tags)) void openAudio(key)
  else if (component && isBookshelf(component)) void openReading('HOME', key)
  else if (component && homeActor.value?.scene === 'HOME' && !petPaused.value) {
    void worldAction(worldApi.activity(homeFurnitureActivity(component), component.id))
  }
}

async function captureForModel() {
  const blob = await roomStage.value?.capture?.()
  return blob ? roomJpeg(blob) : undefined
}

function setListeningVisual(visual: ListeningVisual) {
  const wasActive = listening.value.active
  listening.value = visual
  if (!visual.active) {
    if (readingScene.value !== 'HOME') clearActivityPose()
    return
  }
  if (!wasActive) approachHomeActivity(false)
}

function setReadingVisual(scene: ReadingScene | null, speech: string | null, speaking: boolean) {
  const previous = readingScene.value
  readingScene.value = scene
  readingSpeech.value = speech
  readingSpeaking.value = speaking
  if (scene === previous) return
  if (scene === 'HOME') {
    approachHomeActivity(true)
  } else {
    if (!listening.value.active) clearActivityPose()
    if (scene === 'GARDEN') {
      readingEntry.value = scene
      worldOpen.value = true
    }
  }
}

function approachHomeActivity(reading: boolean) {
  const grid = buildWalkableGrid(editor.width, editor.height, stagePlacements.value, stageComponents.value)
  const base = regularPetPose.value
  const from = findNearestWalkable(grid, base && homePetVisible(homeActor.value)
    ? { x: Math.round(base.x), y: Math.round(base.y) }
    : { x: Math.floor(editor.width / 2), y: editor.height - 2 })
  if (!from) return
  const key = reading ? bookshelfKey.value : recordPlayerKey.value
  const furniture = stagePlacements.value.filter(item => {
    if (key) return item.key === key
    const component = stageComponents.value.find(candidate => candidate.id === item.componentId)
    return component && (reading ? isBookshelf(component) : isRecordPlayer(component.name, component.tags))
  })
  const target = findExploreTargets(grid, from, furniture, stageComponents.value)[0]
  const path = target ? findPath(grid, from, target.cell) : null
  const initial: PetPose = { ...from, form: pet.value?.form, facing: base?.facing ?? 'down', state: 'IDLE', bubble: null }
  // 3s 是“不阻塞开场”的上限，不是取消走位的条件：按比例压缩步间隔；
  // 路太长时只走 3s 内能到的最近一步，也一定落到可行点上。
  const fullPath = path ?? []
  const maxSteps = Math.max(1, Math.floor(MAX_APPROACH_MS / MIN_APPROACH_STEP_MS))
  const steps = fullPath.length > maxSteps ? fullPath.slice(0, maxSteps) : fullPath
  const stepMs = steps.length
    ? Math.min(WALK_STEP_MS, Math.max(MIN_APPROACH_STEP_MS, Math.floor(MAX_APPROACH_MS / steps.length)))
    : WALK_STEP_MS
  activityApproach(initial, steps, target?.facing, stepMs)
}

function onListeningSaved() {
  for (const queryKey of [queryKeys.pet, queryKeys.petLife, queryKeys.petDiary, queryKeys.petMemories]) {
    void queryClient.invalidateQueries({ queryKey })
  }
}

const petState = computed(
  () => petPose.value?.state ?? (homeActor.value ? 'IDLE' : legacyState.value),
)
const awayText = computed(() => {
  const actor = homeActor.value
  if (!actor) return '小鲸正在别处。'
  if (actor.state === 'TRAVELING') {
    return `小鲸正在前往${sceneName(actor.targetScene ?? actor.scene)}。`
  }
  const activity = actor.activityLabel?.trim()
  return `小鲸正在${sceneName(actor.scene)}${activity ? '，' + activity : ''}。`
})

function pokePet() {
  if (worldSnapshot.value) void worldAction(worldApi.poke())
  else legacyPoke()
}

async function stopCurrentActivity() {
  if (stoppingActivity.value || homeActor.value?.state !== 'ACTING') return
  stoppingActivity.value = true
  try {
    await worldAction(worldApi.poke())
  } finally {
    stoppingActivity.value = false
  }
}

/** 点击地板：只跟随走路，不唤醒、不弹气泡。 */
function onFloorClick(cell: { x: number; y: number }) {
  if (listening.value.active || readingScene.value) return
  if (worldSnapshot.value) {
    if (editor.dirty) return
    if (!homePetVisible(worldSnapshot.value.actor)) { worldOpen.value = true; return }
    void worldAction(worldApi.move(cell))
  } else legacyMove(cell)
}

watch(
  room,
  (value) => {
    if (!value) return
    if (!editor.roomId || (!editor.dirty && value.version !== editor.version)) {
      editor.init(value)
    }
    settingsName.value = editor.roomName
    settingsWall.value = editor.wallStyle
    settingsFloor.value = editor.floorStyle
  },
  { immediate: true },
)

function toggleEdit() {
  worldOpen.value = false
  if (!editMode.value) {
    editMode.value = true
    return
  }
  if (editor.dirty) {
    leaveDialogOpen.value = true
    return
  }
  editMode.value = false
}

async function saveAndExit() {
  leaveDialogOpen.value = false
  if (await save()) editMode.value = false
}

async function toggleWorld() {
  if (saving.value) return
  if (worldOpen.value) {
    worldOpen.value = false
    return
  }
  // 世界里的小屋只读取已保存布局，先确认草稿落库再切换视图。
  if (editor.dirty && !(await save())) return
  worldOpen.value = true
}

function discardAndExit() {
  leaveDialogOpen.value = false
  const value = room.value
  if (value) editor.init(value)
  editMode.value = false
}

function layoutDraft() {
  return editor.placements.map(({ componentId, x, y, layer, rotation, zIndex, paletteOverride }) => ({
    componentId, x, y, layer, rotation, zIndex, paletteOverride,
  }))
}

async function save(): Promise<boolean> {
  const value = room.value
  if (!value || saving.value) return false
  const draft = {
    name: editor.roomName,
    wallStyle: editor.wallStyle,
    floorStyle: editor.floorStyle,
    placements: layoutDraft(),
  }
  // 草稿的版本不能被后台刷新或元信息响应中的新版本替换，否则会覆盖其他页面的编辑。
  const version = editor.version
  saving.value = true
  try {
    const metaChanged =
      draft.name !== value.name ||
      draft.wallStyle !== value.wallStyle ||
      draft.floorStyle !== value.floorStyle
    if (metaChanged) {
      const updated = await roomApi.update({
        name: draft.name,
        wallStyle: draft.wallStyle,
        floorStyle: draft.floorStyle,
      })
      queryClient.setQueryData(queryKeys.room, updated)
    }
    const saved = await roomApi.saveLayout({
      version,
      placements: draft.placements,
    })
    queryClient.setQueryData(queryKeys.room, saved)
    const unchanged = editor.roomName === draft.name
      && editor.wallStyle === draft.wallStyle && editor.floorStyle === draft.floorStyle
      && JSON.stringify(layoutDraft()) === JSON.stringify(draft.placements)
    if (unchanged) editor.markSaved(saved)
    else editor.version = saved.version
    await queryClient.invalidateQueries({ queryKey: queryKeys.room })
    void queryClient.invalidateQueries({ queryKey: queryKeys.petLife })
    ui.toast(unchanged ? '房间已保存' : '本次修改已保存，还有新的修改未保存', unchanged ? 'success' : 'info')
    return !editor.dirty
  } catch (error) {
    if (error instanceof ApiError && error.status === 409) {
      conflictOpen.value = true
      await roomQuery.refetch()
    } else {
      ui.toast(errorMessage(error), 'error')
    }
    return false
  } finally {
    saving.value = false
  }
}

function reloadLatest() {
  const value = room.value
  if (value) {
    editor.init(value)
    settingsName.value = value.name
    settingsWall.value = value.wallStyle
    settingsFloor.value = value.floorStyle
  }
  conflictOpen.value = false
  ui.toast('已加载最新房间', 'success')
}

function useComponent(component: PixelComponent) {
  if (!editMode.value) {
    editMode.value = true
    ui.toast('已进入编辑模式', 'info')
  }
  editor.addComponent(component)
  inventoryOpen.value = false
  ui.toast('已放入房间：' + component.name, 'success')
}

async function act(action: 'FEED' | 'PET' | 'PLAY') {
  busyAction.value = action
  try {
    const result = await petApi.act(action)
    queryClient.setQueryData(queryKeys.pet, result.pet)
    void queryClient.invalidateQueries({ queryKey: queryKeys.petLife })
    ui.toast(result.message, 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  } finally {
    busyAction.value = null
  }
}

/** 取消当前计划：服务端幂等；成功后刷新生活状态与生活事件。 */
async function cancelPlan(id: number) {
  try {
    const state = await lifeApi.cancelPlan(id)
    queryClient.setQueryData(queryKeys.lifeState, state)
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.lifeState }),
      queryClient.invalidateQueries({ queryKey: queryKeys.petLife }),
    ])
    ui.toast('已经让她停下了', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  }
}

function openSettings() {
  settingsName.value = editor.roomName
  settingsWall.value = editor.wallStyle
  settingsFloor.value = editor.floorStyle
  settingsOpen.value = true
}

async function applySettings() {
  if (!settingsName.value.trim()) {
    ui.toast('房间名不能为空', 'error')
    return
  }
  try {
    const updated = await roomApi.update({
      name: settingsName.value.trim(),
      ...(!pixiRendererActive && { wallStyle: settingsWall.value, floorStyle: settingsFloor.value }),
    })
    queryClient.setQueryData(queryKeys.room, updated)
    if (editor.dirty) {
      // 设置接口没有保存家具布局，不能把未保存的删除/移动标记为已保存。
      editor.roomName = updated.name
      editor.wallStyle = updated.wallStyle
      editor.floorStyle = updated.floorStyle
    } else editor.init(updated)
    settingsOpen.value = false
    await queryClient.invalidateQueries({ queryKey: queryKeys.room })
    ui.toast('房间设置已更新', 'success')
  } catch (error) {
    ui.toast(errorMessage(error), 'error')
  }
}

function openCamera() {
  cameraPhase.value = phase.value
  cameraPose.value = petPose.value ? { ...petPose.value } : null
  cameraHasPet.value = showHomePet.value
  cameraOpen.value = true
}

function onCameraPublished(postId: number) {
  cameraOpen.value = false
  void queryClient.invalidateQueries({ queryKey: queryKeys.feed('ALL') })
  void router.push('/post/' + postId)
}

function onKeydown(event: KeyboardEvent) {
  if (worldOpen.value) return
  if (!editMode.value) return
  const target = event.target as HTMLElement | null
  if (target && ['INPUT', 'TEXTAREA', 'SELECT'].includes(target.tagName)) return
  const key = event.key.toLowerCase()
  if ((event.ctrlKey || event.metaKey) && key === 'z') {
    event.preventDefault()
    if (event.shiftKey) editor.redo()
    else editor.undo()
    return
  }
  if ((event.key === 'Delete' || event.key === 'Backspace') && editor.selectedKey) {
    event.preventDefault()
    editor.removeSelected()
    return
  }
  if (key === 'r' && editor.selectedKey) {
    event.preventDefault()
    editor.rotateSelected()
  }
}

function onBeforeUnload(event: BeforeUnloadEvent) {
  if (!editor.dirty && !saving.value) return
  event.preventDefault()
  event.returnValue = ''
}

watch(worldOpen, (open) => {
  if (open) void loadWorldSnapshot()
})

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('beforeunload', onBeforeUnload)
  worldClockTimer = setInterval(() => { worldTick.value = Date.now() }, 150)
  void loadWorldSnapshot()
})
onUnmounted(() => {
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('beforeunload', onBeforeUnload)
  clearInterval(worldClockTimer)
})
</script>

<template>
  <section class="room-page">
    <audio ref="roomMusicAudio" loop preload="none" @error="roomMusicFailed" />
    <!-- loading：房间舞台先占位 60vh 骨架，加载完成后布局不跳动 -->
    <div v-if="roomQuery.isPending.value" class="room-page__state room-page__state--skeleton" role="status">
      <span class="sr-only">正在打开房间</span>
      <AppSkeleton variant="block" height="60vh" />
    </div>
    <div v-else-if="roomQuery.isError.value" class="room-page__state">
      <AppEmpty title="房间没有打开" description="可能是网络或登录状态问题。">
        <template #action>
          <AppButton @click="roomQuery.refetch()">重新加载</AppButton>
        </template>
      </AppEmpty>
    </div>

    <template v-else-if="room">
      <header class="room-head">
        <div class="room-head__title">
          <p class="room-head__eyebrow">MY PIXEL ROOM</p>
          <h1 class="room-head__name">{{ worldOpen ? '和小鲸的私人世界' : editMode ? editor.roomName : room.name }}</h1>
          <p v-if="!worldOpen && (room.sourceAuthorNickname || editor.dirty)" class="room-head__meta">
            <span v-if="room.sourceAuthorNickname">复刻自 {{ room.sourceAuthorNickname }}</span>
            <span v-if="editor.dirty" class="room-head__dirty">未保存</span>
          </p>
        </div>
        <div class="room-head__actions">
          <AppButton v-if="smallScreen && !worldOpen" size="sm" variant="soft" @click="petPanelOpen=true">小鲸日常</AppButton>
          <AppButton size="sm" :variant="worldOpen ? 'primary' : 'soft'" :disabled="saving" @click="toggleWorld">
            {{ worldOpen ? '返回我的小屋' : '我的世界' }}
          </AppButton>
          <template v-if="!worldOpen">
          <AppButton size="sm" :variant="editMode ? 'soft' : 'primary'" @click="toggleEdit">
            {{ editMode ? '预览房间' : '布置房间' }}
          </AppButton>
          <AppButton v-if="editMode" size="sm" variant="primary" :loading="saving" @click="save">保存</AppButton>
          <AppButton size="sm" variant="lamp" @click="openCamera">
            <AppIcon name="camera" :size="15" /> 相机
          </AppButton>
          <AppButton v-if="pet" size="sm" variant="lamp" @click="openAudio()">唱片机</AppButton>
          <AppButton v-if="pet" size="sm" variant="lamp" @click="openReading()">书架</AppButton>
          <AppButton v-if="pet" size="sm" variant="soft" :disabled="listening.active" @click="seeOpen = true">让她看看</AppButton>
          <AppButton size="sm" variant="soft" @click="router.push({ name: 'album' })">私有相册</AppButton>
          <AppButton size="sm" variant="bevel" @click="openSettings">设置</AppButton>
          <AppButton size="sm" variant="ghost" class="room-head__chat" @click="chatOpen = true">
            <AppIcon name="comment" :size="15" /> 聊天
          </AppButton>
          <AppButton
            size="sm"
            variant="ghost"
            class="room-head__inventory"
            :class="{ 'room-head__inventory--always': rightPanelCollapsed }"
            @click="inventoryOpen = true"
          >库存</AppButton>
          </template>
        </div>
      </header>

      <PrivateWorld v-if="worldOpen && pet" :pet="pet" :home-room="room" :phase="phase"
        :reading-scene="readingScene" :reading-speech="readingSpeech" :reading-speaking="readingSpeaking"
        @snapshot="applyWorldSnapshot" @visit-home="worldOpen = false" @read="openReading($event)" @shared-saved="onListeningSaved" />

      <div v-if="!worldOpen && (homeActor || worldSnapshot) && !showHomePet" class="world-home-note">
        <template v-if="editor.dirty">草稿还没保存，小鲸会继续按已保存的房间生活。保存后显示她的位置。</template>
        <template v-else>{{ awayText }}
          <AppButton size="sm" variant="ghost" @click="worldOpen = true">去找她</AppButton>
        </template>
      </div>
      <div
        v-show="!worldOpen"
        class="room-layout"
        :class="{
          'room-layout--left-collapsed': leftPanelCollapsed,
          'room-layout--right-collapsed': rightPanelCollapsed,
        }"
      >
        <RoomSidePanel
          id="room-pet-panel"
          v-show="!leftPanelCollapsed"
          class="room-layout__left"
          :pet="pet"
          :loading="petQuery.isPending.value"
          :ai-status="aiStatus"
          :busy-action="busyAction"
          :life-events="todayLifeEvents"
          :life="lifeState"
          :greeting="greeting"
          @action="act"
          @cancel-plan="cancelPlan"
        />

        <div class="room-layout__center">
          <div class="room-stage-shell">
            <component
              :is="sceneRenderer"
              ref="roomStage"
              :width="editor.width"
              :height="editor.height"
              :wall-style="stageWall"
              :floor-style="stageFloor"
              :placements="stagePlacements"
              :components="stageComponents"
              :selected-key="editMode ? editor.selectedKey : null"
              :editable="editMode"
              :show-pet="showHomePet"
              :pet-name="pet?.name"
              :pet-mood="pet?.mood"
              :day-phase="phase"
              :pet-pose="petPose"
              :environment="pixiRendererActive ? environment : undefined"
              @floor-click="onFloorClick"
              @select="onStageSelect"
              @move-start="editor.snapshot()"
              @move="editor.updatePosition"
            />

            <button
              type="button"
              class="stage-panel-toggle stage-panel-toggle--left"
              :aria-expanded="!leftPanelCollapsed"
              aria-controls="room-pet-panel"
              :aria-label="leftPanelCollapsed ? '展开左栏' : '收起左栏'"
              :title="leftPanelCollapsed ? '展开左栏' : '收起左栏'"
              @click="smallScreen ? petPanelOpen=true : leftPanelCollapsed = !leftPanelCollapsed"
            >
              <span class="stage-panel-toggle__chevron" aria-hidden="true" />
            </button>
            <button
              type="button"
              class="stage-panel-toggle stage-panel-toggle--right"
              :aria-expanded="!rightPanelCollapsed"
              aria-controls="room-inventory-panel"
              :aria-label="rightPanelCollapsed ? '展开库存' : '收起右栏'"
              :title="rightPanelCollapsed ? '展开库存' : '收起右栏'"
              @click="smallScreen ? inventoryOpen=true : rightPanelCollapsed = !rightPanelCollapsed"
            >
              <span class="stage-panel-toggle__chevron" aria-hidden="true" />
            </button>
          </div>

          <ListeningPanel v-model:open="audioOpen" :snapshot="captureForModel"
            @visual="setListeningVisual" @saved="onListeningSaved" />
          <div class="room-toolbar">
            <template v-if="editMode">
              <div class="room-toolbar__group">
                <button class="tool-button" :disabled="!editor.canUndo" title="撤销 (Ctrl+Z)" @click="editor.undo()">
                  <AppIcon name="undo" :size="16" /> 撤销
                </button>
                <button class="tool-button" :disabled="!editor.canRedo" title="重做 (Ctrl+Shift+Z)" @click="editor.redo()">
                  <AppIcon name="redo" :size="16" /> 重做
                </button>
                <button class="tool-button" :disabled="!editor.selected" title="旋转 (R)" @click="editor.rotateSelected()">
                  <AppIcon name="rotate" :size="16" /> 旋转
                </button>
                <button class="tool-button tool-button--danger" :disabled="!editor.selected" title="删除 (Delete)" @click="editor.removeSelected()">
                  <AppIcon name="trash" :size="16" /> 删除
                </button>
              </div>
              <p class="room-toolbar__hint">
                <template v-if="selectedComponent">
                  已选中「{{ selectedComponent.name }}」 · 拖动调整位置，按 R 旋转，Delete 删除。
                </template>
                <template v-else>从右侧库存点击组件放入房间，拖动可调整位置；小鲸会自己在房间里活动。</template>
              </p>
            </template>
            <template v-else>
              <p class="room-toolbar__hint">
                小鲸空闲时，点击家具可以请她看看。点击空地让她跟过来，点「逗她一下」可以唤醒她。
              </p>
            </template>
            <PetFormButton v-if="pet" :form="pet.form" compact />
            <WeatherPicker :environment="environment" :legacy="!pixiRendererActive" @saved="applyWorldSnapshot" />
            <div class="room-clock" aria-label="房间时钟">
              <span class="room-clock__phase">{{ phaseLabelText }}</span>
              <span class="room-clock__time">{{ clock }}</span>
            </div>
            <span v-if="petState === 'SLEEP'" class="room-clock__sleep">小鲸在睡觉</span>
            <button
              type="button"
              class="tool-button"
              :disabled="!pet"
              title="让宠物立刻看你一眼"
              @click="pokePet()"
            >
              <AppIcon name="heart" :size="16" /> 逗它一下
            </button>
            <div v-if="!pixiRendererActive" class="room-toolbar__meta">
              <span class="muted small">墙纸 {{ WALL_STYLES.find((item) => item.id === stageWall)?.name }}</span>
              <span class="muted small">地板 {{ FLOOR_STYLES.find((item) => item.id === stageFloor)?.name }}</span>
            </div>
          </div>
          <details v-if="editMode && selectedSlots && selectedPaletteComponent" class="room-palette"><summary>为选中的小物换色</summary><ColorSlotsEditor :model-value="selectedSlots" :pixel="selectedPaletteComponent.basePixel??selectedPaletteComponent.pixel" @update:model-value="editor.setPalette($event?.values??{})" /></details>
        </div>

        <aside id="room-inventory-panel" v-show="!rightPanelCollapsed" class="room-layout__right">
          <InventoryPanel :components="inventory" :loading="inventoryQuery.isPending.value" @use="useComponent" />
          <RoomActivityCard :actor="homeActor" :now="homeNow" :stopping="stoppingActivity" @stop="stopCurrentActivity" />
        </aside>
      </div>

      <section v-show="!worldOpen" v-reveal class="room-reflections pixel-frame" aria-label="小鲸的回顾">
        <header><p class="room-reflections__eyebrow">DAILY REFLECTION</p><h2>小鲸的回顾</h2></header>
        <AppSpinner v-if="reflectionsQuery.isPending.value" label="正在翻开回顾" variant="scene" />
        <div v-else-if="reflectionsQuery.isError.value" role="alert">
          <p>回顾暂时没有打开。</p>
          <AppButton size="sm" variant="ghost" @click="reflectionsQuery.refetch()">重试</AppButton>
        </div>
        <div v-else-if="reflectionsQuery.data.value?.length" class="room-reflections__list">
          <article v-for="review in reflectionsQuery.data.value" :key="review.day">
            <h3>{{ review.day }}</h3>
            <p>{{ review.summary }}</p>
            <p v-if="review.interest">最近的兴趣：{{ review.interest }}</p>
            <p v-if="review.shareText" class="room-reflections__message">想对你说：{{ review.shareText }}</p>
          </article>
        </div>
        <p v-else class="small muted">小鲸还没有留下回顾，有新的每日回顾时会显示在这里。</p>
      </section>
      <PetDiarySection v-show="!worldOpen" v-reveal title="当日日记" compact :limit="3" class="room-diary" />
      <PhotoAlbumSection v-if="!worldOpen" v-reveal compact class="room-diary" />
    </template>

    <ChatDrawer v-model:open="chatOpen" :status="aiStatus" />
    <ReadingPanel v-model:open="readOpen" :scene="readingEntry" :ready="Boolean(room && pet)"
      @visual="setReadingVisual" @saved="onListeningSaved" />

    <VisionPanel v-model:open="seeOpen" :snapshot="captureForModel" @speech="seeSpeech = $event" @chat="chatOpen = true" />
    <CameraDialog
      v-model:open="cameraOpen"
      :room="room"
      :pet="pet"
      :placements="stagePlacements"
      :components="stageComponents"
      :wall-style="stageWall"
      :floor-style="stageFloor"
      :day-phase="cameraPhase"
      :pet-pose="cameraPose"
      :show-pet="cameraHasPet"
      :environment="environment"
      @published="onCameraPublished"
    />

    <AppDrawer v-model:open="petPanelOpen" title="小鲸的日常" side="left">
      <div class="room-pet-drawer">
        <RoomActivityCard :actor="homeActor" :now="homeNow" :stopping="stoppingActivity" @stop="stopCurrentActivity" />
        <RoomSidePanel :pet="pet" :ai-status="aiStatus" :busy-action="busyAction" :life="lifeState" :life-events="todayLifeEvents" :greeting="greeting" @action="act" @cancel-plan="cancelPlan" />
      </div>
    </AppDrawer>
    <AppDrawer v-model:open="inventoryOpen" title="我的库存" side="bottom">
      <InventoryPanel
        :components="inventory"
        :loading="inventoryQuery.isPending.value"
        @use="useComponent"
      />
    </AppDrawer>

    <AppDialog v-model:open="settingsOpen" title="房间设置"
      :description="pixiRendererActive ? '房间名需保存，音乐调整即时生效' : '房间名和外观需保存，音乐调整即时生效'"
      width="min(460px, 94vw)">
      <div class="settings">
        <AppInput v-model="settingsName" label="房间名" :maxlength="40" />
        <template v-if="!pixiRendererActive">
          <AppSelect
            v-model="settingsWall"
            label="墙纸"
            :options="WALL_STYLES.map((item) => ({ value: item.id, label: item.name }))"
          />
          <AppSelect
            v-model="settingsFloor"
            label="地板"
            :options="FLOOR_STYLES.map((item) => ({ value: item.id, label: item.name }))"
          />
        </template>
        <fieldset class="room-music">
          <legend>背景音乐</legend>
          <AppSelect v-model="roomMusicTrack" label="曲目" :options="roomMusicTracks" />
          <label class="room-music__volume">
            <span>音量</span>
            <input v-model.number="roomMusicVolume" type="range" min="0" max="100" />
            <span aria-hidden="true">{{ roomMusicVolume }}%</span>
          </label>
          <div class="room-music__playback">
            <AppButton size="sm" variant="lamp" @click="toggleRoomMusic">
              <AppIcon v-if="!roomMusicActive" name="play" :size="14" />
              {{ roomMusicActive ? '暂停音乐' : '播放音乐' }}
            </AppButton>
            <span v-if="!roomMusicError" role="status">
              <template v-if="roomMusicActive && roomMusicSuspended">共听或共读期间暂停</template>
              <template v-else-if="roomMusicPlaying">正在循环播放</template>
              <template v-else-if="roomMusicWaitingForGesture">点击页面后播放</template>
              <template v-else-if="roomMusicActive">正在载入…</template>
              <template v-else>已暂停，曲目和音量保存在此设备</template>
            </span>
          </div>
          <p v-if="roomMusicError" class="room-music__error" role="alert">{{ roomMusicError }}</p>
        </fieldset>
      </div>
      <template #footer>
        <AppButton variant="ghost" @click="settingsOpen = false">取消</AppButton>
        <AppButton @click="applySettings">保存设置</AppButton>
      </template>
    </AppDialog>

    <AppDialog v-model:open="conflictOpen" title="房间已在其他页面更新" description="为了不覆盖别人的修改，请加载最新房间再继续" width="min(440px, 92vw)">
      <p class="conflict-text">当前草稿还有未保存的修改；加载最新会丢弃本地修改。</p>
      <template #footer>
        <AppButton variant="ghost" @click="conflictOpen = false">保留当前草稿</AppButton>
        <AppButton @click="reloadLatest">加载最新房间</AppButton>
      </template>
    </AppDialog>

    <AppDialog v-model:open="leaveDialogOpen" title="还没有保存" description="离开编辑模式前先处理这些修改" width="min(440px, 92vw)">
      <p class="conflict-text">你调整了房间布局或设置，但还没有保存。</p>
      <template #footer>
        <AppButton variant="ghost" @click="leaveDialogOpen = false">继续编辑</AppButton>
        <AppButton variant="danger" @click="discardAndExit">放弃修改</AppButton>
        <AppButton :loading="saving" @click="saveAndExit">保存并预览</AppButton>
      </template>
    </AppDialog>
  </section>
</template>

<style scoped>
.room-reflections { display: grid; gap: var(--pr-space-4); padding: var(--pr-space-5); min-width: 0; }
.room-reflections__eyebrow { color: var(--pr-mint); font-size: 12px; letter-spacing: .12em; }
.room-reflections h2 { margin-top: 8px; font-size: 20px; }
.room-reflections__list { display: grid; gap: 12px; max-height: min(55vh, 480px); overflow-y: auto; }
.room-reflections article { display: grid; gap: 8px; padding: 16px; border: 1px solid var(--pr-line); background: var(--pr-bg-deep); }
.room-reflections h3 { color: var(--pr-muted); font-size: 13px; }
.room-reflections article p { font-size: 14px; line-height: 1.8; white-space: pre-wrap; overflow-wrap: anywhere; }
.room-reflections article .room-reflections__message { color: var(--pr-mint); }
@media (max-width: 560px) { .room-reflections { padding: var(--pr-space-4); } }
@media(max-width:960px){.room-layout{grid-template-columns:minmax(0,1fr)!important}.room-layout>.room-layout__right,.room-layout>.room-layout__left{display:none!important}.room-head__actions{flex-wrap:wrap}.room-toolbar{padding:10px!important}.stage-panel-toggle{top:8px!important;bottom:auto!important}.room-stage-shell{min-width:0}}

.room-page {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
}

.world-home-note {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 14px;
  border: var(--pr-border);
  color: var(--pr-muted);
  background: var(--pr-surface);
  font-size: 14px;
}

.room-page__state {
  padding: var(--pr-space-7);
}

.room-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--pr-space-4);
  flex-wrap: wrap;
}

.room-head__eyebrow {
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.24em;
  color: var(--pr-mint);
}

.room-head__name {
  margin-top: 2px;
  font-size: clamp(22px, 2.4vw, 30px);
}

.room-head__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  color: var(--pr-muted-2);
  font-size: 12px;
  font-family: var(--pr-font-display);
}

.room-head__dirty {
  padding: 0 5px;
  border: 1px solid rgba(242, 193, 78, 0.6);
  color: var(--pr-lamp);
}

.room-head__actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.room-layout {
  display: grid;
  grid-template-columns: 248px minmax(0, 1fr) 292px;
  gap: var(--pr-space-3);
  align-items: start;
}

/* M1c：收起的栏不占列宽，舞台列吃到剩余空间。 */
.room-layout.room-layout--left-collapsed {
  grid-template-columns: minmax(0, 1fr) 292px;
}

.room-layout.room-layout--right-collapsed {
  grid-template-columns: 248px minmax(0, 1fr);
}

.room-layout.room-layout--left-collapsed.room-layout--right-collapsed {
  grid-template-columns: minmax(0, 1fr);
}

.room-layout__center,
.room-layout__right,
.room-pet-drawer {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.room-stage-shell {
  position: relative;
  min-width: 0;
}

/* 舞台两侧的收起/展开控制；像素风，跟随 --pr-* token。 */
.stage-panel-toggle {
  position: absolute;
  top: 50%;
  z-index: 2;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 46px;
  padding: 0;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  color: var(--pr-muted);
  box-shadow: 3px 3px 0 rgba(0, 0, 0, 0.35);
  cursor: pointer;
  transform: translateY(-50%);
  transition:
    color var(--pr-transition),
    border-color var(--pr-transition),
    background-color var(--pr-transition);
}

.stage-panel-toggle:hover {
  color: var(--pr-lamp);
  border-color: var(--pr-lamp);
  background: var(--pr-surface-2);
}

.stage-panel-toggle:focus-visible {
  outline: 2px solid var(--pr-lamp);
  outline-offset: 2px;
}

.stage-panel-toggle[aria-expanded='false'] {
  color: var(--pr-lamp);
  border-color: rgba(242, 193, 78, 0.55);
}

.stage-panel-toggle--left {
  left: 8px;
}

.stage-panel-toggle--right {
  right: 8px;
}

.stage-panel-toggle__chevron {
  width: 7px;
  height: 7px;
  border-top: 2px solid currentColor;
  border-right: 2px solid currentColor;
  transform: rotate(-135deg);
}

.stage-panel-toggle--right .stage-panel-toggle__chevron {
  transform: rotate(45deg);
}

.stage-panel-toggle--left[aria-expanded='false'] .stage-panel-toggle__chevron {
  transform: rotate(45deg);
}

.stage-panel-toggle--right[aria-expanded='false'] .stage-panel-toggle__chevron {
  transform: rotate(-135deg);
}

.room-toolbar {
  display: flex;
  align-items: center;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
  padding: var(--pr-space-2) var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
}

.room-toolbar__group {
  display: flex;
  gap: 4px;
}

.tool-button {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 8px;
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.tool-button:hover:not(:disabled) {
  color: var(--pr-text);
  border-color: var(--pr-line-strong);
}

.tool-button:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}

.tool-button--danger:hover:not(:disabled) {
  color: var(--pr-danger);
  border-color: var(--pr-danger);
}

.tool-button--active {
  border-color: var(--pr-lamp);
  color: var(--pr-lamp);
  background: rgba(242, 193, 78, 0.1);
}

.room-clock {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-2);
  padding: 4px var(--pr-space-2);
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
  letter-spacing: 0.08em;
  white-space: nowrap;
}

.room-clock__phase {
  color: var(--pr-lamp);
}

.room-clock__time {
  color: var(--pr-text);
}

.room-clock__sleep {
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: 13px;
  white-space: nowrap;
}

.room-toolbar__hint {
  flex: 1;
  min-width: 180px;
  color: var(--pr-muted);
  font-size: 13px;
}

.room-toolbar__meta {
  display: flex;
  gap: var(--pr-space-3);
}

.settings {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.room-music {
  display: grid;
  gap: var(--pr-space-3);
  min-width: 0;
  margin: 4px 0 0;
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg);
}

.room-music legend {
  padding: 0 6px;
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 14px;
}

.room-music__volume,
.room-music__playback {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 13px;
}

.room-music__volume input {
  flex: 1;
  min-width: 0;
  accent-color: var(--pr-lamp);
}

.room-music__error {
  margin: 0;
  color: var(--pr-coral);
  font-size: 13px;
}

.conflict-text {
  color: var(--pr-muted);
  font-size: 14px;
}

.room-head__inventory {
  display: none;
}

/* 右栏收起后，库存仍可从顶部按钮打开，避免只能靠悬浮按钮找回来。 */
.room-head__inventory--always {
  display: inline-flex;
}

.room-diary {
  margin-top: var(--pr-space-4);
}

@media (max-width: 1200px) {
  .room-layout {
    grid-template-columns: minmax(0, 1fr) 280px;
  }

  .room-layout__left {
    display: none;
  }

  .stage-panel-toggle--left {
    display: none;
  }

  .room-layout.room-layout--left-collapsed {
    grid-template-columns: minmax(0, 1fr) 280px;
  }

  .room-layout.room-layout--right-collapsed {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 960px) {
  .room-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .room-layout__right {
    display: none;
  }

  .room-head__inventory {
    display: inline-flex;
  }

  .stage-panel-toggle--right {
    display: none;
  }

  .room-layout.room-layout--left-collapsed,
  .room-layout.room-layout--right-collapsed {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 640px) {
  .room-head {
    align-items: flex-start;
  }

  .room-head__chat {
    display: none;
  }

  .room-toolbar__meta {
    display: none;
  }

  .room-toolbar__hint {
    font-size: 12px;
  }
}
</style>
