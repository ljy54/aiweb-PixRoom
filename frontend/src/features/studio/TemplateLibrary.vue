<script setup lang="ts">
import { ref } from 'vue'
import { useQuery,useQueryClient } from '@tanstack/vue-query'
import { useRouter } from 'vue-router'
import { componentsApi } from '@/api/components'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
const router=useRouter(),client=useQueryClient(),ui=useUiStore(),q=ref(''),category=ref('ALL'),sort=ref('popular'),page=ref(1),using=ref<number|null>(null)
const query=useQuery({queryKey:['templates',q,category,sort,page],queryFn:()=>componentsApi.templates({q:q.value,category:category.value,sort:sort.value,page:page.value,pageSize:8})})
async function use(id:number){if(using.value)return;using.value=id;try{const copy=await componentsApi.useTemplate(id);await client.invalidateQueries({queryKey:queryKeys.inventory});await router.push('/studio/'+copy.id)}catch(e){ui.toast(errorMessage(e),'error')}finally{using.value=null}}
</script>
<template>
 <section class="template-library" aria-label="模板库">
  <header><div><p>THE SHARED SHELF</p><h2>从一件小物开始</h2><span>挑一张原稿，调成属于你的颜色。</span></div><span class="template-library__count">{{query.data.value?.total??0}} 张模板</span></header>
  <form class="template-library__filters" @submit.prevent="page=1"><input v-model="q" type="search" placeholder="找一件小物…" aria-label="搜索模板" @input="page=1" /><select v-model="category" aria-label="模板分类" @change="page=1"><option value="ALL">全部分类</option><option value="FURNITURE">家具</option><option value="WALL">墙饰</option><option value="FLOOR">地面</option><option value="TOY">玩具</option></select><select v-model="sort" aria-label="模板排序" @change="page=1"><option value="popular">大家常用</option><option value="latest">最近上架</option></select></form>
  <p v-if="query.isPending.value" role="status">正在打开模板架…</p><p v-else-if="query.isError.value" role="alert">{{errorMessage(query.error.value)}} <button @click="query.refetch()">重试</button></p>
  <div v-else class="template-library__grid"><article v-for="item in query.data.value?.records" :key="item.id" :data-template-id="item.id"><div class="template-library__art"><PixelSprite :pixel="item.pixel" :scale="4" /></div><p>{{item.category==='WALL'?'墙上的风景':'日常小物'}} · {{item.colorSlots?.slots.length??0}} 色槽</p><h3>{{item.name}}</h3><span>{{item.author.nickname}} · <span class="template-library__usage">被使用 {{item.usageCount}} 次</span></span><button type="button" :disabled="using!==null" @click="use(item.id)">{{using===item.id?'准备画纸…':'使用模板 ↗'}}</button></article></div>
  <p v-if="query.data.value?.total===0">架子上暂时没有这类模板，换个关键词试试。</p>
  <nav v-if="(query.data.value?.total??0)>8" aria-label="模板分页"><button :disabled="page===1" @click="page--">上一页</button><span>{{page}}</span><button :disabled="page*8>=(query.data.value?.total??0)" @click="page++">下一页</button></nav>
 </section>
</template>
<style scoped>
.template-library{margin:0 0 32px;padding:24px;background:var(--pr-surface);border:2px solid var(--pr-line-strong)}.template-library header{display:flex;justify-content:space-between;align-items:center;gap:16px}.template-library header p{color:var(--pr-mint);font-size:12px;letter-spacing:.2em}.template-library h2{margin:10px 0;font-size:23px}.template-library header span{font-size:13px;color:var(--pr-muted)}.template-library article>span{font-size:12px;color:var(--pr-muted)}.template-library__usage{white-space:nowrap}.template-library__filters{display:flex;gap:10px;margin:22px 0;flex-wrap:wrap}.template-library input,.template-library select{padding:10px;background:var(--pr-bg-deep);border:1px solid var(--pr-line-strong);color:var(--pr-text);min-width:0}.template-library input{flex:1 1 180px}.template-library__grid{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:16px}.template-library article{min-width:0;padding:12px;border:1px solid var(--pr-line);background:var(--pr-bg-deep);display:flex;flex-direction:column;gap:9px}.template-library__art{display:grid;place-items:center;min-height:140px;background:repeating-conic-gradient(#ffffff06 0 25%,transparent 0 50%) 0/16px 16px;overflow:hidden}.template-library article p{color:var(--pr-mint);font-size:12px}.template-library h3{font-size:15px}.template-library button{border:1px solid var(--pr-line-strong);padding:10px;background:var(--pr-surface);color:var(--pr-text);cursor:pointer}.template-library article button{margin-top:auto}.template-library :focus-visible{outline:2px solid var(--pr-mint);outline-offset:3px}.template-library nav{display:flex;justify-content:center;align-items:center;gap:16px;margin-top:20px}@media(max-width:900px){.template-library__grid{grid-template-columns:repeat(2,minmax(0,1fr))}}@media(max-width:480px){.template-library{padding:14px}.template-library__grid{gap:10px}.template-library__art{min-height:100px}.template-library__count{display:none}}
</style>
