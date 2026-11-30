<script setup lang="ts">
import {computed} from 'vue'
import type {ComponentPart} from '@/scene/core/parts'
import {validateParts} from '@/scene/core/parts'
import type {PixelData} from '@/types/api'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
const props=defineProps<{modelValue:ComponentPart[];pixel:PixelData;readonly?:boolean;interactions?:{type:string;partKey:string|null;anchorDx:number;anchorDy:number}[]}>()
const emit=defineEmits<{'update:modelValue':[ComponentPart[]]}>()
const error=computed(()=>validateParts(props.modelValue))
/* 内部枚举 → 可读中文：角色 / 动画 / 交互点类型 */
const roleOptions=[{value:'STATIC',label:'静态'},{value:'MOVABLE',label:'可移动'},{value:'SLOT',label:'插槽'}]
const animOptions=[{value:'NONE',label:'无'},{value:'OSCILLATE',label:'摆动'},{value:'ROTATE',label:'旋转'},{value:'FRAME',label:'逐帧'},{value:'SWAY',label:'摇摆'},{value:'PARTICLE',label:'粒子'}]
const interactionLabels:Record<string,string>={SEAT:'可坐下',SIT_SWING:'可荡秋千',TOGGLE_LAMP:'可开关灯'}
function interactionLabel(type:string){return interactionLabels[type]??'互动'}
function partLabel(key:string|null){if(!key)return '主体';const index=props.modelValue.findIndex((part)=>part.partKey===key);return index>=0?'部件 '+(index+1):'主体'}
function update(index:number,key:keyof ComponentPart,value:unknown){emit('update:modelValue',props.modelValue.map((p,i)=>i===index?{...p,[key]:value}:p))}
function add(){if(props.modelValue.length>=8)return;let key='part'+props.modelValue.length;while(props.modelValue.some(p=>p.partKey===key))key+='x';emit('update:modelValue',[...props.modelValue,{partKey:key,role:props.modelValue.length?'MOVABLE':'STATIC',offsetX:0,offsetY:0,width:props.pixel.width,height:props.pixel.height,palette:[...props.pixel.palette],data:[...props.pixel.data],z:props.modelValue.length,animType:'NONE'}])}
function number(event:Event){return Number((event.target as HTMLInputElement).value)}
</script>
<template>
 <section class="parts-editor" data-testid="studio-parts">
  <header><h2>部件工作台</h2><span>{{modelValue.length}} / 8</span></header>
  <p>将当前画布收为部件，调整位置与动作。空列表沿用单张像素画。</p>
  <div class="parts-editor__preview" aria-label="部件合成预览">
   <PixelSprite v-if="!modelValue.length" :pixel="pixel" :scale="3" />
   <div v-for="part in modelValue" :key="part.partKey" :style="{position:'absolute',left:48+part.offsetX*3+'px',top:24+part.offsetY*3+'px',zIndex:part.z}"><PixelSprite :pixel="{width:part.width,height:part.height,palette:part.palette,data:part.data}" :scale="3" /></div>
  </div>
  <fieldset v-for="(part,index) in modelValue" :key="part.partKey" :disabled="readonly" class="parts-editor__part">
   <legend :title="part.partKey">部件 {{ index + 1 }}</legend>
   <label>角色<select :value="part.role" @change="update(index,'role',($event.target as HTMLSelectElement).value)"><option v-for="option in roleOptions" :key="option.value" :value="option.value">{{option.label}}</option></select></label>
   <label>X<input aria-label="部件 X 偏移" type="number" min="-64" max="64" :value="part.offsetX" @input="update(index,'offsetX',number($event))" /></label>
   <label>Y<input aria-label="部件 Y 偏移" type="number" min="-64" max="64" :value="part.offsetY" @input="update(index,'offsetY',number($event))" /></label>
   <label>层级<input aria-label="部件层级" type="number" :value="part.z" @input="update(index,'z',number($event))" /></label>
   <label>动画<select aria-label="部件动画" :value="part.animType" @change="update(index,'animType',($event.target as HTMLSelectElement).value)"><option v-for="option in animOptions" :key="option.value" :value="option.value">{{option.label}}</option></select></label>
   <button type="button" @click="emit('update:modelValue',modelValue.filter((_,i)=>i!==index))">移除</button>
  </fieldset>
  <p v-if="error" role="alert">{{error}}</p>
  <button type="button" :disabled="readonly||modelValue.length>=8" data-testid="studio-add-part" @click="add">＋ 将画布加入部件</button>
  <h3>交互点</h3><p v-if="!interactions?.length">暂无配置的交互点</p>
  <p v-for="(point,index) in interactions" :key="index">{{ interactionLabel(point.type) }} · {{ partLabel(point.partKey) }}</p>
 </section>
</template>
<style scoped>
.parts-editor {margin-top:20px;padding-top:16px;border-top:1px solid var(--pr-line);color:var(--pr-text);min-width:0}
header {display:flex;justify-content:space-between;align-items:center}
h2,h3{font:15px var(--pr-font-display);color:var(--pr-lamp)}
p{font-size:13px;line-height:1.6;color:var(--pr-muted)}
.parts-editor__preview {position:relative;height:160px;overflow:hidden;border:1px solid var(--pr-line);background:repeating-conic-gradient(#455743 0% 25%,#374932 0% 50%) 0 / 16px 16px}
.parts-editor__part {display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px;margin:12px 0;border:1px solid var(--pr-line);padding:10px;min-width:0;min-inline-size:0}
.parts-editor__part legend {font-size:13px;color:var(--pr-muted)}
label{display:flex;flex-direction:column;gap:4px;min-width:0;font-size:12px}
input,select,button{min-width:0;color:inherit;background:var(--pr-bg-deep);border:1px solid var(--pr-line);padding:6px;font:13px var(--pr-font-display)}
.parts-editor__part input,.parts-editor__part select{width:100%;box-sizing:border-box}
button{cursor:pointer}
button:disabled{opacity:.5;cursor:default}
input:focus-visible,select:focus-visible,button:focus-visible{outline:2px solid var(--pr-lamp)}
</style>
