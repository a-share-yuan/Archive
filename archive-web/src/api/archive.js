// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 档案域 API —— 独立档案系统的全部后端端点。
 *
 * <p><b>端点与 archive-server 的 Controller 对应关系</b>：
 * <ul>
 *   <li>{@code ArchiveController}       → {@code /tenant/compliance/archive/**}</li>
 *   <li>{@code ArchiveAccessController} → {@code /tenant/compliance/archive-access/**}</li>
 *   <li>{@code ArchiveDestroyController}→ {@code /tenant/compliance/archive-destroy/**}</li>
 *   <li>{@code ArchiveAttachmentController} → {@code /tenant/compliance/archive-attachment/**}</li>
 *   <li>{@code VoucherArchiveController} → {@code /tenant/archive/voucher/**}</li>
 *   <li>{@code ShelfController}          → {@code /tenant/archive/shelf/**}</li>
 *   <li>{@code ArchiveRuleController}    → {@code /tenant/archive/rule/**}</li>
 *   <li>{@code EvidencePackageController}→ {@code /tenant/archive/evidence/**}</li>
 * </ul>
 *
 * <p>axios 的 {@code baseURL='/api'}，故下表里的路径均<b>省略 /api 前缀</b>。</p>
 *
 * <p><b>端点前缀约定</b>：
 * <ol>
 *   <li>凭证/库位/规则/取证包四组挂在 {@code /tenant/archive/...}；案卷/调阅/销毁三组在 {@code /tenant/compliance/...}。</li>
 *   <li>{@code POST /tenant/archive/voucher/batch} 的请求体是<b>裸数组</b>
 *       （{@code List<Long>}），不是 {@code {voucherIds:[...]}} 对象。</li>
 * </ol>
 */
import { http, longWrite } from './http'

// ───────────────────────────── 案卷（FM_ARCHIVE） ─────────────────────────────
/** 前缀 {@code /api/tenant/compliance/archive} */
export const archiveApi = {
  /** 案卷分页：archiveType / archiveYear / archiveStatus / keyword */
  page: (params) => http.get('/tenant/compliance/archive/page', { params }),
  /** 新建单卷档案（单张单据归档） */
  create: (body) => http.post('/tenant/compliance/archive/create', body),
  /** 不依赖来源单据的手动建档：直接登记案卷与卷内件 */
  createManualVolume: (body) => http.post('/tenant/compliance/archive/manual-volume', body),
  /** 向待归档手动案卷的指定卷内件上传电子文件 */
  uploadManualFile: (archiveId, itemId, file, config) => {
    const data = new FormData()
    data.append('file', file)
    return http.post(`/tenant/compliance/archive/${archiveId}/items/${itemId}/local-files`, data, config)
  },
  /** 手动案卷已上传的本机文件清单 */
  localFiles: (archiveId) => http.get(`/tenant/compliance/archive/${archiveId}/local-files`),
  /** 单件的电子文件清单（卷内目录逐件展开：来源原始件 + 本系统上传附件） */
  itemFiles: (archiveId, itemId) => http.get(`/tenant/compliance/archive/${archiveId}/items/${itemId}/files`),
  /** 删除手动案卷的本机文件 */
  deleteManualFile: (archiveId, fileId) => http.delete(`/tenant/compliance/archive/${archiveId}/local-files/${fileId}`),
  /**
   * 执行归档＝起流程类长耗时写端点（前端断连时服务端往往已建好实例），
   * 端点级放宽超时。
   */
  do: (id) => http.post(`/tenant/compliance/archive/${id}/archive`, null, { ...longWrite }),
  /** 批量执行归档：逐卷复用原有校验，返回每卷成功/失败明细 */
  batchArchive: (archiveIds) => http.post('/tenant/compliance/archive/batch/archive', { archiveIds }, { ...longWrite }),
  /** 批量读取选中档案目录，失败项保留在结果明细中 */
  batchExport: (archiveIds) => http.post('/tenant/compliance/archive/batch/export', { archiveIds }),
  /** 批量生成打印留痕；打印内容可在档案库逐卷预览 */
  batchPrint: (archiveIds, printType, copies) => http.post('/tenant/compliance/archive/batch/print', { archiveIds, printType, copies }, { ...longWrite }),
  /** 批量实物转移，逐卷校验入柜状态、载体、档案盒与目标货架 */
  batchMove: (body) => http.post('/tenant/compliance/archive/batch/move', body, { ...longWrite }),
  /** 自动归档（按规则批量） */
  auto: (body) => http.post('/tenant/compliance/archive/auto-archive', body, { ...longWrite }),
  /**
   * 发起销毁申请（内控红线：不是一键销毁，走合规链＋双人复核）。
   * reason 走 <b>query 参数</b>，不是 body。
   */
  destroy: (id, reason) => http.post(`/tenant/compliance/archive/${id}/destroy`, null, { params: { reason } }),
  /** 完整性校验并落状态（POST 三态返回 status/verified/message） */
  verify: (id) => http.post(`/tenant/compliance/archive/${id}/verify`),
  /** 只读校验（GET，只算不写） */
  verifyOnly: (id) => http.get(`/tenant/compliance/archive/${id}/verify`),
  /** 按卷重算完整性哈希（改号后回灌） */
  resign: (id) => http.post(`/tenant/compliance/archive/${id}/resign`),
  /** 案卷列表（不分页） */
  list: (params) => http.get('/tenant/compliance/archive/list', { params }),
  /** 案卷检索（不分页） */
  search: (params) => http.get('/tenant/compliance/archive/search', { params }),
  /** 统计（按年） */
  stats: (year) => http.get('/tenant/compliance/archive/stats', { params: { year } }),
  /** 即将到期预警（默认 30 天） */
  expiring: (days) => http.get('/tenant/compliance/archive/expiring', { params: { days } }),
  /** 按 ID 取单卷 */
  getById: (id) => http.get(`/tenant/compliance/archive/${id}`),
  /** 生成实物卷条码、二维码与签名扫码链接 */
  label: (id) => http.get(`/tenant/compliance/archive/${id}/label`),
  /** 校验实物卷扫码令牌并返回对应档案 */
  resolveScan: (token) => http.get('/tenant/compliance/archive/scan/resolve', { params: { token }, silent: true }),
  /** 待归档单据候选（keyword：单号/题名/凭证号） */
  sourceBillsPage: (params, config) => http.get('/tenant/compliance/archive/source-bills/page', { ...config, params }),
  /** 新建案卷并一次挂多件（顺序即件号） */
  createVolume: (body) => http.post('/tenant/compliance/archive/create-volume', body),
  /** 卷内件清单（件号正序，含文件数） */
  items: (id) => http.get(`/tenant/compliance/archive/${id}/items`),
  /** 向待归档卷追加件 */
  addItems: (id, billIds) => http.post(`/tenant/compliance/archive/${id}/items`, { billIds }),
  /** 把一件移出本卷 */
  removeItem: (id, itemId) => http.delete(`/tenant/compliance/archive/${id}/items/${itemId}`),
  /** 件级编页（起页＋页数；同为 0 ＝ 清除） */
  itemPages: (id, itemId, body) => http.post(`/tenant/compliance/archive/${id}/items/${itemId}/pages`, body),
  /** 删除空案卷（仅待归档＋0 件） */
  deleteVolume: (id) => http.delete(`/tenant/compliance/archive/${id}`),
  /** 改卷的载体类型（纸质/电子） */
  carrier: (id, carrierType) => http.post(`/tenant/compliance/archive/${id}/carrier`, { carrierType }),
  /** 卷内文件清单（fileId / fileName / seqNo） */
  volumeFiles: (id) => http.get(`/tenant/compliance/archive/${id}/files`),
  /** 签发卷内文件的一次性取流令牌 */
  volumeFileToken: (id, fileId) => http.post(`/tenant/compliance/archive/${id}/files/${fileId}/token`),
}

// ───────────────────────────── 调阅（ArchiveAccess） ─────────────────────────────
/** 前缀 {@code /api/tenant/compliance/archive-access} */
export const archiveAccessApi = {
  /** 申请调阅（body: archiveId / accessType / accessMedium / reason / requesterId） */
  request: (body) => http.post('/tenant/compliance/archive-access/request', body),
  /** 审批调阅（body: approverId / approved / remark；驳回时 remark 必填） */
  approve: (id, approverId, approved, remark) => http.post(`/tenant/compliance/archive-access/${id}/approve`, { approverId, approved, remark }),
  /** 授予档案访问 */
  grant: (id) => http.post(`/tenant/compliance/archive-access/${id}/grant`),
  /** 按档案查调阅记录 */
  byArchive: (archiveId) => http.get(`/tenant/compliance/archive-access/by-archive/${archiveId}`),
  /** 我的调阅申请（requesterId 必传，否则后端直接返回空列表） */
  myRequests: (requesterId) => http.get('/tenant/compliance/archive-access/my-requests', { params: { requesterId } }),
  /** 待审批列表（不分页） */
  pending: () => http.get('/tenant/compliance/archive-access/pending'),
  /** 调阅申请分页（status 默认 PENDING） */
  pendingPage: (params) => http.get('/tenant/compliance/archive-access/pending/page', { params }),
  /** 按 ID 取调阅申请 */
  getById: (id) => http.get(`/tenant/compliance/archive-access/${id}`),
  /** 删除调阅申请 */
  delete: (id) => http.delete(`/tenant/compliance/archive-access/${id}`),
  /**
   * 借阅取阅的卷内文件清单。
   * 用「调阅申请」当授权凭证：申请人没有 compliance:archive:list 也能看一次，
   * 走档案岗端点必 4030。
   */
  files: (accessId) => http.get(`/tenant/compliance/archive-access/${accessId}/files`),
  /** 借阅取阅的取流令牌 */
  fileToken: (accessId, fileId) => http.post(`/tenant/compliance/archive-access/${accessId}/files/${fileId}/token`),
}

// ───────────────────────────── 销毁（ArchiveDestroy） ─────────────────────────────
/** 前缀 {@code /api/tenant/compliance/archive-destroy} */
export const archiveDestroyApi = {
  /** 创建销毁申请（body: archiveIds[] / reason / applicantId） */
  create: (archiveIds, reason, applicantId) => http.post('/tenant/compliance/archive-destroy/create', { archiveIds, reason, applicantId }),
  /** 审批销毁申请（body: approverId / approved / remark；驳回时 remark 必填 ≥5 字） */
  approve: (id, approverId, approved, remark) => http.post(`/tenant/compliance/archive-destroy/${id}/approve`, { approverId, approved, remark }),
  /** 执行销毁（审批闭环后才落地） */
  execute: (id) => http.post(`/tenant/compliance/archive-destroy/${id}/execute`),
  /** 销毁申请列表（approvalStatus 过滤） */
  list: (approvalStatus) => http.get('/tenant/compliance/archive-destroy/list', { params: { approvalStatus } }),
  /** 销毁申请分页 */
  listPage: (params) => http.get('/tenant/compliance/archive-destroy/list/page', { params }),
  /** 按 ID 取销毁申请 */
  getById: (id) => http.get(`/tenant/compliance/archive-destroy/${id}`),
  /** 登记到期价值研判：DESTROY 或 RETAIN；RETAIN 须传 extendYears */
  appraise: (archiveId, body) => http.post(`/tenant/compliance/archive-destroy/${archiveId}/appraisals`, body),
  /** 查询单卷历次价值研判 */
  appraisals: (archiveId) => http.get(`/tenant/compliance/archive-destroy/${archiveId}/appraisals`),
}

// ───────────────────────────── 归档审批（本机） ─────────────────────────────
/**
 * 前缀 {@code /api/tenant/compliance/archive-approval}
 *
 * <p>「执行归档」把卷推进到 ARCHIVING 并开一张审批单；本机审批与会计系统
 * FM_ARCHIVE 流程回调写同一张单（谁先定论谁生效，另一条按重复回调忽略）。</p>
 */
export const archiveApprovalApi = {
  /** 待审批池（status 为空取全部，按提交时间倒序） */
  list: (params) => http.get('/tenant/compliance/archive-approval/list', { params }),
  /** 单卷审批轮次（倒序，最新一轮在前） */
  byArchive: (archiveId) => http.get(`/tenant/compliance/archive-approval/by-archive/${archiveId}`),
  /** 按 ID 取审批单 */
  getById: (id) => http.get(`/tenant/compliance/archive-approval/${id}`),
  /** 签署（approved=true 通过定稿；驳回时 remark 必填 ≥5 字） */
  decide: (id, approved, remark) => http.post(`/tenant/compliance/archive-approval/${id}/decide`, { approved, remark }),
}

// ───────────────────────────── 附件（ArchiveAttachment） ─────────────────────────────
/** 前缀 {@code /api/tenant/compliance/archive-attachment} */
export const archiveAttachmentApi = {
  /** 新增档案附件 */
  create: (body) => http.post('/tenant/compliance/archive-attachment/create', body),
  /** 按档案查附件（件级按件号在前、卷级垫后） */
  byArchive: (archiveId) => http.get(`/tenant/compliance/archive-attachment/by-archive/${archiveId}`),
  /** 某一卷内件下的附件 */
  byItem: (archiveId, itemId) => http.get(`/tenant/compliance/archive-attachment/by-item/${archiveId}/${itemId}`),
  /** 卷级附件（卷内目录、备考表、检测报告等整卷共用物） */
  volumeLevel: (archiveId) => http.get(`/tenant/compliance/archive-attachment/volume-level/${archiveId}`),
  /** 件内附件计数，卷内目录一次渲染 */
  countByItem: (archiveId) => http.get(`/tenant/compliance/archive-attachment/count-by-item/${archiveId}`),
  /** 件内顺序调整：offset=-1 上移，1 下移 */
  move: (id, archiveId, offset) => http.put(`/tenant/compliance/archive-attachment/${id}/move`, null, { params: { archiveId, offset } }),
  /** 改件内角色 */
  updateRole: (id, archiveId, docRole) => http.put(`/tenant/compliance/archive-attachment/${id}/role`, null, { params: { archiveId, docRole } }),
  /** 设置附件在件内的页区间（起页 + 页数；同时为空表示清除） */
  updatePages: (id, archiveId, pageFrom, pageCount) => http.put(`/tenant/compliance/archive-attachment/${id}/pages`, null, {
    params: { archiveId, pageFrom: pageFrom ?? undefined, pageCount: pageCount ?? undefined },
  }),
  /** 角色字典 */
  roles: () => http.get('/tenant/compliance/archive-attachment/roles'),
  /** 按 ID 取附件 */
  getById: (id) => http.get(`/tenant/compliance/archive-attachment/${id}`),
  /** 回收站（30 天内的软删除附件） */
  recycle: (params) => http.get('/tenant/compliance/archive-attachment/recycle', { params }),
  /** 从回收站恢复 */
  restore: (id, archiveId) => http.post(`/tenant/compliance/archive-attachment/${id}/restore`, null, { params: { archiveId } }),
  /** 永久清除回收站附件 */
  purge: (id) => http.delete(`/tenant/compliance/archive-attachment/${id}/purge`),
  /** 删除附件 */
  delete: (id) => http.delete(`/tenant/compliance/archive-attachment/${id}`),
}

// ───────────────────────────── 凭证穿透（核心） ─────────────────────────────
/** 前缀 {@code /api/tenant/archive/voucher} */
export const voucherApi = {
  /** 按凭证主键穿透（内部接口） */
  trace: (voucherId) => http.get(`/tenant/archive/voucher/${voucherId}`),
  /** 按凭证号穿透（审计手上只有凭证号时的入口） */
  traceByNo: (voucherNo) => http.get(`/tenant/archive/voucher/by-no/${encodeURIComponent(voucherNo)}`),
  /**
   * 批量穿透。
   * <p><b>请求体是裸数组 {@code List<Long>}</b>，不是 {@code {voucherIds:[...]}}，
   * 传对象会 400。</p>
   */
  traceBatch: (voucherIds) => http.post('/tenant/archive/voucher/batch', voucherIds),
}

// ───────────────────────────── 数电票结构化要素 ─────────────────────────────
/** 前缀 {@code /api/inbound}（入站通道），管理端查询需登录。 */
export const einvoiceApi = {
  /** 按凭证号取数电票要素（穿透页展示） */
  byVoucher: (voucherNo) => http.get('/inbound/einvoice/by-voucher', { params: { voucherNo } }),
  /** 数电票台账分页 */
  page: (params) => http.get('/inbound/admin/einvoice/page', { params }),
  /** 单张明细（含原始XML） */
  detail: (id) => http.get(`/inbound/admin/einvoice/${id}`),
}

export const standardVoucherApi = {
  page: (params) => http.get('/inbound/admin/standard-voucher/page', { params }),
  detail: (id) => http.get(`/inbound/admin/standard-voucher/${id}`),
}

/**
 * 电子凭证治理：变更留痕 / 票面与入账比对 / 重复票处置。
 * bizType 只能是 STANDARD_VOUCHER 或 EINVOICE。
 */
export const voucherGovernanceApi = {
  /** 变更历史 + 哈希链校验 */
  changes: (bizType, id) => http.get(`/inbound/admin/voucher/${bizType}/${id}/changes`),
  /** 人工修正票面（body: { fields, reason }） */
  correct: (bizType, id, body) => http.post(`/inbound/admin/voucher/${bizType}/${id}/correct`, body),
  /** 比对结果明细 */
  reconcile: (bizType, id) => http.get(`/inbound/admin/voucher/${bizType}/${id}/reconcile`),
  /** 重新比对（现场调会计系统） */
  reconcileRun: (bizType, id) => http.post(`/inbound/admin/voucher/${bizType}/${id}/reconcile/run`),
  /** 处置差异（body: { action: CONFIRM|IGNORE, remark }） */
  reconcileHandle: (bizType, id, body) => http.post(`/inbound/admin/voucher/${bizType}/${id}/reconcile/handle`, body),
  /** 重跑查重 */
  dedupRecheck: (bizType, id) => http.post(`/inbound/admin/voucher/${bizType}/${id}/dedup/recheck`),
  /** 人工确认非重复（body: { remark }） */
  dedupConfirm: (bizType, id, body) => http.post(`/inbound/admin/voucher/${bizType}/${id}/dedup/confirm`, body),
  /** 疑似重复队列 */
  suspect: () => http.get('/inbound/admin/voucher/suspect'),
}

// ───────────────────────────── 库位 / 档案盒 ─────────────────────────────
/** 前缀 {@code /api/tenant/archive/shelf} */
export const shelfApi = {
  /** 库位列表（areaName 过滤） */
  list: (areaName) => http.get('/tenant/archive/shelf/list', { params: { areaName } }),
  /** 档案盒列表（archiveYear 过滤） */
  boxes: (archiveYear) => http.get('/tenant/archive/shelf/boxes', { params: { archiveYear } }),
  /** 按已定位档案的货架号补充库位详情，不用于按货架号查询档案 */
  byCode: (shelfCode) => http.get(`/tenant/archive/shelf/by-code/${encodeURIComponent(shelfCode)}`),
  /** 新增库位（body: ArShelf） */
  createShelf: (body) => http.post('/tenant/archive/shelf', body),
  /** 新增档案盒（body: ArArchiveBox） */
  createBox: (body) => http.post('/tenant/archive/shelf/box', body),
  /** 按规则生成货架号 */
  suggestShelfCode: (params) => http.get('/tenant/archive/shelf/code/shelf', { params }),
  /** 按规则生成下一个盒号 */
  suggestBoxCode: (archiveYear) => http.get('/tenant/archive/shelf/code/box', { params: { archiveYear } }),
  /** 盒脊标签（Code128 + 二维码） */
  boxLabel: (boxId) => http.get(`/tenant/archive/shelf/box/${boxId}/label`),
  /** 盒内卷清单 */
  boxVolumes: (boxId) => http.get(`/tenant/archive/shelf/box/${boxId}/volumes`),
  /** 盒级操作台账（封/拆/移库） */
  boxOperations: (boxId) => http.get(`/tenant/archive/shelf/box/${boxId}/operations`),
  /** 封盒 */
  sealBox: (boxId) => http.post(`/tenant/archive/shelf/box/${boxId}/seal`),
  /** 拆封（必须填写原因） */
  unsealBox: (boxId, reason) => http.post(`/tenant/archive/shelf/box/${boxId}/unseal`, { reason }),
  /** 整盒移库 */
  moveBox: (boxId, shelfId, reason) => http.post(`/tenant/archive/shelf/box/${boxId}/move`, { shelfId, reason }),
}

// ───────────────────────────── 归档规则 ─────────────────────────────
/** 前缀 {@code /api/tenant/archive/rule} */
export const archiveRuleApi = {
  /** 规则列表（bizType 过滤） */
  list: (bizType) => http.get('/tenant/archive/rule/list', { params: { bizType } }),
  /** 取某业务类型的生效规则 */
  resolve: (bizType) => http.get('/tenant/archive/rule/resolve', { params: { bizType } }),
  /** 取保管年限（带管理办法默认值兜底） */
  retentionYears: (bizType) => http.get('/tenant/archive/rule/retention-years', { params: { bizType } }),
  /** 新增规则 */
  create: (body) => http.post('/tenant/archive/rule', body),
  /** 更新规则 */
  update: (body) => http.put('/tenant/archive/rule', body),
  /** 删除规则 */
  delete: (id) => http.delete(`/tenant/archive/rule/${id}`),
}

export const archiveMetadataApi = {
  templates: (bizType) => http.get('/tenant/archive/metadata/templates', { params: { bizType } }),
  saveTemplate: (body) => body.id ? http.put('/tenant/archive/metadata/templates', body) : http.post('/tenant/archive/metadata/templates', body),
  deleteTemplate: (id) => http.delete(`/tenant/archive/metadata/templates/${id}`),
  byArchive: (archiveId) => http.get(`/tenant/archive/metadata/archive/${archiveId}`),
  saveArchive: (archiveId, values) => http.put(`/tenant/archive/metadata/archive/${archiveId}`, values),
  assistSuggest: (body) => http.post('/tenant/archive/metadata/assist/suggest', body),
  archiveNoRules: (bizType) => http.get('/tenant/archive/metadata/archive-no-rules', { params: { bizType } }),
  saveArchiveNoRule: (body) => body.id ? http.put('/tenant/archive/metadata/archive-no-rules', body) : http.post('/tenant/archive/metadata/archive-no-rules', body),
  deleteArchiveNoRule: (id) => http.delete(`/tenant/archive/metadata/archive-no-rules/${id}`),
  previewArchiveNo: (params) => http.get('/tenant/archive/metadata/archive-no-rules/preview', { params }),
}

// ───────────────────────────── 取证包 ─────────────────────────────
/** 前缀 {@code /api/tenant/archive/evidence} */
export const evidenceApi = {
  /**
   * 生成取证包（body: {voucherIds:[...], packageName, keyword}）。
   * <p>{@code keyword} 传穿透页原始查询串：归档卷的 voucherId 是合成负值，只按它重放会丢卷内件附件。</p>
   */
  generate: (voucherIds, packageName, keyword) => http.post('/tenant/archive/evidence/generate', { voucherIds, packageName, keyword }),
  /** 取证包列表 */
  list: () => http.get('/tenant/archive/evidence/list'),
  /**
   * 批量打印取证包（ZIP 二进制流）。
   * <p>此端点<b>不走 {code,msg,data} 包装</b>，直接回 {@code application/zip} 流，
   * 故必须 {@code responseType:'blob'}——否则会被响应拦截器当成业务失败处理。</p>
   */
  print: (packageNo, purpose) => http.get(`/tenant/archive/evidence/print/${encodeURIComponent(packageNo)}`,
    { responseType: 'blob', params: purpose ? { purpose } : undefined }),
  /** 下载留痕（受控导出追溯） */
  downloads: (packageNo) => http.get('/tenant/archive/evidence/downloads', { params: { packageNo: packageNo || undefined } }),
}

// ───────────────────────────── 看板统计 ─────────────────────────────
/** 前缀 {@code /api/tenant/archive/stats} */
export const archiveStatsApi = {
  /** 看板总览：类型结构 / 归档趋势 / 到期分布 */
  overview: (months) => http.get('/tenant/archive/stats/overview', { params: { months: months || 6 } }),
}

export const todoApi = {
  overview: (limit = 5) => http.get('/tenant/archive/todo', { params: { limit } }),
}

export const noticeApi = {
  list: (limit = 10) => http.get('/tenant/archive/notices', { params: { limit } }),
  markRead: (id) => http.post(`/tenant/archive/notices/${id}/read`),
  markAllRead: () => http.post('/tenant/archive/notices/read-all'),
}

export const globalSearchApi = {
  search: (keyword, limit = 8) => http.get('/tenant/archive/global/search', { params: { keyword, limit } }),
}

// ───────────────────────────── 四性检测 ─────────────────────────────
/** 前缀 {@code /api/tenant/archive/four-nature} */
export const fourNatureApi = {
  /** 执行检测（trigger: MANUAL / ARCHIVE_GATE） */
  check: (archiveId, trigger) => http.post(`/tenant/archive/four-nature/check/${archiveId}`,
    null, { params: { trigger: trigger || 'MANUAL' } }),
  /** 最近一次结论 */
  latest: (archiveId) => http.get(`/tenant/archive/four-nature/latest/${archiveId}`),
  /** 检测历史分页 */
  page: (params) => http.get('/tenant/archive/four-nature/page', { params }),
  /** 报告（HTML，新窗口打开或另存） */
  report: (checkId) => http.get(`/tenant/archive/four-nature/report/${checkId}`,
    { responseType: 'blob' }),
}
