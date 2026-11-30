export function sceneFpsLimit(search:string, device:{hardwareConcurrency?:number;deviceMemory?:number}):30|60 {
 const quality=new URLSearchParams(search).get('quality')
 if(quality==='low')return 30
 if(quality==='normal')return 60
 return ((device.hardwareConcurrency??8)<=4||(device.deviceMemory??8)<=4)?30:60
}
