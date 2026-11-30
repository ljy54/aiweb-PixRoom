import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft, Room } from '@/types/room'

const MAX_HISTORY = 50

function fromRoom(room: Room): PlacementDraft[] {
  return room.placements.map((placement) => ({
    key: 'p' + placement.id,
    componentId: placement.componentId,
    x: placement.x,
    y: placement.y,
    layer: placement.layer,
    rotation: placement.rotation,
    zIndex: placement.zIndex,
    paletteOverride: placement.paletteOverride ? {...placement.paletteOverride} : undefined,
  }))
}

export const useEditorStore = defineStore('editor', () => {
  const roomId = ref<number | null>(null)
  const roomName = ref('我的像素小屋')
  const width = ref(20)
  const height = ref(14)
  const wallStyle = ref('night')
  const floorStyle = ref('wood')
  const version = ref(1)
  const components = ref<PixelComponent[]>([])
  const placements = ref<PlacementDraft[]>([])
  const selectedKey = ref<string | null>(null)
  const dirty = ref(false)
  const undoStack = ref<PlacementDraft[][]>([])
  const redoStack = ref<PlacementDraft[][]>([])

  const componentMap = computed(() => new Map(components.value.map((item) => [item.id, item])))
  const selected = computed(() => placements.value.find((item) => item.key === selectedKey.value) ?? null)
  const canUndo = computed(() => undoStack.value.length > 0)
  const canRedo = computed(() => redoStack.value.length > 0)

  function clonePlacements(): PlacementDraft[] {
    return placements.value.map((item) => ({ ...item }))
  }

  function snapshot() {
    undoStack.value.push(clonePlacements())
    if (undoStack.value.length > MAX_HISTORY) undoStack.value.shift()
    redoStack.value = []
  }

  function init(room: Room) {
    roomId.value = room.id
    roomName.value = room.name
    width.value = room.width
    height.value = room.height
    wallStyle.value = room.wallStyle
    floorStyle.value = room.floorStyle
    version.value = room.version
    components.value = [...room.components]
    placements.value = fromRoom(room)
    selectedKey.value = null
    dirty.value = false
    undoStack.value = []
    redoStack.value = []
  }

  function select(key: string | null) {
    selectedKey.value = key
  }

  function findFreeSpot(component: PixelComponent): { x: number; y: number } {
    const fw = component.footprintW
    const fh = component.footprintH
    const layer = component.layer
    const occupied = new Set<string>()
    for (const placement of placements.value) {
      if (placement.layer !== layer) continue
      const item = componentMap.value.get(placement.componentId)
      if (!item) continue
      for (let dy = 0; dy < item.footprintH; dy++) {
        for (let dx = 0; dx < item.footprintW; dx++) {
          occupied.add(placement.x + dx + ',' + (placement.y + dy))
        }
      }
    }
    const startY = layer === 2 ? 1 : height.value - fh - 1
    const endY = layer === 2 ? Math.floor(height.value / 2) : 0
    const step = layer === 2 ? 1 : -1
    for (let y = startY; step > 0 ? y <= endY : y >= endY; y += step) {
      for (let x = 0; x <= width.value - fw; x++) {
        let free = true
        for (let dy = 0; dy < fh && free; dy++) {
          for (let dx = 0; dx < fw; dx++) {
            if (occupied.has(x + dx + ',' + (y + dy))) {
              free = false
              break
            }
          }
        }
        if (free && y >= 0 && y + fh <= height.value) return { x, y }
      }
    }
    return {
      x: Math.min(Math.max(0, 2 + placements.value.length), width.value - fw),
      y: Math.min(Math.max(0, layer === 2 ? 2 : height.value - fh - 2), height.value - fh),
    }
  }

  function addComponent(component: PixelComponent) {
    if (!components.value.some((item) => item.id === component.id)) {
      components.value.push(component)
    }
    snapshot()
    const spot = findFreeSpot(component)
    const draft: PlacementDraft = {
      key: 'd' + Date.now() + Math.random().toString(16).slice(2, 6),
      componentId: component.id,
      x: spot.x,
      y: spot.y,
      layer: component.layer,
      rotation: 0,
      zIndex: placements.value.length,
    }
    placements.value.push(draft)
    selectedKey.value = draft.key
    dirty.value = true
  }

  function setPalette(values:Record<string,string>){
    if(!selected.value)return
    snapshot();selected.value.paletteOverride={...values};dirty.value=true
  }

  function updatePosition(key: string, x: number, y: number) {
    const placement = placements.value.find((item) => item.key === key)
    if (!placement) return
    const component = componentMap.value.get(placement.componentId)
    if (!component) return
    const swap = placement.rotation === 90 || placement.rotation === 270
    const fw = swap ? component.footprintH : component.footprintW
    const fh = swap ? component.footprintW : component.footprintH
    placement.x = Math.max(0, Math.min(width.value - fw, x))
    placement.y = Math.max(0, Math.min(height.value - fh, y))
    dirty.value = true
  }

  function moveSelected(dx: number, dy: number) {
    if (!selectedKey.value || !selected.value) return
    snapshot()
    updatePosition(selectedKey.value, selected.value.x + dx, selected.value.y + dy)
  }

  function rotateSelected() {
    if (!selected.value) return
    snapshot()
    const placement = selected.value
    placement.rotation = (placement.rotation + 90) % 360
    const component = componentMap.value.get(placement.componentId)
    if (component) {
      const swap = placement.rotation === 90 || placement.rotation === 270
      const fw = swap ? component.footprintH : component.footprintW
      const fh = swap ? component.footprintW : component.footprintH
      placement.x = Math.min(placement.x, width.value - fw)
      placement.y = Math.min(placement.y, height.value - fh)
    }
    dirty.value = true
  }

  function removeSelected() {
    if (!selectedKey.value) return
    snapshot()
    placements.value = placements.value.filter((item) => item.key !== selectedKey.value)
    selectedKey.value = null
    dirty.value = true
  }

  function undo() {
    const previous = undoStack.value.pop()
    if (!previous) return
    redoStack.value.push(clonePlacements())
    placements.value = previous
    dirty.value = true
  }

  function redo() {
    const next = redoStack.value.pop()
    if (!next) return
    undoStack.value.push(clonePlacements())
    placements.value = next
    dirty.value = true
  }

  function setMeta(patch: { name?: string; wallStyle?: string; floorStyle?: string }) {
    if (patch.name !== undefined) roomName.value = patch.name
    if (patch.wallStyle !== undefined) wallStyle.value = patch.wallStyle
    if (patch.floorStyle !== undefined) floorStyle.value = patch.floorStyle
    dirty.value = true
  }

  function markSaved(room: Room) {
    version.value = room.version
    dirty.value = false
    undoStack.value = []
    redoStack.value = []
  }

  function reset() {
    roomId.value = null
    components.value = []
    placements.value = []
    selectedKey.value = null
    dirty.value = false
    undoStack.value = []
    redoStack.value = []
  }

  return {
    roomId,
    roomName,
    width,
    height,
    wallStyle,
    floorStyle,
    version,
    components,
    placements,
    selectedKey,
    selected,
    dirty,
    canUndo,
    canRedo,
    componentMap,
    init,
    select,
    addComponent,
    updatePosition,
    setPalette,
    moveSelected,
    rotateSelected,
    removeSelected,
    undo,
    redo,
    setMeta,
    markSaved,
    reset,
    snapshot,
  }
})
