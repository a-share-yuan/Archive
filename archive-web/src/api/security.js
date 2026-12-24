// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/** 密级管理 API（/api/tenant/archive/security-level/**）。 */
import { http } from './http'

export const securityApi = {
  levels: () => http.get('/tenant/archive/security-level/levels'),
  updateArchive: (id, body) => http.post(`/tenant/archive/security-level/archives/${id}`, body),
  changes: (id) => http.get(`/tenant/archive/security-level/archives/${id}/changes`),
  updateUser: (id, level) => http.put(`/tenant/archive/security-level/users/${id}`, { level }),
}

/** 密级展示字典（与后端一致，用于前端提前渲染标签）。 */
export const SECURITY_LEVELS = [
  { code: 'PUBLIC', name: '公开', type: 'success' },
  { code: 'INTERNAL', name: '内部', type: 'info' },
  { code: 'CONFIDENTIAL', name: '秘密', type: 'warning' },
  { code: 'SECRET', name: '机密', type: 'danger' },
]
export function securityLevelLabel(code) {
  return SECURITY_LEVELS.find(item => item.code === code)?.name || code || '内部'
}
export function securityLevelTag(code) {
  return SECURITY_LEVELS.find(item => item.code === code)?.type || 'info'
}
