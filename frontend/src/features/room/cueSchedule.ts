import type { Cue } from '@/api/activities'

/** END cue 在结束前 10.5s 触发；比设计稿的 10s 多留 0.5s 给请求与 TTS。 */
export const END_LEAD_MS = 10_500
/** MID cue 触发比例。 */
export const MID_RATIO = 0.45
/** 起播后仍允许触发 OPEN 的窗口；拖动/续听从更后面开始时视为跳过 OPEN。 */
export const OPEN_GRACE_MS = 3_000

export interface CueScheduleInput {
  /** 音频总时长；未知（0/NaN/Infinity）时只能触发 OPEN。 */
  durationMs: number
  /** 当前播放位置。 */
  positionMs: number
  /** 已经触发过的 cue；调用方在返回 cue 后加入。 */
  seen: ReadonlySet<Cue>
}

/**
 * 计算下一个应当触发的 cue（纯函数，不修改 seen）。
 * 规则：
 * - OPEN：起播 3s 内且未触发；拖动/续听跳过不补；
 * - MID：位置 >= 45%；
 * - END：位置 >= duration - 10.5s；
 * - 每个 cue 只返回一次，调用方负责加入 seen；同时越过多个阈值时按 OPEN → MID → END 顺序返回。
 */
export function nextCue({ durationMs, positionMs, seen }: CueScheduleInput): Cue | null {
  const position = Number.isFinite(positionMs) ? Math.max(0, positionMs) : 0
  if (!seen.has('OPEN') && position <= OPEN_GRACE_MS) return 'OPEN'
  if (!Number.isFinite(durationMs) || durationMs <= 0) return null
  if (!seen.has('MID') && position >= durationMs * MID_RATIO) return 'MID'
  if (!seen.has('END') && position >= Math.max(0, durationMs - END_LEAD_MS)) return 'END'
  return null
}

/** 把返回的 cue 记入 seen（便于调用方保持纯调度逻辑）。 */
export function markCueSeen(seen: Set<Cue>, cue: Cue | null): void {
  if (cue) seen.add(cue)
}
