export type PixelTool = 'pencil' | 'eraser' | 'fill' | 'picker' | 'mirror'

export const PIXEL_TOOLS: Array<{ id: PixelTool; label: string; hint: string }> = [
  { id: 'pencil', label: '铅笔', hint: '绘制像素' },
  { id: 'eraser', label: '橡皮', hint: '擦除为透明' },
  { id: 'fill', label: '填充', hint: '填充连通区域' },
  { id: 'picker', label: '取色', hint: '从画布取色' },
  { id: 'mirror', label: '镜像', hint: '左右镜像画布' },
]
