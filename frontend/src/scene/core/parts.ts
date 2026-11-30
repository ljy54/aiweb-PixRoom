import type { PixelData } from '@/types/api'
export type PartAnimation = 'NONE' | 'OSCILLATE' | 'ROTATE' | 'FRAME' | 'SWAY' | 'PARTICLE'
export interface ComponentPart {
 partKey: string; role: 'STATIC' | 'MOVABLE' | 'SLOT'; offsetX: number; offsetY: number
 width: number; height: number; palette: string[]; data: number[]; z: number
 animType: PartAnimation; anim?: Record<string, unknown> | null; colorSlot?: string | null
}
export function componentParts(pixel: PixelData, parts?: ComponentPart[]): ComponentPart[] {
 return parts?.length ? [...parts].sort((a,b)=>a.z-b.z) : [{partKey:'body',role:'STATIC',offsetX:0,offsetY:0,width:pixel.width,height:pixel.height,palette:pixel.palette,data:pixel.data,z:0,animType:'NONE'}]
}
/** 深拷贝部件列表：Studio 载入时不能把响应式对象直接 structuredClone（会抛 DataCloneError），
 * 也不能把组件缓存里的数组/调色板引用直接交给编辑器。 */
export function cloneParts(parts?: ComponentPart[] | null): ComponentPart[] {
 if (!parts?.length) return []
 return parts.map((part) => ({
  ...part,
  palette: [...part.palette],
  data: [...part.data],
  anim: part.anim ? { ...part.anim } : null,
 }))
}
/** Rotate each part around the original component bounds, including its offset. */
export function partBounds(p: ComponentPart, width: number, height: number, rotation: number) {
 const r=((rotation%360)+360)%360
 if(r===90)return {x:height-p.offsetY-p.height,y:p.offsetX,width:p.height,height:p.width}
 if(r===180)return {x:width-p.offsetX-p.width,y:height-p.offsetY-p.height,width:p.width,height:p.height}
 if(r===270)return {x:p.offsetY,y:width-p.offsetX-p.width,width:p.height,height:p.width}
 return {x:p.offsetX,y:p.offsetY,width:p.width,height:p.height}
}
export function validateParts(parts: ComponentPart[]): string | null { if(parts.length>8)return '最多 8 个部件'
 if(new Set(parts.map(p=>p.partKey)).size!==parts.length)return '部件标识不可重复'
 if(parts.some(p=>!p.partKey.match(/^[a-zA-Z0-9_-]{1,40}$/)||p.width<1||p.height<1||p.width>32||p.height>32||p.data.length!==p.width*p.height))return '部件尺寸或像素数据无效'
 if(parts.reduce((n,p)=>n+p.width*p.height,0)>4096)return '部件总像素最多 4096'
 if(parts.filter(p=>p.animType!=='NONE').length>4)return '动画部件最多 4 个'
 return null
}
