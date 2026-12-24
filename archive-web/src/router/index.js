// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

import { createRouter, createWebHashHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { safeInternalPath, store } from '../api/http'
import { isMobileClient } from '../utils/device'

/**
 * 独立档案系统的路由表。
 *
 * <p>包含凭证穿透、生命周期、档案业务、库位、规则与后台管理路由。
 * 登录态由本地 Token 判定，页面与按钮权限来自 JWT claims，
 * 后端接口通过 @RequiresPerm 做最终权限裁决。
 */
const routes = [
  // 登录页：独立档案系统自带登录端点（用户名/口令/验证码），兼容 SSO Token 落地
  { path: '/login', component: () => import('../views/common/Login.vue'), meta: { public: true, title: '登录' } },
  {
    path: '/',
    component: () => import('../views/common/Layout.vue'),
    children: [
      { path: '', redirect: () => (isMobileClient() ? '/m/todo' : '/dashboard') },
      { path: 'dashboard', component: () => import('../views/dashboard/ArchiveDashboard.vue'), meta: { title: '档案工作台' } },
      { path: 'my-todo', component: () => import('../views/todo/MyTodo.vue'), meta: { title: '我的待办', perms: 'compliance:archive:list' } },
      // 凭证穿透（核心）：审计/税务/政府会计的唯一业务入口
      { path: 'voucher/trace', component: () => import('../views/voucher/VoucherTrace.vue'), meta: { title: '凭证穿透' } },
      // 生命周期工作台（27 项需求的统一操作面：收集→整理→归档→入柜→利用→销毁）
      { path: 'lifecycle', component: () => import('../views/lifecycle/LifecycleBoard.vue'), meta: { title: '生命周期工作台' } },
      // 档案管理（四个页签：归档整理 / 档案库 / 借阅利用 / 鉴定销毁）
      { path: 'archive/filing', component: () => import('../views/archive/ArchiveBoard.vue'), props: { tab: 'archive', scope: 'filing' }, meta: { title: '归档整理' } },
      { path: 'archive/manual', component: () => import('../views/archive/ManualArchiveEntry.vue'), meta: { title: '手动录入', perms: 'compliance:archive:create' } },
      { path: 'archive/library', component: () => import('../views/archive/ArchiveBoard.vue'), props: { tab: 'archive', scope: 'library' }, meta: { title: '档案库' } },
      { path: 'archive/access', component: () => import('../views/archive/ArchiveBoard.vue'), props: { tab: 'access' }, meta: { title: '借阅利用' } },
      { path: 'archive/destroy', component: () => import('../views/archive/ArchiveBoard.vue'), props: { tab: 'destroy' }, meta: { title: '鉴定销毁' } },
      // 电子凭证会计数据标准结构化要素台账
      { path: 'einvoice', component: () => import('../views/einvoice/EinvoiceLedger.vue'), meta: { title: '电子凭证台账', perms: 'compliance:archive:list' } },
      // 库位与档案盒
      { path: 'shelf', component: () => import('../views/shelf/ShelfManage.vue'), meta: { title: '库位与档案盒' } },
      // 档案接收移交清单
      { path: 'receipts', component: () => import('../views/archive/ReceiptList.vue'), meta: { title: '档案接收', perms: 'compliance:archive:list', role: 'ADMIN' } },
      // 报表中心：移交/保管/销毁三类清册 + 年度统计
      { path: 'logistics', component: () => import('../views/logistics/LogisticsManage.vue'), meta: { title: '实物物流', perms: 'compliance:archive:list' } },
      { path: 'recycle', component: () => import('../views/archive/RecycleBin.vue'), meta: { title: '回收站', perms: 'compliance:archiveattachment:list' } },
      { path: 'reports', component: () => import('../views/archive/ReportCenter.vue'), meta: { title: '报表中心', perms: 'compliance:archive:list' } },
      // 档案盘点：按库位/盒创建任务，扫码核对
      { path: 'inventory', component: () => import('../views/archive/Inventory.vue'), meta: { title: '档案盘点', perms: 'compliance:archive:list', role: 'ADMIN' } },
      // 长期保存与完整性巡检
      { path: 'preservation', component: () => import('../views/archive/Preservation.vue'), meta: { title: '长期保存', perms: 'compliance:archive:list' } },
      { path: 'integrity-inspection', component: () => import('../views/archive/IntegrityInspection.vue'), meta: { title: '完整性巡检', perms: 'compliance:archive:list' } },
      // 归档规则
      { path: 'rule', component: () => import('../views/rule/ArchiveRuleManage.vue'), meta: { title: '归档规则' } },
      // 后台管理（照搬 BCP：用户/角色/菜单/权限/登录日志）
      { path: 'sys', component: () => import('../views/sys/SysAdmin.vue'), meta: { title: '系统管理', perms: 'sys:user:list' } },
      { path: 'security/audit', component: () => import('../views/sys/ArchiveAuditPage.vue'), meta: { title: '操作审计', perms: 'sys:audit:list', role: 'SECURITY_AUDITOR' } },
    ],
  },
  // 移动只读利用端：窄屏查看待办、审批、调阅、库位与取证包；管理操作仍在桌面端
  {
    path: '/m',
    component: () => import('../views/mobile/MobileLayout.vue'),
    children: [
      { path: '', redirect: '/m/todo' },
      { path: 'todo', component: () => import('../views/mobile/MobileTodo.vue'), meta: { title: '待办' } },
      { path: 'approval', component: () => import('../views/mobile/MobileApproval.vue'), meta: { title: '审批' } },
      { path: 'access', component: () => import('../views/mobile/MobileAccess.vue'), meta: { title: '调阅' } },
      { path: 'shelf', component: () => import('../views/mobile/MobileShelf.vue'), meta: { title: '库位' } },
      { path: 'evidence', component: () => import('../views/mobile/MobileEvidence.vue'), meta: { title: '取证包' } },
    ],
  },
  // 兜底：未匹配路由显示 404
  { path: '/:pathMatch(.*)*', component: () => import('../views/common/NotFound.vue'), meta: { title: '页面不存在' } },
]

const router = createRouter({ history: createWebHashHistory(), routes })

/**
 * 全站路由守卫。
 *
 * <p>登录态来自本地 Token；有效性由后端业务请求裁决。
 * 带权限码的路由在前端做入口拦截，后端仍逐请求校验权限。
 */
router.beforeEach((to) => {
  // 已登录再访登录页：直接回业务页
  if (to.path === '/login' && store.token) {
    ElMessage.info('已登录，已返回档案工作台')
    return safeInternalPath(to.query.redirect) || (isMobileClient() ? '/m/todo' : '/dashboard')
  }
  if (!to.meta.public && !store.token) {
    const redirect = safeInternalPath(to.fullPath)
    return redirect ? { path: '/login', query: { redirect } } : '/login'
  }
  // 后台管理等带权限码的路由：无权限禁止直达
  if (to.meta.perms) {
    const perms = store.user?.perms || []
    const set = new Set(Array.isArray(perms) ? perms : String(perms).split(','))
    if (!set.has('*:*:*') && !set.has(to.meta.perms)) {
      ElMessage.warning('您没有访问该页面的权限')
      return '/dashboard'
    }
  }
  if (to.meta.role) {
    const roles = store.user?.roles || []
    const set = new Set(Array.isArray(roles) ? roles : String(roles).split(','))
    if (!set.has(to.meta.role)) {
      ElMessage.warning('该页面仅允许指定安全角色访问')
      return '/dashboard'
    }
  }
  return true
})

export default router
