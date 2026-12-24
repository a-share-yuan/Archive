<template>
  <article
    class="fascicle-book"
    :class="{ 'is-sealed': fascicle.sealed === 1, 'is-bound': Boolean(fascicle.coverPrintedAt), 'is-sealing': sealing }"
    :aria-label="`${fascicle.fascicleNo}，${statusLabel}`"
  >
    <span class="fascicle-book__binding" aria-hidden="true" />
    <div class="fascicle-book__pages" aria-hidden="true"><i /><i /><i /></div>
    <div class="fascicle-book__cover">
      <span class="fascicle-book__sequence">分册 {{ String(fascicle.seqNo || 1).padStart(2, '0') }}</span>
      <strong>{{ fascicle.fascicleNo }}</strong>
      <span class="fascicle-book__type">{{ fascicle.fascicleType === 'INVOICE' ? '发票分册' : '档案分册' }}</span>
      <span class="fascicle-book__page-label">页码 {{ fascicle.pageFrom || 1 }}–{{ fascicle.pageTo || fascicle.pageFrom || 1 }}</span>
      <div class="fascicle-book__meta"><span>{{ fascicle.itemCount || 0 }} 件</span><span>{{ fascicle.totalPages || 1 }} 页</span></div>
    </div>
    <div class="fascicle-book__status" :class="{ 'is-locked': fascicle.sealed === 1 }">
      <el-icon><Lock v-if="fascicle.sealed === 1" /><Unlock v-else /></el-icon>
      <span>{{ statusLabel }}</span>
    </div>
    <div v-if="sealing" class="fascicle-book__motion" role="status"><span />正在装订封册</div>
  </article>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  fascicle: { type: Object, required: true },
  sealing: { type: Boolean, default: false },
})

const statusLabel = computed(() => {
  if (props.fascicle.sealed === 1) return '已装订封册'
  if (props.fascicle.coverPrintedAt) return '封面已打印 · 待封册'
  return '封面未打印 · 未锁定'
})
</script>

<style scoped>
.fascicle-book { position: relative; width: 158px; min-height: 218px; padding: 0 10px 0 15px; perspective: 700px; }
.fascicle-book__binding { position: absolute; z-index: 3; top: 5px; bottom: 8px; left: 7px; width: 8px; border: 1px solid rgba(23, 52, 59, .25); border-radius: 3px; background: repeating-linear-gradient(to bottom, #405f5c 0 2px, #2f4a48 2px 5px); box-shadow: 2px 3px 5px rgba(29, 55, 58, .18); }
.fascicle-book__pages { position: absolute; z-index: 1; top: 6px; right: 5px; bottom: 11px; left: 15px; border: 1px solid var(--archive-paper-edge); border-radius: 2px 6px 6px 2px; background: repeating-linear-gradient(to bottom, #fffdf7 0 2px, #e9e1d1 2px 3px); transform: rotate(1.5deg); box-shadow: 4px 6px 12px rgba(29, 55, 58, .14); }
.fascicle-book__pages i { position: absolute; right: 5px; left: 5px; height: 1px; background: rgba(23, 52, 59, .12); }
.fascicle-book__pages i:nth-child(1) { top: 33%; }
.fascicle-book__pages i:nth-child(2) { top: 51%; }
.fascicle-book__pages i:nth-child(3) { top: 69%; }
.fascicle-book__cover { position: relative; z-index: 2; display: flex; flex-direction: column; min-height: 188px; padding: 20px 13px 13px 20px; overflow: hidden; border: 1px solid var(--archive-paper-edge); border-radius: 2px 6px 6px 2px; background: linear-gradient(135deg, #fffef9, #eee5d3); color: var(--archive-ink); box-shadow: 3px 4px 9px rgba(29, 55, 58, .11); transition: transform .25s ease; }
.fascicle-book__cover::after { position: absolute; right: -25px; bottom: -25px; width: 78px; height: 78px; border: 1px solid rgba(15, 107, 102, .12); border-radius: 50%; content: ''; }
.fascicle-book:hover .fascicle-book__cover { transform: rotate(-1deg) translateY(-3px); }
.fascicle-book__sequence { color: var(--archive-muted); font-size: 9px; letter-spacing: .08em; }
.fascicle-book__cover > strong { margin-top: 8px; overflow-wrap: anywhere; color: var(--archive-teal); font-size: 11px; line-height: 1.45; }
.fascicle-book__type { margin-top: 12px; font-size: 15px; font-weight: 700; }
.fascicle-book__page-label { align-self: flex-start; margin-top: 8px; padding: 3px 6px; border: 1px solid rgba(23, 52, 59, .16); background: rgba(255, 255, 255, .5); font-size: 9px; }
.fascicle-book__meta { display: flex; gap: 8px; margin-top: auto; color: var(--archive-muted); font-size: 10px; }
.fascicle-book__status { position: relative; z-index: 4; display: flex; gap: 4px; align-items: center; margin: 8px 0 0 17px; color: var(--archive-muted); font-size: 9px; }
.fascicle-book__status.is-locked { color: var(--archive-success); font-weight: 650; }
.fascicle-book.is-sealed .fascicle-book__binding { background: repeating-linear-gradient(to bottom, #745044 0 2px, #54392f 2px 5px); }
.fascicle-book.is-sealed .fascicle-book__cover::before { position: absolute; top: 44%; right: 18px; width: 40px; height: 40px; border: 2px double rgba(183, 70, 62, .45); border-radius: 50%; color: rgba(183, 70, 62, .55); content: '封'; font-size: 18px; font-weight: 700; line-height: 36px; text-align: center; transform: rotate(-13deg); }
.fascicle-book.is-sealing .fascicle-book__pages { animation: fascicle-gather .55s ease-in-out both; }
.fascicle-book.is-sealing .fascicle-book__cover { animation: fascicle-close .55s ease-in-out both; }
.fascicle-book.is-sealing .fascicle-book__binding::after { position: absolute; top: 0; right: 1px; left: 1px; height: 18px; background: #c8a46b; box-shadow: 0 0 6px rgba(200, 164, 107, .6); content: ''; animation: fascicle-thread .55s ease-in-out both; }
.fascicle-book.is-sealing.is-sealed .fascicle-book__cover::before { animation: fascicle-stamp .4s .3s ease-out both; }
.fascicle-book__motion { position: absolute; z-index: 5; right: 8px; bottom: -7px; left: 15px; display: flex; gap: 6px; align-items: center; justify-content: center; padding: 7px; border-radius: 6px; background: rgba(15, 107, 102, .93); color: #fff; font-size: 9px; box-shadow: 0 5px 13px rgba(15, 107, 102, .22); }
.fascicle-book__motion span { width: 11px; height: 11px; border: 2px solid rgba(255, 255, 255, .35); border-top-color: #fff; border-radius: 50%; animation: fascicle-spin .7s linear infinite; }
html.dark .fascicle-book__cover { border-color: #9a8c72; background: linear-gradient(135deg, #e5dcc8, #cbbda3); color: #253d40; }
html.dark .fascicle-book__page-label { border-color: rgba(23, 52, 59, .28); background: rgba(255, 255, 255, .38); }
@media (max-width: 600px) {
  .fascicle-book { width: 145px; }
}
@media (prefers-reduced-motion: reduce) {
  .fascicle-book__cover { transition: none; }
  .fascicle-book:hover .fascicle-book__cover { transform: none; }
  .fascicle-book__pages, .fascicle-book__cover, .fascicle-book__binding::after, .fascicle-book__cover::before, .fascicle-book__motion span { animation: none !important; }
}
@keyframes fascicle-spin { to { transform: rotate(360deg); } }
@keyframes fascicle-gather { 0%, 100% { transform: rotate(1.5deg) translateX(0); } 50% { transform: rotate(0) translateX(-5px); } }
@keyframes fascicle-close { 0%, 100% { transform: perspective(700px) rotateY(0); } 50% { transform: perspective(700px) rotateY(-24deg) translateX(-3px); } }
@keyframes fascicle-thread { from { top: 0; opacity: .2; } to { top: calc(100% - 18px); opacity: 1; } }
@keyframes fascicle-stamp { from { opacity: 0; transform: rotate(-13deg) scale(1.65); } to { opacity: 1; transform: rotate(-13deg) scale(1); } }
</style>
