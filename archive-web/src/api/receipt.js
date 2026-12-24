// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/** 档案接收移交清单 API。 */
import { http } from './http'

export const receiptApi = {
  create: (body) => http.post('/tenant/archive/receipts', body),
  update: (id, body) => http.put(`/tenant/archive/receipts/${id}`, body),
  remove: (id) => http.delete(`/tenant/archive/receipts/${id}`),
  page: (params) => http.get('/tenant/archive/receipts/page', { params }),
  detail: (id) => http.get(`/tenant/archive/receipts/${id}`),
  confirm: (id) => http.post(`/tenant/archive/receipts/${id}/confirm`),
  pdf: (id) => http.get(`/tenant/archive/receipts/${id}/pdf`, { responseType: 'blob' }),
}
