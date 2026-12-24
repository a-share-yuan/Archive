<template>
  <div class="archive-stage-rail" role="list" aria-label="档案生命周期阶段">
    <button
      v-for="(stage, index) in stages"
      :key="stage.key || stage.value || index"
      type="button"
      role="listitem"
      class="archive-stage"
      :class="{
        'is-done': index < activeIndex,
        'is-current': index === activeIndex,
        'is-locked': index > activeIndex && locked,
      }"
      :disabled="locked && index > activeIndex"
      @click="emit('select', stage, index)"
    >
      <span class="archive-stage__index">{{ String(index + 1).padStart(2, '0') }}</span>
      <span class="archive-stage__name">{{ stage.label || stage.title || stage.name }}</span>
      <span class="archive-stage__desc">{{ stage.desc || stage.description || '' }}</span>
    </button>
  </div>
</template>

<script setup>
defineProps({
  stages: { type: Array, default: () => [] },
  activeIndex: { type: Number, default: 0 },
  locked: { type: Boolean, default: true },
})

const emit = defineEmits(['select'])
</script>
