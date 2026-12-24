<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="m-page">
    <div class="m-page-head">
      <div>
        <h1>审批</h1>
        <p>处理调阅申请；审批结论与桌面端一致并写入操作审计。</p>
      </div>
      <el-button size="small" icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div v-if="!canList" class="m-notice">当前账号没有调阅申请查看权限，请联系档案管理员授权。</div>

    <template v-else>
      <div class="m-segment" role="tablist" aria-label="审批状态筛选">
        <button type="button" :class="{ 'is-active': status === 'PENDING' }" @click="setStatus('PENDING')">待审批</button>
        <button type="button" :class="{ 'is-active': status === 'ALL' }" @click="setStatus('ALL')">全部申请</button>
      </div>

      <div v-if="loading && !rows.length" class="m-empty">正在读取调阅申请…</div>
      <div v-else-if="!rows.length" class="m-empty">{{ status === 'PENDING' ? '当前没有待审批的调阅申请' : '暂无调阅申请' }}</div>

      <div class="m-list">
        <article v-for="row in rows" :key="row.id" class="m-row">
          <div class="m-row__top" @click="toggle(row)">
            <strong>{{ row.accessNo || `调阅申请 #${row.id}` }}</strong>
            <el-tag size="small" :type="statusType(row.approvalStatus)" effect="plain">{{ statusLabel(row.approvalStatus) }}</el-tag>
          </div>
          <div class="m-row__meta" @click="toggle(row)">
            <span>档案：<b>{{ row.archiveTitle || row.archiveNo || `#${row.archiveId}` }}</b></span>
            <span>申请人：<b>{{ row.requesterName || row.requesterUserName || `#${row.requesterId}` }}</b></span>
            <span>{{ typeLabel(row.accessType) }} · {{ mediumLabel(row.accessMedium) }}</span>
            <span v-if="row.createTime">{{ formatDateTime(row.createTime) }}</span>
          </div>
          <p class="m-row__reason" @click="toggle(row)">{{ row.accessReason || '（未填写申请理由）' }}</p>

          <div v-if="expandedId === row.id" class="m-detail">
            <dt>档案编号</dt><dd>{{ row.archiveNo || '—' }}</dd>
            <dt>审 批 人</dt><dd>{{ row.approverName || (row.approverId ? `#${row.approverId}` : '—') }}</dd>
            <dt>审批时间</dt><dd>{{ formatDateTime(row.approvedAt) || '—' }}</dd>
            <dt>取阅时间</dt><dd>{{ formatDateTime(row.accessedAt) || '尚未取阅' }}</dd>
            <dt>申请介质</dt><dd>{{ mediumLabel(row.accessMedium) }}</dd>
          </div>

          <div class="m-row__actions">
            <el-button v-if="expandedId !== row.id" link type="primary" @click="toggle(row)">查看详情</el-button>
            <template v-if="canApprove && row.approvalStatus === 'PENDING'">
              <el-button type="danger" plain size="small" :loading="busyId === row.id" @click="decide(row, false)">驳回</el-button>
              <el-button type="success" size="small" :loading="busyId === row.id" @click="decide(row, true)">批准</el-button>
            </template>
          </div>
        </article>
      </div>
    </template>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { archiveAccessApi } from '@/api/archive'
import { store } from '@/api/http'
import { hasPerm } from '@/utils/perm'
import { formatDateTime } from '@/utils/format'

const route = useRoute()
const canList = hasPerm('compliance:archiveaccess:list')
const canApprove = hasPerm('compliance:archiveaccess:approve')
const currentUserId = store.user?.userId ?? store.user?.id ?? 0
const initialId = Number(route.query.id || 0)
const status = ref(initialId ? 'ALL' : 'PENDING')
const loading = ref(false)
const busyId = ref(0)
const rows = ref([])
const expandedId = ref(initialId)

async function load() {
  if (!canList) return
  loading.value = true
  try {
    const result = await archiveAccessApi.pendingPage({ pageNum: 1, pageSize: 50, status: status.value })
    rows.value = result.list || []
    if (expandedId.value && !rows.value.some((row) => row.id === expandedId.value)) expandedId.value = 0
  } catch (e) {
    ElMessage.error(e?.message || '调阅申请读取失败')
  } finally {
    loading.value = false
  }
}

function setStatus(value) {
  if (status.value === value) return
  status.value = value
  expandedId.value = 0
  load()
}

function toggle(row) {
  expandedId.value = expandedId.value === row.id ? 0 : row.id
}

async function decide(row, approved) {
  try {
    await ElMessageBox.confirm(
      approved ? '确认批准该调阅申请？' : '驳回后本次申请不再开放档案内容，是否继续？',
      approved ? '批准调阅申请' : '驳回调阅申请',
      { type: approved ? 'success' : 'warning', confirmButtonText: approved ? '批准' : '驳回', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  busyId.value = row.id
  try {
    await archiveAccessApi.approve(row.id, currentUserId, approved)
    ElMessage.success(approved ? '调阅申请已批准' : '调阅申请已驳回')
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '审批失败')
  } finally {
    busyId.value = 0
  }
}

function statusLabel(status) {
  return ({ PENDING: '待审批', APPROVED: '已批准', REJECTED: '已驳回' })[status] || status || '未知'
}

function statusType(status) {
  return ({ PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' })[status] || 'info'
}

function typeLabel(type) {
  return ({ READ: '查阅', VIEW: '查阅', COPY: '复制副本' })[type] || type || '—'
}

function mediumLabel(medium) {
  return medium === 'PHYSICAL' ? '实物调阅' : '电子调阅'
}

onMounted(load)
</script>
