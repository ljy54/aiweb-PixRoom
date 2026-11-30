import { describe,it,expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { parsePetAtlas,atlasFrames,petClip } from '@/scene/core/petAtlas'
import { partPalette, applyColorSlots, colorContrast, type ColorSlots } from '@/features/studio/colorSlots'
import { daylightBlend,mixColor } from '@/scene/core/daylight'
import { stageOverlay,readCamera,saveCamera,keyboardCell } from '@/scene/core/stageOverlay'
import { interactionClip,performanceAnchor } from '@/scene/core/petPerformance'
import { PetPerformanceController } from '@/scene/core/performance'
import { defaultInteraction } from '@/scene/core/interaction'
import type { WorldActor } from '@/types/world'
import { sceneFpsLimit } from '@/scene/core/quality'
const atlas=parsePetAtlas(JSON.parse(readFileSync('public/pet/humanoid.json','utf8')))
const whaleAtlas = parsePetAtlas(JSON.parse(readFileSync('public/pet/whale.json', 'utf8')), 'WHALE')
describe('M4 atlas and authoritative performance',()=>{
 it('has 81 valid frames in three views and correct clip loops',()=>{
  expect(atlas).toMatchObject({frameWidth:64,frameHeight:96,anchor:{x:32,y:90}})
  expect(atlas.rows.map(r=>r.direction)).toEqual(['down','up','side']);expect(atlas.rows.flatMap(r=>r.clips).reduce((n,c)=>n+c.count,0)).toBe(81)
  expect(atlasFrames(atlas,'left','wave')).toMatchObject({row:2,mirror:true,clip:{loop:false,count:3}})
  expect(atlasFrames(atlas,'right','unknown').clip.name).toBe('idle');expect(atlasFrames(atlas,'up','walk').row).toBe(1)
 })
 it('gives the whale all humanoid clips and a square frame with its own baseline', () => {
  expect(whaleAtlas).toMatchObject({ frameWidth: 64, frameHeight: 64, anchor: { x: 32, y: 60 } })
  expect(whaleAtlas.rows).toEqual(atlas.rows)
  expect(atlasFrames(whaleAtlas, 'left', 'swim')).toMatchObject({ row: 2, mirror: true, clip: { name: 'swim', count: 4 } })
 })
 it.each(['IDLE','WALK','SLEEP','TALK','LOOK'] as const)('maps both forms state %s safely',state=>{
  for (const formAtlas of [atlas, whaleAtlas]) {
   expect(atlasFrames(formAtlas, 'down', petClip({state})).clip.name).toBe(petClip({state}))
  }
 })
 it.each([['SIT_SWING','swing'],['SEAT','sit'],['SLEEP','sleep'],['TOUCH_WATER','swim'],['WATCH','idle'],['LOOK_UP','look_up']])('maps activity %s to %s',(activity,clip)=>expect(interactionClip(undefined,activity!)).toBe(clip))
 it('renders at anchor only during ALIGN/PERFORM and restores server coordinates on exit',()=>{
  const spec=defaultInteraction('SIT_SWING')!,control=new PetPerformanceController(),input={actorPos:{x:2,y:3},anchor:{x:19,y:9},spec,startedAt:0,approachEndsAt:100,endsAt:1000,reducedMotion:false}
  expect(control.update({...input,now:50}).target).toEqual(input.actorPos)
  expect(control.update({...input,now:500}).target).toEqual(input.anchor)
  expect(control.update({...input,now:1050}).target).toEqual(input.actorPos)
  expect(control.update({...input,now:600,spec:null}).phase).toBe('IDLE')
 })
 it('uses scene anchor without mutating actor and keeps unknown activities idle',()=>{
  const actor={scene:'GARDEN',activity:'SIT_SWING',x:1,y:2} as WorldActor
  expect(performanceAnchor(actor,{type:'SIT_SWING',name:'秋千',x:19,y:9},null,defaultInteraction('SIT_SWING'))).toEqual({x:19,y:9});expect(actor.x).toBe(1)
  expect(petClip({state:'IDLE',clip:'unknown'})).toBe('idle')
 })
})
describe('M5 palette isolation',()=>{
 const pixel={width:2,height:2,palette:['#00000000','#8A5A3B','#E8E0D0'],data:[0,1,2,1]}
 const slots:ColorSlots={version:1,slots:[{key:'wood',label:'木',paletteIndexes:[1],defaultColor:'#8A5A3B'}],values:{wood:'#B97A4B'}}
 it('instance and placement overrides are isolated, transparent and deterministic',()=>{const a=applyColorSlots(pixel,slots),b=applyColorSlots(pixel,slots,{wood:'#6689C8'});expect(a.palette[1]).toBe('#B97A4B');expect(b.palette[1]).toBe('#6689C8');expect(a.palette[0]).toBe(pixel.palette[0]);expect(pixel.palette[1]).toBe('#8A5A3B');expect(a.data).toEqual(pixel.data)})
 it('keeps a seat palette independent of body slot indexes',()=>{
  const seat={...pixel,partKey:'seat',palette:['transparent','#ABCDEF','#FEDCBA']}
  expect(partPalette(seat,slots)).toEqual(seat.palette)
  expect(partPalette({...pixel,partKey:'body'},slots)[1]).toBe('#B97A4B')
  expect(partPalette({...seat,colorSlot:'wood'},slots,{wood:'#123456'})).toEqual(['transparent','#123456','#123456'])
 })
 it('maps semantic slots to each part palette while preserving its other colors',()=>{
  const seat={...pixel,partKey:'seat',palette:['transparent','#6B4A30','#FFE6A3']}
  const mapped:ColorSlots={version:1,slots:[
   {...slots.slots[0]!,partPaletteIndexes:{seat:[1]}},
   {key:'accent',label:'点缀',paletteIndexes:[2],defaultColor:'#FFE6A3',partPaletteIndexes:{seat:[2]}},
  ],values:{wood:'#123456'}}
  expect(partPalette(seat,mapped)).toEqual(['transparent','#123456','#FFE6A3'])
  expect(partPalette(seat,mapped,{accent:'#ABCDEF'})).toEqual(['transparent','#123456','#ABCDEF'])
  expect(seat.palette).toEqual(['transparent','#6B4A30','#FFE6A3'])
 })
 it('old components and empty definitions render unchanged',()=>{expect(applyColorSlots(pixel,null)).toBe(pixel);expect(applyColorSlots(pixel,{version:1,slots:[]})).toBe(pixel)})
 it('calculates WCAG contrast for UI and weak palette warnings',()=>{expect(colorContrast('#FFFFFF','#000000')).toBeCloseTo(21);expect(colorContrast('#A7AFBF','#171A21')).toBeGreaterThan(4.5)})
})
describe('M6 continuous time and accessible camera',()=>{
 it('automatically selects a bounded low tier and supports an explicit override',()=>{expect(sceneFpsLimit('',{hardwareConcurrency:4})).toBe(30);expect(sceneFpsLimit('',{deviceMemory:2})).toBe(30);expect(sceneFpsLimit('?quality=normal',{deviceMemory:2})).toBe(60);expect(sceneFpsLimit('?quality=low',{})).toBe(30);expect(sceneFpsLimit('',{})).toBe(60)})
 it('interpolates continuously across dawn,dusk and midnight',()=>{expect(daylightBlend(6)).toEqual({from:'night',to:'day',t:.5});expect(daylightBlend(18)).toEqual({from:'day',to:'dusk',t:.5});expect(daylightBlend(24)).toEqual(daylightBlend(0));expect(mixColor('#000000','#FFFFFF',.5)).toBe('#808080')})
 it('shares DOM/canvas coordinate conversion for both stages',()=>{const o=stageOverlay({x:32,y:16,zoom:3},{width:320,height:224},{width:384,height:256});expect(o.x(192)).toBe(50);expect(o.y(128)).toBe(50);expect(o.width(32)).toBe(10)})
 it('remembers cameras separately and rejects corrupt storage',()=>{localStorage.clear();saveCamera('HOME',{x:44,y:20,zoom:3});expect(readCamera('HOME')?.x).toBe(44);expect(readCamera('BEACH')).toBeNull();localStorage.setItem('pixroom.camera.v1.HOME','{"x":null}');expect(readCamera('HOME')).toBeNull()})
 it('keyboard cursor is bounded and does not capture unrelated keys',()=>{expect(keyboardCell('ArrowLeft',{x:0,y:0},{width:24,height:16})).toEqual({x:0,y:0});expect(keyboardCell('ArrowDown',{x:1,y:15},{width:24,height:16})).toEqual({x:1,y:15});expect(keyboardCell('Tab',{x:0,y:0},{width:24,height:16})).toBeNull()})
})
