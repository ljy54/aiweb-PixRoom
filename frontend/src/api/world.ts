import { get, post, put } from './http'
import type {
  BuildingTemplate,
  Cell,
  ProposalDecision,
  SceneCode,
  WorldSnapshot,
  WorldEnvironment,
  EnvironmentSelection,
} from '@/types/world'

const idPath = (id: string) => encodeURIComponent(id)
export const worldApi = {
  get: () => get<WorldSnapshot>('/world'),
  environment: () => get<WorldEnvironment>('/world/environment'),
  setEnvironment: (selection:EnvironmentSelection) => put<WorldSnapshot>('/world/environment',selection),
  reconcile: () => post<WorldSnapshot>('/world/reconcile', {}),
  travel: (scene: SceneCode) => post<WorldSnapshot>('/world/travel', { scene }),
  move: (cell: Cell) => post<WorldSnapshot>('/world/move', cell),
  poke: () => post<WorldSnapshot>('/world/poke', {}),
  activity: (type: string, componentId?: number) =>
    post<WorldSnapshot>('/world/activity', componentId == null ? { type } : { type, componentId }),
  settings: (decorationsEnabled: boolean) =>
    post<WorldSnapshot>('/world/settings', { decorationsEnabled }),
  addPlacement: (template: string, cell: Cell, version: number) =>
    post<WorldSnapshot>('/world/placements', { template, ...cell, version }),
  movePlacement: (id: string, cell: Cell, version: number) =>
    post<WorldSnapshot>(`/world/placements/${idPath(id)}/move`, { ...cell, version }),
  removePlacement: (id: string, version: number) =>
    post<WorldSnapshot>(`/world/placements/${idPath(id)}/remove`, { version }),
  undo: (id: string) => post<WorldSnapshot>(`/world/decorations/${idPath(id)}/undo`, {}),
  restore: (id: string) => post<WorldSnapshot>(`/world/decorations/${idPath(id)}/restore`, {}),
  propose: (template: BuildingTemplate) => post<WorldSnapshot>('/world/proposals', { template }),
  relocate: (id: string, cell: Cell, revision: number) =>
    post<WorldSnapshot>(`/world/proposals/${idPath(id)}/relocate`, { ...cell, revision }),
  respond: (id: string, decision: ProposalDecision, revision: number) =>
    post<WorldSnapshot>(`/world/proposals/${idPath(id)}/respond`, { decision, revision }),
}
