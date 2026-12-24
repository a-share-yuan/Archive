<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="m-page">
    <div class="m-page-head">
      <div>
        <h1>调阅</h1>
        <p>查看调阅申请与批准结果；批准后可在线浏览授权范围内的卷内文件。</p>
      </div>
      <el-button size="small" icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div v-if="!canList" class="m-notice">当前账号没有调阅申请查看权限，请联系档案管理员授权。</div>

    <template v-else>
      <div class="m-segment" role="tablist" aria-label="调阅范围">
        <button type="button" :class="{ 'is-active': mode === 'mine' }" @click="setMode('mine')">我的申请</button>
        <button type="button" :class="{ 'is-active': mode === 'all' }" @click="setMode('all')">全部可读</button>
      </div>

      <div class="m-notice" v-if="canRequest">
        需要新的调阅？先到「库位」查询档案位置，再对目标档案发起调阅申请。
        <el-button link type="primary" @click="router.push('/m/shelf')">去库位查询</el-button>
      </div>

      <div v-if="loading && !rows.length" class="m-empty">正在读取调阅申请…</div>
      <div v-else-if="!rows.length" class="m-empty">{{ mode === 'mine' ? '暂无本人发起的调阅申请' : '暂无调阅申请' }}</div>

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
            <dt>审批时间</dt><dd>{{ formatDateTime(row.approvedAt) || '—' }}</dd>
            <dt>取阅时间</dt><dd>{{ formatDateTime(row.accessedAt) || '尚未取阅' }}</dd>
            <dt>申请介质</dt><dd>{{ mediumLabel(row.accessMedium) }}</dd>
          </div>

          <div class="m-row__actions">
            <el-button v-if="expandedId !== row.id" link type="primary" @click="toggle(row)">查看详情</el-button>
            <el-button v-if="canViewFiles(row)" type="primary" size="small" :loading="busyId === row.id"
                       @click="viewFiles(row)">查看授权档案</el-button>
          </div>
        </article>
      </div>
    </template>

    <FileViewer ref="viewer" />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import FileViewer from '@/components/FileViewer.vue'
import { archiveAccessApi } from '@/api/archive'
import { store } from '@/api/http'
import { hasPerm } from '@/utils/perm'
import { formatDateTime } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const canList = hasPerm('compliance:archiveaccess:list')
const canRequest = hasPerm('compliance:archiveaccess:request')
const currentUserId = store.user?.userId ?? store.user?.id ?? 0
const initialId = Number(route.query.id || 0)
const mode = ref('mine')
const loading = ref(false)
const busyId = ref(0)
const rows = ref([])
const expandedId = ref(initialId)
const viewer = ref(null)

async function load() {
  if (!canList) return
  loading.value = true
  try {
    if (mode.value === 'mine') {
      rows.value = await archiveAccessApi.myRequests(currentUserId) || []
    } else {
      const result = await archiveAccessApi.pendingPage({ pageNum: 1, pageSize: 50, status: 'ALL' })
      rows.value = result.list || []
    }
    if (expandedId.value && !rows.value.some((row) => row.id === expandedId.value)) expandedId.value = 0
  } catch (e) {
    ElMessage.error(e?.message || '调阅申请读取失败')
  } finally {
    loading.value = false
  }
}

async function setMode(value) {
  if (mode.value === value) return
  mode.value = value
  expandedId.value = 0
  await load()
}

function toggle(row) {
  expandedId.value = expandedId.value === row.id ? 0 : row.id
}

function canViewFiles(row) {
  // 授予（grantedAt）才是可读闸门；批准后未授予时按钮不应出现
  if (!row || row.approvalStatus !== 'APPROVED' || !row.grantedAt || row.accessMedium === 'PHYSICAL') return false
  if (!canRequest) return false
  return String(row.requesterId) === String(currentUserId) || hasPerm('compliance:archive:list')
}

async function viewFiles(row) {
  busyId.value = row.id
  try {
    const files = await archiveAccessApi.files(row.id)
    const list = (files || []).filter((file) => file && file.fileId !== null && file.fileId !== undefined)
    if (!list.length) {
      ElMessage.info('该档案暂无可在线浏览的电子文件')
      return
    }
    const opts = {}
    const ids = []
    list.forEach((file) => {
      if (ids.some((id) => String(id) === String(file.fileId))) return
      ids.push(file.fileId)
      const localFile = String(file.fileId).startsWith('local:')
      const localId = localFile ? String(file.fileId).slice('local:'.length) : null
      opts[file.fileId] = {
        ...file,
        name: file.fileName || '未命名附件',
        source: localFile ? '本系统上传' : '调阅授权文件',
        ...(localFile
          ? { url: `/api/tenant/compliance/archive-access/${row.id}/local-files/${localId}/download` }
          : { tokenProvider: (fileId) => archiveAccessApi.fileToken(row.id, fileId) }),
        access: { recorded: true, source: '调阅授权', note: '取阅时间由服务端记录，取流操作记入操作日志。' },
      }
    })
    viewer.value?.open(ids, `调阅档案 - ${row.archiveTitle || row.archiveNo || `#${row.archiveId}`}`, opts)
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '授权档案读取失败')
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

onMounted(async () => {
  await load()
  if (initialId && !rows.value.some((row) => row.id === initialId)) {
    mode.value = 'all'
    await load()
    expandedId.value = initialId
  }
})
</script>
