import { afterEach, expect, it, vi } from 'vitest'
import { publishWorldPhoto } from '@/features/world/lib/photo'

afterEach(() => vi.unstubAllGlobals())
it('publishes only a user-selected image and text as MOMENT without private world state', async () => {
  const requests: { url: string; body: unknown }[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init: RequestInit) => {
      requests.push({
        url,
        body: init.body instanceof FormData ? init.body : JSON.parse(init.body as string),
      })
      return new Response(
        JSON.stringify({
          code: 0,
          data:
            url === '/api/media'
              ? { id: 99, url: '/media/99.png', width: 800, height: 560, mime: 'image/png' }
              : { id: 17 },
        }),
        { status: 200 },
      )
    }),
  )
  await publishWorldPhoto(new Blob(['image'], { type: 'image/png' }), '海风', '今天的海边')
  expect(requests[0]?.url).toBe('/api/media')
  expect((requests[0]?.body as FormData).get('kind')).toBe('POST')
  expect(requests[1]).toEqual({
    url: '/api/posts',
    body: { type: 'MOMENT', title: '海风', caption: '今天的海边', mediaId: 99 },
  })
})
