// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 档案生命周期工作台 API。
 *
 * 对应后端 ArchiveLifecycleController：{@code /api/tenant/archive/lifecycle/**}。
 * axios baseURL='/api'，故下列各路径省略 /api 前缀。
 *
 * 端点按流水线阶段组织：收集 → 整理 → 归档 → 入柜 → 利用 → 销毁。
 */
import { http } from './http'

const BASE = '/tenant/archive/lifecycle'

export const lifecycleApi = {
  // ── 阶段总览 ──
  stage: (archiveId) => http.get(`${BASE}/${archiveId}/stage`),
  advance: (archiveId, body) => http.post(`${BASE}/${archiveId}/advance`, body),

  // ── 阶段一：收集 ──
  pull: (body) => http.post(`${BASE}/intake/pull`, body, { timeout: 120000 }),
  submissions: (params) => http.get(`${BASE}/intake/submissions`, { params }),
  submissionDetail: (id) => http.get(`${BASE}/intake/submissions/${id}`),
  submissionFiles: (id) => http.get(`${BASE}/intake/submissions/${id}/files`),
  uploadSubmissionFile: (id, file, config) => {
    const data = new FormData()
    data.append('file', file)
    return http.post(`${BASE}/intake/submissions/${id}/files`, data, config)
  },
  deleteSubmissionFile: (id, fileId) => http.delete(`${BASE}/intake/submissions/${id}/files/${fileId}`),
  approve: (submissionId) => http.post(`${BASE}/intake/${submissionId}/approve`, null, { timeout: 120000 }),
  convert: (submissionId) => http.post(`${BASE}/intake/${submissionId}/convert`, null, { timeout: 120000 }),
  returnBill: (submissionId, reason) => http.post(`${BASE}/intake/${submissionId}/return`, { reason }),
  policyDecide: (body) => http.post(`${BASE}/policy/decide`, body),

  // ── 阶段二：整理 ──
  generateFascicles: (archiveId, itemsPerFascicle) =>
    http.post(`${BASE}/${archiveId}/fascicles/generate`, { itemsPerFascicle }, { timeout: 120000 }),
  fascicles: (archiveId) => http.get(`${BASE}/${archiveId}/fascicles`),
  seal: (fascicleId) => http.post(`${BASE}/fascicles/${fascicleId}/seal`),
  print: (archiveId, body) => http.post(`${BASE}/${archiveId}/print`, body),
  printData: (archiveId, fascicleId) =>
    http.get(`${BASE}/${archiveId}/print-data`, { params: { fascicleId } }),
  printJobs: (archiveId) => http.get(`${BASE}/${archiveId}/print-jobs`),

  // ── 阶段三：入库 ──
  bindBox: (archiveId, boxId, reason) => http.post(`${BASE}/${archiveId}/boxing/bind`, { boxId, reason }),
  unbindBox: (archiveId, reason) => http.post(`${BASE}/${archiveId}/boxing/unbind`, { reason }),
  sealCurrentBox: (archiveId) => http.post(`${BASE}/${archiveId}/boxing/seal`),
  shelve: (archiveId, boxId, seal) => http.post(`${BASE}/${archiveId}/shelve`, { boxId, seal }),
  shelfCode: (archiveId) => http.get(`${BASE}/${archiveId}/shelf-code`),
  boxingHistory: (archiveId) => http.get(`${BASE}/${archiveId}/boxing/history`),

  // ── 载体件（原件/纸质副本/数字化副本） ──
  carriers: (archiveId) => http.get(`${BASE}/${archiveId}/carriers`),
  addPaperCopy: (archiveId, body) => http.post(`${BASE}/${archiveId}/carriers/paper-copy`, body),
  addElectronicCopy: (archiveId, body) => http.post(`${BASE}/${archiveId}/carriers/electronic-copy`, body),
  updateCarrierStorage: (carrierId, body) => http.post(`${BASE}/carriers/${carrierId}/storage`, body),
  bindCarrierBox: (carrierId, boxId, reason) => http.post(`${BASE}/carriers/${carrierId}/box`, { boxId, reason }),
  unbindCarrierBox: (carrierId, reason) => http.post(`${BASE}/carriers/${carrierId}/unbox`, { reason }),
  withdrawCarrier: (carrierId, reason) => http.post(`${BASE}/carriers/${carrierId}/withdraw`, { reason }),
  confirmCarrier: (carrierId, remark) => http.post(`${BASE}/carriers/${carrierId}/confirm`, { remark }),

  // ── 阶段四：利用 ──
  checkout: (archiveId, body) => http.post(`${BASE}/${archiveId}/handover/checkout`, body),
  returnArchive: (handoverId, body) => http.post(`${BASE}/handover/${handoverId}/return`, body),
  transfer: (archiveId, body) => http.post(`${BASE}/${archiveId}/handover/transfer`, body),
  handovers: (archiveId) => http.get(`${BASE}/${archiveId}/handovers`),
  overdue: () => http.get(`${BASE}/handovers/overdue`),

  // ── 阶段五：销毁监销 ──
  planSupervision: (destroyId, body) => http.post(`${BASE}/destroy/${destroyId}/supervision`, body),
  uploadReceipt: (supervisionId, body) => http.post(`${BASE}/destroy/supervision/${supervisionId}/receipt`, body),
  supervisions: (destroyId) => http.get(`${BASE}/destroy/${destroyId}/supervisions`),
  receiptFiles: (destroyId, params, config) => http.get(`${BASE}/destroy/${destroyId}/receipt-files/page`, { ...config, params }),
  receiptReady: (destroyId) => http.get(`${BASE}/destroy/${destroyId}/receipt-ready`),
}

/** 外部业务系统推送通道管理（需登录）。 */
export const inboundApi = {
  page: (params) => http.get('/inbound/admin/submission/page', { params }),
  signTest: (body) => http.post('/inbound/sign-test', body),
}

/** 来源类型（FM1-1~FM1-6 + 外部推送）字典。 */
export const SOURCE_TYPES = [
  { value: 'FM1_1', label: 'FM1-1 报账单提交', archiveType: 'BILL' },
  { value: 'FM1_2', label: 'FM1-2 AP发票提交', archiveType: 'INVOICE' },
  { value: 'FM1_3', label: 'FM1-3 手工凭证提交', archiveType: 'VOUCHER' },
  { value: 'FM1_4', label: 'FM1-4 非凭证单据提交', archiveType: 'OTHER' },
  { value: 'FM1_5', label: 'FM1-5 合同提交', archiveType: 'CONTRACT' },
  { value: 'FM1_6', label: 'FM1-6 AP付款单提交', archiveType: 'PAYMENT' },
  { value: 'INBOUND', label: '外部系统推送', archiveType: 'BILL' },
]

/** 阶段字典（与后端 ArchiveLifecycleService 常量一致）。 */
export const STAGES = [
  { key: 'SUBMITTED', label: '收集', desc: '待整理' },
  { key: 'SORTED', label: '整理', desc: '分册与打印' },
  { key: 'ARCHIVING', label: '归档', desc: '审批中' },
  { key: 'SHELVED', label: '入柜', desc: '装盒上架' },
  { key: 'IN_USE', label: '利用', desc: '借阅归还' },
  { key: 'DISPOSING', label: '鉴定', desc: '销毁监销' },
  { key: 'DISPOSED', label: '销毁', desc: '完成' },
]

export const stageIndex = (stage) => STAGES.findIndex(s => s.key === stage)

/** 打印类型字典。 */
export const PRINT_TYPES = [
  { value: 'BILL_COVER', label: '报账单封面' },
  { value: 'VOUCHER', label: '凭证' },
  { value: 'ARCHIVE_COVER', label: '归档封面' },
  { value: 'FASCICLE_LIST', label: '分册清单' },
  { value: 'INVOICE_LIST', label: '发票清单' },
]
