import type { PixelData } from '@/types/api'
/** Pixel displacement frames, retaining user palette and transparency. */
export function partFrame(pixel:PixelData,frame:number):PixelData{
 if(frame===0)return pixel
 const data=new Array<number>(pixel.width*pixel.height).fill(0)
 for(let y=0;y<pixel.height;y++)for(let x=0;x<pixel.width;x++){
  const value=pixel.data[y*pixel.width+x]??0
  if(!value)continue
  const nx=x+(y%2===0?(frame===1?1:-1):0),ny=y-(frame===2&&x%3===0?1:0)
  if(nx>=0&&nx<pixel.width&&ny>=0&&ny<pixel.height)data[ny*pixel.width+nx]=value
 }
 return {...pixel,data}
}
