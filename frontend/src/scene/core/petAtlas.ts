import type { PetPose } from '@/lib/petPose'
export type PetForm = 'WHALE' | 'HUMANOID'
/** Human idle faces the viewer; walking and authored performances retain their direction. */
export function petDisplayFacing(pose:Pick<PetPose,'form'|'state'|'facing'|'performing'>):PetPose['facing'] {
  return pose.form==='HUMANOID'&&pose.state==='IDLE'&&!pose.performing?'down':pose.facing
}
export interface PetAtlas {
  frameWidth: number; frameHeight: number; anchor: { x: number; y: number }; fps: number
  rows: { direction: string; clips: { name: string; from: number; count: number; loop: boolean }[] }[]
}
const atlasPath: Record<PetForm, string> = { HUMANOID: '/pet/humanoid', WHALE: '/pet/whale' }
const atlases = new Map<PetForm, Promise<PetAtlas>>()

export function petAtlasImage(form: PetForm): string {
  return `${atlasPath[form]}.png`
}

export function loadPetAtlas(form: PetForm): Promise<PetAtlas> {
  const cached = atlases.get(form)
  if (cached) return cached
  const pending = fetch(`${atlasPath[form]}.json`).then(async r => {
    if (!r.ok) throw new Error('Pet atlas unavailable')
    return parsePetAtlas(await r.json(), form)
  }).catch(e => { atlases.delete(form); throw e })
  atlases.set(form, pending)
  return pending
}
export function parsePetAtlas(value: unknown, form: PetForm = 'HUMANOID'): PetAtlas {
  const a = value as PetAtlas
  const density = a?.frameWidth === 64 ? 2 : 1
  const height = form === 'HUMANOID' ? 48 : 32
  const foot = form === 'HUMANOID' ? 45 : 30
  if (a?.frameWidth !== 32 * density || a.frameHeight !== height * density || a.anchor?.x !== 16 * density || a.anchor?.y !== foot * density
    || !Number.isFinite(a.fps) || a.fps < 1 || a.fps > 30 || !Array.isArray(a.rows)
    || !['down','up','side'].every(d => a.rows.some(r => r.direction === d))) throw new Error('Invalid pet atlas')
  for (const row of a.rows) {
    if (!Array.isArray(row.clips) || !row.clips.some(c => c.name === 'idle')) throw new Error('Missing idle')
    for (const c of row.clips) if (!Number.isInteger(c.from) || c.from < 0 || !Number.isInteger(c.count) || c.count < 1 || c.from + c.count > 128) throw new Error('Invalid clip')
  }
  return a
}

export function atlasColumns(atlas: PetAtlas): number {
  return Math.max(...atlas.rows.flatMap(row => row.clips.map(clip => clip.from + clip.count)))
}
export function petClip(pose: Pick<PetPose,'state'|'clip'>): string {
  if (pose.clip && ['idle','walk','sit','swing','swim','look_up','talk','sleep','wave'].includes(pose.clip)) return pose.clip
  return ({ WALK:'walk', SLEEP:'sleep', TALK:'talk', LOOK:'look_up', IDLE:'idle' })[pose.state] ?? 'idle'
}
export function atlasFrames(atlas: PetAtlas, facing: PetPose['facing'], name: string) {
  const direction = facing === 'left' || facing === 'right' ? 'side' : facing
  const row = atlas.rows.findIndex(r => r.direction === direction)
  const clips = atlas.rows[Math.max(0,row)]!.clips
  const clip = clips.find(c => c.name === name) ?? clips.find(c => c.name === 'idle')!
  return { row: Math.max(0,row), mirror: facing === 'left', clip, columns: Array.from({length:clip.count},(_,i) => clip.from+i) }
}
export function portraitFor(form?: PetForm): string { return form === 'HUMANOID' ? '/pet/humanoid-portrait.png' : '/pet/whale-portrait.png' }
