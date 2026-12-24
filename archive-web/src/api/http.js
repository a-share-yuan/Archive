// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 独立档案系统的 axios 实例。
 *
 * 登录支持用户名、口令与图形验证码，也兼容共享密钥 JWT 单点登录。
 * Token 从 URL 或 localStorage 落地，同域部署时可复用会计系统的 fssc_token。
 * 档案域接口集中在本工程 api/archive.js。
 *
 * 统一响应契约：后端返回 `{code, msg, data}`，code=0 成功。
 * 后端 ArchiveJwtAuthFilter 遇缺 Token/验签失败时**也用 HTTP 200 + code=401** 回包，
 * 所以「按 code 判失败」不是可选项，是唯一正确做法。
 */
import axios from 'axios'
import { reactive } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

const TOKEN_KEY = 'archive_token'
/** 会计系统的 Token 键：同域部署时 SSO 共享密钥 ⇒ 同一份 Token 两边都能验签 */
const ACCOUNTING_TOKEN_KEY = 'fssc_token'
const USER_KEY = 'archive_user'

export function safeInternalPath(value) {
  const path = typeof value === 'string' ? value.trim() : ''
  if (!path.startsWith('/') || path.startsWith('//') || path.includes('\\') || path.includes('#') || /[\u0000-\u001f\u007f]/.test(path)) return ''
  const pathname = path.split(/[?#]/, 1)[0]
  return pathname === '/login' || pathname.startsWith('/login/') ? '' : path
}

/** 后端地址（与 vite.config.js 的 proxy target 保持一致，仅用于提示文案） */
export const BACKEND_TARGET = '127.0.0.1:8096'

/**
 * 后端连通性状态（全局共享）。
 * online=false 表示：后端未启动 / 代理转发失败 / 网络不可达。
 * 注意：后端不可达时不清 token（网络抖动不该把用户踢下线），只提示。
 */
export const backend = reactive({ online: true, msg: '' })

const backendListeners = new Set()
/** 订阅后端连通性变化，返回取消订阅函数 */
export function onBackendChange(cb) {
  backendListeners.add(cb)
  return () => backendListeners.delete(cb)
}
function setBackend(online, msg = '') {
  if (backend.online === online && backend.msg === msg) return
  backend.online = online
  backend.msg = msg
  backendListeners.forEach((f) => { try { f(backend) } catch { /* 监听方异常不影响主流程 */ } })
}

/**
 * 解析 JWT payload（base64url 解码）。
 *
 * <b>只用于前端取展示信息</b>（用户名、perms 集合），**不做验签**——
 * 前端验签没有意义，真正的权限裁决在后端 @RequiresPerm 切面。
 * 之所以要前端解析：archive-server 没有 profile 端点，而档案域的按钮显隐
 * 必须按 perms 判定（不然会给无权限账号渲染假入口，点了才吃「缺少权限」红字）。
 */
export function decodeJwt(token) {
  try {
    const raw = String(token || '')
    const part = raw.split('.')[1]
    if (!part) return null
    const b64 = part.replace(/-/g, '+').replace(/_/g, '/')
    const json = decodeURIComponent(
      atob(b64 + '='.repeat((4 - (b64.length % 4)) % 4))
        .split('')
        .map((c) => '%' + c.charCodeAt(0).toString(16).padStart(2, '0'))
        .join('')
    )
    return JSON.parse(json)
  } catch {
    return null
  }
}

/** claims 里的集合字段归一：数组 / 逗号串 / 空值都成 Set */
function claimSet(v) {
  if (!v) return []
  if (Array.isArray(v)) return v
  return String(v).split(',').map((s) => s.trim()).filter(Boolean)
}

export const store = {
  get token() {
    return localStorage.getItem(TOKEN_KEY) || localStorage.getItem(ACCOUNTING_TOKEN_KEY) || ''
  },
  // store 是普通对象（getter/setter 直接读写 localStorage），不是 reactive ⇒
  //    Vue 的 watch(() => store.token) 追踪不到。故 setter 里额外派发事件，
  //    供路由守卫/App.vue 补做「登录态变化后的刷新」。
  set token(v) {
    v ? localStorage.setItem(TOKEN_KEY, v) : localStorage.removeItem(TOKEN_KEY)
    try {
      window.dispatchEvent(new CustomEvent('archive:auth', { detail: { token: v || '' } }))
    } catch { /* 非浏览器环境（如单测）忽略 */ }
  },
  /**
   * 当前登录用户。
   *
   * 优先取后端/缓存写入的完整档案；没有则从 JWT claims 合成一份最小可用的
   * （userId / username / realName / perms / features / tenantId / companyId）。
   */
  get user() {
    try {
      const cached = JSON.parse(localStorage.getItem(USER_KEY) || 'null')
      if (cached && cached.userId) return cached
    } catch { /* 缓存损坏则回落到 JWT 解析 */ }
    const claims = decodeJwt(this.token)
    if (!claims) return null
    const userId = Number(claims.sub) || 0
    if (!userId) return null
    return {
      userId,
      id: userId,
      username: claims.username || '',
      userName: claims.username || '',
      realName: claims.realName || '',
      nickName: claims.realName || '',
      roles: claimSet(claims.roles),
      tenantId: claims.tenantId ?? null,
      companyId: claims.companyId ?? null,
      perms: claimSet(claims.perms),
      features: claimSet(claims.features),
    }
  },
  set user(v) {
    v ? localStorage.setItem(USER_KEY, JSON.stringify(v)) : localStorage.removeItem(USER_KEY)
  },
  logout() {
    this.token = ''
    localStorage.removeItem(ACCOUNTING_TOKEN_KEY)
    this.user = null
    clearGlobalOverlays()
  },
}

/**
 * 关闭所有挂在 body 上的全局浮层。
 * 登出时调用，避免"快速切账号后看到上一个会话的提示条"。
 */
export function clearGlobalOverlays() {
  try { ElMessage.closeAll() } catch { /* 非浏览器环境忽略 */ }
  try { ElMessageBox.close() } catch { /* 无实例时忽略 */ }
}

/**
 * 从当前 URL 上摘走 SSO / 外部系统传进来的 Token 并落 localStorage。
 *
 * <p>两种落地形态都要支持（本应用用 hash 路由）：
 * <ol>
 *   <li>地址栏 query：`/?token=xxx#/voucher/trace`（传统 SSO 跳转）；</li>
 *   <li>hash 内 query：`/#/voucher/trace?token=xxx&amp;voucherNo=xxx`
 *       （外部系统 /api/open/voucher/view 302 跳转，token 必须跟着 hash 路由页走）。</li>
 * </ol>
 * 落地即从地址栏抹掉 token，避免长期留在 URL（随外链/截图/历史泄漏）。
 */
export function captureTokenFromUrl() {
  try {
    const url = new URL(window.location.href)
    // 1) 先看地址栏 query（hash 之前）
    let t = url.searchParams.get('token')
    if (t) {
      store.user = null
      store.token = t
      url.searchParams.delete('token')
      window.history.replaceState({}, '', url.toString())
      return t
    }
    // 2) 再看 hash 内的 query（hash 路由页携带的 token）
    const hash = url.hash || ''
    const qIndex = hash.indexOf('?')
    if (qIndex >= 0) {
      const hashPath = hash.substring(0, qIndex)
      const hashParams = new URLSearchParams(hash.substring(qIndex + 1))
      t = hashParams.get('token')
      if (t) {
        store.user = null
        store.token = t
        hashParams.delete('token')
        const rest = hashParams.toString()
        url.hash = hashPath + (rest ? '?' + rest : '')
        window.history.replaceState({}, '', url.toString())
        return t
      }
    }
    return ''
  } catch {
    return ''
  }
}

// 全工程只此一个 axios 实例
export const http = axios.create({ baseURL: '/api', timeout: 20000 })

/**
 * 档案域起流程／长耗时写端点：全局 20s 一刀切对「起流程」类写端点是假失败高发区——
 * 端点常在前端断连之后才建好实例，用户看到「没反应」、重试即重复起流程。
 * 处置：端点级超时覆盖；longWrite 标记另供响应拦截器把超时规则从「接口失败」
 * 改成「已提交，处理中，请稍后刷新」显式提示。
 */
const LONG_WRITE_TIMEOUT = 60000
export const longWrite = { timeout: LONG_WRITE_TIMEOUT, longWrite: true }

// 业务错误全局可见提示
// 后端业务错误（HTTP 200 + code!=0）只走 reject，页面若 catch 后吞掉、或未 catch，
// 用户看不到任何提示，误以为提交成功。这里在拦截器统一弹一次错误提示；
// 调用方可传 { silent: true }（axios config）显式关闭本提示，用于探活/轮询等后台调用。
let _lastErrToast = { msg: '', ts: 0 }
function toastBizError(msg) {
  const now = Date.now()
  if (msg && msg === _lastErrToast.msg && now - _lastErrToast.ts < 1500) return // 去重：1.5s 内同文案只弹一次
  _lastErrToast = { msg: msg || '', ts: now }
  try { ElMessage.error(msg || '请求失败') } catch { /* 提示组件异常不影响主流程 */ }
}

/**
 * 401 文案归一：后端 message 形如「未登录或登录已过期：缺少认证 Token」。
 * 直接展示会把实现细节漏给用户；Token 缺失/过期统一说人话。
 */
function friendlyAuthMsg(msg) {
  const raw = String(msg || '')
  if (!raw || raw.includes('缺少认证 Token')) return '登录已过期，请重新登录'
  return raw.replace(/^未登录或登录已过期[：:]\s*/, '') || '登录已过期，请重新登录'
}

// ── 权限不足文案治理 ──
// 后端业务码 4030 的 msg 形如「缺少权限：compliance:archive:list」，
// 直接弹给用户＝技术黑话。这里翻译成人话，同时把权限码写入 console 供排查。
const PERM_ACTION_LABELS = {
  list: '查看', view: '查看', query: '查询', create: '新增', add: '新增', update: '修改',
  edit: '修改', delete: '删除', remove: '删除', approve: '审批', reject: '驳回',
  verify: '校验', archive: '归档', destroy: '销毁', request: '申请', grant: '授权',
  execute: '执行', run: '办理', assign: '派单', complete: '完成', escalate: '升级',
}
const PERM_DOMAIN_LABELS = { compliance: '合规档案' }

/** 从原始错误消息中提取权限码（后端格式：「缺少权限：xxx:xxx:xxx」） */
export function extractPermCode(rawMsg) {
  if (!rawMsg) return ''
  const m = /缺少权限[:：]\s*([\w:.\-]+)/.exec(rawMsg)
  if (m?.[1]) return m[1]
  const m2 = /无该功能[^：:]*[:：]\s*([\w:.\-]+)/.exec(rawMsg)
  if (m2?.[1]) return m2[1]
  return ''
}

/** 权限码 → 中文标签：`compliance:archive:list` →「合规档案·归档·查看」 */
export function permCodeToLabel(code) {
  if (!code) return ''
  const parts = String(code).split(':')
  const domain = PERM_DOMAIN_LABELS[parts[0]] || parts[0]
  const action = PERM_ACTION_LABELS[parts[2]] || parts[2] || ''
  const segs = [domain]
  if (parts[1]) segs.push(parts[1])
  if (action) segs.push(action)
  return segs.join('·')
}

/** 把 403/4030 原始消息翻译为用户友好文案 */
export function friendlyPermError(rawMsg, code, status) {
  const permCode = extractPermCode(rawMsg)
  if (permCode) {
    return { friendly: `您没有「${permCodeToLabel(permCode)}」权限，请联系管理员开通`, permCode, rawMsg }
  }
  if (code === 4030 || status === 403 || /无该功能|缺少权限|无权限|没有权限/.test(String(rawMsg || ''))) {
    return { friendly: '您没有该功能的操作权限，请联系管理员开通', permCode: '', rawMsg }
  }
  return { friendly: rawMsg, permCode: '', rawMsg }
}

// API 性能监控打点
const PERF_THRESHOLD = 800 // 超过 800ms 记录慢请求
const perfLog = reactive({ slowReqs: [], totalReqs: 0, totalErrors: 0, avgMs: 0 })
export function getPerfLog() { return perfLog }

// 断网自动重试
const MAX_RETRY = 3
const RETRY_DELAY = 1000 // 1s

function isRetryableError(err) {
  // 写请求超时时服务端往往已经处理完，只前端没等到响应 ——
  // 此时自动重试＝把同一张单再提交一次（同一笔业务落两行）。
  // 因此 POST/PATCH 一律不自动重试；GET/PUT/DELETE 仍按原规则重试。
  const method = String(err.config?.method || '').toLowerCase()
  if (method === 'post' || method === 'patch') return false
  const status = err.response?.status
  if (!status) return true // 无网络
  return status === 502 || status === 503 || status === 504
}

function sleep(ms) { return new Promise((r) => setTimeout(r, ms)) }

http.interceptors.request.use((cfg) => {
  // 记录本次请求发出时是否已带身份：登出瞬间在途的匿名请求不能在回包时
  // 把"刚登录的新会话"当成过期会话踢掉。
  cfg._hadToken = !!store.token
  if (store.token) cfg.headers.Authorization = 'Bearer ' + store.token
  cfg._startTime = Date.now()
  return cfg
})

// 探测后端连通性时抑制"踢到登录页"（未登录探测拿 401 属正常，不应改写当前路由）
let suppressKick = false
export function setSuppressKick(v) { suppressKick = !!v }

function kickToLogin() {
  if (suppressKick) return
  store.logout()
  const current = location.hash.startsWith('#/') ? location.hash.slice(1) : ''
  const redirect = current === '/login' ? '' : safeInternalPath(current)
  location.hash = redirect ? `#/login?redirect=${encodeURIComponent(redirect)}` : '#/login'
}

http.interceptors.response.use(
  async (res) => {
    // 记录性能数据
    const duration = res.config?._startTime ? Date.now() - res.config._startTime : 0
    perfLog.totalReqs++
    perfLog.avgMs = Math.round((perfLog.avgMs * (perfLog.totalReqs - 1) + duration) / perfLog.totalReqs)
    if (duration > PERF_THRESHOLD) {
      const entry = { url: res.config?.url, method: res.config?.method, duration, time: new Date().toLocaleTimeString() }
      perfLog.slowReqs.unshift(entry)
      if (perfLog.slowReqs.length > 50) perfLog.slowReqs.pop()
      console.warn(`[Slow API] ${duration}ms ${res.config?.method?.toUpperCase()} ${res.config?.url}`)
    }

    // 二进制流（取证包 ZIP）：不是 {code,msg,data} 包装，直接把 Blob 交回调用方
    if (res.config?.responseType === 'blob') {
      setBackend(true)
      return res.data
    }

    const body = res.data
    setBackend(true)
    if (body && body.code === 0) {
      const d = body.data
      // 分页契约归一化：后端 PageResult 字段为 list/total/pages/pageNum/pageSize。
      // 历史页面存在按 records / rows 读取的写法，统一补别名，两种写法都能拿到数组。
      if (d && typeof d === 'object' && !Array.isArray(d) && Array.isArray(d.list)) {
        if (!('records' in d)) d.records = d.list
        if (!('rows' in d)) d.rows = d.list
      }
      return d
    }
    // 业务错误码 401：Token 缺失/过期/验签失败（后端统一以 HTTP 200 + code=401 回包）
    if (body && body.code === 401) {
      // 匿名请求的 401（登出瞬间在途的调用）不是"会话过期"：不踢人也不弹错。
      if (res.config?._hadToken) {
        kickToLogin()
        if (!res.config?.silent) toastBizError(friendlyAuthMsg(body && body.msg))
      }
      return Promise.reject(new Error(friendlyAuthMsg(body && body.msg)))
    }
    // 业务错误（HTTP 200 + code!=0，如参数校验失败/权限不足）统一弹错，
    // 不再依赖各页面自行 catch（吞错时用户会误以为操作成功）。
    if (body && typeof body === 'object' && body.code !== undefined && !res.config?.silent) {
      if (body.code === 4030) {
        const { friendly, permCode, rawMsg } = friendlyPermError(body.msg || '', body.code)
        if (permCode) console.info(`[4030] 权限码: ${permCode} | 原始消息: ${rawMsg}`)
        toastBizError(friendly)
      } else {
        toastBizError(body.msg || '请求失败')
      }
    }
    // 业务码要一并挂到 Error 上：页面才能把「4030 权限不足」与「真的没数据」分开渲染，
    // 于是缺权面板被显示成「暂无 X」。
    const bizErr = new Error(body && body.code === 4030
      ? friendlyPermError(body.msg || '', body.code).friendly
      : ((body && body.msg) || '请求失败'))
    bizErr.code = body?.code
    return Promise.reject(bizErr)
  },
  async (err) => {
    perfLog.totalReqs++
    perfLog.totalErrors++

    const status = err.response?.status
    if (status === 401) {
      if (err.config?._hadToken) {
        kickToLogin()
        if (!err.config?.silent) toastBizError(friendlyAuthMsg(err.response?.data?.msg))
      }
      return Promise.reject(new Error(friendlyAuthMsg(err.response?.data?.msg)))
    }

    // 断网自动重试（仅对无响应/5xx）
    const cfg = err.config
    if (cfg && isRetryableError(err) && !cfg._isRetry && !cfg._isProbe) {
      cfg._retryCount = (cfg._retryCount || 0) + 1
      if (cfg._retryCount <= MAX_RETRY) {
        await sleep(RETRY_DELAY * cfg._retryCount) // 递增延迟
        cfg._isRetry = true
        return http.request(cfg)
      }
    }

    // 超时 ≠ 掉线。axios 20s 到点时服务端往往已经处理完（归档流程已落库），
    // 把 ECONNABORTED 与真·连接拒绝一并渲染成「后端服务未连接」并挂全局横幅，
    // 等于成功响应丢失、界面反像失败，诱导重复提交。
    const isTimeout = err.code === 'ECONNABORTED' || err.code === 'ETIMEDOUT'
    const costMs = err.config?._startTime ? Date.now() - err.config._startTime : 0
    if (isTimeout && costMs > PERF_THRESHOLD) {
      perfLog.slowReqs.unshift({ url: err.config?.url, method: err.config?.method, duration: costMs, time: new Date().toLocaleTimeString() })
      if (perfLog.slowReqs.length > 50) perfLog.slowReqs.pop()
      console.warn(`[Slow API] ${costMs}ms ${String(err.config?.method).toUpperCase()} ${err.config?.url}（等待服务响应超时）`)
    }
    if (isTimeout) {
      const accepted = !!err.config?.longWrite
      if (!err.config?.silent) {
        toastBizError(accepted
          ? '已提交：服务器处理较慢仍在处理中——请勿重复提交，稍后刷新列表确认结果'
          : `系统响应较慢（已等待 ${Math.round(costMs / 1000)} 秒）：本次操作可能已经生效——请勿重复提交，稍后刷新列表确认结果`)
      }
      const timeoutErr = new Error(accepted
        ? '已提交，处理中：请稍后刷新列表确认结果（请勿重复提交）'
        : '请求超时：系统仍在处理，请勿重复提交，稍后刷新查看结果')
      timeoutErr.timeout = true
      timeoutErr.accepted = accepted
      return Promise.reject(timeoutErr)
    }

    // 无响应（连接被拒/超时）或网关类状态码（vite 代理转发失败）→ 判定后端不可达
    if (!status || status === 502 || status === 503 || status === 504) {
      setBackend(false, err.response?.data?.msg || '系统服务暂时无法连接，请稍后重试或联系管理员')
      // 后端不可达已有全局顶部横幅提示，不再重复弹 toast
    } else if (!err.config?.silent) {
      if (status === 403) {
        const raw403Msg = err.response?.data?.msg || err.message || ''
        const { friendly, permCode } = friendlyPermError(raw403Msg, undefined, 403)
        if (permCode) console.info(`[403] 权限码: ${permCode} | 原始消息: ${raw403Msg}`)
        toastBizError(friendly)
      } else {
        toastBizError(err.response?.data?.msg || err.message || '网络错误')
      }
    }
    const e = new Error(err.response?.data?.msg || err.message || '网络错误')
    e.status = status // 供调用方按状态码分流
    return Promise.reject(e)
  }
)
