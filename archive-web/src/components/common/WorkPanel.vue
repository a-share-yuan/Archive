<template>
  <el-drawer
    :model-value="modelValue"
    :title="title"
    :size="size"
    direction="rtl"
    class="archive-work-panel"
    :with-header="true"
    @update:model-value="(value) => emit('update:modelValue', value)"
  >
    <div class="work-panel-body">
      <slot />
    </div>
    <template v-if="$slots.footer" #footer>
      <div class="work-panel-footer">
        <slot name="footer" />
      </div>
    </template>
  </el-drawer>
</template>

<script setup>
defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '业务工作面板' },
  size: { type: [String, Number], default: '460px' },
})

const emit = defineEmits(['update:modelValue'])
</script>

<style scoped>
.work-panel-body {
  min-height: calc(100vh - 150px);
}

.work-panel-footer {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 14px;
  border-top: 1px solid rgba(23, 52, 59, .08);
}
</style>
