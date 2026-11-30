import {it,expect} from 'vitest'
import {resolveInteraction,defaultInteraction,type InteractionTarget} from '@/scene/core/interaction'
const body:InteractionTarget={key:'a',x:2,y:3,width:1,height:1,kind:'body',type:'REST'}
it('movable part wins and resolves anchor',()=>{const p={...body,kind:'part' as const,movable:true,partKey:'seat',interaction:defaultInteraction('SIT_SWING')};expect(resolveInteraction(body,p)?.spec.type).toBe('SIT_SWING');expect(resolveInteraction(body,p)?.anchor).toEqual({x:2,y:3})})
it('defaults unknown to null and honors disabled',()=>{expect(defaultInteraction('UNKNOWN')).toBeNull();expect(resolveInteraction({...body,interaction:{...defaultInteraction('REST')!,enabled:false}})).toBeNull()})
