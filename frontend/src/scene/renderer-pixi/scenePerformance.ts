import {Container,Graphics} from 'pixi.js'
/** Small procedural pixel props; independent from layout/background rebuilds. */
export class ScenePerformance {
 private graphics=new Graphics();private elapsed=0;private clip='';private x=0;private y=0
 constructor(layer:Container){layer.addChild(this.graphics)}
 play(clip:string,x:number,y:number){this.clip=clip;this.x=x;this.y=y;this.elapsed=0;this.tick(0,false)}
 tick(dt:number,reduced:boolean){
  this.elapsed+=dt;const g=this.graphics;g.clear();if(!this.clip||this.elapsed>=1500)return
  const t=reduced?0:this.elapsed
  if(this.clip==='water'){
   for(let i=0;i<3;i++){const radius=3+((t/100+i*3)%12);g.ellipse(this.x,this.y,radius,radius/3).stroke({color:0xf4f1e8,width:1,alpha:1-radius/18})}
  }else if(this.clip==='swing'){
   const dx=reduced?0:Math.round(Math.sin(t/180)*3)
   g.moveTo(this.x-6,this.y-22).lineTo(this.x-6+dx,this.y).moveTo(this.x+6,this.y-22).lineTo(this.x+6+dx,this.y).stroke({color:0xd8cfbc,width:1})
   g.rect(this.x-9+dx,this.y,18,3).fill(0x6b4a30);g.rect(this.x-8+dx,this.y,16,1).fill(0xd9a76c)
  }
 }
 destroy(){this.graphics.destroy()}
}
