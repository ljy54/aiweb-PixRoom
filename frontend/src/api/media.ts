import { del, upload } from './http'

export interface MediaUploadResult {
  id: number
  url: string
  width: number
  height: number
  mime: string
}

export const mediaApi = {
  upload: (file: Blob, kind: 'POST' | 'AVATAR' | 'ROOM_SNAPSHOT' = 'POST', filename = 'image.png') => {
    const form = new FormData()
    form.append('file', file, filename)
    form.append('kind', kind)
    return upload<MediaUploadResult>('/media', form)
  },
  remove: (id: number) => del<void>('/media/' + id),
}
