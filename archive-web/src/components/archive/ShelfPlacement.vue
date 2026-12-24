<template>
  <section class="shelf-placement" :class="[`is-${phase}`, { 'is-compact': !showSource }]" aria-label="档案盒入柜空间预览">
    <div v-if="showSource" class="placement-source">
      <span class="placement-source__label">待入柜案卷</span>
      <div class="placement-source__objects">
        <ArchiveVolume
          :title="volume?.title"
          :archive-no="volume?.archiveNo"
          :archive-type="volume?.archiveType"
          :archive-year="volume?.archiveYear"
          :carrier-type="volume?.carrierType"
          :interactive="false"
        />
        <ArchiveBox v-if="targetBox && ['idle', 'boxing'].includes(phase)" :box="targetBox" />
      </div>
      <span class="placement-source__status">{{ phase === 'boxing' ? '案卷正在装入档案盒' : '选择盒位后开始入柜' }}</span>
    </div>
    <div v-if="showSource" class="placement-route" aria-hidden="true"><i /><i /><span>入柜</span></div>
    <div class="placement-rack">
      <header>
        <div>
          <small>{{ shelf?.areaName || '档案库房' }}</small>
          <strong>{{ shelf?.shelfCode || '待分配库位' }}</strong>
          <small>排 {{ shelf?.rowNo ?? '—' }} / 列 {{ shelf?.colNo ?? '—' }} / 层 {{ shelf?.layerNo ?? '—' }}</small>
        </div>
        <span>{{ shelf?.usedCount || 0 }} / {{ shelf?.capacity || slots.length }} 盒</span>
      </header>
      <div class="placement-rack__frame">
        <div class="placement-rack__slots">
          <div
            v-for="(slot, index) in slots"
            :key="index"
            class="placement-slot"
            :class="{ 'is-target': slot.target, 'is-filled': slot.box && !slot.target, 'is-away': slot.target && phase === 'borrowed' }"
          >
            <ArchiveBox
              v-if="slot.target && targetBox && ['placing', 'shelved', 'leaving', 'returning'].includes(phase)"
              :box="targetBox"
              :state="phase === 'leaving' ? 'leaving' : phase === 'returning' ? 'returning' : showSource ? 'placing' : 'idle'"
            />
            <template v-else-if="slot.target && phase === 'borrowed'"><span>目标盒已离架</span><small>盒号 {{ targetBox?.boxNo || '待编号' }}</small></template>
            <template v-else-if="slot.target"><span>目标盒</span><small>盒号 {{ targetBox?.boxNo || '待编号' }}</small></template>
            <template v-else-if="slot.box"><small>{{ slot.box.boxNo }}</small><span>{{ slot.box.volumeCount || 0 }} 卷</span></template>
            <template v-else><span>空位</span><small>{{ String(index + 1).padStart(2, '0') }}</small></template>
          </div>
        </div>
        <div class="placement-rack__base" />
      </div>
      <footer>{{ ({
        shelved: '档案盒已落位，完整位置已登记',
        leaving: '档案盒正在离架，交接单同步生成',
        borrowed: '档案盒已离架，归还后回原盒位',
        returning: '档案盒正在回原盒位并核验状况',
      })[phase] || '高亮位置为目标档案盒空位' }}</footer>
    </div>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import ArchiveBox from './ArchiveBox.vue'
import ArchiveVolume from './ArchiveVolume.vue'

const props = defineProps({
  shelf: { type: Object, default: null },
  boxes: { type: Array, default: () => [] },
  targetBoxId: { type: [String, Number], default: null },
  volume: { type: Object, default: null },
  phase: { type: String, default: 'idle' },
  showSource: { type: Boolean, default: true },
})

const targetBox = computed(() => props.boxes.find(box => sameId(box.id, props.targetBoxId)) || null)
const slots = computed(() => {
  const shelfId = props.shelf?.id
  const shelfCode = props.shelf?.shelfCode
  const occupied = !shelfId && !shelfCode ? [] : props.boxes
    .filter(box => shelfId ? String(box.shelfId) === String(shelfId) : box.shelfCode === shelfCode)
    .slice()
    .sort((a, b) => a.id - b.id)
  if (targetBox.value && !occupied.some(box => sameId(box.id, targetBox.value.id))) occupied.push(targetBox.value)
  const capacity = Math.min(8, Math.max(1, Number(props.shelf?.capacity) || occupied.length || 1, occupied.length))
  return Array.from({ length: capacity }, (_, index) => ({
    box: occupied[index] || null,
    target: sameId(occupied[index]?.id, props.targetBoxId),
  }))
})

function sameId(left, right) {
  return left != null && right != null && String(left) === String(right)
}
</script>

<style scoped>
.shelf-placement { display: grid; grid-template-columns: minmax(150px, .9fr) 42px minmax(240px, 1.3fr); gap: 10px; align-items: center; padding: 18px; border: 1px solid rgba(23, 52, 59, .1); border-radius: 15px; background: linear-gradient(135deg, rgba(181, 139, 67, .08), rgba(15, 107, 102, .035)); }
.shelf-placement.is-compact { grid-template-columns: minmax(0, 1fr); }
.placement-source { display: flex; flex-direction: column; gap: 10px; align-items: center; min-width: 0; padding: 12px 8px; border: 1px dashed rgba(23, 52, 59, .17); border-radius: 11px; }
.placement-source__label { color: var(--archive-muted); font-size: 10px; }
.placement-source__objects { position: relative; width: 150px; height: 122px; }
.placement-source__objects :deep(.archive-volume) { position: absolute; top: 0; left: 0; transform: scale(.56); transform-origin: top left; transition: transform .5s ease, opacity .5s ease; }
.placement-source__objects :deep(.archive-box) { position: absolute; right: 0; bottom: 0; }
.is-boxing .placement-source__objects :deep(.archive-volume) { animation: volume-into-box .52s ease-in both; }
.placement-source__status { min-height: 28px; color: var(--archive-muted); font-size: 9px; line-height: 1.5; text-align: center; }
.placement-route { display: flex; gap: 4px; align-items: center; justify-content: center; color: var(--archive-teal); }
.placement-route i { width: 9px; height: 9px; border-top: 2px solid currentColor; border-right: 2px solid currentColor; transform: rotate(45deg); }
.placement-route i:nth-child(2) { opacity: .45; }
.placement-route span { position: absolute; margin-top: 26px; font-size: 8px; }
.is-placing .placement-route i, .is-shelved .placement-route i { animation: route-flow .55s ease-in-out infinite alternate; }
.placement-rack { min-width: 0; padding: 12px; border: 1px solid #61756f; border-radius: 8px; background: linear-gradient(135deg, #49625d, #314a46); box-shadow: 0 9px 18px rgba(29, 55, 58, .17); }
.placement-rack header { display: flex; gap: 8px; align-items: center; justify-content: space-between; margin-bottom: 10px; color: #e8f0ec; }
.placement-rack header > div { display: flex; flex-direction: column; gap: 3px; }
.placement-rack header small { color: #b8cbc4; font-size: 8px; }
.placement-rack header strong { font-family: Arial, sans-serif; font-size: 12px; letter-spacing: .05em; }
.placement-rack header > span { padding: 4px 7px; border: 1px solid rgba(255, 255, 255, .15); border-radius: 99px; background: rgba(255, 255, 255, .07); font-size: 9px; }
.placement-rack__frame { position: relative; padding: 9px 9px 13px; border: 1px solid #263e39; background: #263e39; }
.placement-rack__slots { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 6px; }
.placement-slot { position: relative; display: flex; flex-direction: column; gap: 3px; align-items: center; justify-content: center; min-width: 0; height: 68px; overflow: hidden; border: 1px solid rgba(255, 255, 255, .1); background: rgba(10, 28, 26, .35); color: #91aaa2; }
.placement-slot small { max-width: 100%; overflow: hidden; font-size: 7px; text-overflow: ellipsis; white-space: nowrap; }
.placement-slot span { font-size: 8px; }
.placement-slot.is-filled { border-color: #9b825e; background: linear-gradient(135deg, #c9b28c, #a98d64); color: #4d3e2b; }
.placement-slot.is-target { border: 2px dashed #d7b06d; background: rgba(215, 176, 109, .1); color: #e7c990; }
.placement-slot.is-away { border-color: rgba(226, 139, 130, .72); background: rgba(226, 139, 130, .08); color: #e8aaa2; }
.placement-slot.is-target :deep(.archive-box) { position: absolute; top: 50%; left: 50%; width: 118px; height: 82px; transform: translate(-50%, -50%) rotate(-1deg) scale(.72); }
.placement-slot.is-target :deep(.archive-box.is-placing) { animation: slot-box-place .62s cubic-bezier(.2, .75, .25, 1) both; }
.placement-slot.is-target :deep(.archive-box__label) { margin-top: 20px; padding: 4px; }
.placement-slot.is-target :deep(.archive-box__label small) { display: none; }
.placement-slot.is-target :deep(.archive-box__label strong) { font-size: 8px; }
.placement-slot.is-target :deep(.archive-box__label span) { font-size: 7px; }
.placement-slot.is-target :deep(.archive-box__meta) { display: none; }
.placement-rack__base { position: absolute; right: -5px; bottom: -5px; left: -5px; height: 9px; border-radius: 2px; background: #213832; box-shadow: 0 3px 5px rgba(0, 0, 0, .2); }
.placement-rack footer { margin-top: 9px; color: #b8cbc4; font-size: 8px; text-align: center; }
@keyframes volume-into-box { from { opacity: 1; transform: scale(.56) translate(0, 0); } to { opacity: 0; transform: scale(.25) translate(105px, 55px); } }
@keyframes route-flow { from { opacity: .25; transform: translateX(-3px) rotate(45deg); } to { opacity: 1; transform: translateX(3px) rotate(45deg); } }
@keyframes slot-box-place { from { opacity: .2; transform: translate(-150%, -35%) rotate(-5deg) scale(.8); } to { opacity: 1; transform: translate(-50%, -50%) rotate(-1deg) scale(.72); } }
.is-leaving .placement-slot.is-target :deep(.archive-box.is-leaving) { animation: slot-box-leave .62s cubic-bezier(.55, .05, .35, 1) both; }
.is-returning .placement-slot.is-target :deep(.archive-box.is-returning) { animation: slot-box-return .62s cubic-bezier(.2, .75, .25, 1) both; }
@keyframes slot-box-leave { from { opacity: 1; transform: translate(-50%, -50%) rotate(-1deg) scale(.72); } to { opacity: 0; transform: translate(-210%, -75%) rotate(-8deg) scale(.58); } }
@keyframes slot-box-return { from { opacity: .15; transform: translate(-210%, -75%) rotate(-8deg) scale(.58); } to { opacity: 1; transform: translate(-50%, -50%) rotate(-1deg) scale(.72); } }
@media (max-width: 680px) {
  .shelf-placement { grid-template-columns: 1fr; padding: 12px; }
  .placement-source { flex-direction: row; flex-wrap: wrap; justify-content: space-between; }
  .placement-source__objects { width: 145px; height: 112px; }
  .placement-route { display: none; }
}
@media (max-width: 420px) {
  .placement-rack { padding: 9px; }
  .placement-rack__slots { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}
@media (prefers-reduced-motion: reduce) {
  .shelf-placement *, .shelf-placement *::before, .shelf-placement *::after { animation: none !important; transition: none !important; }
}
</style>
