import type { PixelData } from '@/types/api'
export interface ColorSlot { key:string;label:string;paletteIndexes:number[];defaultColor:string;partPaletteIndexes?:Record<string,number[]> }
export interface ColorSlots { version:1;slots:ColorSlot[];values?:Record<string,string> }
export function applyColorSlots(pixel:PixelData, definition?:ColorSlots|null, override?:Record<string,string>):PixelData {
 if(!definition?.slots?.length)return pixel
 const values={...definition.values,...override},palette=[...pixel.palette]
 for(const slot of definition.slots){const value=values[slot.key];if(!value||!/^#[0-9a-f]{6}$/i.test(value))continue;for(const i of slot.paletteIndexes)if(i>0&&i<palette.length)palette[i]=value}
 return {...pixel,palette}
}
export function placementPixel(component:{pixel:PixelData;basePixel?:PixelData;colorSlots?:ColorSlots|null}, override?:Record<string,string>) {
 return applyColorSlots(component.basePixel??component.pixel,component.colorSlots,override)
}
export function colorContrast(a:string,b:string){
 const lum=(c:string)=>{const n=parseInt(c.slice(1,7),16);return [n>>16,(n>>8)&255,n&255].map(v=>{v/=255;return v<=.04045?v/12.92:((v+.055)/1.055)**2.4}).reduce((n,v,i)=>n+v*[.2126,.7152,.0722][i]!,0)}
 const x=lum(a),y=lum(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05)
}

// Component slot indexes refer to the body palette. Other parts own their
// indexes and can opt into a named slot independent of that palette.
export function partPalette(
  part: PixelData & { partKey: string; colorSlot?: string | null },
  definition?: ColorSlots | null,
  override?: Record<string, string>,
): string[] {
  const palette = part.partKey === 'body' ? applyColorSlots(part, definition, override).palette : part.palette
  const mapped = [...palette]
  const values = { ...definition?.values, ...override }
  for (const slot of definition?.slots ?? []) {
    const tint = values[slot.key]
    if (!tint || !/^#[0-9a-f]{6}$/i.test(tint)) continue
    for (const index of slot.partPaletteIndexes?.[part.partKey] ?? []) {
      if (index > 0 && index < mapped.length) mapped[index] = tint
    }
  }
  if (!part.colorSlot) return mapped
  const tint = override?.[part.colorSlot] ?? definition?.values?.[part.colorSlot]
  if (!tint || !/^#[0-9a-f]{6}$/i.test(tint)) return mapped
  return mapped.map((color, index) => index === 0 ? color : tint)
}
