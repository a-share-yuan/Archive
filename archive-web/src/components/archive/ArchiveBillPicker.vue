<template>
  <div class="archive-bill-picker">
    <el-select
      :id="id"
      v-model="selectedIds"
      filterable
      remote
      multiple
      clearable
      reserve-keyword
      :disabled="disabled"
      :loading="loading"
      :remote-method="remoteSearch"
      placeholder="搜索单据号、题名或凭证号"
      style="width:100%"
      @visible-change="onVisibleChange"
    >
      <el-option
        v-for="bill in options"
        :key="String(bill.id)"
        :value="String(bill.id)"
        :label="optionLabel(bill)"
      >
        <div class="archive-bill-picker__option">
          <strong>{{ optionLabel(bill) }}</strong>
          <small>{{ optionMeta(bill) || '期间与凭证号待同步' }}</small>
        </div>
      </el-option>
      <template #empty>
        <div class="archive-bill-picker__empty" role="status">
          <el-icon v-if="loading" class="is-spinning"><Loading /></el-icon>
          <template v-else-if="errorMessage">
            <strong>单据清单读取失败</strong>
            <span>{{ errorMessage }}</span>
            <el-button link type="primary" @click.stop="loadBills(searchText)">重试</el-button>
          </template>
          <template v-else-if="hasSearched">
            <strong>没有找到匹配的单据</strong>
            <span>请更换单据号、题名或凭证号关键词。</span>
          </template>
          <template v-else>
            <strong>选择待归档单据</strong>
            <span>输入业务字段搜索并选择单据。</span>
          </template>
        </div>
      </template>
    </el-select>

    <div class="archive-bill-picker__hint">可搜单据号、题名或凭证号；选择顺序即卷内件号，可在下方调整。</div>

    <ol v-if="modelValue.length" class="archive-bill-picker__selected" aria-label="已选单据及入卷顺序">
      <li v-for="(bill, index) in modelValue" :key="String(bill.id)">
        <span class="archive-bill-picker__seq">{{ String(index + 1).padStart(2, '0') }}</span>
        <div class="archive-bill-picker__copy">
          <strong>{{ selectedTitle(bill) }}</strong>
          <small>{{ selectedNo(bill) }} · {{ selectedMeta(bill) }}</small>
        </div>
        <div class="archive-bill-picker__actions">
          <el-button
            link
            :disabled="disabled || index === 0"
            :aria-label="`上移第 ${index + 1} 件`"
            title="上移"
            @click="moveBill(index, -1)"
          ><el-icon><ArrowUp /></el-icon></el-button>
          <el-button
            link
            :disabled="disabled || index === modelValue.length - 1"
            :aria-label="`下移第 ${index + 1} 件`"
            title="下移"
            @click="moveBill(index, 1)"
          ><el-icon><ArrowDown /></el-icon></el-button>
          <el-button
            link
            type="danger"
            :disabled="disabled"
            :aria-label="`移出第 ${index + 1} 件`"
            title="移出"
            @click="removeBill(index)"
          ><el-icon><Delete /></el-icon></el-button>
        </div>
      </li>
    </ol>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { archiveApi } from '@/api/archive'

const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  disabled: { type: Boolean, default: false },
  id: { type: String, default: '' },
})
const emit = defineEmits(['update:modelValue'])

const knownBills = reactive(new Map())
const remoteBills = ref([])
const loading = ref(false)
const errorMessage = ref('')
const searchText = ref('')
const hasSearched = ref(false)
let searchTimer = null
let requestSeq = 0
let initialLoaded = false

function rememberBills(rows) {
  for (const row of rows || []) {
    if (row && row.id !== null && row.id !== undefined) {
      knownBills.set(String(row.id), row)
    }
  }
}

watch(() => props.modelValue, (rows) => rememberBills(rows), { immediate: true, deep: true })

const selectedIds = computed({
  get: () => props.modelValue.map((bill) => String(bill.id)),
  set: (ids) => {
    const next = (Array.isArray(ids) ? ids : [])
      .map((id) => knownBills.get(String(id)))
      .filter(Boolean)
    emit('update:modelValue', next)
  },
})

const options = computed(() => {
  const merged = new Map()
  for (const bill of [...remoteBills.value, ...props.modelValue]) {
    if (bill && bill.id !== null && bill.id !== undefined) merged.set(String(bill.id), bill)
  }
  return [...merged.values()]
})

function remoteSearch(query) {
  searchText.value = String(query || '')
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => loadBills(searchText.value), 220)
}

async function loadBills(query = '') {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  hasSearched.value = true
  try {
    const page = await archiveApi.sourceBillsPage(
      { pageNum: 1, pageSize: 20, keyword: String(query || '').trim() },
      { silent: true },
    )
    if (seq !== requestSeq) return
    remoteBills.value = Array.isArray(page?.list) ? page.list : []
    rememberBills(remoteBills.value)
    initialLoaded = true
  } catch (error) {
    if (seq !== requestSeq) return
    remoteBills.value = []
    errorMessage.value = error.message || '请稍后重试'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function onVisibleChange(open) {
  if (open && !initialLoaded && !loading.value) loadBills(searchText.value)
}

function optionLabel(bill) {
  const no = String(bill.billNo || '').trim()
  const title = String(bill.title || '').trim()
  if (no && title && no !== title) return `${no} · ${title}`
  return no || title || '单号待同步'
}

function periodText(bill) {
  if (bill.periodYear && bill.periodMonth) {
    return `${bill.periodYear}-${String(bill.periodMonth).padStart(2, '0')}`
  }
  return bill.periodYear ? `${bill.periodYear} 年` : ''
}

function optionMeta(bill) {
  return [periodText(bill), bill.voucherNo ? `凭证 ${bill.voucherNo}` : ''].filter(Boolean).join(' · ')
}

function selectedTitle(bill) {
  return bill.title || bill.billNo || '题名待同步'
}

function selectedNo(bill) {
  return bill.billNo || '单号待同步'
}

function selectedMeta(bill) {
  return optionMeta(bill) || '期间与凭证号待同步'
}

function moveBill(index, offset) {
  if (props.disabled) return
  const target = index + offset
  if (target < 0 || target >= props.modelValue.length) return
  const next = [...props.modelValue]
  const [bill] = next.splice(index, 1)
  next.splice(target, 0, bill)
  emit('update:modelValue', next)
}

function removeBill(index) {
  if (props.disabled) return
  emit('update:modelValue', props.modelValue.filter((_, rowIndex) => rowIndex !== index))
}
</script>

<style scoped>
.archive-bill-picker__hint { margin-top: 7px; color: var(--filing-muted, #738488); font-size: 10px; line-height: 1.7; }
.archive-bill-picker__option { display: grid; gap: 3px; padding: 3px 0; }
.archive-bill-picker__option strong { overflow: hidden; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.archive-bill-picker__option small { color: var(--filing-muted, #738488); font-size: 10px; }
.archive-bill-picker__empty { display: grid; justify-items: center; gap: 6px; padding: 18px 12px; color: var(--filing-muted, #738488); text-align: center; }
.archive-bill-picker__empty strong { color: var(--app-text, #17343b); font-size: 12px; }
.archive-bill-picker__empty span { max-width: 280px; font-size: 11px; line-height: 1.6; }
.archive-bill-picker__selected { display: grid; gap: 7px; max-height: 210px; margin: 12px 0 0; padding: 0; overflow-y: auto; list-style: none; }
.archive-bill-picker__selected li { display: grid; grid-template-columns: 28px minmax(0, 1fr) auto; gap: 9px; align-items: center; padding: 8px 10px; border: 1px solid #e1e9e4; border-radius: 8px; background: #fafcf9; }
.archive-bill-picker__seq { color: #488373; font-size: 11px; font-weight: 750; font-variant-numeric: tabular-nums; }
.archive-bill-picker__copy { display: grid; min-width: 0; gap: 3px; }
.archive-bill-picker__copy strong { overflow: hidden; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.archive-bill-picker__copy small { overflow: hidden; color: var(--filing-muted, #738488); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.archive-bill-picker__actions { display: flex; gap: 2px; }
.archive-bill-picker__actions .el-button { padding: 2px; }
:global(html.dark .archive-bill-picker__selected li) { border-color: #3b514b; background: #2b3f38; }
@media (max-width: 640px) {
  .archive-bill-picker__selected li { grid-template-columns: 25px minmax(0, 1fr); }
  .archive-bill-picker__actions { grid-column: 2; justify-content: flex-end; }
}
</style>
