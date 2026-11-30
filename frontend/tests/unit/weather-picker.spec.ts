import { beforeEach, describe, it, expect, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import WeatherPicker from '@/features/weather/WeatherPicker.vue'
import { environmentSelection, legacyPhase } from '@/features/weather/options'
import { petDisplayFacing } from '@/scene/core/petAtlas'
import { worldActorPose } from '@/features/world/lib/actor'
import type { WorldActor, WorldEnvironment } from '@/types/world'
const { setEnvironment } = vi.hoisted(() => ({ setEnvironment: vi.fn() }))
vi.mock('@/api/world', () => ({ worldApi: { setEnvironment } }))
const automatic: WorldEnvironment = {
  serverTime: 1,
  phase: 'DAY',
  weather: 'CLEAR',
  weatherUntil: 100,
  seed: 1,
  manual: false,
  weatherOverride: 'AUTO',
  phaseOverride: 'AUTO',
}
beforeEach(() => {
  setActivePinia(createPinia())
  setEnvironment.mockReset()
})
describe('server-backed weather picker', () => {
  it('sends both overrides and couples meteor with night', () => {
    expect(environmentSelection(automatic, { weather: 'METEOR' })).toEqual({
      weather: 'METEOR',
      phase: 'NIGHT',
    })
    expect(
      environmentSelection({ ...automatic, weatherOverride: 'RAIN' }, { phase: 'DUSK' }),
    ).toEqual({ weather: 'RAIN', phase: 'DUSK' })
    expect(environmentSelection(automatic, { reset: true })).toEqual({ reset: true })
    expect(legacyPhase('DAWN')).toBe('DAY')
  })
  it('shows all choices and emits only the authoritative successful snapshot', async () => {
    const snapshot = {
      version: 2,
      environment: { ...automatic, weather: 'RAIN', weatherOverride: 'RAIN', manual: true },
    }
    setEnvironment.mockResolvedValue(snapshot)
    const wrapper = mount(WeatherPicker, { props: { environment: automatic } })
    expect(wrapper.findAll('[aria-label="天气选择"] button')).toHaveLength(8)
    expect(wrapper.findAll('[aria-label="房间时段"] button')).toHaveLength(5)
    await wrapper
      .findAll('button')
      .find((b) => b.text() === '雨')!
      .trigger('click')
    await flushPromises()
    expect(setEnvironment).toHaveBeenCalledWith({ weather: 'RAIN', phase: 'AUTO' })
    expect(wrapper.emitted('saved')?.[0]).toEqual([snapshot])
    await wrapper.setProps({ environment: snapshot.environment as WorldEnvironment })
    expect(wrapper.text()).toContain('手动天气')
    await wrapper
      .findAll('button')
      .find((b) => b.text() === '恢复自动')!
      .trigger('click')
    await flushPromises()
    expect(setEnvironment).toHaveBeenLastCalledWith({ reset: true })
  })
  it('keeps the previous selection and shows an error after a failed save', async () => {
    setEnvironment.mockRejectedValue(new Error('天气保存失败'))
    const wrapper = mount(WeatherPicker, { props: { environment: automatic } })
    await wrapper
      .findAll('button')
      .find((b) => b.text() === '雨')!
      .trigger('click')
    await flushPromises()
    expect(wrapper.emitted('saved')).toBeUndefined()
    expect(wrapper.find('[role="alert"]').text()).toContain('天气保存失败')
    expect(
      wrapper
        .findAll('button')
        .find((b) => b.text() === '自动天气')!
        .attributes('aria-pressed'),
    ).toBe('true')
  })
  it('hides weather controls in legacy and disables incompatible meteor phases', () => {
    const legacy = mount(WeatherPicker, { props: { environment: automatic, legacy: true } })
    expect(legacy.find('[aria-label="天气选择"]').exists()).toBe(false)
    expect(legacy.text()).toContain('仅支持时段')
    const meteor = mount(WeatherPicker, {
      props: {
        environment: {
          ...automatic,
          weatherOverride: 'METEOR',
          phaseOverride: 'NIGHT',
          manual: true,
        },
      },
    })
    expect(
      meteor
        .findAll('button')
        .find((b) => b.text() === '白天')!
        .attributes('disabled'),
    ).toBeDefined()
  })
})
describe('human frontal idle', () => {
  it('faces front only while idle, retaining whale, walking and performance directions', () => {
    expect(petDisplayFacing({ form: 'HUMANOID', state: 'IDLE', facing: 'left' })).toBe('down')
    expect(petDisplayFacing({ form: 'WHALE', state: 'IDLE', facing: 'left' })).toBe('left')
    expect(petDisplayFacing({ form: 'HUMANOID', state: 'WALK', facing: 'left' })).toBe('left')
    expect(
      petDisplayFacing({ form: 'HUMANOID', state: 'IDLE', facing: 'up', performing: true }),
    ).toBe('up')
  })
  it('returns to the front after finishing a horizontal path', () => {
    const actor = {
      form: 'HUMANOID',
      x: 2,
      y: 11,
      state: 'IDLE',
      activity: 'REST',
      path: [
        { x: 1, y: 11 },
        { x: 2, y: 11 },
      ],
      startedAt: 0,
      pathEndsAt: 100,
      endsAt: 100,
    } as WorldActor
    expect(worldActorPose(actor, 0, 50)?.facing).toBe('right')
    expect(worldActorPose(actor, 0, 150)?.facing).toBe('down')
  })
})
