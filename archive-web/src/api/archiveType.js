import { http } from './http'

/** 列出所有启用的档案类型（下拉选项用） */
export function getEnabledArchiveTypes() {
  return http.get('/archive-type/enabled')
}

/** 列出全部档案类型（管理页面用，含禁用） */
export function getAllArchiveTypes() {
  return http.get('/archive-type/list')
}

/** 新增档案类型 */
export function createArchiveType(data) {
  return http.post('/archive-type', data)
}

/** 修改档案类型 */
export function updateArchiveType(id, data) {
  return http.put(`/archive-type/${id}`, data)
}

/** 删除档案类型 */
export function deleteArchiveType(id) {
  return http.delete(`/archive-type/${id}`)
}