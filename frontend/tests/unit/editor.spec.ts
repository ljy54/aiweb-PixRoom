import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { readonly } from 'vue'
import { useEditorStore } from '@/stores/editor'
import type { PixelComponent } from '@/types/component'
import type { Room } from '@/types/room'

function component(id: number, layer = 3, footprintW = 1, footprintH = 1): PixelComponent {
  return {
    id,
    name: '组件' + id,
    category: 'FURNITURE',
    width: 16,
    height: 16,
    pixel: { width: 16, height: 16, palette: ['#00000000', '#ffffff'], data: new Array(256).fill(0) },
    author: { id: 1, nickname: '测试', avatarUrl: null },
    anchorX: 8,
    anchorY: 15,
    footprintW,
    footprintH,
    layer,
    tags: [],
    visibility: 'PUBLIC',
    status: 'ACTIVE',
    usageCount: 0,
    remixOf: null,
    createdAt: '2026-11-04T00:00:00',
  }
}

function room(): Room {
  return {
    id: 1,
    name: '测试房间',
    width: 20,
    height: 14,
    wallStyle: 'night',
    floorStyle: 'wood',
    version: 1,
    visibility: 'PUBLIC',
    sourceRoomId: null,
    sourceUserId: null,
    sourceAuthorNickname: null,
    ownerId: 1,
    ownerNickname: '测试',
    placements: [{ id: 11, componentId: 1, x: 3, y: 10, layer: 3, rotation: 0, zIndex: 0 }],
    components: [component(1)],
    updatedAt: '2026-11-04T00:00:00',
  }
}

describe('stores/editor', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('initializes from room and tracks version', () => {
    const editor = useEditorStore()
    editor.init(room())
    expect(editor.roomId).toBe(1)
    expect(editor.placements).toHaveLength(1)
    expect(editor.version).toBe(1)
    expect(editor.dirty).toBe(false)
  })

  it('adds a component, clamps movement and marks dirty', () => {
    const editor = useEditorStore()
    const savedRoom = room()
    editor.init({ ...savedRoom, components: readonly(savedRoom.components) as Room['components'] })
    editor.addComponent(component(2, 3, 2, 2))
    expect(editor.placements).toHaveLength(2)
    expect(editor.componentMap.has(2)).toBe(true)
    expect(savedRoom.components).toHaveLength(1)
    expect(editor.dirty).toBe(true)
    const key = editor.selectedKey as string
    editor.updatePosition(key, 19, 13)
    const placement = editor.placements.find((item) => item.key === key)!
    expect(placement.x).toBe(18)
    expect(placement.y).toBe(12)
  })

  it('supports rotate and undo/redo snapshots', () => {
    const editor = useEditorStore()
    editor.init(room())
    const key = editor.placements[0]!.key
    editor.select(key)
    editor.rotateSelected()
    expect(editor.selected?.rotation).toBe(90)
    expect(editor.canUndo).toBe(true)
    editor.undo()
    expect(editor.selected?.rotation).toBe(0)
    expect(editor.canRedo).toBe(true)
    editor.redo()
    expect(editor.selected?.rotation).toBe(90)
  })

  it('removes selected placement', () => {
    const editor = useEditorStore()
    editor.init(room())
    editor.select(editor.placements[0]!.key)
    editor.removeSelected()
    expect(editor.placements).toHaveLength(0)
    expect(editor.dirty).toBe(true)
  })

  it('marks saved and updates version', () => {
    const editor = useEditorStore()
    editor.init(room())
    editor.addComponent(component(2))
    const updated = room()
    updated.version = 2
    editor.markSaved(updated)
    expect(editor.version).toBe(2)
    expect(editor.dirty).toBe(false)
    expect(editor.canUndo).toBe(false)
  })
})
