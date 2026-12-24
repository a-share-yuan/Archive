<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="login-page">
    <!-- 背景层：渐变 + 光晕 + 网格 -->
    <div class="bg-glow glow-a"></div>
    <div class="bg-glow glow-b"></div>
    <div class="bg-grid"></div>

    <div class="login-shell">
      <!-- 左：品牌与凭证穿透链路 -->
      <section class="brand-panel">
        <span class="brand-badge"><span class="bd-dot"></span>电子会计档案 · 全链路可溯</span>

        <h1 class="brand-title">会计档案管理系统</h1>
        <p class="brand-sub">ACCOUNTING ARCHIVE MANAGEMENT SYSTEM</p>
        <p class="brand-lead">
          从财务报表出发，穿透到合并报表、会计凭证、原始凭证，一路直达电子档案。
          审计与税务看电子凭证，需要原件时先查档案，再按库房、货架、排、列、层和盒号调阅 —— 电子件全程免扫描。
        </p>

        <!-- 穿透链路可视化 -->
        <div class="trace-card">
          <div class="trace-head">
            <el-icon><Connection /></el-icon>
            <span>凭证穿透链路</span>
            <em>一键追溯到底</em>
          </div>
          <ol class="trace-flow">
            <li
              v-for="(node, i) in chain"
              :key="node.label"
              class="trace-node"
              :class="{ 'is-done': i < activeNode, 'is-active': i === activeNode }"
            >
              <button type="button" class="tn-button" :aria-current="i === activeNode ? 'step' : undefined" @click="selectTraceNode(i)">
                <span class="tn-index">{{ i + 1 }}</span>
                <span class="tn-body">
                  <el-icon class="tn-icon" :class="`tn-icon--${node.visual}`"><component :is="node.icon" /></el-icon>
                  <span class="tn-text">
                    <b>{{ node.label }}</b>
                    <small>{{ node.desc }}</small>
                  </span>
                </span>
                <span class="tn-state">{{ i < activeNode ? '已贯通' : i === activeNode ? '追溯中' : '待穿透' }}</span>
                <el-icon v-if="i < chain.length - 1" class="tn-arrow"><ArrowRight /></el-icon>
              </button>
            </li>
          </ol>
        </div>

        <div class="feature-tags">
          <span v-for="f in features" :key="f"><el-icon><CircleCheck /></el-icon>{{ f }}</span>
        </div>
      </section>

      <!-- 右：登录卡片 -->
      <section class="auth-card">
        <div class="auth-head">
          <div class="auth-logo"><el-icon :size="30"><Files /></el-icon></div>
          <h2>欢迎登录</h2>
          <p>{{ authSubtitle }}</p>
        </div>

        <div v-if="oidcEnabled" class="sso-entry">
          <el-button class="sso-btn" size="large" :loading="ssoRedirecting" @click="beginSso">
            <el-icon><ArrowRight /></el-icon>
            统一登录
          </el-button>
          <p>使用集团统一身份登录，角色与数据权限由档案系统授权决定。</p>
        </div>
        <div v-if="oidcEnabled && localLoginEnabled" class="auth-divider"><span>或使用本地应急账号</span></div>

        <el-form v-if="localLoginEnabled" class="auth-form" :model="form" label-position="top" @submit.prevent="submit">
          <el-form-item label="用户名">
            <el-input v-model="form.username" placeholder="请输入用户名" clearable autocomplete="username" size="large">
              <template #prefix><el-icon><User /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="form.password" type="password" placeholder="请输入密码" show-password
                      clearable autocomplete="current-password" size="large">
              <template #prefix><el-icon><Lock /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item label="验证码">
            <div class="captcha-row">
              <el-input v-model="form.captchaCode" placeholder="请输入验证码" maxlength="4" size="large">
                <template #prefix><el-icon><Key /></el-icon></template>
              </el-input>
              <img v-if="captcha.image" :src="captcha.image" class="captcha-img" alt="验证码"
                   @click="loadCaptcha" title="点击更换" />
              <button v-else type="button" class="captcha-btn" @click="loadCaptcha">获取验证码</button>
            </div>
          </el-form-item>
          <el-button type="primary" class="submit-btn" size="large" :loading="submitting" native-type="submit">
            {{ submitting ? '正在贯通档案链路' : (oidcEnabled ? '应急登录' : '登 录') }}
          </el-button>
          <div class="auth-status" :class="{ 'is-success': loginSucceeded, 'is-error': loginFailed }" role="status" aria-live="polite">
            <el-icon v-if="submitting" class="is-spinning"><Loading /></el-icon>
            <el-icon v-else-if="loginSucceeded"><CircleCheck /></el-icon>
            <el-icon v-else-if="loginFailed"><Warning /></el-icon>
            <el-icon v-else><Connection /></el-icon>
            <span>{{ authStatus }}</span>
          </div>
        </el-form>
        <div v-if="configLoaded && !oidcEnabled && !localLoginEnabled" class="no-channel" role="alert">
          <el-icon><Warning /></el-icon>
          登录通道未配置，请联系管理员。
        </div>

        <div class="auth-foot">
          <span class="foot-hint"><el-icon><Connection /></el-icon> 支持外部系统按凭证穿透调阅</span>
          <p>© 2026 会计档案管理系统 · 电子档案，全程可溯</p>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  Files, User, Lock, Key, ArrowRight, Connection, CircleCheck,
  DataAnalysis, Document, Tickets, FolderOpened, Box, Loading, Warning,
} from '@element-plus/icons-vue'
import { safeInternalPath, store } from '../../api/http'
import { login, getCaptcha, getOidcConfig } from '../../api/auth'
import { applyStoredTheme } from '../../composables/useTheme'
import { isMobileClient } from '../../utils/device'

const route = useRoute()
const router = useRouter()
const oidcEnabled = ref(false)
const localLoginEnabled = ref(true)
const configLoaded = ref(false)
const ssoRedirecting = ref(false)
const submitting = ref(false)
const loginSucceeded = ref(false)
const loginFailed = ref(false)
const activeNode = ref(0)
let traceTimer = null
const captcha = reactive({ captchaId: '', image: '' })
const form = reactive({ username: '', password: '', captchaId: '', captchaCode: '' })

const chain = [
  { label: '财务报表', desc: '报表数据起点', icon: DataAnalysis, visual: 'report' },
  { label: '合并报表', desc: '集团合并口径', icon: Document, visual: 'document' },
  { label: '会计凭证', desc: '凭证主体 · 关联单据', icon: Tickets, visual: 'voucher' },
  { label: '原始凭证', desc: '业务附件 · 电子件', icon: Files, visual: 'paper' },
  { label: '电子档案', desc: '组卷归档 · 形成案卷', icon: FolderOpened, visual: 'archive' },
  { label: '实物位置', desc: '档案盒 · 库房到盒号', icon: Box, visual: 'shelf' },
]
const features = ['电子件免扫描', '按需原件调阅', '四性检测合规', '批量打印归档']
const loginDestination = computed(() => safeInternalPath(route.query.redirect)
  || (isMobileClient() ? '/m/todo' : '/dashboard'))

const authSubtitle = computed(() => {
  if (oidcEnabled.value) return localLoginEnabled.value ? '请使用集团统一身份或本地应急账号登录' : '请使用集团统一身份登录'
  return '请使用您的账号登录档案管理系统'
})

const authStatus = computed(() => {
  if (!configLoaded.value) return '正在读取登录方式…'
  if (submitting.value) return '正在核验身份并贯通凭证与档案…'
  if (loginSucceeded.value) return '身份已验证，正在进入档案系统…'
  if (loginFailed.value) return '登录未完成，请核对账号、密码与验证码。'
  return oidcEnabled.value ? '本地账号仅在统一登录不可用时作为应急通道' : '账号验证后即可进入全链路档案工作台'
})

function startTracePreview() {
  stopTracePreview()
  traceTimer = window.setInterval(() => {
    if (!submitting.value && !loginSucceeded.value) activeNode.value = (activeNode.value + 1) % chain.length
  }, 2800)
}

function stopTracePreview() {
  if (traceTimer) window.clearInterval(traceTimer)
  traceTimer = null
}

function selectTraceNode(index) {
  stopTracePreview()
  activeNode.value = index
}

async function loadCaptcha() {
  try {
    const data = await getCaptcha()
    captcha.captchaId = data.captchaId
    captcha.image = data.image
    form.captchaId = data.captchaId
    form.captchaCode = ''
  } catch { /* 拦截器已提示 */ }
}

function beginSso() {
  ssoRedirecting.value = true
  const redirect = safeInternalPath(route.query.redirect)
  window.location.assign('/api/auth/oidc/login' + (redirect ? `?redirect=${encodeURIComponent(redirect)}` : ''))
}

async function submit() {
  if (!localLoginEnabled.value) return
  if (!form.username || !form.password) { ElMessage.warning('请输入用户名和密码'); return }
  if (!form.captchaCode) { ElMessage.warning('请输入验证码'); return }
  stopTracePreview()
  submitting.value = true
  loginSucceeded.value = false
  loginFailed.value = false
  activeNode.value = 2
  try {
    const data = await login({
      username: form.username,
      password: form.password,
      captchaId: form.captchaId,
      captchaCode: form.captchaCode,
    })
    store.token = data.token
    store.user = data.user
    activeNode.value = chain.length - 1
    loginSucceeded.value = true
    applyStoredTheme()
    ElMessage.success('登录成功')
    await new Promise((resolve) => window.setTimeout(resolve, 300))
    router.replace(loginDestination.value)
  } catch {
    loginFailed.value = true
    activeNode.value = 2
    loadCaptcha()
  } finally {
    submitting.value = false
    startTracePreview()
  }
}

onMounted(async () => {
  startTracePreview()
  if (route.query.oidc === 'error') {
    ElMessage.error('统一登录未完成，请重试或使用本地应急登录')
    const redirect = safeInternalPath(route.query.redirect)
    router.replace({ path: '/login', query: redirect ? { redirect } : {} })
  }
  try {
    const config = await getOidcConfig()
    oidcEnabled.value = !!config?.enabled
    localLoginEnabled.value = !!config?.localLoginEnabled
  } catch {
    oidcEnabled.value = false
    localLoginEnabled.value = true
  } finally {
    configLoaded.value = true
    if (localLoginEnabled.value) loadCaptcha()
  }
})
onBeforeUnmount(stopTracePreview)
</script>

<style scoped>
.login-page {
  position: relative;
  width: 100%;
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 28px 24px;
  overflow: clip;
  box-sizing: border-box;
  background: linear-gradient(135deg, #062a34 0%, #0a414b 42%, #0e5a5c 76%, #146a60 100%);
}
.bg-glow { position: absolute; border-radius: 50%; pointer-events: none; filter: blur(90px); }
.glow-a {
  width: 560px; height: 560px; top: -180px; left: -140px;
  background: radial-gradient(circle, rgba(46, 196, 182, .34), rgba(46, 196, 182, 0) 70%);
}
.glow-b {
  width: 620px; height: 620px; bottom: -240px; right: -150px;
  background: radial-gradient(circle, rgba(212, 168, 79, .28), rgba(212, 168, 79, 0) 70%);
}
.bg-grid {
  position: absolute; inset: 0; opacity: .06; pointer-events: none;
  background-image: linear-gradient(rgba(255,255,255,.7) 1px, transparent 1px),
                    linear-gradient(90deg, rgba(255,255,255,.7) 1px, transparent 1px);
  background-size: 46px 46px;
}

.login-shell {
  position: relative; z-index: 1;
  display: flex; align-items: center; gap: 48px;
  width: 100%; max-width: 1140px;
}

/* ---------- 左侧品牌 ---------- */
.brand-panel { flex: 1; min-width: 0; color: #fff; }
.brand-badge {
  display: inline-flex; align-items: center; gap: 8px;
  font-size: 12px; letter-spacing: .5px; color: rgba(255,255,255,.82);
  padding: 6px 14px; border-radius: 999px;
  background: rgba(255,255,255,.08); border: 1px solid rgba(255,255,255,.16);
}
.bd-dot { width: 7px; height: 7px; border-radius: 50%; background: #46d9c4; box-shadow: 0 0 8px #46d9c4; }
.brand-title {
  margin: 18px 0 4px; font-size: 40px; font-weight: 800;
  letter-spacing: 2px; line-height: 1.25;
}
.brand-sub {
  margin: 0 0 14px; font-size: 12px; letter-spacing: 1.6px;
  color: rgba(255,255,255,.5);
}
.brand-lead {
  max-width: 560px; margin: 0 0 20px;
  font-size: 14px; line-height: 1.85; color: rgba(255,255,255,.78);
}

/* 穿透链路卡片 */
.trace-card {
  max-width: 600px; padding: 14px 16px 16px; border-radius: 16px;
  background: rgba(255,255,255,.07); border: 1px solid rgba(255,255,255,.14);
  box-shadow: 0 18px 48px rgba(0, 20, 26, .28);
}
.trace-head {
  display: flex; align-items: center; gap: 7px;
  font-size: 13px; font-weight: 600; color: #eafbf7; margin-bottom: 12px;
}
.trace-head .el-icon { color: #6ce0cf; }
.trace-head em {
  margin-left: auto; font-style: normal; font-size: 11px; font-weight: 400;
  color: #e8c985; background: rgba(212,168,79,.14);
  padding: 3px 9px; border-radius: 999px; border: 1px solid rgba(212,168,79,.32);
}
.trace-flow { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 5px; }
.trace-node { position: relative; display: flex; align-items: center; }
.trace-node:not(:last-child)::after {
  position: absolute; bottom: -5px; left: 15px; width: 1px; height: 10px;
  background: rgba(108,224,207,.28); content: '';
}
.tn-button {
  display: flex; align-items: center; gap: 10px; width: 100%; padding: 4px 6px;
  border: 1px solid transparent; border-radius: 10px; background: transparent;
  color: inherit; text-align: left; cursor: pointer;
  transition: background .2s ease, border-color .2s ease, transform .2s ease;
}
.tn-button:hover,
.trace-node.is-active .tn-button {
  border-color: rgba(108,224,207,.2); background: rgba(108,224,207,.08);
  transform: translateX(4px);
}
.tn-index {
  z-index: 1; flex: none; width: 22px; height: 22px; border-radius: 50%;
  display: grid; place-items: center; font-size: 11px; font-weight: 700;
  color: #b9d9d4; background: rgba(255,255,255,.12);
  box-shadow: 0 0 0 3px rgba(10,65,75,.8);
  transition: color .2s ease, background .2s ease, box-shadow .2s ease;
}
.trace-node.is-done .tn-index { color: #0a414b; background: #6ce0cf; }
.trace-node.is-active .tn-index {
  color: #0a414b; background: #e8c985;
  box-shadow: 0 0 0 3px rgba(10,65,75,.8), 0 0 18px rgba(232,201,133,.45);
}
.tn-body { display: flex; align-items: center; gap: 10px; flex: 1; min-width: 0; }
.tn-icon {
  position: relative; flex: none; width: 32px; height: 32px; border-radius: 8px;
  display: grid; place-items: center; font-size: 16px;
  color: #a9f0e4; background: rgba(108,224,207,.14);
  transition: transform .2s ease, box-shadow .2s ease;
}
.trace-node.is-active .tn-icon { transform: translateY(-2px) rotate(-2deg); box-shadow: 0 7px 16px rgba(0,20,26,.25); }
.tn-icon--voucher,
.tn-icon--paper { color: #315f5c; background: linear-gradient(135deg, #fffdf7, #e9ddc7); box-shadow: 3px 3px 0 #c7b590; }
.tn-icon--archive { color: #6c5536; background: linear-gradient(135deg, #eadcc3, #c8b28b); box-shadow: 3px 3px 0 #9c815e; }
.tn-icon--shelf { color: #f1d28d; background: linear-gradient(135deg, #426765, #203f42); box-shadow: inset 0 -4px 0 #b58b43; }
.tn-text { display: flex; flex-direction: column; line-height: 1.35; }
.tn-text b { font-size: 13px; font-weight: 600; color: #fff; }
.tn-text small { font-size: 11px; color: rgba(255,255,255,.55); }
.tn-state { flex: none; font-size: 10px; color: rgba(255,255,255,.42); }
.trace-node.is-done .tn-state { color: #8ee3d5; }
.trace-node.is-active .tn-state { color: #e8c985; }
.tn-arrow { position: absolute; right: 0; bottom: -8px; color: rgba(108,224,207,.7); transform: rotate(90deg); }

.feature-tags { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 18px; }
.feature-tags span {
  display: inline-flex; align-items: center; gap: 5px;
  padding: 6px 12px; border-radius: 999px; font-size: 12px; color: #d9f6f0;
  background: rgba(108,224,207,.12); border: 1px solid rgba(108,224,207,.38);
}
.feature-tags .el-icon { color: #6ce0cf; }

/* ---------- 右侧登录卡片 ---------- */
.auth-card {
  width: 420px; flex: none; box-sizing: border-box;
  background: #fff; border-radius: 20px; padding: 34px 34px 24px;
  box-shadow: 0 28px 80px rgba(0, 16, 22, .5);
}
.auth-head { text-align: center; margin-bottom: 22px; }
.auth-logo {
  width: 60px; height: 60px; margin: 0 auto 14px; border-radius: 16px;
  display: grid; place-items: center; color: #fff;
  background: linear-gradient(135deg, #10a08f 0%, #0a6e6a 100%);
  box-shadow: 0 10px 24px rgba(16,160,143,.35);
}
.auth-head h2 { margin: 0 0 6px; font-size: 24px; font-weight: 700; color: #1b2b33; }
.auth-head p { margin: 0; font-size: 13px; color: #87939a; }

.sso-entry { margin-bottom: 18px; text-align: center; }
.sso-btn {
  width: 100%; height: 46px; font-size: 15px; letter-spacing: 2px;
  color: #fff; border: none; background: linear-gradient(135deg, #10a08f 0%, #0a6e6a 100%);
  box-shadow: 0 10px 24px rgba(16,160,143,.3);
}
.sso-btn:hover { background: linear-gradient(135deg, #16b6a3 0%, #0c7d78 100%); }
.sso-entry p { margin: 10px 0 0; color: #7b8d92; font-size: 11px; line-height: 1.6; }
.auth-divider {
  display: flex; align-items: center; gap: 10px; margin: 0 0 18px;
  color: #9aa8ae; font-size: 11px;
}
.auth-divider::before, .auth-divider::after {
  flex: 1; height: 1px; background: #e6edef; content: '';
}
.no-channel {
  display: flex; align-items: center; justify-content: center; gap: 6px;
  padding: 14px; border-radius: 10px; color: #9a6b27; background: #fff8e8;
}

.auth-form :deep(.el-form-item) { margin-bottom: 18px; }
.auth-form :deep(.el-form-item__label) { font-size: 13px; color: #46565e; font-weight: 500; }
.auth-form :deep(.el-input__wrapper) { box-shadow: 0 0 0 1px #dbe3e6 inset; }
.auth-form :deep(.el-input__wrapper.is-focus) { box-shadow: 0 0 0 1px #10a08f inset; }
.auth-form :deep(.el-input__prefix) { color: #9aa8ae; }

.captcha-row { display: flex; align-items: center; gap: 10px; width: 100%; }
.captcha-row .el-input { flex: 1; }
.captcha-img {
  flex: none; height: 40px; cursor: pointer; border-radius: 8px;
  border: 1px solid #dbe3e6; background: #f4f8f8;
}
.captcha-btn {
  flex: none; height: 40px; padding: 0 12px; cursor: pointer;
  border: 1px solid #dbe3e6; border-radius: 8px; background: #f4f8f8; color: #5b6b73;
}

.submit-btn {
  width: 100%; height: 46px; margin-top: 4px;
  font-size: 16px; letter-spacing: 8px; border: none;
  background: linear-gradient(135deg, #10a08f 0%, #0a6e6a 100%);
  box-shadow: 0 10px 24px rgba(16,160,143,.3);
}
.submit-btn:hover { background: linear-gradient(135deg, #16b6a3 0%, #0c7d78 100%); }
.auth-status {
  display: flex; align-items: flex-start; justify-content: center; gap: 6px;
  min-height: 34px; margin-top: 10px; color: #7b8d92; font-size: 11px; line-height: 1.55;
}
.auth-status .el-icon { flex: none; margin-top: 1px; color: #0f8f82; }
.auth-status.is-success { color: #23775f; }
.auth-status.is-error { color: #b84a4a; }
.auth-status.is-error .el-icon { color: #b84a4a; }
.is-spinning { animation: auth-spin .9s linear infinite; }
@keyframes auth-spin { to { transform: rotate(360deg); } }

.auth-foot { margin-top: 10px; text-align: center; }
.foot-hint {
  display: inline-flex; align-items: center; gap: 5px;
  font-size: 12px; color: #5f8f88;
  padding: 6px 12px; border-radius: 999px; background: #eef8f6;
}
.auth-foot p { margin: 14px 0 0; font-size: 11px; color: #b2bcc1; }

/* ---------- 响应式 ---------- */
@media (min-width: 800px) and (max-width: 1050px) {
  .login-shell { gap: 28px; }
  .auth-card { width: 350px; padding-left: 26px; padding-right: 26px; }
  .brand-title { font-size: 34px; }
  .brand-lead { font-size: 13px; }
}
@media (max-width: 799px) {
  .login-shell { flex-direction: column; gap: 26px; }
  .brand-panel { text-align: center; }
  .brand-lead, .trace-card { margin-left: auto; margin-right: auto; }
  .feature-tags { justify-content: center; }
  .trace-flow { text-align: left; }
  .tn-state { display: none; }
  .auth-card { width: 100%; max-width: 420px; }
}
@media (max-width: 560px) {
  .brand-panel { display: none; }
  .login-page { padding: 20px 16px; }
  .auth-card { padding: 28px 22px 20px; }
}
@media (max-height: 900px) {
  .brand-title { font-size: 32px; margin-top: 12px; }
  .brand-lead { line-height: 1.6; margin-bottom: 14px; }
  .trace-card { padding: 10px 14px; }
  .trace-flow { gap: 3px; }
  .tn-button { padding-top: 2px; padding-bottom: 2px; }
  .auth-card { padding: 22px 30px 16px; }
  .auth-head { margin-bottom: 16px; }
}
@media (max-height: 700px) {
  .brand-sub, .feature-tags { display: none; }
}
</style>

<!-- 登录卡片固定浅色：覆盖系统深色主题注入的全局输入框规则，避免白卡里出现深色输入框 -->
<style>
html.dark .login-page .el-input__wrapper,
html.dark .login-page .el-textarea__inner {
  background-color: #fff !important;
  box-shadow: 0 0 0 1px #dbe3e6 inset !important;
}
html.dark .login-page .el-input__inner { color: #1b2b33 !important; }
html.dark .login-page .el-form-item__label { color: #46565e !important; }
html.dark .login-page .el-input__prefix { color: #9aa8ae !important; }
</style>
