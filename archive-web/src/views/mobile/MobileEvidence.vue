<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="m-page">
    <div class="m-page-head">
      <div>
        <h1>取证包</h1>
        <p>查看本租户已生成的取证包，下载时可填写调阅用途，包内会写入受控水印与下载留痕。</p>
      </div>
      <el-button size="small" icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div v-if="!canRead" class="m-notice">当前账号没有取证包查看权限，请联系档案管理员授权。</div>

    <template v-else>
      <div v-if="loading && !rows.length" class="m-empty">正在读取取证包…</div>
      <div v-else-if="!rows.length" class="m-empty">暂无取证包</div>

      <div class="m-list">
        <article v-for="row in rows" :key="row.id" class="m-row">
          <div class="m-row__top">
            <strong>{{ row.packageName || row.packageNo }}</strong>
            <el-tag size="small" :type="statusType(row.buildStatus)" effect="plain">{{ statusLabel(row.buildStatus) }}</el-tag>
          </div>
          <div class="m-row__meta">
            <span>包号：<b>{{ row.packageNo || '—' }}</b></span>
            <span>{{ row.itemCount || 0 }} 张凭证 / {{ row.fileCount || 0 }} 个入包文件</span>
          </div>
          <div class="m-row__meta">
            <span v-if="row.createdAt">生成于 {{ formatDateTime(row.createdAt) }}</span>
            <span v-else class="m-muted">生成时间未知</span>
          </div>
          <div class="m-row__actions">
            <el-button v-if="row.buildStatus === 'READY'" type="primary" size="small" :loading="downloadingId === row.id"
                       @click="download(row)">下载取证包</el-button>
            <span v-else class="m-muted">{{ row.buildStatus === 'FAILED' ? '构建失败，无法下载' : '打包中，暂不可下载' }}</span>
          </div>
        </article>
      </div>
    </template>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { evidenceApi } from '@/api/archive'
import { hasPerm } from '@/utils/perm'
import { formatDateTime } from '@/utils/format'

const canRead = hasPerm('compliance:archive:list')
const loading = ref(false)
const downloadingId = ref(0)
const rows = ref([])

async function load() {
  if (!canRead) return
  loading.value = true
  try {
    rows.value = await evidenceApi.list() || []
  } catch (e) {
    ElMessage.error(e?.message || '取证包读取失败')
  } finally {
    loading.value = false
  }
}

async function download(row) {
  let purpose
  try {
    const { value } = await ElMessageBox.prompt('取证包将写入受控水印与下载留痕，请填写本次调阅用途', '下载取证包', {
      confirmButtonText: '确认下载',
      cancelButtonText: '取消',
      inputPlaceholder: '如：2026 年度外部审计 / 税务稽查 / 内控检查',
      inputValidator: (v) => (!!v && v.trim().length >= 2) || '请填写用途（至少 2 个字）',
    })
    purpose = value.trim()
  } catch (e) {
    return
  }
  downloadingId.value = row.id
  try {
    const blob = await evidenceApi.print(row.packageNo, purpose)
    if (!blob?.size) throw new Error('取证包内容为空')
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = `${row.packageNo}.zip`
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    ElMessage.success('取证包已下载')
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '取证包下载失败')
  } finally {
    downloadingId.value = 0
  }
}

function statusLabel(status) {
  return ({ READY: '可下载', BUILDING: '打包中', FAILED: '构建失败' })[status] || status || '未知'
}

function statusType(status) {
  return ({ READY: 'success', BUILDING: 'warning', FAILED: 'danger' })[status] || 'info'
}

onMounted(load)
</script>
