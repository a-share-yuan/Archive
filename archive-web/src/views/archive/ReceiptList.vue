<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="receipt-page">
    <header class="receipt-head">
      <div>
        <span class="receipt-eyebrow">档案接收</span>
        <h1>一张清单，把接收链路说清楚</h1>
        <p>批量粘贴或逐卷选择档案号生成接收清单；确认后自动生成交接台账并留痕，可导出带签字栏的 PDF。</p>
      </div>
      <el-button type="primary" :disabled="!canCreate" @click="openCreate"><el-icon><Plus /></el-icon>新建接收清单</el-button>
    </header>

    <section class="receipt-filters">
      <el-input v-model="filters.keyword" placeholder="清单号 / 移交方 / 接收方" clearable style="width: 240px" @keyup.enter="resetAndLoad" />
      <el-select v-model="filters.status" clearable placeholder="全部状态" style="width: 130px">
        <el-option label="草稿" value="DRAFT" /><el-option label="已确认" value="CONFIRMED" />
      </el-select>
      <el-date-picker v-model="filters.range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 260px" />
      <el-button type="primary" plain @click="resetAndLoad">查询</el-button>
      <el-button @click="resetFilters">重置</el-button>
    </section>

    <section class="receipt-table">
      <el-table :data="rows" v-loading="loading" size="small" empty-text="暂无接收清单">
        <el-table-column prop="receiptNo" label="清单号" min-width="185" />
        <el-table-column prop="fromParty" label="移交方" min-width="150" show-overflow-tooltip />
        <el-table-column prop="toParty" label="接收方" min-width="150" show-overflow-tooltip />
        <el-table-column prop="receiptDate" label="接收日期" width="110" align="center" />
        <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag size="small" :type="row.status === 'CONFIRMED' ? 'success' : 'info'">{{ row.status === 'CONFIRMED' ? '已确认' : '草稿' }}</el-tag></template></el-table-column>
        <el-table-column label="卷/件" width="90" align="center"><template #default="{ row }">{{ row.volumeCount ?? 0 }} / {{ row.itemCount ?? 0 }}</template></el-table-column>
        <el-table-column prop="createdByName" label="创建人" width="100" align="center" />
        <el-table-column label="创建时间" width="160" align="center"><template #default="{ row }">{{ formatTime(row.createdAt) }}</template></el-table-column>
        <el-table-column label="操作" width="250" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">明细</el-button>
            <el-button v-if="row.status !== 'CONFIRMED'" link type="primary" size="small" :disabled="!canCreate" @click="openEdit(row)">编辑</el-button>
            <el-button v-if="row.status !== 'CONFIRMED'" link type="success" size="small" :disabled="!canConfirm" @click="doConfirm(row)">确认移交</el-button>
            <el-button link type="primary" size="small" @click="downloadPdf(row)">PDF</el-button>
            <el-button v-if="row.status !== 'CONFIRMED'" link type="danger" size="small" :disabled="!canCreate" @click="doDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <TablePager :pager="pager" @change="load" />
    </section>

    <WorkPanel v-model="formVisible" :title="form.id ? '编辑接收清单' : '新建接收清单'" size="min(760px, 100vw)">
      <div class="receipt-form">
        <el-form label-position="top">
          <div class="receipt-form__grid">
            <el-form-item label="移交方（部门/人）" required><el-input v-model="form.fromParty" maxlength="200" placeholder="如：财务共享中心" /></el-form-item>
            <el-form-item label="接收方（人/档案室）" required><el-input v-model="form.toParty" maxlength="200" placeholder="如：档案室 张三" /></el-form-item>
            <el-form-item label="接收日期"><el-date-picker v-model="form.receiptDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
          </div>
          <el-form-item label="档案号（每行一个，支持前缀模糊匹配）">
            <el-input v-model="form.numbers" type="textarea" :rows="7" placeholder="如：ARCH-2026-0001&#10;ARCH-2026-0002" />
            <div class="receipt-form__tools">
              <el-button size="small" plain @click="openPicker"><el-icon><Search /></el-icon>从档案列表选择</el-button>
              <small>解析结果以档案号为准；前缀匹配到多卷时会提示补全。</small>
            </div>
          </el-form-item>
          <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit /></el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存草稿</el-button>
      </template>
    </WorkPanel>

    <el-dialog v-model="pickerVisible" title="选择档案" width="min(860px, 94vw)" append-to-body destroy-on-close>
      <div class="receipt-picker__bar">
        <el-input v-model="pickerKeyword" placeholder="档案号 / 题名" clearable style="width: 260px" @keyup.enter="loadPicker" />
        <el-button type="primary" plain @click="loadPicker">搜索</el-button>
      </div>
      <el-table :data="pickerRows" v-loading="pickerLoading" size="small" @selection-change="onPickerSelect">
        <el-table-column type="selection" width="46" />
        <el-table-column prop="archiveNo" label="档案号" min-width="160" />
        <el-table-column prop="title" label="题名" min-width="220" show-overflow-tooltip />
        <el-table-column prop="archiveYear" label="年度" width="80" align="center" />
        <el-table-column label="状态" width="100" align="center"><template #default="{ row }">{{ row.archiveStatus === 'ARCHIVED' ? '已归档' : row.archiveStatus }}</template></el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="pickerVisible = false">取消</el-button>
        <el-button type="primary" :disabled="!pickerChecked.length" @click="appendPicked">加入清单（{{ pickerChecked.length }}）</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" :title="`接收清单 · ${detail.receipt?.receiptNo || ''}`" width="min(920px, 94vw)" append-to-body destroy-on-close>
      <div v-if="detail.receipt" class="receipt-detail">
        <div class="receipt-detail__meta">
          <div><span>移交方</span><strong>{{ detail.receipt.fromParty }}</strong></div>
          <div><span>接收方</span><strong>{{ detail.receipt.toParty }}</strong></div>
          <div><span>接收日期</span><strong>{{ detail.receipt.receiptDate }}</strong></div>
          <div><span>状态</span><strong>{{ detail.receipt.status === 'CONFIRMED' ? '已确认' : '草稿' }}</strong></div>
          <div><span>合计</span><strong>{{ detail.receipt.volumeCount }} 卷 / {{ detail.receipt.itemCount }} 件</strong></div>
        </div>
        <el-table :data="detail.items || []" size="small" empty-text="暂无明细">
          <el-table-column prop="seqNo" label="序号" width="60" align="center" />
          <el-table-column prop="archiveNo" label="档案号" min-width="150" />
          <el-table-column prop="title" label="题名" min-width="220" show-overflow-tooltip />
          <el-table-column prop="archiveYear" label="年度" width="80" align="center" />
          <el-table-column prop="boxNo" label="盒号" min-width="120" />
          <el-table-column prop="shelfCode" label="货架号" min-width="110" />
          <el-table-column prop="pageCount" label="页数" width="80" align="center" />
        </el-table>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
        <el-button type="primary" plain @click="downloadPdf(detail.receipt)">导出 PDF</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { archiveApi } from '@/api/archive'
import { receiptApi } from '@/api/receipt'
import { saveBlob } from '@/api/report'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'
import { useTablePager } from '@/composables/useTablePager'
import WorkPanel from '@/components/common/WorkPanel.vue'

const canCreate = computed(() => hasPerm('compliance:archive:receipt:create'))
const canConfirm = computed(() => hasPerm('compliance:archive:receipt:confirm'))
const rows = ref([])
const loading = ref(false)
const pager = useTablePager()
const filters = ref({ keyword: '', status: '', range: [] })
const formVisible = ref(false)
const saving = ref(false)
const form = ref(emptyForm())
const pickerVisible = ref(false)
const pickerLoading = ref(false)
const pickerKeyword = ref('')
const pickerRows = ref([])
const pickerChecked = ref([])
const detailVisible = ref(false)
const detail = ref({})

function emptyForm() {
  const now = new Date()
  const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`
  return { id: null, fromParty: '', toParty: '', receiptDate: today, numbers: '', remark: '' }
}
function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}
function resetFilters() {
  filters.value = { keyword: '', status: '', range: [] }
  pager.resetPage()
  load()
}
function resetAndLoad() {
  pager.resetPage()
  load()
}
async function load() {
  loading.value = true
  try {
    const data = await receiptApi.page({
      pageNum: pager.pageNum.value,
      pageSize: pager.pageSize.value,
      keyword: filters.value.keyword || undefined,
      status: filters.value.status || undefined,
      from: filters.value.range?.[0] || undefined,
      to: filters.value.range?.[1] || undefined,
    })
    rows.value = data?.list || []
    pager.total.value = Number(data?.total || 0)
  } finally {
    loading.value = false
  }
}
function openCreate() {
  form.value = emptyForm()
  formVisible.value = true
}
async function openEdit(row) {
  const data = await receiptApi.detail(row.id)
  const numbers = (data?.items || []).map(item => item.archiveNo).join('\n')
  form.value = {
    id: row.id,
    fromParty: data?.receipt?.fromParty || row.fromParty,
    toParty: data?.receipt?.toParty || row.toParty,
    receiptDate: data?.receipt?.receiptDate || row.receiptDate,
    numbers,
    remark: data?.receipt?.remark || '',
  }
  formVisible.value = true
}
async function save() {
  if (!form.value.fromParty.trim() || !form.value.toParty.trim()) {
    ElMessage.warning('请填写移交方和接收方')
    return
  }
  const archiveNumbers = String(form.value.numbers || '').split('\n').map(item => item.trim()).filter(Boolean)
  if (!archiveNumbers.length) {
    ElMessage.warning('请至少填写一个档案号')
    return
  }
  saving.value = true
  try {
    const payload = { ...form.value, archiveNumbers }
    if (form.value.id) await receiptApi.update(form.value.id, payload)
    else await receiptApi.create(payload)
    ElMessage.success('接收清单已保存')
    formVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}
async function doConfirm(row) {
  try {
    await ElMessageBox.confirm(`确认清单 ${row.receiptNo} 后，将逐卷生成交接台账且不可再修改。确认移交？`, '确认移交', { type: 'warning' })
  } catch {
    return
  }
  const receipt = await receiptApi.confirm(row.id)
  ElMessage.success(`移交已确认：${receipt.volumeCount} 卷`)
  await load()
}
async function doDelete(row) {
  try {
    await ElMessageBox.confirm(`删除草稿清单 ${row.receiptNo}？`, '删除接收清单', { type: 'warning' })
  } catch {
    return
  }
  await receiptApi.remove(row.id)
  ElMessage.success('已删除')
  await load()
}
async function openDetail(row) {
  detail.value = await receiptApi.detail(row.id)
  detailVisible.value = true
}
async function downloadPdf(row) {
  if (!row) return
  const blob = await receiptApi.pdf(row.id)
  saveBlob(blob, `档案接收移交清单-${row.receiptNo || row.id}.pdf`)
}
function openPicker() {
  pickerKeyword.value = ''
  pickerChecked.value = []
  pickerVisible.value = true
  loadPicker()
}
async function loadPicker() {
  pickerLoading.value = true
  try {
    const data = await archiveApi.page({
      pageNum: 1,
      pageSize: 50,
      archiveStatus: 'ARCHIVED',
      keyword: pickerKeyword.value || undefined,
    })
    pickerRows.value = data?.list || []
  } finally {
    pickerLoading.value = false
  }
}
function onPickerSelect(selection) {
  pickerChecked.value = selection
}
function appendPicked() {
  const existing = String(form.value.numbers || '').split('\n').map(item => item.trim()).filter(Boolean)
  const merged = [...new Set([...existing, ...pickerChecked.value.map(row => row.archiveNo)])]
  form.value.numbers = merged.join('\n')
  pickerVisible.value = false
}

onMounted(load)
</script>

<style scoped>
.receipt-page { padding: 20px 24px 40px; }
.receipt-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 16px; }
.receipt-eyebrow { font-size: 12px; letter-spacing: .18em; color: #7a8b90; text-transform: uppercase; }
.receipt-head h1 { margin: 6px 0 8px; font-size: 26px; color: #17343b; }
.receipt-head p { margin: 0; color: #5c7076; font-size: 13px; max-width: 780px; }
.receipt-filters { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-bottom: 14px; }
.receipt-table { background: #fff; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; padding: 14px 16px; }
.receipt-form__grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 0 14px; }
.receipt-form__tools { display: flex; align-items: center; gap: 10px; margin-top: 8px; }
.receipt-form__tools small { color: #7a8b90; font-size: 12px; }
.receipt-picker__bar { display: flex; gap: 8px; margin-bottom: 10px; }
.receipt-detail__meta { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 10px; margin-bottom: 14px; background: #f7faf9; padding: 12px; border-radius: 10px; }
.receipt-detail__meta div { display: flex; flex-direction: column; gap: 4px; }
.receipt-detail__meta span { font-size: 12px; color: #7a8b90; }
.receipt-detail__meta strong { font-size: 13px; color: #17343b; }
</style>
