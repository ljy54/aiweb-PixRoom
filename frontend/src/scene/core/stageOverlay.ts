import type { CameraState } from './camera'
/** Shared camera/world conversion used by both DOM overlay stages. */
export function stageOverlay(camera:CameraState,size:{width:number;height:number},world:{width:number;height:number},enabled=true){
 const view=enabled?size:world,origin=enabled?camera:{x:0,y:0}
 return {x:(px:number)=>(px-origin.x)/view.width*100,y:(py:number)=>(py-origin.y)/view.height*100,width:(px:number)=>px/view.width*100,height:(py:number)=>py/view.height*100}
}
export function cameraStorageKey(code:string){return 'pixroom.camera.v1.'+code.toUpperCase()}
export function readCamera(code:string):CameraState|null{
 try{const c=JSON.parse(localStorage.getItem(cameraStorageKey(code))??'null') as CameraState|null;return c&&[c.x,c.y,c.zoom].every(Number.isFinite)&&[2,3,4].includes(c.zoom)?c:null}catch{return null}
}
export function saveCamera(code:string,camera:CameraState){try{localStorage.setItem(cameraStorageKey(code),JSON.stringify(camera))}catch{/* Storage may be disabled. */}}
export function keyboardCell(key:string,current:{x:number;y:number},grid:{width:number;height:number}){
 const move:Record<string,[number,number]>={ArrowLeft:[-1,0],ArrowRight:[1,0],ArrowUp:[0,-1],ArrowDown:[0,1]}
 const delta=move[key];return delta?{x:Math.max(0,Math.min(grid.width-1,current.x+delta[0])),y:Math.max(0,Math.min(grid.height-1,current.y+delta[1]))}:null
}
