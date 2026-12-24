// 认证与后台管理 API
import { http } from './http'

/** 图形验证码 */
export function getCaptcha() {
  return http.get('/auth/captcha')
}

/** 统一登录与本地应急登录开关 */
export function getOidcConfig() {
  return http.get('/auth/oidc/config', { silent: true })
}

/** 登录 */
export function login(data) {
  return http.post('/auth/login', data)
}

/** 登出 */
export function logout() {
  return http.post('/auth/logout')
}

/** 当前用户 */
export function getMe() {
  return http.get('/auth/me')
}

/** 修改本人口令 */
export function changePassword(oldPassword, newPassword) {
  return http.post('/auth/change-password', { oldPassword, newPassword })
}

// ---- 后台管理 ----
export const sysUserPage = (params) => http.get('/tenant/sys/user/page', { params })
export const sysUserOptions = (params, config) => http.get('/tenant/sys/user/options', { ...config, params })
export const sysUserDetail = (id) => http.get(`/tenant/sys/user/${id}`)
export const sysUserCreate = (data, password) => http.post('/tenant/sys/user', { user: data, password })
export const sysUserUpdate = (id, data) => http.put(`/tenant/sys/user/${id}`, data)
export const sysUserDelete = (id) => http.delete(`/tenant/sys/user/${id}`)
export const sysUserResetPwd = (id, password) => http.post(`/tenant/sys/user/${id}/reset-password`, { password })
export const sysUserRoles = (id) => http.get(`/tenant/sys/user/${id}/roles`)
export const sysUserAssignRoles = (id, roles) => http.put(`/tenant/sys/user/${id}/roles`, roles)
export const sysUserRolesBatch = (usernames) => http.get('/tenant/sys/user-roles/batch', { params: { usernames: usernames.join(',') } })

export const sysRoleList = () => http.get('/tenant/sys/role/list')
export const sysRoleCreate = (data) => http.post('/tenant/sys/role', data)
export const sysRoleUpdate = (id, data) => http.put(`/tenant/sys/role/${id}`, data)
export const sysRoleDelete = (id) => http.delete(`/tenant/sys/role/${id}`)
export const sysRoleMenus = (code) => http.get(`/tenant/sys/role/${code}/menus`)
export const sysRoleAssignMenus = (code, menus) => http.put(`/tenant/sys/role/${code}/menus`, menus)
export const sysRolePerms = (code) => http.get(`/tenant/sys/role/${code}/perms`)
export const sysRoleAssignPerms = (code, perms) => http.put(`/tenant/sys/role/${code}/perms`, perms)

export const sysMenuList = () => http.get('/tenant/sys/menu/list')
export const sysMenuSave = (data) => http.post('/tenant/sys/menu', data)
export const sysMenuDelete = (id) => http.delete(`/tenant/sys/menu/${id}`)

export const sysPermList = () => http.get('/tenant/sys/permission/list')
export const sysPermSave = (data) => http.post('/tenant/sys/permission', data)
export const sysPermDelete = (id) => http.delete(`/tenant/sys/permission/${id}`)

export const sysLoginLogPage = (params) => http.get('/tenant/sys/login-log/page', { params })

export const sysAuditLogPage = (params) => http.get('/tenant/sys/operation-log/page', { params })
export const sysAuditChainVerify = () => http.post('/tenant/sys/operation-log/verify')
