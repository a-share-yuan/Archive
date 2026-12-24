// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 报表中心 API：移交/保管/销毁三类清册 + 年度统计。
 * axios baseURL='/api'，故路径省略 /api 前缀。
 */
import { http } from './http'

export const reportApi = {
  transferList: (body) => http.post('/tenant/archive/reports/transfer-list', body),
  holdingList: (body) => http.post('/tenant/archive/reports/holding-list', body),
  destroyList: (body) => http.post('/tenant/archive/reports/destroy-list', body),
  page: (params) => http.get('/tenant/archive/reports/page', { params }),
  annual: (year) => http.get('/tenant/archive/reports/annual', { params: { year } }),
  /** 下载清册 CSV（二进制流） */
  download: (id) => http.get(`/tenant/archive/reports/${id}/download`, { responseType: 'blob' }),
  /** 生成并下载年度报表 CSV */
  annualExport: (year) => http.get('/tenant/archive/reports/annual/export',
    { params: { year }, responseType: 'blob' }),
}

/** 二进制流保存为本地文件；调用方负责传入带扩展名的文件名。 */
export function saveBlob(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = fileName
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
