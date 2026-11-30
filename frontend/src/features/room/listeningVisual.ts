export interface ListeningVisual {
  active: boolean
  playing: boolean
  speaking: boolean
  speech: string | null
  energy: number
}

export async function roomJpeg(blob: Blob): Promise<string | undefined> {
  const bitmap = await createImageBitmap(blob)
  const scale = Math.min(1, 800 / Math.max(bitmap.width, bitmap.height))
  const canvas = document.createElement('canvas')
  canvas.width = Math.max(1, Math.round(bitmap.width * scale))
  canvas.height = Math.max(1, Math.round(bitmap.height * scale))
  try {
    const context = canvas.getContext('2d')
    if (!context) return
    context.fillStyle = '#10131a'
    context.fillRect(0, 0, canvas.width, canvas.height)
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
    for (const quality of [0.82, 0.65, 0.45, 0.25]) {
      const image = canvas.toDataURL('image/jpeg', quality).split(',')[1]
      if (image && image.length <= 400_000) return image
    }
  } finally {
    bitmap.close()
  }
}

export function isRecordPlayer(name: string, tags: readonly string[]) {
  return /唱片机|留声机|record[ _-]?player|turntable/i.test([name, ...tags].join(' '))
}
