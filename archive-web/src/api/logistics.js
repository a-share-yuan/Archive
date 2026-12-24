// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

import { http } from './http'

/** 实物物流单（前缀 /api/tenant/compliance/logistics） */
export const logisticsApi = {
  page: (params) => http.get('/tenant/compliance/logistics/page', { params }),
  create: (body) => http.post('/tenant/compliance/logistics', body),
  detail: (id) => http.get(`/tenant/compliance/logistics/${id}`),
  transition: (id, body) => http.post(`/tenant/compliance/logistics/${id}/transition`, body),
}
