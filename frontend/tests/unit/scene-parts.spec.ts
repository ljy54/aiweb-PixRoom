import {describe,it,expect} from 'vitest'
import {componentParts,partBounds,validateParts} from '@/scene/core/parts'
const pixel={width:8,height:16,palette:['#00000000','#FFFFFF'],data:Array(128).fill(1)}
describe('component parts',()=>{
 it('keeps old pixels intact',()=>{const p=componentParts(pixel)[0]!;expect(p.data).toBe(pixel.data);expect(p.role).toBe('STATIC')})
 it('rotates offset and bounds with the parent',()=>{const p={...componentParts(pixel)[0]!,offsetX:1,offsetY:2,width:3,height:4};expect(partBounds(p,8,16,90)).toEqual({x:10,y:1,width:4,height:3});expect(partBounds(p,8,16,180).x).toBe(4);expect(partBounds(p,8,16,270).y).toBe(4)})
 it('rejects oversized and duplicate part sets',()=>{const part=componentParts(pixel)[0]!;expect(validateParts([part,part])).toBeTruthy();expect(validateParts([part])).toBeNull()})
})
