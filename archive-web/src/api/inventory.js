// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/** 档案盘点 API（/api/tenant/archive/inventory/**）。 */
import { http } from './http'

export const inventoryApi = {
  create: (body) => http.post('/tenant/archive/inventory/tasks', body),
  page: (params) => http.get('/tenant/archive/inventory/tasks/page', { params }),
  detail: (id) => http.get(`/tenant/archive/inventory/tasks/${id}`),
  items: (id, params) => http.get(`/tenant/archive/inventory/tasks/${id}/items`, { params }),
  scan: (id, code) => http.post(`/tenant/archive/inventory/tasks/${id}/scan`, { code }),
  finish: (id) => http.post(`/tenant/archive/inventory/tasks/${id}/finish`),
  cancel: (id, reason) => http.post(`/tenant/archive/inventory/tasks/${id}/cancel`, { reason }),
  exportCsv: (id) => http.get(`/tenant/archive/inventory/tasks/${id}/export`, { responseType: 'blob' }),
}
