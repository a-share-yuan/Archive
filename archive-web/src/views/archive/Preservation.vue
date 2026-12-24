<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="preservation-page">
    <header class="preservation-head">
      <div>
        <span class="preservation-eyebrow">长期保存</span>
        <h1>让三十年以上的档案“可读、可验、可追溯”</h1>
        <p>对保管期限 ≥ 30 年的已归档卷逐卷检查元数据、电子文件、哈希登记与四性结论；结果回写档案长期保存状态并留报告。</p>
      </div>
    </header>

    <section class="preservation-run">
      <div class="preservation-run__form">
        <el-form inline label-width="80px">
          <el-form-item label="归档年度"><el-input-number v-model="runForm.year" :min="1900" :max="2200" placeholder="全部年度" clearable /></el-form-item>
          <el-form-item label="备注"><el-input v-model="runForm.remark" placeholder="可空，如：2026年度长期保存执行" style="width: 280px" maxlength="200" /></el-form-item>
        </el-form>
        <div class="preservation-run__actions">
          <small>范围：已归档、未销毁、保管期限 ≥ 30 年，且当前账号有权查看的档案。</small>
          <el-button type="primary" :loading="running" :disabled="!canCreate" @click="runPreservation">执行长期保存检查</el-button>
        </div>
      </div>
    </section>

    <section class="preservation-tasks">
      <header class="preservation-section-head">
        <div><span>执行记录</span><small>每次执行生成独立报告，失败项可逐卷核对</small></div>
        <el-button :loading="loading" @click="loadTasks"><el-icon><Refresh /></el-icon>刷新</el-button>
      </header>
      <el-table :data="tasks" v-loading="loading" size="small" empty-text="暂无执行记录">
        <el-table-column prop="taskNo" label="任务号" min-width="180" />
        <el-table-column label="年度" width="90" align="center"><template #default="{ row }">{{ row.scopeYear || '全部' }}</template></el-table-column>
        <el-table-column label="状态" width="90" align="center"><template #default="{ row }"><el-tag size="small" :type="row.status === 'DONE' ? 'success' : 'warning'">{{ row.status === 'DONE' ? '已完成' : '进行中' }}</el-tag></template></el-table-column>
        <el-table-column prop="totalCount" label="总数" width="80" align="center" />
        <el-table-column label="通过" width="80" align="center"><template #default="{ row }"><span class="is-pass">{{ row.passedCount ?? 0 }}</span></template></el-table-column>
        <el-table-column label="失败" width="80" align="center"><template #default="{ row }"><span class="is-fail">{{ row.failedCount ?? 0 }}</span></template></el-table-column>
        <el-table-column prop="startedByName" label="执行人" width="100" align="center" />
        <el-table-column label="执行时间" width="165" align="center"><template #default="{ row }">{{ formatTime(row.startedAt) }}</template></el-table-column>
        <el-table-column label="操作" width="150" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">查看明细</el-button>
            <el-button link type="primary" size="small" @click="exportTask(row)">导出</el-button>
          </template>
        </el-table-column>
      </el-table>
      <TablePager :pager="pager" @change="loadTasks" />
    </section>

    <el-dialog v-model="detailVisible" :title="`长期保存明细 · ${current?.taskNo || ''}`" width="min(920px, 94vw)" append-to-body destroy-on-close>
      <div class="preservation-detail__toolbar">
        <el-radio-group v-model="resultFilter" size="small" @change="loadChecks">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="PASS">通过</el-radio-button>
          <el-radio-button value="FAIL">失败</el-radio-button>
        </el-radio-group>
        <el-button size="small" @click="exportTask(current)">导出 CSV</el-button>
      </div>
      <el-table :data="checks" v-loading="detailLoading" size="small" empty-text="暂无明细">
        <el-table-column label="结果" width="80" align="center"><template #default="{ row }"><el-tag size="small" :type="row.result === 'PASS' ? 'success' : 'danger'">{{ row.result === 'PASS' ? '通过' : '失败' }}</el-tag></template></el-table-column>
        <el-table-column prop="archiveNo" label="档案号" min-width="150" />
        <el-table-column prop="title" label="题名" min-width="200" show-overflow-tooltip />
        <el-table-column prop="failReason" label="失败原因" min-width="240" show-overflow-tooltip />
        <el-table-column label="检查时间" width="160" align="center"><template #default="{ row }">{{ formatTime(row.checkedAt) }}</template></el-table-column>
      </el-table>
      <TablePager :pager="checkPager" @change="loadChecks" />
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { preservationApi } from '@/api/preservation'
import { saveBlob } from '@/api/report'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'
import { useTablePager } from '@/composables/useTablePager'

const canCreate = computed(() => hasPerm('compliance:archive:create'))
const tasks = ref([])
const loading = ref(false)
const running = ref(false)
const runForm = ref({ year: new Date().getFullYear(), remark: '' })
const detailVisible = ref(false)
const detailLoading = ref(false)
const current = ref(null)
const checks = ref([])
const resultFilter = ref('')
const pager = useTablePager()
const checkPager = useTablePager()

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}
async function loadTasks() {
  loading.value = true
  try {
    const data = await preservationApi.tasks({ pageNum: pager.pageNum.value, pageSize: pager.pageSize.value })
    tasks.value = data?.list || []
    pager.total.value = Number(data?.total || 0)
  } finally {
    loading.value = false
  }
}
async function runPreservation() {
  if (!canCreate.value) return
  try {
    await ElMessageBox.confirm('将对符合条件的档案逐卷执行长期保存检查，并回写档案状态。确认执行？', '执行长期保存', { type: 'warning' })
  } catch {
    return
  }
  running.value = true
  try {
    const task = await preservationApi.run(runForm.value)
    ElMessage.success(`执行完成：${task.totalCount} 卷，通过 ${task.passedCount}，失败 ${task.failedCount}`)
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
  checkPager.resetPage()
  await loadChecks()
}
async function loadChecks() {
  if (!current.value) return
  detailLoading.value = true
  try {
    const data = await preservationApi.checks(current.value.id, {
      pageNum: checkPager.pageNum.value,
      pageSize: checkPager.pageSize.value,
      result: resultFilter.value || undefined,
    })
    checks.value = data?.list || []
    checkPager.total.value = Number(data?.total || 0)
  } finally {
    detailLoading.value = false
  }
}
async function exportTask(task) {
  if (!task) return
  const blob = await preservationApi.exportCsv(task.id)
  saveBlob(blob, `长期保存报告-${task.taskNo || task.id}.csv`)
}

onMounted(loadTasks)
</script>

<style scoped>
.preservation-page { padding: 20px 24px 40px; }
.preservation-eyebrow { font-size: 12px; letter-spacing: .18em; color: #7a8b90; text-transform: uppercase; }
.preservation-head h1 { margin: 6px 0 8px; font-size: 26px; color: #17343b; }
.preservation-head p { margin: 0; color: #5c7076; font-size: 13px; max-width: 860px; }
.preservation-run { margin-top: 16px; background: linear-gradient(135deg, #f2f8f8, #fff); border: 1px solid rgba(31, 122, 140, .18); border-radius: 14px; padding: 14px 18px; }
.preservation-run__form { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; }
.preservation-run__actions { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-top: 6px; }
.preservation-run__actions small { color: #7a8b90; font-size: 12px; }
.preservation-tasks { margin-top: 18px; background: #fff; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; padding: 16px 18px; }
.preservation-section-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px; }
.preservation-section-head > div { display: flex; flex-direction: column; gap: 3px; }
.preservation-section-head span { font-size: 14px; font-weight: 600; color: #17343b; }
.preservation-section-head small { font-size: 12px; color: #7a8b90; }
.is-pass { color: #1f7a4d; font-weight: 600; }
.is-fail { color: #c0392b; font-weight: 600; }
.preservation-detail__toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; gap: 10px; }
</style>
