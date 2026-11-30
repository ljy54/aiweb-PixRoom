/** Canvas-only finishing keeps the selected border in the exported image. */
export async function finishPhoto(blob:Blob,options:{frame?:'night'|'lamp'|'sticker';name?:string}):Promise<Blob>{
 const bitmap=await createImageBitmap(blob),canvas=document.createElement('canvas'),border=16,footer=options.name?32:0
 canvas.width=bitmap.width+border*2;canvas.height=bitmap.height+border*2+footer
 const ctx=canvas.getContext('2d');if(!ctx){bitmap.close();return blob}
 ctx.imageSmoothingEnabled=false;ctx.fillStyle='#10131a';ctx.fillRect(0,0,canvas.width,canvas.height)
 ctx.drawImage(bitmap,border,border);bitmap.close()
 ctx.strokeStyle=options.frame==='lamp'?'#F2C14E':options.frame==='sticker'?'#E89793':'#A0C1E8';ctx.lineWidth=4
 if(options.frame==='sticker')ctx.setLineDash([8,6]);ctx.strokeRect(4,4,canvas.width-8,canvas.height-8)
 if(options.name){ctx.fillStyle='#F8F5EE';ctx.font='16px monospace';ctx.fillText(options.name.slice(0,30),border,canvas.height-19)}
 return new Promise(resolve=>canvas.toBlob(result=>resolve(result??blob),'image/png'))
}
