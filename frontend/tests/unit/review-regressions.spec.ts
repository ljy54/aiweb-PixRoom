import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { expect, it, vi } from 'vitest'
import PetFormButton from '@/features/pet/components/PetFormButton.vue'
import TemplateLibrary from '@/features/studio/TemplateLibrary.vue'
import ColorSlotsEditor from '@/features/studio/ColorSlotsEditor.vue'
import PersonaEditor from '@/features/pet/PersonaEditor.vue'
import SceneSurface from '@/scene/SceneSurface.vue'
import type { SceneSnapshot } from '@/scene/core/types'
import { toBlob } from 'html-to-image'

const { setForm, useTemplate, navigate, setQueryData } = vi.hoisted(() => ({
  setForm: vi.fn<(form: string) => Promise<{form:string}>>(),
  useTemplate: vi.fn<(id: number) => Promise<{id:number}>>(),
  navigate: vi.fn<(path:string) => Promise<void>>(),
  setQueryData: vi.fn<(key: readonly string[], data: unknown) => void>(),
}))
vi.mock('@/api/pet', () => ({ petApi: { setForm } }))
vi.mock('@/api/components', () => ({ componentsApi: { useTemplate } }))
vi.mock('vue-router', () => ({ useRouter: () => ({ push: navigate }) }))
vi.mock('@tanstack/vue-query', () => ({
  useQueryClient: () => ({ invalidateQueries: vi.fn<() => Promise<void>>(), setQueryData }),
  useQuery: () => ({
    data: { value: { total: 1, records: [{id:11,name:'木椅',author:{nickname:'原作者'}}] } },
    isPending: {value:false}, isError: {value:false},
  }),
}))
vi.mock('html-to-image', () => ({ toBlob: vi.fn<typeof toBlob>().mockResolvedValue(new Blob()) }))
vi.mock('@/scene/renderer-pixi/PixiSceneRenderer', () => ({ PixiSceneRenderer: class {} }))

it('keeps a local persona draft when a background refresh returns a new object', async () => {
  setActivePinia(createPinia())
  const editor = mount(PersonaEditor, { props: { persona: { nickname: 'old' } } })
  const name = editor.get('input')
  await name.setValue('draft')
  await editor.setProps({ persona: { nickname: 'server' } })
  expect(name.element.value).toBe('draft')
  editor.unmount()
})

it('exports only the static scene and excludes transient pet labels', async () => {
  history.replaceState({}, '', '?renderer=static')
  const snapshot = {code:'HOME', grid:{width:20,height:14}, virtual:{width:320,height:224}, placements:[]} as unknown as SceneSnapshot
  const stage = mount(SceneSurface, { props: { snapshot }, slots:{ default:'<button>热点</button>' } })
  try {
    await stage.vm.$nextTick()
    await stage.vm.capture()
    const [node, options] = vi.mocked(toBlob).mock.calls[0]!
    expect(node).toBe(stage.get('.scene-surface__static').element)
    expect(node.querySelector('button')).toBeNull()
    const label = document.createElement('span')
    label.setAttribute('role', 'status')
    expect(options?.filter?.(label)).toBe(false)
  } finally {
    stage.unmount()
    history.replaceState({}, '', '/')
  }
})

it('writes the server-confirmed pet form to the query cache', async () => {
  setActivePinia(createPinia())
  setForm.mockResolvedValue({form:'HUMANOID'})
  const button = mount(PetFormButton, {props:{form:'WHALE'}})
  await button.get('button').trigger('click')
  await flushPromises()
  expect(setForm).toHaveBeenCalledWith('HUMANOID')
  expect(setQueryData).toHaveBeenCalledWith(expect.any(Array), {form:'HUMANOID'})
  button.unmount()
})

it('opens the private copy after using a public template', async () => {
  setActivePinia(createPinia())
  useTemplate.mockResolvedValue({id:42})
  const library = mount(TemplateLibrary, {global:{stubs:{PixelSprite:true}}})
  await library.get('article button').trigger('click')
  await flushPromises()
  expect(useTemplate).toHaveBeenCalledWith(11)
  expect(navigate).toHaveBeenCalledWith('/studio/42')
  library.unmount()
})

it('selects an instance color without mutating the template definition', async () => {
  const pixel = {width:1,height:1,palette:['transparent','#FFFFFF'],data:[1]}
  const definition = {version:1 as const,slots:[{key:'wood',label:'木',paletteIndexes:[1],defaultColor:'#FFFFFF'}]}
  const editor = mount(ColorSlotsEditor, {props:{pixel,modelValue:definition},global:{stubs:{PixelPreview:true}}})
  await editor.get('[aria-label="木 #6689C8"]').trigger('click')
  expect(editor.emitted('update:modelValue')?.[0]).toEqual([{...definition,values:{wood:'#6689C8'}}])
  expect(definition).not.toHaveProperty('values')
  editor.unmount()
})
