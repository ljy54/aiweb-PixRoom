import {it,expect,vi} from 'vitest'
import {InteractionBus} from '@/scene/core/interactionBus'
import type {InteractionTarget} from '@/scene/core/interaction'
it('shares cooldown and dispatch between keyboard/DOM and canvas',()=>{const fn=vi.fn(),bus=new InteractionBus(fn);const t:InteractionTarget={key:'water',x:0,y:0,width:5,height:5,kind:'water'};expect(bus.dispatch(t,'dom',0,true)).toBe(true);expect(bus.dispatch(t,'canvas',100)).toBe(false);expect(bus.dispatch(t,'canvas',1500)).toBe(true);expect(fn.mock.calls[0]![0].reducedMotion).toBe(true);expect(bus.hitTest(1,1,[t,{...t,key:'part',kind:'part',movable:true}])?.key).toBe('part');expect(bus.hitTest(NaN,1,[t])).toBeNull()})
