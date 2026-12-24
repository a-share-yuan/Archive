<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="report-center">
    <header class="report-head">
      <div>
        <span class="report-eyebrow">报表中心</span>
        <h1>清册可追溯，年报可核对</h1>
        <p>移交、保管、销毁三类清册按标准字段生成并留痕；年度统计指标与档案看板同口径。</p>
      </div>
      <el-button :loading="loading" @click="loadRecords"><el-icon><Refresh /></el-icon>刷新记录</el-button>
    </header>

    <el-tabs v-model="activeTab" class="report-tabs">
      <el-tab-pane label="清册" name="ledger">
        <section class="report-cards">
          <article v-for="card in cards" :key="card.type" class="report-card" :class="{ 'is-open': openCard === card.type }">
            <header>
              <div><el-icon><component :is="card.icon" /></el-icon><strong>{{ card.title }}</strong><small>{{ card.desc }}</small></div>
              <el-button link type="primary" @click="openCard = openCard === card.type ? '' : card.type">
                {{ openCard === card.type ? '收起' : '展开' }}
              </el-button>
            </header>
            <el-form v-if="openCard === card.type" label-position="top" class="report-card__form">
              <template v-if="card.type === 'TRANSFER_LIST'">
                <div class="report-form-grid">
                  <el-form-item label="交接日期起"><el-date-picker v-model="transferForm.from" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
                  <el-form-item label="交接日期止"><el-date-picker v-model="transferForm.to" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
                  <el-form-item label="交出方"><el-input v-model="transferForm.fromParty" placeholder="可空，支持模糊匹配" clearable /></el-form-item>
                  <el-form-item label="接收方"><el-input v-model="transferForm.toParty" placeholder="可空，支持模糊匹配" clearable /></el-form-item>
                  <el-form-item label="交接状态"><el-select v-model="transferForm.status" style="width:100%"><el-option label="已完成" value="COMPLETED" /><el-option label="全部" value="" /></el-select></el-form-item>
                </div>
              </template>
              <template v-else-if="card.type === 'HOLDING_LIST'">
                <div class="report-form-grid">
                  <el-form-item label="年度"><el-input-number v-model="holdingForm.year" :min="1900" :max="2200" style="width:100%" /></el-form-item>
                  <el-form-item label="档案类型"><el-select v-model="holdingForm.archiveType" clearable placeholder="全部类型" style="width:100%"><el-option v-for="item in archiveTypeList" :key="item.typeCode" :label="item.label" :value="item.typeCode" /></el-select></el-form-item>
                  <el-form-item label="保管期限"><el-select v-model="holdingForm.retentionYears" clearable placeholder="全部期限" style="width:100%"><el-option v-for="y in [10, 30, 100]" :key="y" :label="`${y}年`" :value="y" /></el-select></el-form-item>
                </div>
              </template>
              <template v-else>
                <el-form-item label="销毁批次">
                  <el-select v-model="destroyForm.destroyCode" filterable clearable placeholder="选择销毁批次号" style="width:100%">
                    <el-option v-for="item in destroyBatches" :key="item.destroyCode" :label="`${item.destroyCode} · ${item.destroyReason || '无原因'}`" :value="item.destroyCode" />
                  </el-select>
                </el-form-item>
              </template>
              <div class="report-card__actions">
                <el-button type="primary" :loading="generating === card.type" :disabled="!canCreate" @click="generate(card.type)">生成清册</el-button>
                <span v-if="!canCreate">无生成权限（需要归档编辑权限）</span>
              </div>
            </el-form>
            <div v-if="lastResult && lastResult.reportType === card.type" class="report-result">
              <div><strong>{{ lastResult.title }}</strong><span>编号 {{ lastResult.reportNo }} · {{ lastResult.rowCount }} 行</span></div>
              <el-button size="small" type="primary" plain @click="download(lastResult)">下载 CSV</el-button>
            </div>
          </article>
        </section>

        <section class="report-records">
          <header class="report-section-head"><div><span>生成记录</span><small>同条件重复生成产生新编号，旧文件仍可下载</small></div>
            <el-button :loading="loading" @click="loadRecords">刷新</el-button></header>
          <el-table :data="records" v-loading="loading" size="small" empty-text="暂无清册记录">
            <el-table-column prop="reportNo" label="编号" min-width="170" />
            <el-table-column label="类型" width="110" align="center"><template #default="{ row }">{{ typeLabel(row.reportType) }}</template></el-table-column>
            <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
            <el-table-column prop="rowCount" label="行数" width="80" align="center" />
            <el-table-column prop="generatedByName" label="生成人" width="110" align="center" />
            <el-table-column label="生成时间" width="170" align="center"><template #default="{ row }">{{ formatTime(row.generatedAt) }}</template></el-table-column>
            <el-table-column label="操作" width="100" align="center"><template #default="{ row }"><el-button link type="primary" size="small" @click="download(row)">下载</el-button></template></el-table-column>
          </el-table>
        </section>
      </el-tab-pane>

      <el-tab-pane label="年报" name="annual">
        <section class="report-annual">
          <header class="report-section-head">
            <div><span>年度统计</span><small>归档、利用、借阅、销毁与库位占用</small></div>
            <div class="report-annual__tools">
              <el-input-number v-model="annualYear" :min="1900" :max="2200" />
              <el-button type="primary" plain :loading="annualLoading" @click="loadAnnual">查询</el-button>
              <el-button :loading="annualExporting" @click="exportAnnual">导出 CSV</el-button>
            </div>
          </header>
          <div v-if="annual" v-loading="annualLoading" class="report-metrics">
            <article v-for="metric in metrics" :key="metric.key"><span>{{ metric.label }}</span><strong>{{ metric.value }}</strong></article>
          </div>
          <div v-if="annual" class="report-distributions">
            <section v-for="group in distributions" :key="group.title">
              <h3>{{ group.title }}</h3>
              <el-table :data="group.rows" size="small" empty-text="无数据">
                <el-table-column prop="key" label="分类" min-width="120" />
                <el-table-column prop="value" label="数量（卷）" width="120" align="right" />
              </el-table>
            </section>
          </div>
        </section>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh, Tickets, Files, Delete } from '@element-plus/icons-vue'
import { archiveDestroyApi } from '@/api/archive'
import { reportApi, saveBlob } from '@/api/report'
import { hasPerm } from '@/utils/perm'
import { useArchiveTypes } from '@/composables/useArchiveTypes'

const activeTab = ref('ledger')
const openCard = ref('TRANSFER_LIST')
const loading = ref(false)
const generating = ref('')
const records = ref([])
const lastResult = ref(null)
const destroyBatches = ref([])
const annual = ref(null)
const annualLoading = ref(false)
const annualExporting = ref(false)
const annualYear = ref(new Date().getFullYear())

const canCreate = computed(() => hasPerm('compliance:archive:create'))
const thisYear = new Date().getFullYear()
const transferForm = ref({ from: `${thisYear}-01-01`, to: `${thisYear}-12-31`, fromParty: '', toParty: '', status: 'COMPLETED' })
const holdingForm = ref({ year: thisYear, archiveType: '', retentionYears: null })
const destroyForm = ref({ destroyCode: '' })

const { types: archiveTypeList, load: loadArchiveTypes } = useArchiveTypes()
const cards = [
  { type: 'TRANSFER_LIST', title: '移交清册', desc: '按交接日期区间生成，带签字栏', icon: Tickets },
  { type: 'HOLDING_LIST', title: '保管清册', desc: '按年度与保管期限生成，含期限小计', icon: Files },
  { type: 'DESTROY_LIST', title: '销毁清册', desc: '按销毁批次生成，带双签与监销', icon: Delete },
]
const metrics = computed(() => {
  if (!annual.value) return []
  return [
    { key: 'totalArchived', label: '归档总数（卷）', value: annual.value.totalArchived ?? 0 },
    { key: 'newVolumes', label: '新增卷数', value: annual.value.newVolumes ?? 0 },
    { key: 'newItems', label: '新增件数', value: annual.value.newItems ?? 0 },
    { key: 'accessCount', label: '利用次数', value: annual.value.accessCount ?? 0 },
    { key: 'borrowCount', label: '借阅次数', value: annual.value.borrowCount ?? 0 },
    { key: 'overdueCount', label: '逾期次数', value: annual.value.overdueCount ?? 0 },
    { key: 'destroyedVolumes', label: '销毁卷数', value: annual.value.destroyedVolumes ?? 0 },
    { key: 'avgArchiveDays', label: '平均归档时长（天）', value: annual.value.avgArchiveDays ?? 0 },
  ]
})
const distributions = computed(() => {
  if (!annual.value) return []
  return [
    { title: '按档案类型', rows: annual.value.byType || [] },
    { title: '按载体', rows: annual.value.byCarrier || [] },
    { title: '按保管期限', rows: annual.value.byRetention || [] },
  ]
})

function typeLabel(type) {
  return ({ TRANSFER_LIST: '移交清册', HOLDING_LIST: '保管清册', DESTROY_LIST: '销毁清册', ANNUAL: '年报' })[type] || type || '—'
}
function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}

async function loadRecords() {
  loading.value = true
  try {
    const data = await reportApi.page({ pageNum: 1, pageSize: 50 })
    records.value = data?.list || []
  } finally {
    loading.value = false
  }
}

async function loadDestroyBatches() {
  try {
    const data = await archiveDestroyApi.listPage({ pageNum: 1, pageSize: 100 })
    destroyBatches.value = data?.list || []
  } catch {
    destroyBatches.value = []
  }
}

async function generate(type) {
  generating.value = type
  try {
    let data
    if (type === 'TRANSFER_LIST') {
      if (!transferForm.value.from || !transferForm.value.to) return ElMessage.warning('请选择交接日期区间')
      data = await reportApi.transferList(transferForm.value)
    } else if (type === 'HOLDING_LIST') {
      data = await reportApi.holdingList(holdingForm.value)
    } else {
      if (!destroyForm.value.destroyCode) return ElMessage.warning('请选择销毁批次')
      data = await reportApi.destroyList(destroyForm.value)
    }
    lastResult.value = data
    if (data.rowCount === 0) ElMessage.warning('无符合条件数据，已生成空清册')
    else ElMessage.success('清册生成完成')
    await loadRecords()
  } finally {
    generating.value = ''
  }
}

async function download(record) {
  try {
    const blob = await reportApi.download(record.id)
    saveBlob(blob, record.fileName || `${record.reportNo}.csv`)
  } catch {
    ElMessage.error('文件已过期或哈希不一致，请重新生成')
  }
}

async function loadAnnual() {
  annualLoading.value = true
  try {
    annual.value = await reportApi.annual(annualYear.value)
  } finally {
    annualLoading.value = false
  }
}

async function exportAnnual() {
  annualExporting.value = true
  try {
    const blob = await reportApi.annualExport(annualYear.value)
    saveBlob(blob, `档案年度统计-${annualYear.value}.csv`)
    await loadRecords()
  } finally {
    annualExporting.value = false
  }
}

onMounted(() => {
  loadArchiveTypes()
  loadRecords()
  loadDestroyBatches()
  loadAnnual()
})
</script>

<style scoped>
.report-center { padding: 20px 24px 40px; }
.report-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 18px; }
.report-eyebrow { font-size: 12px; letter-spacing: .18em; color: #7a8b90; text-transform: uppercase; }
.report-head h1 { margin: 6px 0 8px; font-size: 26px; color: #17343b; }
.report-head p { margin: 0; color: #5c7076; font-size: 13px; }
.report-cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(300px, 1fr)); gap: 14px; }
.report-card { background: #fff; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; padding: 16px 18px; box-shadow: 0 6px 18px rgba(23, 52, 59, .04); }
.report-card.is-open { border-color: rgba(31, 122, 140, .35); }
.report-card > header { display: flex; justify-content: space-between; align-items: flex-start; gap: 10px; }
.report-card > header > div { display: flex; flex-direction: column; gap: 4px; }
.report-card > header strong { font-size: 15px; color: #17343b; }
.report-card > header small { color: #7a8b90; font-size: 12px; }
.report-card > header .el-icon { color: #1f7a8c; margin-bottom: 4px; }
.report-form-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 0 12px; }
.report-card__actions { display: flex; align-items: center; gap: 10px; margin-top: 4px; }
.report-card__actions span { color: #b07b2c; font-size: 12px; }
.report-result { margin-top: 12px; padding: 10px 12px; background: #f2f8f8; border-radius: 10px; display: flex; justify-content: space-between; align-items: center; gap: 10px; }
.report-result > div { display: flex; flex-direction: column; gap: 3px; }
.report-result strong { font-size: 13px; color: #17343b; }
.report-result span { font-size: 12px; color: #5c7076; }
.report-records, .report-annual { margin-top: 22px; background: #fff; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; padding: 16px 18px; }
.report-section-head { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-bottom: 12px; }
.report-section-head > div { display: flex; flex-direction: column; gap: 3px; }
.report-section-head span { font-size: 14px; font-weight: 600; color: #17343b; }
.report-section-head small { font-size: 12px; color: #7a8b90; }
.report-annual__tools { display: flex; gap: 8px; align-items: center; }
.report-metrics { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 12px; margin-bottom: 18px; }
.report-metrics article { background: #f7faf9; border-radius: 12px; padding: 12px 14px; display: flex; flex-direction: column; gap: 6px; }
.report-metrics span { font-size: 12px; color: #7a8b90; }
.report-metrics strong { font-size: 22px; color: #17343b; }
.report-distributions { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 16px; }
.report-distributions h3 { font-size: 13px; color: #17343b; margin: 0 0 8px; }
</style>
