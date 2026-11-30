<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useQueryClient } from '@tanstack/vue-query'
import { petApi } from '@/api/pet'
import type { PetPersona } from '@/types/pet'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
const props=defineProps<{persona?:PetPersona|null}>()
const draft=ref<PetPersona>({}),traits=ref(''),saving=ref(false),message=ref(''),client=useQueryClient(),ui=useUiStore()
const dirty = ref(false)
watch(()=>props.persona,p=>{if(dirty.value)return;draft.value={...p};traits.value=p?.traits?.join('，')??''},{immediate:true})
const fields=[{key:'nickname',label:'希望她怎样称呼你',max:30,placeholder:'例如：小林'},{key:'style',label:'说话风格',max:100,placeholder:'例如：温柔简短，偶尔有点俏皮'},{key:'catchphrase',label:'口头禅',max:80,placeholder:'例如：慢慢来，海风会等你。'},{key:'setting',label:'小设定',max:300,placeholder:'例如：喜欢收集海边的小贝壳'}] as const
const payload=computed<PetPersona>(()=>({...draft.value,traits:traits.value.split(/[,，]/).map(t=>t.trim()).filter(Boolean)}))
const count=computed(()=>[...Object.values(draft.value).filter(v=>typeof v==='string').join(''),...(payload.value.traits??[]).join('')].length)
const invalid=computed(()=>count.value>500||(payload.value.traits?.length??0)>5||payload.value.traits?.some(t=>t.length>20))
async function save(reset=false){
 saving.value=true;message.value=''
 try{const result=await petApi.setPersona(reset?null:payload.value);dirty.value=false;draft.value={...result.persona};traits.value=result.persona?.traits?.join('，')??'';await client.invalidateQueries({queryKey:queryKeys.pet});message.value=reset?'已恢复默认人格。':'补充人设已保存。';ui.toast(message.value,'success');return result}
 catch(e){message.value=errorMessage(e)}finally{saving.value=false}
}
</script>
<template>
 <form class="persona-editor pixel-frame" aria-label="补充人设" @input="dirty=true" @submit.prevent="save()">
  <header><span>PERSONAL NOTES</span><h2>让她更懂你的习惯</h2><p>小鲸仍然是小鲸。补充一些称呼与表达偏好，让相处更自然。</p></header>
  <label v-for="field in fields" :key="field.key">{{field.label}}<textarea v-if="field.key==='setting'" :disabled="saving" v-model="draft[field.key]" :maxlength="field.max" :placeholder="field.placeholder" rows="3" /><input v-else :disabled="saving" v-model="draft[field.key]" :maxlength="field.max" :placeholder="field.placeholder" /></label>
  <label>性格关键词 · 最多 5 个<input :disabled="saving" v-model="traits" placeholder="好奇，温柔，喜欢海风" maxlength="104" /></label>
  <p class="persona-preview">预览：{{draft.nickname?`称呼你「${draft.nickname}」。`:''}}{{draft.style||'保留温柔、好奇的默认表达。'}} {{draft.catchphrase}}</p>
  <footer><span v-if="count" :class="{'is-invalid':invalid}">{{count}} / 500 字</span><button type="button" :disabled="saving" @click="save(true)">恢复默认</button><button type="submit" :disabled="saving||invalid">{{saving?'保存中…':'保存人设'}}</button></footer>
  <p v-if="message" role="status">{{message}}</p>
 </form>
</template>
<style scoped>
.persona-editor{display:grid;gap:16px;padding:24px}.persona-editor header span{font-size:12px;letter-spacing:.2em;color:var(--pr-mint)}.persona-editor h2{margin:8px 0;font-size:18px}.persona-editor p{color:var(--pr-muted);font-size:13px;line-height:1.8}.persona-editor label{display:grid;gap:7px;font-size:13px;color:var(--pr-text)}.persona-editor input,.persona-editor textarea{min-width:0;width:100%;padding:10px;border:1px solid var(--pr-line-strong);background:var(--pr-bg-deep);color:var(--pr-text);font:inherit}.persona-editor footer{display:flex;gap:10px;align-items:center;flex-wrap:wrap;justify-content:flex-end}.persona-editor footer span{margin-right:auto;font-size:13px}.persona-editor button{padding:9px 12px;background:var(--pr-surface);color:var(--pr-text);border:1px solid var(--pr-line-strong);cursor:pointer}.persona-editor button[type=submit]{border-color:var(--pr-mint);color:var(--pr-mint)}.persona-editor :focus-visible{outline:2px solid var(--pr-mint);outline-offset:3px}.persona-preview{padding:12px;border-left:3px solid var(--pr-blue);background:var(--pr-bg-deep)}.is-invalid{color:var(--pr-coral)}
</style>
