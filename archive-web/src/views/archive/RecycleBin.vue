<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="recycle-page">
    <header class="recycle-head">
      <div>
        <span class="recycle-eyebrow">回收站</span>
        <h1>误删附件，30 天内还能找回来</h1>
        <p>附件删除后先进入回收站，保留原附件 ID、件内角色与顺序；恢复后重新挂回原件并重算案卷完整性快照。</p>
      </div>
      <div class="recycle-head__actions">
        <el-button :loading="loading" @click="loadList"><el-icon><Refresh /></el-icon>刷新</el-button>
      </div>
    </header>

    <section class="recycle-panel">
      <header class="recycle-panel__head">
        <div><span>已删除附件</span><small>保留 {{ KEEP_DAYS }} 天 · 共 {{ pager.total.value }} 条</small></div>
        <el-alert type="info" :closable="false" show-icon title="永久清除会同时清理物理文件或对象存储对象，不可恢复。" />
      </header>
      <el-table :data="rows" v-loading="loading" row-key="id" size="small" empty-text="回收站为空">
        <el-table-column prop="fileName" label="文件名" min-width="220" show-overflow-tooltip />
        <el-table-column label="原案卷" width="120" align="center">
          <template #default="{ row }">#{{ row.archiveId }}</template>
        </el-table-column>
        <el-table-column label="所属件" width="100" align="center">
          <template #default="{ row }">{{ row.itemId ? `#${row.itemId}` : '卷级附件' }}</template>
        </el-table-column>
        <el-table-column label="件内角色" width="110" align="center">
          <template #default="{ row }">{{ roleLabel(row.docRole) }}</template>
        </el-table-column>
        <el-table-column label="大小" width="90" align="right">
          <template #default="{ row }">{{ formatSize(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="删除时间" width="160" align="center">
          <template #default="{ row }">{{ formatTime(row.deletedAt) }}</template>
        </el-table-column>
        <el-table-column label="剩余可恢复" width="110" align="center">
          <template #default="{ row }"><el-tag size="small" :type="remainingDays(row) <= 3 ? 'danger' : 'info'">{{ remainingDays(row) }} 天</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="170" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canRestore" link type="primary" size="small" :disabled="remainingDays(row) <= 0"
                       @click="restore(row)">恢复</el-button>
            <el-button v-if="canPurge" link type="danger" size="small" @click="purge(row)">永久清除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <TablePager :pager="pager" @change="loadList" />
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { archiveAttachmentApi } from '@/api/archive'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'
import { useTablePager } from '@/composables/useTablePager'

const KEEP_DAYS = 30
const ROLE_LABELS = { VOUCHER: '记账凭证', EXPENSE: '报销单', INVOICE: '发票', CONTRACT: '合同', OTHER: '其他附件' }
const canRestore = computed(() => hasPerm('compliance:archiveattachment:create'))
const canPurge = computed(() => hasPerm('compliance:archiveattachment:delete'))
const rows = ref([])
const loading = ref(false)
const pager = useTablePager()

function roleLabel(role) {
  return ROLE_LABELS[role] || role || '其他附件'
}
function formatSize(size) {
  const n = Number(size)
  if (!Number.isFinite(n)) return '—'
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / 1024 / 1024).toFixed(1)} MB`
}
function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}
function remainingDays(row) {
  if (!row?.deletedAt) return KEEP_DAYS
  const deleted = new Date(String(row.deletedAt).replace(' ', 'T')).getTime()
  if (!Number.isFinite(deleted)) return KEEP_DAYS
  const deadline = deleted + KEEP_DAYS * 86400000
  return Math.max(0, Math.ceil((deadline - Date.now()) / 86400000))
}
async function loadList() {
  loading.value = true
  try {
    const data = await archiveAttachmentApi.recycle({
      pageNum: pager.pageNum.value,
      pageSize: pager.pageSize.value,
    })
    rows.value = data?.list || []
    pager.total.value = Number(data?.total || 0)
  } catch (e) {
    ElMessage.error(e?.message || '回收站加载失败')
  } finally {
    loading.value = false
  }
}
async function restore(row) {
  try {
    await ElMessageBox.confirm(`恢复后将重新挂回案卷 #${row.archiveId}${row.itemId ? ` 的第 #${row.itemId} 件` : '（卷级附件）'}，确认恢复「${row.fileName}」？`, '恢复附件', { type: 'warning' })
  } catch {
    return
  }
  try {
    await archiveAttachmentApi.restore(row.id, row.archiveId)
    ElMessage.success('附件已恢复到原案卷')
    await loadList()
  } catch (e) {
    ElMessage.error(e?.message || '恢复失败')
  }
}
async function purge(row) {
  try {
    await ElMessageBox.confirm(`永久清除「${row.fileName}」后数据库记录与物理文件均不可恢复，确认清除？`, '永久清除附件', { type: 'error', confirmButtonText: '永久清除' })
  } catch {
    return
  }
  try {
    await archiveAttachmentApi.purge(row.id)
    ElMessage.success('已永久清除')
    await loadList()
  } catch (e) {
    ElMessage.error(e?.message || '清除失败')
  }
}

onMounted(loadList)
</script>

<style scoped>
.recycle-page { display: flex; flex-direction: column; gap: 16px; padding-bottom: 24px; color: #243d3b; }
.recycle-head { display: flex; gap: 20px; align-items: center; justify-content: space-between; padding: 8px 2px 2px; }
.recycle-eyebrow { color: #246e67; font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.recycle-head h1 { margin: 7px 0 8px; font-size: clamp(24px, 2.3vw, 34px); line-height: 1.2; letter-spacing: -.04em; }
.recycle-head p { margin: 0; color: #71817d; font-size: 13px; line-height: 1.7; }
.recycle-head__actions { display: flex; gap: 9px; flex-shrink: 0; }
.recycle-panel { min-width: 0; overflow: hidden; border: 1px solid rgba(39, 73, 68, .12); border-radius: 18px; background: rgba(255, 255, 252, .92); box-shadow: 0 10px 30px rgba(29, 55, 58, .05); }
.recycle-panel__head { display: flex; gap: 12px; align-items: center; justify-content: space-between; min-height: 66px; padding: 14px 18px; border-bottom: 1px solid rgba(39, 73, 68, .12); }
.recycle-panel__head > div:first-child { display: flex; flex-direction: column; gap: 5px; }
.recycle-panel__head span { font-size: 14px; font-weight: 800; }
.recycle-panel__head small { color: #71817d; font-size: 10px; }
@media (max-width: 980px) {
  .recycle-head, .recycle-panel__head { align-items: flex-start; flex-direction: column; }
}
</style>
