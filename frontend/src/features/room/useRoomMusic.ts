import { useEventListener, useStorage } from '@vueuse/core'
import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'

export const roomMusicTracks = [
  { value: 'chill-lofi', label: '午后 Lo-fi · Chill lofi inspired' },
  { value: 'hot-springs-town', label: '温泉小镇 · Hot Springs Town' },
  { value: 'heavenly-loop', label: '夜晚微光 · Heavenly Loop' },
]

export function useRoomMusic(suspended: Ref<boolean>) {
  const audio = ref<HTMLAudioElement | null>(null)
  const storedTrack = useStorage('pixroom.room.music.track', roomMusicTracks[0]!.value)
  const storedVolume = useStorage('pixroom.room.music.volume', 25)
  const active = useStorage('pixroom.room.music.enabled', true)
  const playing = ref(false)
  const waitingForGesture = ref(false)
  const error = ref('')
  let playRequest = 0

  const track = computed({
    get: () => roomMusicTracks.find((item) => item.value === storedTrack.value)?.value ?? roomMusicTracks[0]!.value,
    set: (value) => { storedTrack.value = value },
  })
  const volume = computed({
    get: () => Number.isFinite(storedVolume.value) ? Math.min(100, Math.max(0, storedVolume.value)) : 25,
    set: (value) => { storedVolume.value = value },
  })

  async function syncPlayback() {
    const request = ++playRequest
    const player = audio.value
    playing.value = false
    waitingForGesture.value = false
    if (!player) return
    if (!active.value || suspended.value) {
      player.pause()
      return
    }

    error.value = ''
    const src = `${import.meta.env.BASE_URL}audio/room/${track.value}.ogg`
    if (player.getAttribute('src') !== src) player.src = src
    else if (player.error) player.load()
    player.volume = volume.value / 100
    try {
      await player.play()
      if (request === playRequest) playing.value = true
    } catch (cause) {
      if (request !== playRequest) return
      if (cause instanceof DOMException && cause.name === 'NotAllowedError') {
        waitingForGesture.value = true
      } else {
        playbackFailed()
      }
    }
  }

  function playbackFailed() {
    if (!active.value || suspended.value) return
    playRequest++
    playing.value = false
    waitingForGesture.value = false
    error.value = '暂时无法播放这首曲目，请重试或换一首。'
  }

  function toggle() {
    active.value = !active.value
  }

  function retryAfterGesture() {
    if (waitingForGesture.value) void syncPlayback()
  }

  useEventListener('click', retryAfterGesture, { capture: true })
  useEventListener('keydown', retryAfterGesture, { capture: true })
  watch([audio, active, track, suspended], () => { void syncPlayback() }, { flush: 'sync' })
  watch(volume, (value) => {
    if (audio.value) audio.value.volume = value / 100
  })
  onScopeDispose(() => {
    playRequest++
    audio.value?.pause()
  })

  return { audio, track, volume, active, playing, waitingForGesture, error, toggle, playbackFailed }
}
