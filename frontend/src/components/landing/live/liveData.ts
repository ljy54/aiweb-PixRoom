/**
 * 首页实时演示（Live Room / Demo Reel）共用数据。
 *
 * 素材全部复用房间页已经加载过的资源，不新增二进制文件：
 * - 场景：/scene/{world}/static-{phase}.png（384×256，24×16 房间合成图）；
 * - 宠物：/pet/{kind}.png 精灵表（与 public/pet/*.json 帧信息一致，只取第一行「朝下」）；
 * - 组件：/workshop/*.png（16×16 原始素材，最大的也只有 300 字节）。
 * 所以首页的「动起来」只花 HTML/CSS 的成本，没有视频、没有大图。
 */

export type WorldId = 'home' | 'garden' | 'beach'
export type PhaseId = 'day' | 'dusk' | 'night' | 'rain'
export type PetKind = 'humanoid' | 'whale'
export type PetClipName = 'idle' | 'walk' | 'talk' | 'wave' | 'sleep'

export interface PhaseOption {
  value: PhaseId
  label: string
}

/** 时段顺序与房间页一致：白天 → 黄昏 → 夜晚 → 雨天 */
export const PHASES: readonly PhaseOption[] = [
  { value: 'day', label: '白天' },
  { value: 'dusk', label: '黄昏' },
  { value: 'night', label: '夜晚' },
  { value: 'rain', label: '雨天' },
]

export const WORLD_LABELS: Record<WorldId, string> = {
  home: '小屋',
  garden: '花园',
  beach: '海边',
}

/** 时段的展示名；未知值回退到 id 本身，避免模板里出现 undefined */
export function phaseLabel(phase: PhaseId): string {
  return PHASES.find((option) => option.value === phase)?.label ?? phase
}

export function sceneSrc(world: WorldId, phase: PhaseId): string {
  return `/scene/${world}/static-${phase}.png`
}

export interface PetSheet {
  src: string
  frameW: number
  frameH: number
  cols: number
  row: number
  fps: number
  clips: Record<PetClipName, { from: number; count: number }>
}

/**
 * public/pet/*.json 里三行（down / up / side）剪辑完全一致，
 * 首页只播第一行「朝下」，所以这里只记一份，省掉读 json 的运行时开销。
 */
const CLIPS: PetSheet['clips'] = {
  idle: { from: 0, count: 4 },
  walk: { from: 4, count: 6 },
  talk: { from: 20, count: 2 },
  sleep: { from: 22, count: 2 },
  wave: { from: 24, count: 3 },
}

export const PET_SHEETS: Record<PetKind, PetSheet> = {
  humanoid: {
    src: '/pet/humanoid.png',
    frameW: 64,
    frameH: 96,
    cols: 27,
    row: 0,
    fps: 8,
    clips: CLIPS,
  },
  whale: {
    src: '/pet/whale.png',
    frameW: 64,
    frameH: 64,
    cols: 27,
    row: 0,
    fps: 8,
    clips: CLIPS,
  },
}

/** 时段专属台词：点（或自动切到）某个时段时先说这一句，不跟画面打架 */
export const PHASE_LINES: Record<PhaseId, string> = {
  day: '白天我就待在窗边，你忙你的。',
  dusk: '天在变暗，我先把灯串点亮了。',
  night: '灯都亮着，我等你回来。',
  rain: '外面在下雨，回来的时候慢一点。',
}

/** 首页房间里的宠物气泡：按顺序轮播，每句都对应升级后真实存在的能力 */
export const HERO_LINES: readonly string[] = [
  '你昨天说的那盏夜灯，我记着。',
  '今天天气刚好，要不要去海边？',
  '你走之前没说完的话，我记下来了。',
  '我把你摆的家具都擦了一遍。',
]

/** 登录页问候：小鲸等主人回来的口吻 */
export const LOGIN_LINES: readonly string[] = [
  '你不在的时候，我把灯留着。',
  '房间还是你走时的样子。',
  '我刚刚在心里记了一笔：你回来了。',
  '今天想听你说说话。',
]
