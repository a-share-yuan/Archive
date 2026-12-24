<template>
  <article
    class="archive-box"
    :class="{
      'is-sealed': box.status === 'SEALED',
      'is-destroyed': box.status === 'DESTROYED',
      'is-placing': state === 'placing',
      'is-leaving': state === 'leaving',
      'is-returning': state === 'returning',
    }"
    :aria-label="boxAriaLabel"
  >
    <span class="archive-box__handle" aria-hidden="true" />
    <div class="archive-box__lid" aria-hidden="true" />
    <div class="archive-box__label">
      <strong>{{ box.boxNo || '待编号档案盒' }}</strong>
      <span>{{ boxLocationText || '库位待分配' }}</span>
      <small>{{ box.archiveYear || '—' }} 年度 · {{ box.archiveType || '档案' }}</small>
    </div>
    <div class="archive-box__meta">
      <span>{{ box.volumeCount || 0 }} 卷</span>
      <span>{{ box.status === 'DESTROYED' ? '已销毁' : box.status === 'SEALED' ? '已封盒' : '在用' }}</span>
    </div>
  </article>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  box: { type: Object, required: true },
  state: { type: String, default: 'idle' },
})

const hasValue = value => value != null && value !== ''
const boxLocationText = computed(() => [
  hasValue(props.box.areaName) ? `库房 ${props.box.areaName}` : '',
  hasValue(props.box.shelfCode) ? `货架号 ${props.box.shelfCode}` : '',
  hasValue(props.box.rowNo) ? `排 ${props.box.rowNo}` : '',
  hasValue(props.box.colNo) ? `列 ${props.box.colNo}` : '',
  hasValue(props.box.layerNo) ? `层 ${props.box.layerNo}` : '',
].filter(Boolean).join(' / '))
const boxAriaLabel = computed(() => [
  `盒号 ${props.box.boxNo || '待编号'}`,
  boxLocationText.value || '库位待分配',
].join('，'))
</script>

<style scoped>
.archive-box { position: relative; width: 150px; height: 104px; overflow: hidden; border: 1px solid #927954; border-radius: 4px 7px 7px 4px; background: linear-gradient(135deg, #dbc6a3, #bda275); color: #493b29; box-shadow: 5px 7px 13px rgba(29, 55, 58, .18); transform: rotate(-1deg); }
.archive-box__handle { position: absolute; z-index: 3; top: 0; bottom: 0; left: 27px; width: 8px; border-right: 1px solid rgba(73, 59, 41, .18); border-left: 1px solid rgba(255, 255, 255, .2); background: rgba(73, 59, 41, .12); }
.archive-box__handle::after { position: absolute; top: 38px; left: 1px; width: 4px; height: 25px; border: 1px solid rgba(73, 59, 41, .4); border-radius: 3px; background: #d8c39f; content: ''; }
.archive-box__lid { position: absolute; z-index: 2; top: 0; right: 0; left: 34px; height: 17px; border-bottom: 1px solid rgba(73, 59, 41, .22); background: linear-gradient(#e6d5b7, #cdb58e); transform-origin: left bottom; transition: transform .3s ease; }
.archive-box__label { position: relative; z-index: 1; display: flex; flex-direction: column; gap: 5px; margin: 25px 10px 0 43px; padding: 8px; border: 1px solid rgba(73, 59, 41, .2); background: rgba(255, 253, 247, .76); }
.archive-box__label small { color: #77664d; font-size: 8px; }
.archive-box__label strong { overflow-wrap: anywhere; font-size: 11px; line-height: 1.35; }
.archive-box__label span { overflow: hidden; color: #6f5c42; font-family: Arial, sans-serif; font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.archive-box__meta { position: absolute; right: 9px; bottom: 6px; left: 43px; display: flex; justify-content: space-between; color: #655239; font-size: 8px; }
.archive-box.is-sealed::after { position: absolute; z-index: 4; top: 38px; right: 13px; display: grid; place-items: center; width: 31px; height: 31px; border: 2px double rgba(145, 59, 48, .55); border-radius: 50%; color: rgba(145, 59, 48, .68); content: '封'; font-size: 14px; font-weight: 700; transform: rotate(-12deg); }
.archive-box.is-destroyed { opacity: .58; filter: grayscale(.9); }
.archive-box.is-destroyed::after { position: absolute; z-index: 4; inset: 0; display: grid; place-items: center; background: rgba(61, 48, 43, .28); color: #753e35; content: '已销毁'; font-size: 13px; font-weight: 800; letter-spacing: .12em; }
.archive-box.is-placing { animation: archive-box-place .62s cubic-bezier(.2, .75, .25, 1) both; }
.archive-box.is-placing .archive-box__lid { transform: rotate(-9deg); }
.archive-box.is-leaving { animation: archive-box-leave .62s cubic-bezier(.55, .05, .35, 1) both; }
.archive-box.is-returning { animation: archive-box-return .62s cubic-bezier(.2, .75, .25, 1) both; }
@keyframes archive-box-place { from { opacity: .2; transform: translate(-95px, 18px) rotate(-5deg) scale(.88); } to { opacity: 1; transform: translate(0, 0) rotate(-1deg) scale(1); } }
@keyframes archive-box-leave { from { opacity: 1; transform: translate(0, 0) rotate(-1deg) scale(1); } to { opacity: 0; transform: translate(-165%, -38%) rotate(-8deg) scale(.78); } }
@keyframes archive-box-return { from { opacity: .15; transform: translate(-165%, -38%) rotate(-8deg) scale(.78); } to { opacity: 1; transform: translate(0, 0) rotate(-1deg) scale(1); } }
@media (max-width: 420px) {
  .archive-box { width: 132px; height: 96px; }
  .archive-box__label { margin-left: 39px; padding: 6px; }
  .archive-box__meta { left: 39px; }
}
@media (prefers-reduced-motion: reduce) {
  .archive-box, .archive-box.is-placing, .archive-box.is-leaving, .archive-box.is-returning, .archive-box__lid { animation: none; transition: none; }
}
</style>
