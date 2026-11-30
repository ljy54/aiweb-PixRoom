import {it,expect} from 'vitest'
import {partAnimation} from '@/scene/renderer-pixi/partAnimation'
import {componentParts,type PartAnimation} from '@/scene/core/parts'
it('animates each supported type and freezes reduced motion',()=>{const part=componentParts({width:1,height:1,palette:['#00000000'],data:[0]})[0]!;for(const animType of ['OSCILLATE','ROTATE','FRAME','SWAY','PARTICLE'] as PartAnimation[]){const p={...part,animType};expect(partAnimation(p,100,true)).toEqual(partAnimation(p,10000,true));expect(partAnimation(p,450)).not.toEqual(partAnimation(p,0))}})
