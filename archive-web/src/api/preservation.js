// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/** 长期保存与完整性巡检 API。 */
import { http } from './http'

export const preservationApi = {
  run: (body) => http.post('/tenant/archive/preservation/tasks', body),
  tasks: (params) => http.get('/tenant/archive/preservation/tasks/page', { params }),
  checks: (id, params) => http.get(`/tenant/archive/preservation/tasks/${id}/checks`, { params }),
  exportCsv: (id) => http.get(`/tenant/archive/preservation/tasks/${id}/export`, { responseType: 'blob' }),
}

export const integrityApi = {
  run: (mode = 'FULL') => http.post('/tenant/archive/integrity-inspection/tasks', { mode }),
  tasks: (params) => http.get('/tenant/archive/integrity-inspection/tasks/page', { params }),
  items: (id, params) => http.get(`/tenant/archive/integrity-inspection/tasks/${id}/items`, { params }),
  exportCsv: (id) => http.get(`/tenant/archive/integrity-inspection/tasks/${id}/export`, { responseType: 'blob' }),
}
