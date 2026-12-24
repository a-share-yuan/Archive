<template>
  <component
    :is="interactive ? 'button' : 'div'"
    :type="interactive ? 'button' : undefined"
    class="archive-volume"
    :class="{ 'is-static': !interactive }"
    :aria-label="interactive ? `打开案卷 ${title || archiveNo || '未命名案卷'}` : undefined"
    @click="interactive && emit('click')"
  >
    <span class="archive-volume__pages" />
    <span class="archive-volume__cover">
      <span class="archive-volume__band" />
      <span class="archive-volume__content">
        <span class="archive-volume__kicker">{{ carrierLabel }}</span>
        <strong>{{ title || archiveNo || '未命名案卷' }}</strong>
        <span class="archive-volume__no">{{ archiveNo || '待生成档案号' }}</span>
        <span class="archive-volume__meta">{{ archiveYear || '—' }} · {{ archiveType || '档案' }}</span>
      </span>
      <span v-if="status === 'ARCHIVED'" class="archive-volume__seal">已归档</span>
      <span v-else-if="status === 'ARCHIVING'" class="archive-volume__seal is-processing">归档中</span>
    </span>
  </component>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  title: { type: String, default: '' },
  archiveNo: { type: String, default: '' },
  archiveType: { type: String, default: '' },
  archiveYear: { type: [String, Number], default: '' },
  status: { type: String, default: '' },
  // 载体类型：PAPER 纸质 / ELECTRONIC 电子；未传时用中性抬头，不把纸质卷标成电子档案
  carrierType: { type: String, default: '' },
  interactive: { type: Boolean, default: true },
})

const carrierLabel = computed(() => {
  const carrier = String(props.carrierType || '').toUpperCase()
  if (carrier === 'PAPER') return '纸质会计档案'
  if (carrier === 'ELECTRONIC') return '电子会计档案'
  return '会计档案'
})

const emit = defineEmits(['click'])
</script>

<style scoped>
.archive-volume {
  position: relative;
  width: 176px;
  height: 224px;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
  filter: drop-shadow(0 16px 18px rgba(29, 55, 58, .18));
  transform: rotate(-1.5deg);
  transition: transform .22s ease, filter .22s ease;
}

.archive-volume.is-static { cursor: default; }
.archive-volume:not(.is-static):hover,
.archive-volume:focus-visible {
  transform: translateY(-7px) rotate(0);
  filter: drop-shadow(0 22px 24px rgba(29, 55, 58, .22));
  outline: none;
}

.archive-volume__pages {
  position: absolute;
  inset: 7px -7px -7px 7px;
  border: 1px solid #d8cbb4;
  border-radius: 4px 8px 8px 4px;
  background: repeating-linear-gradient(to bottom, #f4efe4 0 3px, #e6dccb 3px 4px);
}

.archive-volume__cover {
  position: absolute;
  z-index: 1;
  inset: 0;
  overflow: hidden;
  border: 1px solid #d8cbb4;
  border-radius: 4px 8px 8px 4px;
  background: linear-gradient(135deg, #fffdf7, #f0e8d9);
  text-align: left;
}

.archive-volume__band {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: 19px;
  background: linear-gradient(90deg, #0e5754, #1c7770);
  box-shadow: inset -3px 0 0 rgba(255, 255, 255, .13);
}

.archive-volume__content {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 24px 18px 18px 31px;
}

.archive-volume__kicker {
  color: #6e8580;
  font-size: 9px;
  letter-spacing: .18em;
}

.archive-volume__content strong {
  display: -webkit-box;
  overflow: hidden;
  margin-top: 14px;
  color: #17343b;
  font-size: 17px;
  line-height: 1.45;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.archive-volume__no {
  margin-top: auto;
  color: #0f6b66;
  font-size: 12px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.archive-volume__meta {
  margin-top: 7px;
  color: #738488;
  font-size: 10px;
}

.archive-volume__seal {
  position: absolute;
  right: 12px;
  bottom: 14px;
  padding: 3px 7px;
  border: 1px solid rgba(47, 125, 102, .35);
  border-radius: 999px;
  color: #2f7d66;
  background: rgba(47, 125, 102, .07);
  font-size: 9px;
  font-weight: 700;
}

.archive-volume__seal.is-processing {
  color: #b7792b;
  border-color: rgba(183, 121, 43, .35);
  background: rgba(183, 121, 43, .07);
}
</style>
