<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue'
import { useQueryClient } from '@tanstack/vue-query'
import { petApi } from '@/api/pet'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import type { PetForm } from '@/scene/core/petAtlas'
defineProps<{form?:PetForm;compact?:boolean}>()
const client=useQueryClient(),ui=useUiStore(),busy=ref(false),burst=ref(false)
let timer:ReturnType<typeof setTimeout>|undefined
onBeforeUnmount(()=>clearTimeout(timer))
async function toggle(form?:PetForm){
  if(busy.value)return
  busy.value=true
  try {
    const updated=await petApi.setForm(form==='HUMANOID'?'WHALE':'HUMANOID')
    client.setQueryData(queryKeys.pet,updated)
    void client.invalidateQueries({queryKey:queryKeys.lifeState})
    burst.value=true;clearTimeout(timer);timer=setTimeout(()=>burst.value=false,900)
    ui.toast(updated.form==='HUMANOID'?'换上人形，陪你一起走走。':'变回熟悉的小鲸。','success')
  }catch(e){ui.toast(errorMessage(e),'error')}finally{busy.value=false}
}
</script>
<template>
  <span class="form-switch" :class="{'form-switch--burst':burst}">
    <button type="button" :disabled="busy" :class="{'is-compact':compact}" data-testid="pet-form-switch" :aria-label="form==='HUMANOID'?'切换为鲸形':'切换为人形'" @click="toggle(form)">{{busy?'变身中…':form==='HUMANOID'?'◈ 变回小鲸':'✦ 切换人形'}}</button>
    <i v-for="n in 8" v-show="burst" :key="n" :style="{'--n':n}" aria-hidden="true" />
    <span class="sr-only" role="status">{{burst?'形态已切换':''}}</span>
  </span>
</template>
<style scoped>
.form-switch{position:relative;display:inline-flex;justify-content:center}.form-switch button{padding:11px 18px;border:2px solid var(--pr-blue);background:var(--pr-bg-deep);color:var(--pr-text);font-family:var(--pr-font-display);cursor:pointer}.form-switch button.is-compact{padding:7px 10px;font-size:12px}.form-switch button:focus-visible{outline:2px solid var(--pr-mint);outline-offset:3px}.form-switch i{position:absolute;left:50%;top:50%;width:5px;height:5px;background:#a0c1e8;pointer-events:none;transform:rotate(calc(var(--n)*45deg));animation:form-spark .8s steps(8) both}@keyframes form-spark{to{transform:rotate(calc(var(--n)*45deg)) translateX(75px);opacity:0}}@media(prefers-reduced-motion:reduce){.form-switch i{display:none}}
</style>
