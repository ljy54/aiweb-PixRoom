import {mount} from '@vue/test-utils'
import {it,expect} from 'vitest'
import PartsEditor from '@/features/studio/PartsEditor.vue'
import {cloneParts,type ComponentPart} from '@/scene/core/parts'
it('adds pixel parts, emits edits and respects readonly',async()=>{const pixel={width:8,height:8,palette:['#00000000','#ffffff'],data:Array(64).fill(1)};const w=mount(PartsEditor,{props:{modelValue:[],pixel},global:{stubs:{PixelSprite:true}}});await w.get('[data-testid="studio-add-part"]').trigger('click');const parts=w.emitted('update:modelValue')![0]![0] as any[];expect(parts[0].data).toEqual(pixel.data);await w.setProps({modelValue:parts});await w.get('[aria-label="部件 X 偏移"]').setValue('3');expect((w.emitted('update:modelValue')!.at(-1)![0] as any[])[0].offsetX).toBe(3);await w.setProps({readonly:true});expect(w.get('fieldset').attributes('disabled')).toBeDefined();w.unmount()})
it('cloneParts 深拷贝部件，编辑不污染来源响应式数据',()=>{
 const source:ComponentPart[]=[{partKey:'seat',role:'MOVABLE',offsetX:1,offsetY:2,width:8,height:8,palette:['#00000000','#ffffff'],data:Array(64).fill(1),z:1,animType:'OSCILLATE',anim:{periodMs:1800}}]
 const cloned=cloneParts(source)
 expect(cloned).toEqual(source)
 expect(cloned).not.toBe(source)
 cloned[0]!.offsetX=4;cloned[0]!.palette[1]='#000000';cloned[0]!.data[0]=0;cloned[0]!.anim!.periodMs=1
 expect(source[0]!.offsetX).toBe(1)
 expect(source[0]!.palette[1]).toBe('#ffffff')
 expect(source[0]!.data[0]).toBe(1)
 expect(source[0]!.anim!.periodMs).toBe(1800)
 expect(cloneParts(undefined)).toEqual([])
 expect(cloneParts(null)).toEqual([])
})
