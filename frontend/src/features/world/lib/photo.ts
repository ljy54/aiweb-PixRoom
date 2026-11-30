import { mediaApi } from '@/api/media'
import { communityApi } from '@/api/community'

/** An explicit share contains only the selected photo and user-written text. */
export async function publishWorldPhoto(blob: Blob, title: string, caption: string) {
  const media = await mediaApi.upload(blob, 'POST', 'private-world-photo.png')
  return communityApi.create({
    type: 'MOMENT',
    title: title.trim(),
    caption: caption.trim(),
    mediaId: media.id,
  })
}
