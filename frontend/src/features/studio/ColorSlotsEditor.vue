<script setup lang="ts">
import { computed, ref } from 'vue'
import type { PixelData } from '@/types/api'
import { applyColorSlots,colorContrast,type ColorSlot,type ColorSlots } from './colorSlots'
import PixelPreview from '@/components/pixel/PixelPreview.vue'
import PixelTooltip from '@/components/ui/PixelTooltip.vue'
const props=defineProps<{pixel:PixelData;readonly?:boolean}>()
const definition=defineModel<ColorSlots|null>({default:null})
const advanced=ref(false)
const preview=computed(()=>applyColorSlots(props.pixel,definition.value))
const swatches=['#6689C8','#3F5EA6','#8FC3E6','#A9D8D2','#9DBF7D','#8A5A3B','#B97A4B','#D9A76C','#F8F5EE','#F2C14E','#C77D8D','#31406F']
const lowContrast=computed(()=>{const colors=preview.value.palette.filter((_,i)=>i>0);return colors.length>1&&colors.every(c=>colorContrast(c,colors[0]!)<1.5)})
function choose(key:string,value:string){if(definition.value)definition.value={...definition.value,values:{...definition.value.values,[key]:value}}}
function defaults(){if(definition.value)definition.value={...definition.value,values:{}}}
/** 每个色槽的可选色：默认色排第一，其后是通用色板（去重），与原有按钮顺序一致 */
function slotColors(slot:ColorSlot):string[]{return [slot.defaultColor,...swatches.filter(c=>c!==slot.defaultColor)]}
/** 色块提示：颜色槽序号 + 当前色值 + 操作；简短、不暴露内部实现细节 */
function slotTooltip(slotIndex:number,slot:ColorSlot,color:string):string{
 return `颜色槽 ${slotIndex+1} · ${slot.label}\n当前 ${color.toUpperCase()} · 点击选中`
}
</script>
<template>
 <section v-if="definition?.slots.length" class="color-slots" aria-label="色槽上色">
  <header><span>COLOR STUDY · 配色手帐</span><h2>给日常换一组颜色</h2><p>原稿会被保留，随时可以恢复。</p></header>
  <div class="color-slots__preview"><PixelPreview :pixel="preview" :scale="4" label="实时配色预览" /></div>
  <fieldset v-for="(slot, slotIndex) in definition.slots" :key="slot.key" :disabled="readonly">
   <legend>{{slot.label}}</legend>
   <div class="color-slots__swatches">
    <PixelTooltip v-for="color in slotColors(slot)" :key="color" :text="slotTooltip(slotIndex, slot, color)">
     <button type="button" :aria-label="slot.label+' '+color" :aria-pressed="(definition.values?.[slot.key]??slot.defaultColor).toUpperCase()===color.toUpperCase()" :style="{backgroundColor:color}" @click="choose(slot.key,color)" />
    </PixelTooltip>
   </div>
   <label v-if="advanced">自定义颜色<input type="color" :aria-label="slot.label+'自定义颜色'" :value="definition.values?.[slot.key]??slot.defaultColor" @input="choose(slot.key,($event.target as HTMLInputElement).value)" /></label>
  </fieldset>
  <p v-if="lowContrast" role="status" class="color-slots__warning">这组颜色比较接近，可以为主体和点缀选择更鲜明的明暗。</p>
  <footer><label><input v-model="advanced" type="checkbox" />高级选色</label><button type="button" :disabled="readonly" @click="defaults">恢复原稿配色</button></footer>
 </section>
</template>
<style scoped>
.color-slots{padding:20px;border:2px solid var(--pr-line-strong);background:var(--pr-bg-deep);display:grid;gap:18px;min-width:0}.color-slots header span{font-size:12px;letter-spacing:.15em;color:var(--pr-mint)}.color-slots h2{font-size:17px;margin:8px 0}.color-slots p{font-size:13px;color:var(--pr-muted);line-height:1.7}.color-slots__preview{display:flex;justify-content:center;background:repeating-conic-gradient(#ffffff08 0 25%,transparent 0 50%) 0 / 16px 16px;padding:16px;border:1px solid var(--pr-line)}.color-slots fieldset{border:0;min-width:0;padding:0}.color-slots legend{font-size:13px;margin-bottom:8px;color:var(--pr-text)}.color-slots__swatches{display:flex;gap:7px;flex-wrap:wrap}.color-slots__swatches button{width:25px;height:25px;cursor:pointer;border:2px solid #ffffff40}.color-slots__swatches button[aria-pressed=true]{outline:2px solid var(--pr-text);outline-offset:2px}.color-slots :focus-visible{outline:2px solid var(--pr-mint);outline-offset:3px}.color-slots footer{display:flex;justify-content:space-between;gap:12px;flex-wrap:wrap;font-size:13px;align-items:center}.color-slots footer label,.color-slots fieldset label{display:flex;align-items:center;gap:7px;font-size:13px}.color-slots footer button{border:0;background:transparent;color:var(--pr-mint);cursor:pointer;padding:8px 0}.color-slots p.color-slots__warning{color:var(--pr-lamp)}
</style>
