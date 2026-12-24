<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="audit-page archive-page">
    <header class="audit-head">
      <div>
        <span class="audit-eyebrow">安全审计员工作区</span>
        <h1>操作审计与完整性验证</h1>
        <p>审计记录按租户追加写入，每行包含前序哈希、行哈希和数字签名；验证操作不会改写审计链。</p>
      </div>
      <div class="audit-seal" aria-hidden="true"><el-icon><Lock /></el-icon><span>APPEND ONLY</span><strong>{{ verification?.operationCount ?? '—' }}</strong><small>操作记录</small></div>
    </header>

    <section class="audit-status" :class="{ 'is-invalid': verification?.valid === false }" aria-live="polite">
      <div class="audit-status__mark"><el-icon><CircleCheck v-if="verification?.valid" /><WarningFilled v-else /></el-icon></div>
      <div class="audit-status__body">
        <strong>{{ verification ? (verification.valid ? '审计哈希链完整' : '检测到审计链异常') : '等待完整性验证' }}</strong>
        <p v-if="verification">已校验 {{ verification.checkedRows }} 行，当前链尾序号 {{ verification.lastSeq }}。</p>
        <p v-else>请执行验证，系统将逐行核对序号、前序哈希、行哈希与数字签名。</p>
        <ul v-if="verification?.issues?.length" class="audit-issues">
          <li v-for="issue in verification.issues" :key="issue">{{ issue }}</li>
        </ul>
      </div>
      <el-button type="primary" :loading="verifying" @click="verify"><el-icon><CircleCheck /></el-icon>验证审计链</el-button>
    </section>

    <section class="audit-toolbar archive-panel">
      <div class="audit-filters">
        <el-input v-model="query.username" placeholder="操作账号" clearable @keyup.enter="search" />
        <el-input v-model="query.module" placeholder="业务模块" clearable @keyup.enter="search" />
        <el-select v-model="query.result" placeholder="执行结果" clearable style="width: 150px">
          <el-option label="成功" value="SUCCESS" />
          <el-option label="失败" value="FAILURE" />
        </el-select>
        <el-button type="primary" @click="search"><el-icon><Search /></el-icon>查询</el-button>
      </div>
      <el-button :loading="loading" @click="load"><el-icon><RefreshRight /></el-icon>刷新</el-button>
    </section>

    <section class="audit-ledger archive-panel">
      <header class="audit-ledger__head">
        <div><h2>操作审计台账</h2><p>展开行可核对完整哈希与签名。</p></div>
        <el-tag type="info" effect="plain">共 {{ total }} 条</el-tag>
      </header>
      <el-table v-loading="loading" :data="rows" row-key="id" empty-text="当前条件下没有操作审计记录">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="hash-detail">
              <div><span>前序哈希</span><code>{{ row.prevHash }}</code></div>
              <div><span>行哈希</span><code>{{ row.rowHash }}</code></div>
              <div><span>数字签名</span><code>{{ row.signature }}</code></div>
              <div v-if="row.errorMessage"><span>失败原因</span><strong>{{ row.errorMessage }}</strong></div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="链序号" width="90" align="center"><template #default="{ row }"><strong class="seq">{{ row.chainSeq }}</strong></template></el-table-column>
        <el-table-column label="时间" width="175"><template #default="{ row }">{{ row.createTime }}</template></el-table-column>
        <el-table-column label="操作账号" min-width="130"><template #default="{ row }"><strong>{{ row.username }}</strong></template></el-table-column>
        <el-table-column label="业务操作" min-width="170">
          <template #default="{ row }"><div class="operation"><span>{{ row.module }} · {{ row.operType }}</span><small>{{ row.description || '—' }}</small></div></template>
        </el-table-column>
        <el-table-column label="目标" min-width="220" show-overflow-tooltip><template #default="{ row }">{{ row.target || '—' }}</template></el-table-column>
        <el-table-column label="来源" width="130"><template #default="{ row }">{{ row.ip || '—' }}</template></el-table-column>
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }"><el-tag :type="row.success ? 'success' : 'danger'" size="small">{{ row.success ? '成功' : '失败' }}</el-tag></template>
        </el-table-column>
      </el-table>
      <div class="audit-ledger__footer">
        <span><el-icon><Lock /></el-icon>审计链只允许追加，页面不提供修改或删除入口</span>
        <el-pagination background layout="total, prev, pager, next" :total="total" :page-size="query.size" :current-page="query.page" @current-change="changePage" />
      </div>
    </section>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { CircleCheck, Lock, RefreshRight, Search, WarningFilled } from '@element-plus/icons-vue'
import { sysAuditChainVerify, sysAuditLogPage } from '../../api/auth'

const query = reactive({ username: '', module: '', result: '', page: 1, size: 20 })
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const verifying = ref(false)
const verification = ref(null)

async function load() {
  loading.value = true
  try {
    const data = await sysAuditLogPage(query)
    rows.value = data.records || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

async function verify() {
  verifying.value = true
  try {
    verification.value = await sysAuditChainVerify()
  } finally {
    verifying.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function changePage(page) {
  query.page = page
  load()
}

onMounted(() => { load(); verify() })
</script>

<style scoped>
.audit-page { min-width: 0; }
.audit-head { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 20px; }
.audit-eyebrow { display: block; margin-bottom: 7px; color: var(--el-color-primary); font-size: 11px; font-weight: 800; letter-spacing: .15em; }
.audit-head h1 { margin: 0; font-size: clamp(22px, 2.3vw, 32px); line-height: 1.3; }
.audit-head p { max-width: 780px; margin: 8px 0 0; color: var(--el-text-color-secondary); font-size: 13px; line-height: 1.8; }
.audit-seal { display: grid; place-items: center; flex: 0 0 136px; padding: 15px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 14px; box-shadow: inset 0 0 0 5px var(--el-bg-color-overlay); }
.audit-seal .el-icon { font-size: 21px; }
.audit-seal span, .audit-seal small { font-size: 9px; letter-spacing: .08em; }
.audit-seal strong { margin: 3px 0; font-size: 30px; line-height: 1.1; }
.audit-status { display: flex; align-items: center; gap: 15px; margin-bottom: 16px; padding: 18px; background: var(--el-color-success-light-9); border: 1px solid var(--el-color-success-light-7); border-radius: 12px; }
.audit-status.is-invalid { background: var(--el-color-danger-light-9); border-color: var(--el-color-danger-light-7); }
.audit-status__mark { display: grid; place-items: center; flex: 0 0 46px; height: 46px; color: var(--el-color-success); background: var(--el-bg-color-overlay); border-radius: 50%; font-size: 25px; }
.is-invalid .audit-status__mark { color: var(--el-color-danger); }
.audit-status__body { min-width: 0; flex: 1; }
.audit-status__body strong { font-size: 15px; }
.audit-status__body p { margin: 5px 0 0; color: var(--el-text-color-regular); font-size: 12px; }
.audit-issues { margin: 9px 0 0; padding-left: 20px; color: var(--el-color-danger); font-size: 12px; line-height: 1.7; }
.audit-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 14px; margin-bottom: 16px; padding: 14px 16px; }
.audit-filters { display: flex; flex-wrap: wrap; gap: 9px; }
.audit-filters .el-input { width: 190px; }
.audit-ledger { min-width: 0; overflow: hidden; }
.audit-ledger__head { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 17px 18px; border-bottom: 1px solid var(--el-border-color-lighter); }
.audit-ledger__head h2 { margin: 0; font-size: 15px; }
.audit-ledger__head p { margin: 4px 0 0; color: var(--el-text-color-secondary); font-size: 11px; }
.audit-ledger__footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 14px 18px; border-top: 1px solid var(--el-border-color-lighter); }
.audit-ledger__footer > span { display: flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 11px; }
.seq { font-variant-numeric: tabular-nums; }
.operation span, .operation small { display: block; }
.operation span { font-size: 12px; font-weight: 600; }
.operation small { margin-top: 4px; overflow: hidden; color: var(--el-text-color-secondary); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.hash-detail { display: grid; gap: 9px; padding: 14px 24px; background: var(--el-fill-color-light); }
.hash-detail > div { display: grid; grid-template-columns: 90px minmax(0, 1fr); gap: 12px; font-size: 11px; }
.hash-detail span { color: var(--el-text-color-secondary); }
.hash-detail code, .hash-detail strong { overflow-wrap: anywhere; font-family: ui-monospace, SFMono-Regular, Consolas, monospace; font-size: 11px; font-weight: 500; }
@media (max-width: 900px) {
  .audit-toolbar { align-items: flex-start; flex-direction: column; }
  .audit-filters { width: 100%; }
  .audit-filters .el-input { flex: 1; width: auto; }
}
@media (max-width: 640px) {
  .audit-head { align-items: flex-start; }
  .audit-seal { display: none; }
  .audit-status { align-items: flex-start; flex-wrap: wrap; }
  .audit-status__body { flex-basis: calc(100% - 64px); }
  .audit-status > .el-button { width: 100%; }
  .audit-ledger__head, .audit-ledger__footer { align-items: flex-start; flex-direction: column; }
  .hash-detail { padding: 12px; }
  .hash-detail > div { grid-template-columns: 1fr; gap: 4px; }
}
</style>
