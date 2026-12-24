<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="integrity-page">
    <header class="integrity-head">
      <div>
        <span class="integrity-eyebrow">完整性巡检</span>
        <h1>定期重算快照，差异单独报告</h1>
        <p>对已归档档案重算完整性快照并与基线哈希逐卷比对；不一致项不自动改账，只输出可核对的差异清单。</p>
      </div>
      <div class="integrity-head__actions">
        <el-select v-model="mode" style="width: 130px">
          <el-option label="全量巡检" value="FULL" />
          <el-option label="增量巡检" value="INCREMENTAL" />
        </el-select>
        <el-button type="primary" :loading="running" :disabled="!canCreate" @click="runInspection">执行巡检</el-button>
      </div>
    </header>

    <section class="integrity-tasks">
      <header class="integrity-section-head">
        <div><span>巡检记录</span><small>一致率用于证明“档案未被篡改”，异常项请立即核查</small></div>
        <el-button :loading="loading" @click="loadTasks"><el-icon><Refresh /></el-icon>刷新</el-button>
      </header>
      <el-table :data="tasks" v-loading="loading" size="small" empty-text="暂无巡检记录">
        <el-table-column prop="taskNo" label="任务号" min-width="180" />
        <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag size="small" type="success">{{ row.status === 'DONE' ? '已完成' : row.status }}</el-tag></template></el-table-column>
        <el-table-column prop="totalCount" label="巡检总数" width="100" align="center" />
        <el-table-column label="一致" width="90" align="center"><template #default="{ row }"><span class="is-pass">{{ row.matchedCount ?? 0 }}</span></template></el-table-column>
        <el-table-column label="异常" width="90" align="center"><template #default="{ row }"><span :class="{ 'is-fail': row.mismatchedCount }">{{ row.mismatchedCount ?? 0 }}</span></template></el-table-column>
        <el-table-column label="一致率" width="100" align="center"><template #default="{ row }">{{ rate(row) }}</template></el-table-column>
        <el-table-column prop="startedByName" label="执行人" width="100" align="center" />
        <el-table-column label="巡检时间" width="165" align="center"><template #default="{ row }">{{ formatTime(row.startedAt) }}</template></el-table-column>
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">查看差异</el-button>
            <el-button link type="primary" size="small" @click="exportTask(row)">导出</el-button>
          </template>
        </el-table-column>
      </el-table>
      <TablePager :pager="pager" @change="loadTasks" />
    </section>

    <el-dialog v-model="detailVisible" :title="`巡检明细 · ${current?.taskNo || ''}`" width="min(980px, 95vw)" append-to-body destroy-on-close>
      <div class="integrity-detail__toolbar">
        <el-radio-group v-model="resultFilter" size="small" @change="loadItems">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="MATCH">一致</el-radio-button>
          <el-radio-button value="MISMATCH">异常</el-radio-button>
        </el-radio-group>
        <el-button size="small" @click="exportTask(current)">导出 CSV</el-button>
      </div>
      <el-table :data="items" v-loading="detailLoading" size="small" empty-text="暂无明细">
        <el-table-column label="结果" width="80" align="center"><template #default="{ row }"><el-tag size="small" :type="row.result === 'MATCH' ? 'success' : 'danger'">{{ row.result === 'MATCH' ? '一致' : '异常' }}</el-tag></template></el-table-column>
        <el-table-column prop="archiveNo" label="档案号" min-width="150" />
        <el-table-column prop="title" label="题名" min-width="180" show-overflow-tooltip />
        <el-table-column prop="detail" label="说明" min-width="220" show-overflow-tooltip />
        <el-table-column prop="storedHash" label="基线哈希" min-width="150" show-overflow-tooltip />
        <el-table-column label="检查时间" width="160" align="center"><template #default="{ row }">{{ formatTime(row.checkedAt) }}</template></el-table-column>
      </el-table>
      <TablePager :pager="itemPager" @change="loadItems" />
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { integrityApi } from '@/api/preservation'
import { saveBlob } from '@/api/report'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'
import { useTablePager } from '@/composables/useTablePager'

const canCreate = computed(() => hasPerm('compliance:archive:create'))
const tasks = ref([])
const loading = ref(false)
const running = ref(false)
const mode = ref('FULL')
const detailVisible = ref(false)
const detailLoading = ref(false)
const current = ref(null)
const items = ref([])
const resultFilter = ref('')
const pager = useTablePager()
const itemPager = useTablePager()

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}
function rate(row) {
  const total = Number(row.totalCount || 0)
  if (!total) return '—'
  return `${(((row.matchedCount || 0) / total) * 100).toFixed(1)}%`
}
async function loadTasks() {
  loading.value = true
  try {
    const data = await integrityApi.tasks({ pageNum: pager.pageNum.value, pageSize: pager.pageSize.value })
    tasks.value = data?.list || []
    pager.total.value = Number(data?.total || 0)
  } finally {
    loading.value = false
  }
}
async function runInspection() {
  if (!canCreate.value) return
  try {
    await ElMessageBox.confirm(mode.value === 'INCREMENTAL'
      ? '将只巡检上次巡检后新归档或从未巡检的档案。确认执行？'
      : '将对可见的全部已归档档案重算快照并比对基线哈希。确认执行？', '执行完整性巡检', { type: 'warning' })
  } catch {
    return
  }
  running.value = true
  try {
    const task = await integrityApi.run(mode.value)
    ElMessage.success(`巡检完成：${task.totalCount} 卷，异常 ${task.mismatchedCount}`)
    await loadTasks()
    openDetail(task)
  } finally {
    running.value = false
  }
}
async function openDetail(task) {
  current.value = task
  resultFilter.value = ''
  detailVisible.value = true
  itemPager.resetPage()
  await loadItems()
}
async function loadItems() {
  if (!current.value) return
  detailLoading.value = true
  try {
    const data = await integrityApi.items(current.value.id, {
      pageNum: itemPager.pageNum.value,
      pageSize: itemPager.pageSize.value,
      result: resultFilter.value || undefined,
    })
    items.value = data?.list || []
    itemPager.total.value = Number(data?.total || 0)
  } finally {
    detailLoading.value = false
  }
}
async function exportTask(task) {
  if (!task) return
  const blob = await integrityApi.exportCsv(task.id)
  saveBlob(blob, `完整性巡检报告-${task.taskNo || task.id}.csv`)
}

onMounted(loadTasks)
</script>

<style scoped>
.integrity-page { padding: 20px 24px 40px; }
.integrity-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 18px; }
.integrity-head__actions { display: flex; gap: 8px; align-items: center; }
.integrity-eyebrow { font-size: 12px; letter-spacing: .18em; color: #7a8b90; text-transform: uppercase; }
.integrity-head h1 { margin: 6px 0 8px; font-size: 26px; color: #17343b; }
.integrity-head p { margin: 0; color: #5c7076; font-size: 13px; max-width: 800px; }
.integrity-tasks { background: #fff; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; padding: 16px 18px; }
.integrity-section-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.integrity-section-head > div { display: flex; flex-direction: column; gap: 3px; }
.integrity-section-head span { font-size: 14px; font-weight: 600; color: #17343b; }
.integrity-section-head small { font-size: 12px; color: #7a8b90; }
.is-pass { color: #1f7a4d; font-weight: 600; }
.is-fail { color: #c0392b; font-weight: 600; }
.integrity-detail__toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; gap: 10px; }
</style>
