<!-- SPDX-License-Identifier: AGPL-3.0-or-later
     Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="login-log-manage archive-page">
    <header class="log-head">
      <div>
        <span class="log-eyebrow">登录访问追溯</span>
        <h1>让每一次系统访问都有清晰、可核对的事件回执</h1>
        <p>登录成功、失败与登出事件按服务端顺序倒序展示；账号和结果筛选直接提交分页查询。</p>
      </div>
      <div class="log-head__seal" aria-hidden="true"><span>查询日志</span><strong>{{ total }}</strong><small>ACCESS LEDGER</small></div>
    </header>

    <section class="log-metrics" aria-label="登录日志概览">
      <article><span class="log-metric__icon"><Document /></span><div><span>查询总量</span><strong>{{ total }}</strong><small>符合当前筛选条件</small></div></article>
      <article class="is-success"><span class="log-metric__icon"><CircleCheck /></span><div><span>本页成功</span><strong>{{ pageSuccessCount }}</strong><small>当前页访问已放行</small></div></article>
      <article class="is-failure"><span class="log-metric__icon"><CircleClose /></span><div><span>本页失败</span><strong>{{ pageFailureCount }}</strong><small>当前页访问被拦截</small></div></article>
      <article class="is-account"><span class="log-metric__icon"><User /></span><div><span>本页账号</span><strong>{{ pageAccountCount }}</strong><small>当前页去重登录名</small></div></article>
    </section>

    <section class="log-toolbar archive-panel">
      <div class="log-filters">
        <label><span>登录账号</span><el-input v-model="query.username" placeholder="输入用户名检索" clearable @keyup.enter="search"><template #prefix><el-icon><User /></el-icon></template></el-input></label>
        <label><span>访问结果</span><el-select v-model="query.result" placeholder="全部结果" clearable style="width: 150px"><el-option label="成功" value="SUCCESS" /><el-option label="失败" value="FAILURE" /></el-select></label>
        <el-button type="primary" @click="search"><el-icon><Search /></el-icon>查询</el-button>
        <el-button @click="reset"><el-icon><RefreshRight /></el-icon>重置</el-button>
      </div>
      <div class="log-toolbar__actions"><span><el-icon><Lock /></el-icon>日志只读，不提供修改或删除</span><el-button :loading="loading" @click="load"><el-icon><RefreshRight /></el-icon>刷新</el-button></div>
    </section>

    <section class="log-ledger archive-panel" aria-label="登录访问簿">
      <header class="log-ledger__head">
        <div><span class="log-ledger__mark"><el-icon><Tickets /></el-icon></span><div><h2>登录访问簿</h2><p>{{ filterSummary }} · 当前页 {{ rows.length }} 条事件</p></div></div>
        <div class="log-ledger__legend"><span class="is-success"><i />成功</span><span class="is-failure"><i />失败</span></div>
      </header>

      <div v-loading="loading" class="log-ledger__body">
        <div v-if="!loading && !rows.length" class="log-empty"><el-icon><Document /></el-icon><strong>没有匹配的登录事件</strong><span>请调整账号或结果筛选后重新查询。</span><el-button @click="reset">清除筛选</el-button></div>
        <div v-else class="log-timeline">
          <article v-for="(row, index) in rows" :key="row.id" class="log-event" :class="isSuccess(row) ? 'is-success' : 'is-failure'">
            <div class="log-event__rail"><span>{{ String(index + 1 + (query.page - 1) * query.size).padStart(2, '0') }}</span><i /></div>
            <div class="log-event__ticket">
              <div class="log-event__status"><span class="log-event__icon"><el-icon><CircleCheck v-if="isSuccess(row)" /><CircleClose v-else /></el-icon></span><div><span>{{ isSuccess(row) ? '访问已放行' : '访问被拦截' }}</span><h3>{{ row.username || '未知账号' }}</h3></div><el-tag :type="isSuccess(row) ? 'success' : 'danger'" effect="plain">{{ isSuccess(row) ? '成功' : '失败' }}</el-tag></div>
              <div class="log-event__time"><el-icon><Clock /></el-icon><time>{{ formatTime(row.createTime) }}</time></div>
              <div class="log-event__network"><span><el-icon><Location /></el-icon><b>来源地址</b><code>{{ row.ip || '未登记' }}</code></span><span><el-icon><Monitor /></el-icon><b>事件类型</b><code>{{ eventType(row) }}</code></span></div>
              <p class="log-event__message"><el-icon><InfoFilled /></el-icon><span>{{ row.message || (isSuccess(row) ? '身份验证通过，访问已放行。' : '身份验证未通过，访问已拦截。') }}</span></p>
              <footer><span><i />{{ isSuccess(row) ? 'ACCESS GRANTED' : 'ACCESS BLOCKED' }}</span><el-button link type="primary" @click="openDetail(row)">查看事件回执<el-icon><ArrowRight /></el-icon></el-button></footer>
            </div>
          </article>
        </div>
      </div>

      <footer class="log-ledger__footer"><span><el-icon><InfoFilled /></el-icon>概览中的成功、失败与账号数仅统计当前页</span><div class="log-pager"><el-select v-model="query.size" style="width: 105px" @change="changeSize"><el-option v-for="size in [10, 20, 50]" :key="size" :label="`${size} 条/页`" :value="size" /></el-select><el-pagination background layout="total, prev, pager, next" :total="total" :page-size="query.size" :current-page="query.page" @current-change="changePage" /></div></footer>
    </section>

    <WorkPanel v-model="detailVisible" title="登录事件回执" size="min(680px, 100vw)">
      <div v-if="current" class="log-receipt" :class="isSuccess(current) ? 'is-success' : 'is-failure'">
        <header class="log-receipt__head"><span>ARCHIVE ACCESS RECEIPT</span><strong>{{ isSuccess(current) ? 'ACCESS GRANTED' : 'ACCESS BLOCKED' }}</strong><small>只读事件凭证</small></header>
        <div class="log-receipt__stamp"><el-icon><CircleCheck v-if="isSuccess(current)" /><CircleClose v-else /></el-icon><span>{{ isSuccess(current) ? '验证通过' : '验证未通过' }}</span></div>
        <section class="log-receipt__identity"><span class="log-receipt__avatar">{{ accountMark(current.username) }}</span><div><span>登录账号</span><h3>{{ current.username || '未知账号' }}</h3><code>{{ eventType(current) }}</code></div></section>
        <dl class="log-receipt__meta">
          <div><dt><el-icon><Clock /></el-icon>事件时间</dt><dd>{{ formatTime(current.createTime) }}</dd></div>
          <div><dt><el-icon><Location /></el-icon>来源地址</dt><dd><code>{{ current.ip || '未登记' }}</code></dd></div>
          <div><dt><el-icon><Connection /></el-icon>结果编码</dt><dd><code>{{ current.result || 'UNKNOWN' }}</code></dd></div>
          <div><dt><el-icon><Document /></el-icon>事件类型</dt><dd>{{ eventType(current) }}</dd></div>
        </dl>
        <section class="log-receipt__message"><span>事件说明</span><p>{{ current.message || (isSuccess(current) ? '身份验证通过，访问已放行。' : '身份验证未通过，访问已拦截。') }}</p></section>
        <div class="log-receipt__cut"><span /><i /><span /></div>
        <footer><span class="log-receipt__barcode" /><div><strong>{{ isSuccess(current) ? '成功进入系统' : '未获得系统访问' }}</strong><small>本回执由登录日志自动生成</small></div></footer>
        <p class="log-receipt__hint"><el-icon><Lock /></el-icon>登录日志由认证服务自动写入，此页面仅提供只读查询与核对。</p>
      </div>
      <template #footer><el-button @click="detailVisible = false">关闭</el-button></template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import {
  ArrowRight, CircleCheck, CircleClose, Clock, Connection, Document, InfoFilled,
  Location, Lock, Monitor, RefreshRight, Search, Tickets, User,
} from '@element-plus/icons-vue'
import { sysLoginLogPage } from '../../api/auth'
import WorkPanel from '@/components/common/WorkPanel.vue'

const query = reactive({ username: '', result: '', page: 1, size: 20 })
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const detailVisible = ref(false)
const current = ref(null)

const pageSuccessCount = computed(() => rows.value.filter(isSuccess).length)
const pageFailureCount = computed(() => rows.value.length - pageSuccessCount.value)
const pageAccountCount = computed(() => new Set(rows.value.map(row => row.username).filter(Boolean)).size)
const filterSummary = computed(() => {
  const parts = []
  if (query.username.trim()) parts.push(`账号包含“${query.username.trim()}”`)
  if (query.result) parts.push(query.result === 'SUCCESS' ? '成功事件' : '失败事件')
  return parts.length ? parts.join(' · ') : '全部登录事件'
})

function isSuccess(row) { return row?.result === 'SUCCESS' }
function formatTime(value) {
  if (!value) return '时间未登记'
  return String(value).replace('T', ' ').slice(0, 19)
}
function accountMark(username) { return String(username || 'UN').replace(/[^A-Za-z0-9]/g, '').slice(0, 2).toUpperCase() }
function eventType(row) {
  if (row?.message === '登出') return '账号登出'
  return isSuccess(row) ? '登录成功' : '登录失败'
}
async function load() {
  loading.value = true
  try {
    const data = await sysLoginLogPage({ ...query })
    rows.value = data?.records || []
    total.value = data?.total || 0
  } finally { loading.value = false }
}
function search() {
  query.page = 1
  load()
}
function reset() {
  query.username = ''
  query.result = ''
  query.page = 1
  load()
}
function changePage(page) {
  query.page = page
  load()
}
function changeSize() {
  query.page = 1
  load()
}
function openDetail(row) {
  current.value = row
  detailVisible.value = true
}

onMounted(load)
</script>

<style scoped>
.login-log-manage { min-width: 0; }
.log-head { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 22px; }
.log-head > div:first-child { min-width: 0; }
.log-eyebrow { display: block; margin-bottom: 8px; color: var(--el-color-primary); font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.log-head h1 { margin: 0; color: var(--el-text-color-primary); font-size: clamp(22px, 2.3vw, 32px); line-height: 1.3; }
.log-head p { max-width: 780px; margin: 9px 0 0; color: var(--el-text-color-secondary); font-size: 13px; line-height: 1.8; }
.log-head__seal { position: relative; display: grid; place-items: center; flex: 0 0 142px; min-height: 122px; padding: 14px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 14px; box-shadow: inset 0 0 0 5px var(--el-bg-color-overlay), 5px 6px 0 var(--el-color-primary-light-9); transform: rotate(-2deg); }
.log-head__seal::before, .log-head__seal::after { content: ''; position: absolute; top: 50%; width: 18px; border-top: 1px dashed var(--el-color-primary-light-5); }
.log-head__seal::before { left: -9px; } .log-head__seal::after { right: -9px; }
.log-head__seal span, .log-head__seal small { font-size: 10px; font-weight: 700; letter-spacing: .08em; }
.log-head__seal strong { font-size: 36px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.log-head__seal small { color: var(--el-text-color-secondary); font-size: 8px; }
.log-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin-bottom: 18px; }
.log-metrics article { display: flex; align-items: center; gap: 13px; min-width: 0; padding: 16px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; box-shadow: 0 7px 20px rgba(22, 46, 52, .04); }
.log-metric__icon { display: grid; place-items: center; flex: 0 0 42px; height: 42px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-8); border-radius: 10px; font-size: 21px; }
.log-metrics article > div { min-width: 0; }
.log-metrics article div > span, .log-metrics article small { display: block; color: var(--el-text-color-secondary); font-size: 11px; }
.log-metrics article strong { display: block; margin: 2px 0; font-size: 24px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.log-metrics article.is-success .log-metric__icon { color: var(--el-color-success); background: var(--el-color-success-light-9); }
.log-metrics article.is-failure .log-metric__icon { color: var(--el-color-danger); background: var(--el-color-danger-light-9); }
.log-metrics article.is-account .log-metric__icon { color: var(--el-color-warning); background: var(--el-color-warning-light-9); }
.log-toolbar { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; margin-bottom: 16px; padding: 14px 16px; }
.log-filters { display: flex; align-items: flex-end; gap: 10px; }
.log-filters label { display: grid; gap: 6px; }
.log-filters label > span { color: var(--el-text-color-secondary); font-size: 10px; font-weight: 700; }
.log-filters .el-input { width: 230px; }
.log-toolbar__actions { display: flex; align-items: center; gap: 10px; }
.log-toolbar__actions > span { display: flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 10px; }
.log-ledger { overflow: hidden; padding: 0; }
.log-ledger__head { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 16px 18px; background: linear-gradient(90deg, var(--el-color-primary-light-9), var(--el-bg-color-overlay)); border-bottom: 1px solid var(--el-border-color-lighter); }
.log-ledger__head > div:first-child { display: flex; align-items: center; gap: 12px; min-width: 0; }
.log-ledger__mark { display: grid; place-items: center; flex: 0 0 43px; height: 45px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-6); border-radius: 9px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); font-size: 22px; }
.log-ledger__head h2 { margin: 0; font-size: 16px; }
.log-ledger__head p { margin: 5px 0 0; color: var(--el-text-color-secondary); font-size: 10px; }
.log-ledger__legend { display: flex; align-items: center; gap: 13px; color: var(--el-text-color-secondary); font-size: 10px; }
.log-ledger__legend span { display: flex; align-items: center; gap: 5px; }
.log-ledger__legend i { width: 7px; height: 7px; border-radius: 50%; }
.log-ledger__legend .is-success i { background: var(--el-color-success); }
.log-ledger__legend .is-failure i { background: var(--el-color-danger); }
.log-ledger__body { min-height: 280px; padding: 18px; }
.log-timeline { position: relative; display: grid; gap: 12px; }
.log-timeline::before { content: ''; position: absolute; top: 24px; bottom: 24px; left: 24px; border-left: 1px dashed var(--el-color-primary-light-5); }
.log-event { position: relative; display: grid; grid-template-columns: 50px minmax(0, 1fr); gap: 12px; }
.log-event__rail { position: relative; z-index: 1; display: flex; align-items: flex-start; justify-content: center; padding-top: 18px; }
.log-event__rail span { display: grid; place-items: center; width: 30px; height: 30px; color: var(--el-text-color-secondary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color); border-radius: 50%; font-size: 9px; font-weight: 700; }
.log-event__rail i { position: absolute; top: 48px; width: 7px; height: 7px; background: var(--el-color-success); border: 2px solid var(--el-bg-color-overlay); border-radius: 50%; box-shadow: 0 0 0 2px var(--el-color-success-light-7); }
.log-event.is-failure .log-event__rail i { background: var(--el-color-danger); box-shadow: 0 0 0 2px var(--el-color-danger-light-7); }
.log-event__ticket { position: relative; min-width: 0; overflow: hidden; padding: 15px 17px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-left: 3px solid var(--el-color-success); border-radius: 10px; box-shadow: 0 4px 0 var(--el-fill-color-light); transition: border-color .18s ease, box-shadow .18s ease, transform .18s ease; }
.log-event.is-failure .log-event__ticket { border-left-color: var(--el-color-danger); }
.log-event__ticket::before, .log-event__ticket::after { content: ''; position: absolute; top: 52%; width: 10px; height: 10px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 50%; transform: translateY(-50%); }
.log-event__ticket::before { left: -6px; } .log-event__ticket::after { right: -6px; }
.log-event__ticket:hover { border-color: var(--el-color-primary-light-6); box-shadow: 0 8px 0 var(--el-color-primary-light-9); transform: translateY(-2px); }
.log-event__status { display: flex; align-items: center; gap: 10px; }
.log-event__icon { display: grid; place-items: center; flex: 0 0 39px; height: 42px; color: var(--el-color-success); background: var(--el-color-success-light-9); border: 1px solid var(--el-color-success-light-7); border-radius: 9px; font-size: 21px; }
.log-event.is-failure .log-event__icon { color: var(--el-color-danger); background: var(--el-color-danger-light-9); border-color: var(--el-color-danger-light-7); }
.log-event__status > div { min-width: 0; }
.log-event__status > div > span { color: var(--el-text-color-secondary); font-size: 9px; }
.log-event__status h3 { overflow: hidden; margin: 3px 0 0; font-size: 15px; text-overflow: ellipsis; white-space: nowrap; }
.log-event__status .el-tag { margin-left: auto; }
.log-event__time { position: absolute; top: 17px; right: 72px; display: flex; align-items: center; gap: 5px; color: var(--el-text-color-secondary); font-size: 10px; }
.log-event__network { display: flex; align-items: center; gap: 18px; margin: 13px 0 0 49px; color: var(--el-text-color-secondary); font-size: 10px; }
.log-event__network > span { display: flex; align-items: center; gap: 6px; min-width: 0; }
.log-event__network .el-icon { color: var(--el-color-primary); }
.log-event__network b { color: var(--el-text-color-placeholder); font-weight: 500; }
.log-event__network code { overflow: hidden; color: var(--el-text-color-regular); text-overflow: ellipsis; white-space: nowrap; }
.log-event__message { display: flex; align-items: flex-start; gap: 7px; margin: 12px 0 0 49px; padding: 9px 11px; color: var(--el-text-color-regular); background: var(--el-fill-color-light); border-radius: 7px; font-size: 11px; line-height: 1.6; }
.log-event__message .el-icon { flex: 0 0 auto; margin-top: 2px; color: var(--el-color-primary); }
.log-event.is-failure .log-event__message .el-icon { color: var(--el-color-danger); }
.log-event__ticket footer { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin: 12px 0 0 49px; padding-top: 9px; border-top: 1px dashed var(--el-border-color); }
.log-event__ticket footer > span { display: flex; align-items: center; gap: 6px; color: var(--el-color-success); font-size: 8px; font-weight: 800; letter-spacing: .12em; }
.log-event__ticket footer > span i { width: 6px; height: 6px; background: currentColor; border-radius: 50%; }
.log-event.is-failure .log-event__ticket footer > span { color: var(--el-color-danger); }
.log-event__ticket footer :deep(.el-button) { margin-left: 0; font-size: 10px; }
.log-event__ticket footer :deep(.el-button .el-icon) { margin-left: 5px; }
.log-empty { display: grid; place-items: center; min-height: 250px; padding: 25px; color: var(--el-text-color-secondary); text-align: center; }
.log-empty .el-icon { margin-bottom: 10px; color: var(--el-color-primary); font-size: 34px; }
.log-empty strong { color: var(--el-text-color-primary); font-size: 15px; }
.log-empty span { margin: 7px 0 14px; font-size: 11px; }
.log-ledger__footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 13px 17px; background: var(--el-fill-color-light); border-top: 1px solid var(--el-border-color-lighter); }
.log-ledger__footer > span { display: flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 10px; }
.log-pager { display: flex; align-items: center; gap: 9px; }
.log-pager :deep(.el-select) { margin-right: 0; }
.log-receipt { position: relative; max-width: 560px; margin: 0 auto; overflow: hidden; padding: 25px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-6); border-radius: 14px; box-shadow: 8px 9px 0 var(--el-color-primary-light-9), 0 18px 34px rgba(21, 45, 52, .08); }
.log-receipt::before { content: ''; position: absolute; inset: 0; opacity: .28; background-image: radial-gradient(var(--el-color-primary-light-5) .7px, transparent .7px); background-size: 12px 12px; pointer-events: none; }
.log-receipt > * { position: relative; }
.log-receipt.is-failure { border-color: var(--el-color-danger-light-6); box-shadow: 8px 9px 0 var(--el-color-danger-light-9), 0 18px 34px rgba(21, 45, 52, .08); }
.log-receipt__head { display: grid; gap: 4px; padding-bottom: 15px; border-bottom: 1px dashed var(--el-border-color); text-align: center; }
.log-receipt__head span { color: var(--el-color-primary); font-size: 8px; font-weight: 800; letter-spacing: .18em; }
.log-receipt__head strong { color: var(--el-color-success); font-size: 18px; letter-spacing: .08em; }
.log-receipt.is-failure .log-receipt__head strong { color: var(--el-color-danger); }
.log-receipt__head small { color: var(--el-text-color-secondary); font-size: 9px; }
.log-receipt__stamp { position: absolute; top: 86px; right: 23px; display: grid; place-items: center; width: 82px; height: 82px; color: var(--el-color-success); border: 3px double currentColor; border-radius: 50%; opacity: .75; transform: rotate(-12deg); }
.log-receipt.is-failure .log-receipt__stamp { color: var(--el-color-danger); }
.log-receipt__stamp .el-icon { font-size: 26px; }
.log-receipt__stamp span { font-size: 10px; font-weight: 800; }
.log-receipt__identity { display: flex; align-items: center; gap: 13px; margin-top: 22px; }
.log-receipt__avatar { display: grid; place-items: center; flex: 0 0 58px; height: 62px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-6); border-radius: 11px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); font-size: 20px; font-weight: 800; }
.log-receipt__identity > div { min-width: 0; }
.log-receipt__identity span:not(.log-receipt__avatar) { color: var(--el-text-color-secondary); font-size: 9px; }
.log-receipt__identity h3 { margin: 4px 0; overflow-wrap: anywhere; font-size: 20px; }
.log-receipt__identity code { color: var(--el-text-color-secondary); font-size: 10px; }
.log-receipt__meta { display: grid; gap: 0; margin: 22px 0 0; padding: 7px 13px; background: var(--el-fill-color-light); border-radius: 9px; }
.log-receipt__meta > div { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 10px 0; border-bottom: 1px dashed var(--el-border-color); }
.log-receipt__meta > div:last-child { border-bottom: 0; }
.log-receipt__meta dt { display: flex; align-items: center; gap: 7px; color: var(--el-text-color-secondary); font-size: 10px; }
.log-receipt__meta dt .el-icon { color: var(--el-color-primary); }
.log-receipt__meta dd { margin: 0; overflow-wrap: anywhere; font-size: 11px; font-weight: 600; text-align: right; }
.log-receipt__message { margin-top: 16px; padding: 13px; background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 8px; }
.log-receipt.is-failure .log-receipt__message { background: var(--el-color-danger-light-9); border-color: var(--el-color-danger-light-7); }
.log-receipt__message span { color: var(--el-text-color-secondary); font-size: 9px; }
.log-receipt__message p { margin: 6px 0 0; font-size: 12px; line-height: 1.7; }
.log-receipt__cut { display: flex; align-items: center; gap: 8px; margin: 20px -25px 16px; }
.log-receipt__cut span { flex: 1; border-top: 1px dashed var(--el-border-color); }
.log-receipt__cut i { width: 9px; height: 9px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color); border-radius: 50%; }
.log-receipt footer { display: flex; align-items: center; gap: 15px; }
.log-receipt__barcode { display: block; flex: 0 0 120px; height: 38px; opacity: .5; background: repeating-linear-gradient(90deg, var(--el-text-color-primary) 0 1px, transparent 1px 3px, var(--el-text-color-primary) 3px 5px, transparent 5px 8px); }
.log-receipt footer strong { display: block; font-size: 12px; }
.log-receipt footer small { display: block; margin-top: 5px; color: var(--el-text-color-secondary); font-size: 9px; }
.log-receipt__hint { display: flex; align-items: flex-start; gap: 7px; margin: 18px 0 0; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.7; }
.log-receipt__hint .el-icon { flex: 0 0 auto; margin-top: 2px; }
@media (max-width: 1100px) {
  .log-toolbar { align-items: flex-start; flex-direction: column; }
  .log-filters { width: 100%; flex-wrap: wrap; }
  .log-toolbar__actions { width: 100%; justify-content: space-between; }
  .log-event__time { position: static; margin: 8px 0 0 49px; }
}
@media (max-width: 850px) {
  .log-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .log-ledger__footer { align-items: flex-start; flex-direction: column; }
  .log-pager { align-self: flex-end; }
}
@media (max-width: 640px) {
  .log-head { align-items: flex-start; }
  .log-head__seal { display: none; }
  .log-head h1 { font-size: 23px; }
  .log-filters label { flex: 1 1 100%; }
  .log-filters .el-input { width: 100%; }
  .log-filters label .el-select { width: 100% !important; }
  .log-toolbar__actions > span { display: none; }
  .log-toolbar__actions { justify-content: flex-end; }
  .log-ledger__head { padding: 13px; }
  .log-ledger__legend { display: none; }
  .log-ledger__body { padding: 12px 8px; }
  .log-timeline::before { left: 17px; }
  .log-event { grid-template-columns: 35px minmax(0, 1fr); gap: 6px; }
  .log-event__rail span { width: 25px; height: 25px; font-size: 8px; }
  .log-event__rail i { top: 42px; }
  .log-event__ticket { padding: 13px; }
  .log-event__network { align-items: flex-start; flex-direction: column; gap: 7px; margin-left: 0; }
  .log-event__message, .log-event__ticket footer { margin-left: 0; }
  .log-event__time { margin-left: 0; }
  .log-event__ticket footer > span { font-size: 7px; letter-spacing: .06em; }
  .log-receipt { padding: 20px; }
  .log-receipt__stamp { top: 78px; right: 15px; width: 67px; height: 67px; }
  .log-receipt__stamp .el-icon { font-size: 21px; }
  .log-receipt__stamp span { font-size: 8px; }
  .log-receipt__cut { margin-right: -20px; margin-left: -20px; }
}
@media (max-width: 480px) {
  .log-metrics { grid-template-columns: minmax(0, 1fr); gap: 10px; }
  .log-metrics article { padding: 12px; gap: 9px; }
  .log-metrics article small { display: none; }
  .log-pager { align-self: stretch; align-items: center; flex-direction: column; }
  .log-pager .el-pagination { width: 100%; justify-content: center; }
  .log-event__ticket footer { align-items: flex-start; flex-direction: column; }
  .log-receipt__meta > div { align-items: flex-start; flex-direction: column; gap: 5px; }
  .log-receipt__meta dd { text-align: left; }
}
@media (prefers-reduced-motion: reduce) {
  .log-event__ticket { transition: none; }
  .log-event__ticket:hover { transform: none; }
}
</style>
