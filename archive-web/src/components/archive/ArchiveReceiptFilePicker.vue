<template>
  <div class="archive-receipt-file-picker">
    <el-select
      :key="selectedFileLabel"
      :id="id"
      v-model="selectedId"
      filterable
      remote
      clearable
      reserve-keyword
      :disabled="disabled || !destroyId"
      :loading="loading"
      :remote-method="remoteSearch"
      placeholder="按回执文件名搜索"
      style="width:100%"
      @visible-change="onVisibleChange"
    >
      <el-option
        v-for="file in options"
        :key="String(file.fileId)"
        :value="String(file.fileId)"
        :label="fileName(file)"
      >
        <div class="archive-receipt-file-picker__option">
          <strong>{{ fileName(file) }}</strong>
          <small>{{ file.archiveNo || '档案号待同步' }} · 第 {{ file.seqNo || '—' }} 件</small>
        </div>
      </el-option>
    </el-select>
    <div class="archive-receipt-file-picker__hint">仅显示当前销毁申请关联案卷内的文件。</div>
    <div v-if="loaded && !loading && !errorMessage && !options.length && destroyId" class="archive-receipt-file-picker__empty" role="status">
      当前申请关联案卷无可选文件，请先为本卷补传回执附件后再登记。
    </div>
    <div v-if="errorMessage" class="archive-receipt-file-picker__error" role="alert">
      文件清单读取失败：{{ errorMessage }} <el-button link type="primary" @click="loadFiles(searchText)">重试</el-button>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { lifecycleApi } from '@/api/lifecycle'

const props = defineProps({
  modelValue: { type: [Number, String, null], default: null },
  destroyId: { type: [Number, String, null], default: null },
  disabled: { type: Boolean, default: false },
  id: { type: String, default: '' },
})
const emit = defineEmits(['update:modelValue'])

const knownFiles = reactive(new Map())
const remoteFiles = ref([])
const loading = ref(false)
const loaded = ref(false)
const errorMessage = ref('')
const searchText = ref('')
let searchTimer = null
let requestSeq = 0
let selectionSeq = 0

function fileName(file) {
  return file.fileName?.trim() || '未命名附件'
}

const selectedId = computed({
  get: () => props.modelValue == null || props.modelValue === '' ? null : String(props.modelValue),
  set: (value) => emit('update:modelValue', value == null || value === '' ? null : Number(value)),
})

const selectedFileLabel = computed(() => {
  if (props.modelValue == null || props.modelValue === '') return ''
  const file = knownFiles.get(String(props.modelValue))
  return file ? fileName(file) : '回执文件待同步'
})

const options = computed(() => {
  const selected = props.modelValue == null || props.modelValue === ''
    ? null
    : knownFiles.get(String(props.modelValue))
      || { fileId: props.modelValue, fileName: selectedFileLabel.value }
  const merged = new Map()
  for (const file of [...remoteFiles.value, ...(selected ? [selected] : [])]) {
    if (file?.fileId != null) merged.set(String(file.fileId), file)
  }
  return [...merged.values()]
})

watch([() => props.destroyId, () => props.modelValue], ([destroyId, fileId], [oldDestroyId]) => {
  if (destroyId !== oldDestroyId) {
    requestSeq += 1
    selectionSeq += 1
    remoteFiles.value = []
    knownFiles.clear()
    loaded.value = false
    errorMessage.value = ''
  }
  const id = fileId == null || fileId === '' ? null : String(fileId)
  if (destroyId && id && !knownFiles.has(id)) resolveSelected(id)
}, { immediate: true })

async function resolveSelected(fileId) {
  const destroyId = props.destroyId
  const seq = ++selectionSeq
  try {
    const page = await lifecycleApi.receiptFiles(
      destroyId,
      { pageNum: 1, pageSize: 20, fileIds: [fileId] },
      { silent: true },
    )
    if (seq !== selectionSeq || destroyId !== props.destroyId) return
    const file = (Array.isArray(page?.list) ? page.list : [])
      .find((item) => String(item.fileId) === fileId)
    if (file) knownFiles.set(fileId, file)
  } catch { /* 保留待同步标签 */ }
}

function remoteSearch(query) {
  searchText.value = String(query || '')
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => loadFiles(searchText.value), 220)
}

async function loadFiles(keyword = '') {
  if (!props.destroyId) return
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const page = await lifecycleApi.receiptFiles(
      props.destroyId,
      { pageNum: 1, pageSize: 20, keyword: String(keyword || '').trim() },
      { silent: true },
    )
    if (seq !== requestSeq) return
    remoteFiles.value = Array.isArray(page?.list) ? page.list : []
    loaded.value = true
    for (const file of remoteFiles.value) {
      if (file?.fileId != null) knownFiles.set(String(file.fileId), file)
    }
  } catch (error) {
    if (seq !== requestSeq) return
    remoteFiles.value = []
    errorMessage.value = error.message || '请稍后重试'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function onVisibleChange(open) {
  if (open && !remoteFiles.value.length && !loading.value) loadFiles(searchText.value)
}
</script>

<style scoped>
.archive-receipt-file-picker__option { display: grid; gap: 3px; padding: 3px 0; }
.archive-receipt-file-picker__option strong { overflow: hidden; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.archive-receipt-file-picker__option small { color: var(--app-muted, #738488); font-size: 10px; }
.archive-receipt-file-picker__hint { margin-top: 7px; color: var(--app-muted, #738488); font-size: 10px; }
.archive-receipt-file-picker__empty { margin-top: 6px; color: var(--el-color-warning); font-size: 11px; }
.archive-receipt-file-picker__error { margin-top: 6px; color: var(--el-color-danger); font-size: 11px; }
</style>
