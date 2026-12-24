<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="app-shell">
    <!-- 后端未连接：全局置顶横幅（登录页也可见，因为后端没起时登录同样调不通） -->
    <div v-if="!backend.online" class="backend-down">
      <span class="bd-dot" />
      <span class="bd-text">
        {{ backend.msg || '档案服务暂时无法连接，请稍后重试或联系管理员' }}
      </span>
      <el-button size="small" type="warning" plain :loading="retrying" @click="retry">重试</el-button>
    </div>
    <router-view />
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { backend, http, store, setSuppressKick } from './api/http'

const retrying = ref(false)
let timer = null

/**
 * 后端探活。
 *
 * <p>archive-server <b>没有 /api/health 这个 Controller</b>（只有白名单里声明了它），
 * 会计系统的 /auth/profile 端点在本后端不存在，
 * 探活会一直失败、把横幅常亮。改用档案域的只读端点 {@code GET /tenant/archive/rule/list}：
 * <ul>
 *   <li>服务没起 → 网络错误 → 判定离线；</li>
 *   <li>服务在但没登录 → 业务码 401 → <b>判定在线</b>（服务确实活着，只是没身份）。</li>
 * </ul>
 * 这与「后端未启动返回 503 JSON」的 vite 兜底口径一致：503 也会走到错误分支 → 离线。
 */
async function probeBackend() {
  setSuppressKick(true)
  try {
    await http.get('/tenant/archive/rule/list', { timeout: 5000, silent: true, _isProbe: true })
    backend.online = true
  } catch (e) {
    const code = e?.code
    const status = e?.status
    // 401 = 服务活着但未授权 ⇒ 在线；网络错误/5xx = 离线
    if (code === 401 || status === 401) backend.online = true
    else backend.online = false
  } finally {
    setSuppressKick(false)
  }
  return backend.online
}

async function retry() {
  retrying.value = true
  try {
    await probeBackend()
    if (!backend.online) ElMessage.warning('档案服务仍未连通，请确认 accounting-archive-server（端口 8096）已启动')
  } finally {
    retrying.value = false
  }
}

onMounted(() => {
  // 断线期间每 10s 自动重探，后端起来后无需手动刷新
  timer = setInterval(() => {
    if (!backend.online && !retrying.value) probeBackend()
  }, 10000)
})
onBeforeUnmount(() => clearInterval(timer))

watch(() => backend.online, (v, old) => {
  if (v && old === false) {
    ElMessage.success('档案服务已恢复连接')
    setTimeout(() => location.reload(), 600)
  }
})

// 登录态变化事件：store.token 是普通对象（非 reactive），Vue 追踪不到，
// 故由 api/http.js 的 token setter 派发 'archive:auth' 事件来通知。
function onAuth(e) {
  if (e && e.detail && e.detail.token) probeBackend()
}
window.addEventListener('archive:auth', onAuth)
onBeforeUnmount(() => window.removeEventListener('archive:auth', onAuth))
</script>

<style>
html, body, #app { height: 100%; margin: 0; }
/* 跟随主题变量：深色模式下 body 不再透出浅灰，页面四周（含滚动条外侧）不留白边 */
body {
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
  background: var(--app-bg, #f5f7fa);
  color: var(--app-text, #303133);
}
.app-shell { height: 100%; }

/* 原生 file 控件兜底隐藏：el-upload 依赖 .el-upload__input{display:none}，
   一旦全局样式缺失就会露出「选择文件 未选择任何文件」并压住侧边菜单。 */
.el-upload__input {
  display: none !important;
  position: absolute !important;
  left: -9999px !important;
  width: 1px !important;
  height: 1px !important;
  opacity: 0 !important;
  overflow: hidden !important;
}

/* 后端未连接横幅：置顶、不随页面滚动消失 */
.backend-down {
  position: sticky;
  top: 0;
  z-index: 3000;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  color: #fff;
  background: #d03050;
  font-size: 13px;
  line-height: 20px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, .18);
}
.bd-dot {
  width: 8px; height: 8px; border-radius: 50%;
  background: #fff; flex: none;
  animation: bd-blink 1.2s infinite;
}
.bd-text { flex: 1; word-break: break-all; }
@keyframes bd-blink { 0%, 100% { opacity: 1 } 50% { opacity: .25 } }

/* 窄屏：卡片内边距收紧、表格横向滚动、按钮/输入可点区域加高 */
@media (max-width: 767px) {
  .el-card__body { padding: 12px; }
  .el-table { min-width: 100%; }
  .el-form-item { margin-bottom: 14px; }
  .el-input, .el-select { max-width: 100%; }
  .el-drawer__body { padding: 0; }
}

/* 通用「行详情」弹窗：两列定义列表（showRowDetail 共用） */
.row-detail-dialog .el-message-box__message {
  max-height: 60vh;
  overflow: auto;
  padding: 4px 2px;
}
.row-detail {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.row-detail-item {
  display: flex;
  line-height: 22px;
  font-size: 13px;
}
.row-detail-item:nth-child(odd) { background: var(--app-hover, #fafafa); }
.rd-key {
  flex: none;
  width: 140px;
  color: var(--app-text-secondary, #909399);
  padding-right: 8px;
  text-align: right;
  word-break: normal;
  overflow-wrap: break-word;
}
.rd-val {
  flex: 1;
  color: var(--app-text, #303133);
  font-weight: 500;
  word-break: break-all;
}

/* 描述列表是自动布局表格：值里出现不可断的长串时，
   浏览器会把标签列压到最窄。标签不换行、值允许断行，列宽才稳定。 */
.el-descriptions__label { white-space: nowrap; }
.el-descriptions__content { overflow-wrap: anywhere; word-break: break-word; }
</style>
