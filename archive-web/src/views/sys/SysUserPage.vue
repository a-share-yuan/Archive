<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="user-manage archive-page">
    <header class="user-head">
      <div>
        <span class="user-eyebrow">身份与访问控制</span>
        <h1>让每一个账号都有清晰可见的权限边界</h1>
        <p>从用户身份到角色连接，再到口令安全，所有变更都在右侧工作面板中完成并保留服务端留痕。</p>
      </div>
      <div class="user-head__seal" aria-hidden="true"><span>在册账号</span><strong>{{ total }}</strong><small>USER DIRECTORY</small></div>
    </header>

    <section class="user-metrics" aria-label="用户概览">
      <article><span class="user-metric__icon"><el-icon><UserFilled /></el-icon></span><div><span>用户总数</span><strong>{{ total }}</strong><small>服务端在册账号</small></div></article>
      <article class="is-active"><span class="user-metric__icon"><el-icon><CircleCheck /></el-icon></span><div><span>本页正常</span><strong>{{ activeCount }}</strong><small>当前页可登录账号</small></div></article>
      <article class="is-warning"><span class="user-metric__icon"><el-icon><Lock /></el-icon></span><div><span>本页禁用</span><strong>{{ disabledCount }}</strong><small>当前页暂停使用</small></div></article>
      <article class="is-protected"><span class="user-metric__icon"><el-icon><Lock /></el-icon></span><div><span>受保护账号</span><strong>{{ protectedCount }}</strong><small>内置管理员不可删除</small></div></article>
    </section>

    <section class="user-toolbar archive-panel">
      <div class="user-toolbar__search">
        <el-input v-model="q.keyword" placeholder="输入用户名检索" clearable @keyup.enter="search">
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button type="primary" @click="search"><el-icon><Search /></el-icon>查询</el-button>
      </div>
      <div class="user-toolbar__actions">
        <span><el-icon><InfoFilled /></el-icon>点击用户行打开身份编辑面板</span>
        <el-button :loading="loading" @click="load"><el-icon><RefreshRight /></el-icon>刷新</el-button>
        <el-button type="success" @click="openCreate"><el-icon><Plus /></el-icon>新增用户</el-button>
      </div>
    </section>

    <section class="user-directory archive-panel">
      <header class="user-directory__head">
        <div><span class="user-directory__mark"><el-icon><User /></el-icon></span><div><h2>用户身份名册</h2><p>当前页 {{ rows.length }} 个身份 · 角色关系批量回读</p></div></div>
        <span class="user-directory__status"><i />{{ loading ? '正在同步' : '身份关系已同步' }}</span>
      </header>
      <el-table
        :data="rows"
        v-loading="loading"
        row-key="id"
        size="small"
        empty-text="没有匹配的用户身份"
        :row-class-name="rowClassName"
        @row-click="openEdit"
      >
        <el-table-column label="用户身份" min-width="220">
          <template #default="{ row }">
            <div class="user-identity">
              <span class="user-avatar" :class="`is-${row.status === 'ACTIVE' ? 'active' : 'disabled'}`">{{ initials(row) }}</span>
              <div><strong>{{ row.realName || row.username }}</strong><span>@{{ row.username }}</span></div>
              <el-tag v-if="isProtected(row)" size="small" type="warning" effect="plain"><el-icon><Lock /></el-icon>内置</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <span class="user-state" :class="`is-${row.status === 'ACTIVE' ? 'active' : 'disabled'}`"><i />{{ row.status === 'ACTIVE' ? '正常' : '禁用' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="密级" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" :type="securityLevelTag(row.securityLevel)">{{ securityLevelLabel(row.securityLevel) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="角色连接" min-width="190">
          <template #default="{ row }">
            <div class="user-role-list">
              <el-tag v-for="name in roleNames(row).slice(0, 2)" :key="name" size="small" effect="plain">{{ name }}</el-tag>
              <el-tag v-if="roleNames(row).length > 2" size="small" type="info">+{{ roleNames(row).length - 2 }}</el-tag>
              <span v-if="!roleNames(row).length" class="user-role-empty">尚未连接角色</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="数据范围" width="110" align="center">
          <template #default="{ row }"><span class="user-scope">范围 {{ row.dataScope ?? '—' }}</span></template>
        </el-table-column>
        <el-table-column label="最近登录" min-width="160">
          <template #default="{ row }">
            <div class="user-login"><strong>{{ row.lastLoginTime || '尚未登录' }}</strong><span>失败 {{ row.failCount ?? 0 }} 次</span></div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="224" fixed="right" align="center">
          <template #default="{ row }">
            <div class="user-row-actions">
              <el-button link type="primary" @click.stop="openEdit(row)"><el-icon><EditPen /></el-icon>编辑</el-button>
              <el-button link type="primary" @click.stop="openRoles(row)"><el-icon><Connection /></el-icon>角色</el-button>
              <el-button link type="warning" @click.stop="openReset(row)"><el-icon><Key /></el-icon>口令</el-button>
              <el-button link type="danger" :disabled="isProtected(row)" @click.stop="remove(row)"><el-icon><Delete /></el-icon>{{ isProtected(row) ? '受保护' : '删除' }}</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <div class="user-directory__footer">
        <span><el-icon><Lock /></el-icon>所有管理操作均按当前登录账号的权限由服务端校验</span>
        <el-pagination background layout="total, prev, pager, next" :total="total" :page-size="q.size" :current-page="q.page" @current-change="changePage" />
      </div>
    </section>

    <WorkPanel v-model="editPanel" :title="editing.id ? '编辑用户身份' : '新增用户身份'" size="min(920px, 100vw)">
      <div class="user-editor">
        <aside class="user-editor__preview" aria-label="用户身份实时预览">
          <header><span><i />实时身份卡</span><small>{{ editing.id ? '保存后更新名册' : '尚未写入名册' }}</small></header>
          <div class="identity-card" :class="{ 'is-disabled': editing.status !== 'ACTIVE' }">
            <span class="identity-card__clip"></span>
            <div class="identity-card__avatar">{{ initials(editing) }}</div>
            <span class="identity-card__type">ARCHIVE IDENTITY</span>
            <h3>{{ editing.realName || editing.username || '待登记用户' }}</h3>
            <p>@{{ editing.username || 'username' }}</p>
            <div class="identity-card__state"><i />{{ editing.status === 'ACTIVE' ? '可正常使用' : '账号已禁用' }}</div>
            <dl>
              <div><dt>登录账号</dt><dd>{{ editing.username || '待设置' }}</dd></div>
              <div><dt>数据范围</dt><dd>范围 {{ editing.dataScope ?? 1 }}</dd></div>
              <div><dt>角色关系</dt><dd>{{ editing.id ? roleNames(editing).length : 0 }} 个角色</dd></div>
            </dl>
            <span class="identity-card__barcode"></span>
          </div>
          <div v-if="editing.id && isProtected(editing)" class="protected-note"><el-icon><Lock /></el-icon><div><strong>内置管理员账号</strong><p>用户名不可修改，账号不可删除。状态与口令变更仍由服务端记录。</p></div></div>
          <p v-else class="user-preview-hint"><el-icon><InfoFilled /></el-icon>身份卡仅用于核对字段，不会写入额外业务数据。</p>
        </aside>

        <el-form ref="editFormRef" :model="editing" label-position="top" class="user-form">
          <div class="user-form__intro"><span>{{ editing.id ? '维护既有身份' : '登记新的身份' }}</span><p>带锁定的字段由系统身份决定，保存后立即回读用户与角色关系。</p></div>
          <el-form-item label="用户名" prop="username">
            <el-input v-model="editing.username" :disabled="!!editing.id" maxlength="64" placeholder="用于登录的唯一账号名">
              <template #prefix><el-icon><User /></el-icon></template>
            </el-input>
          </el-form-item>
          <el-form-item label="姓名"><el-input v-model="editing.realName" maxlength="100" placeholder="请输入用户姓名" /></el-form-item>
          <el-form-item label="账号状态">
            <el-radio-group v-model="editing.status" class="user-status-options">
              <el-radio-button value="ACTIVE"><el-icon><CircleCheck /></el-icon>正常</el-radio-button>
              <el-radio-button value="DISABLED"><el-icon><Lock /></el-icon>禁用</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="数据范围">
            <el-select v-model="editing.dataScope" style="width: 100%">
              <el-option v-for="scope in 5" :key="scope" :label="`数据范围 ${scope}`" :value="scope" />
            </el-select>
            <small class="user-form-hint">沿用系统既有范围编号，不在界面重新解释授权口径。</small>
          </el-form-item>
          <el-form-item label="用户密级">
            <el-select v-model="editing.securityLevel" style="width: 100%" placeholder="默认内部">
              <el-option v-for="item in securityLevelOptions" :key="item.code" :label="item.name" :value="item.code" />
            </el-select>
            <small class="user-form-hint">用户密级决定可读档案的最高密级；管理员、安全保密员、审计员不受限。</small>
          </el-form-item>
          <el-form-item v-if="!editing.id" label="初始口令">
            <el-input v-model="initPassword" type="password" show-password maxlength="32" placeholder="可选；留空由管理员后续重置" />
            <small class="user-form-hint">设置后仍需符合服务端口令策略，口令不会在身份卡中展示。</small>
          </el-form-item>
          <el-alert v-if="editing.id" title="角色关系在“角色”面板中单独分配" type="info" :closable="false" show-icon />
        </el-form>
      </div>
      <template #footer>
        <el-button @click="editPanel = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveUser"><el-icon><Check /></el-icon>保存身份</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="rolePanel" :title="`分配角色 · ${current?.username || ''}`" size="min(720px, 100vw)">
      <div class="role-assignment">
        <div class="role-connection" aria-label="用户与角色连接预览">
          <div class="role-connection__user">
            <span class="user-avatar" :class="`is-${current?.status === 'ACTIVE' ? 'active' : 'disabled'}`">{{ initials(current || {}) }}</span>
            <div><strong>{{ current?.realName || current?.username || '用户' }}</strong><span>@{{ current?.username || 'username' }}</span></div>
          </div>
          <div class="role-connection__wire"><i /><i /><i /><span></span></div>
          <div class="role-connection__hub" :class="{ 'is-connected': checkedRoles.length }"><el-icon><Connection /></el-icon><strong>{{ checkedRoles.length }}</strong><small>已连接</small></div>
        </div>

        <div class="role-assignment__head">
          <div><h3>选择角色连接</h3><p>勾选结果会形成账号的权限入口，保存后回读名册。</p></div>
          <el-tag type="primary" effect="plain">{{ checkedRoles.length }} 个已选</el-tag>
        </div>

        <div v-if="rolesLoading" class="role-loading"><el-icon class="is-loading"><Loading /></el-icon><span>正在读取账号当前角色与角色目录</span></div>
        <div v-else-if="roleError" class="role-loading is-error"><el-icon><Warning /></el-icon><span>{{ roleError }}</span><el-button text type="primary" @click="reloadRoles">重新读取</el-button></div>
        <el-checkbox-group v-else v-model="checkedRoles" class="role-options">
          <el-checkbox v-for="role in allRoles" :key="role.roleCode" :value="role.roleCode" class="role-option">
            <div class="role-option__card" :class="{ 'is-checked': checkedRoles.includes(role.roleCode) }">
              <span class="role-option__icon"><el-icon><Key /></el-icon></span>
              <div><strong>{{ role.roleName }}</strong><span>{{ role.roleCode }}</span></div>
              <el-tag size="small" :type="role.status === 'ACTIVE' ? 'success' : 'info'" effect="plain">{{ role.status === 'ACTIVE' ? '可用' : '停用' }}</el-tag>
              <span class="role-option__check"><el-icon><Check /></el-icon></span>
            </div>
          </el-checkbox>
        </el-checkbox-group>

        <section class="role-selection">
          <header><span>本次连接结果</span><small>{{ checkedRoles.length ? '保存后生效' : '保存后清除全部角色' }}</small></header>
          <div v-if="selectedRoles.length" class="role-selection__path">
            <span>{{ current?.username }}</span><el-icon><ArrowRight /></el-icon>
            <div><el-tag v-for="role in selectedRoles" :key="role.roleCode" size="small">{{ role.roleName }}</el-tag></div>
          </div>
          <p v-else><el-icon><InfoFilled /></el-icon>尚未选择角色，该账号保存后将没有显式角色连接。</p>
        </section>
        <el-alert title="角色变更在账号重新登录后完整生效" type="warning" :closable="false" show-icon />
      </div>
      <template #footer>
        <el-button @click="rolePanel = false">取消</el-button>
        <el-button type="primary" :loading="savingRoles" :disabled="rolesLoading || !!roleError" @click="saveRoles"><el-icon><Connection /></el-icon>保存角色连接</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="resetPanel" :title="`重置口令 · ${resetUser?.username || ''}`" size="min(560px, 100vw)">
      <div class="password-panel">
        <div class="password-account">
          <span class="user-avatar" :class="`is-${resetUser?.status === 'ACTIVE' ? 'active' : 'disabled'}`">{{ initials(resetUser || {}) }}</span>
          <div><span>即将重置</span><strong>{{ resetUser?.realName || resetUser?.username }}</strong><small>@{{ resetUser?.username }}</small></div>
          <el-icon><Key /></el-icon>
        </div>
        <div class="password-warning"><el-icon><Lock /></el-icon><div><strong>这是敏感的安全变更</strong><p>提交成功后原口令立即失效，重置操作由服务端写入操作日志。</p></div></div>
        <el-form label-position="top" @submit.prevent>
          <el-form-item label="新口令">
            <el-input v-model="resetPwd" :type="passwordVisible ? 'text' : 'password'" maxlength="32" autocomplete="new-password" placeholder="输入新的安全口令">
              <template #prefix><el-icon><Key /></el-icon></template>
              <template #suffix><el-button text :aria-label="passwordVisible ? '隐藏口令' : '显示口令'" @click="passwordVisible = !passwordVisible"><el-icon><View v-if="passwordVisible" /><Hide v-else /></el-icon></el-button></template>
            </el-input>
          </el-form-item>
          <el-form-item label="确认新口令">
            <el-input v-model="resetConfirm" :type="passwordVisible ? 'text' : 'password'" maxlength="32" autocomplete="new-password" placeholder="再次输入以确认" @keyup.enter="doReset">
              <template #prefix><el-icon><Key /></el-icon></template>
            </el-input>
          </el-form-item>
        </el-form>
        <section class="password-rules" aria-label="口令规则预检">
          <header><span>默认安全策略预检</span><small>最终以服务端配置为准</small></header>
          <div class="password-rules__grid">
            <span :class="{ 'is-met': passwordChecks[0] }"><el-icon><CircleCheck v-if="passwordChecks[0]" /><CircleClose v-else /></el-icon>10–32 位</span>
            <span :class="{ 'is-met': passwordChecks[1] }"><el-icon><CircleCheck v-if="passwordChecks[1]" /><CircleClose v-else /></el-icon>大写字母</span>
            <span :class="{ 'is-met': passwordChecks[2] }"><el-icon><CircleCheck v-if="passwordChecks[2]" /><CircleClose v-else /></el-icon>小写字母</span>
            <span :class="{ 'is-met': passwordChecks[3] }"><el-icon><CircleCheck v-if="passwordChecks[3]" /><CircleClose v-else /></el-icon>数字</span>
            <span :class="{ 'is-met': passwordChecks[4] }"><el-icon><CircleCheck v-if="passwordChecks[4]" /><CircleClose v-else /></el-icon>特殊符号</span>
            <span :class="{ 'is-met': resetConfirm.length > 0 && resetPwd === resetConfirm }"><el-icon><CircleCheck v-if="resetConfirm.length > 0 && resetPwd === resetConfirm" /><CircleClose v-else /></el-icon>两次输入一致</span>
          </div>
        </section>
        <p class="password-panel__hint"><el-icon><InfoFilled /></el-icon>历史口令复用检查由服务端完成，不在浏览器保存或传输除本次提交外的口令副本。</p>
      </div>
      <template #footer>
        <el-button @click="resetPanel = false">取消</el-button>
        <el-button type="danger" :loading="resetting" :disabled="!passwordValid" @click="doReset"><el-icon><Key /></el-icon>确认重置口令</el-button>
      </template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowRight, Check, CircleCheck, CircleClose, Connection, Delete, EditPen, Hide, InfoFilled,
  Key, Loading, Lock, Plus, RefreshRight, Search, User, UserFilled, View, Warning,
} from '@element-plus/icons-vue'
import {
  sysUserPage, sysUserCreate, sysUserUpdate, sysUserDelete, sysUserResetPwd,
  sysUserRoles, sysUserAssignRoles, sysUserRolesBatch, sysRoleList,
} from '../../api/auth'
import WorkPanel from '@/components/common/WorkPanel.vue'
import { securityApi, securityLevelLabel, securityLevelTag } from '@/api/security'

const q = reactive({ keyword: '', page: 1, size: 20 })
const securityLevelOptions = [
  { code: 'PUBLIC', name: '公开' },
  { code: 'INTERNAL', name: '内部' },
  { code: 'CONFIDENTIAL', name: '秘密' },
  { code: 'SECRET', name: '机密' },
]
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const roleMap = ref({})
const allRoles = ref([])
const editPanel = ref(false)
const editing = ref({})
const editFormRef = ref()
const initPassword = ref('')
const saving = ref(false)
const rolePanel = ref(false)
const current = ref(null)
const checkedRoles = ref([])
const rolesLoading = ref(false)
const savingRoles = ref(false)
const roleError = ref('')
const resetPanel = ref(false)
const resetUser = ref(null)
const resetPwd = ref('')
const resetConfirm = ref('')
const passwordVisible = ref(false)
const resetting = ref(false)

const activeCount = computed(() => rows.value.filter(row => row.status === 'ACTIVE').length)
const disabledCount = computed(() => rows.value.length - activeCount.value)
const protectedCount = computed(() => rows.value.filter(isProtected).length)
const selectedRoles = computed(() => allRoles.value.filter(role => checkedRoles.value.includes(role.roleCode)))
const passwordChecks = computed(() => [
  resetPwd.value.length >= 10 && resetPwd.value.length <= 32,
  /[A-Z]/.test(resetPwd.value),
  /[a-z]/.test(resetPwd.value),
  /\d/.test(resetPwd.value),
  /[^a-zA-Z0-9]/.test(resetPwd.value),
])
const passwordValid = computed(() => passwordChecks.value.every(Boolean)
  && resetConfirm.value.length > 0
  && resetPwd.value === resetConfirm.value)

function isProtected(row) { return row?.username === 'admin' }
function initials(row) { return String(row?.realName || row?.username || '?').trim().slice(0, 2).toUpperCase() }
function roleNames(row) {
  return (roleMap.value[row?.username] || []).map(code => allRoles.value.find(role => role.roleCode === code)?.roleName || code)
}
function rowClassName({ row }) { return row.id === editing.value.id ? 'is-selected' : '' }

async function load() {
  loading.value = true
  try {
    const data = await sysUserPage(q)
    rows.value = data.records || []
    total.value = data.total || 0
    const usernames = rows.value.map(row => row.username).filter(Boolean)
    roleMap.value = usernames.length ? (await sysUserRolesBatch(usernames) || {}) : {}
  } catch {
    roleMap.value = {}
  } finally {
    loading.value = false
  }
}

async function loadRoles() {
  try { allRoles.value = await sysRoleList() || [] } catch { allRoles.value = [] }
}

function search() {
  q.page = 1
  load()
}

function changePage(page) {
  q.page = page
  load()
}

function openCreate() {
  editing.value = { status: 'ACTIVE', dataScope: 1, securityLevel: 'INTERNAL' }
  initPassword.value = ''
  editPanel.value = true
}

function openEdit(row) {
  editing.value = { ...row }
  initPassword.value = ''
  editPanel.value = true
}

async function saveUser() {
  const username = String(editing.value.username || '').trim()
  if (!username) { ElMessage.warning('请输入用户名'); return }
  saving.value = true
  try {
    const originalLevel = rows.value.find(row => row.id === editing.value.id)?.securityLevel
    if (editing.value.id) await sysUserUpdate(editing.value.id, { ...editing.value, username })
    else await sysUserCreate({ ...editing.value, username }, initPassword.value || undefined)
    if (editing.value.id && editing.value.securityLevel && editing.value.securityLevel !== originalLevel) {
      await securityApi.updateUser(editing.value.id, editing.value.securityLevel)
    }
    ElMessage.success('用户身份已保存')
    editPanel.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function readRoles() {
  if (!current.value) return
  rolesLoading.value = true
  roleError.value = ''
  try {
    const [assigned, roles] = await Promise.all([sysUserRoles(current.value.id), sysRoleList()])
    checkedRoles.value = assigned || []
    allRoles.value = roles || []
  } catch (error) {
    roleError.value = error?.message || '角色关系读取失败'
  } finally {
    rolesLoading.value = false
  }
}

async function openRoles(row) {
  current.value = row
  checkedRoles.value = []
  rolePanel.value = true
  await readRoles()
}

async function saveRoles() {
  savingRoles.value = true
  try {
    await sysUserAssignRoles(current.value.id, checkedRoles.value)
    ElMessage.success('角色连接已保存')
    rolePanel.value = false
    await load()
  } finally {
    savingRoles.value = false
  }
}

function openReset(row) {
  resetUser.value = row
  resetPwd.value = ''
  resetConfirm.value = ''
  passwordVisible.value = false
  resetPanel.value = true
}

async function doReset() {
  if (!passwordValid.value) { ElMessage.warning('请完成口令规则预检并确认两次输入一致'); return }
  resetting.value = true
  try {
    await sysUserResetPwd(resetUser.value.id, resetPwd.value)
    ElMessage.success('口令已重置，原口令已失效')
    resetPanel.value = false
    resetPwd.value = ''
    resetConfirm.value = ''
  } finally {
    resetting.value = false
  }
}

async function remove(row) {
  if (isProtected(row)) { ElMessage.warning('内置管理员不可删除'); return }
  await ElMessageBox.confirm(`确认删除用户 ${row.username}？删除后该身份将移出在册名册。`, '删除用户', { type: 'warning' })
  await sysUserDelete(row.id)
  ElMessage.success('用户已删除')
  await load()
}

onMounted(() => { load(); loadRoles() })
</script>

<style scoped>
.user-manage { min-width: 0; }
.user-head { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 22px; }
.user-head > div:first-child { min-width: 0; }
.user-eyebrow { display: block; margin-bottom: 8px; color: var(--el-color-primary); font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.user-head h1 { margin: 0; color: var(--el-text-color-primary); font-size: clamp(22px, 2.3vw, 32px); line-height: 1.3; }
.user-head p { max-width: 760px; margin: 9px 0 0; color: var(--el-text-color-secondary); font-size: 13px; line-height: 1.8; }
.user-head__seal { position: relative; display: grid; place-items: center; flex: 0 0 132px; min-height: 118px; padding: 14px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 14px; box-shadow: inset 0 0 0 5px var(--el-bg-color-overlay), 5px 6px 0 var(--el-color-primary-light-9); transform: rotate(2deg); }
.user-head__seal::before, .user-head__seal::after { content: ''; position: absolute; top: 50%; width: 18px; border-top: 1px dashed var(--el-color-primary-light-5); }
.user-head__seal::before { left: -9px; } .user-head__seal::after { right: -9px; }
.user-head__seal span, .user-head__seal small { font-size: 10px; font-weight: 700; letter-spacing: .08em; }
.user-head__seal strong { font-size: 34px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.user-head__seal small { color: var(--el-text-color-secondary); font-size: 8px; }
.user-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin-bottom: 18px; }
.user-metrics article { display: flex; align-items: center; gap: 13px; min-width: 0; padding: 16px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; box-shadow: 0 7px 20px rgba(22, 46, 52, .04); }
.user-metric__icon { display: grid; place-items: center; flex: 0 0 42px; height: 42px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-8); border-radius: 10px; font-size: 21px; }
.user-metrics article > div { min-width: 0; }
.user-metrics article div > span, .user-metrics article small { display: block; color: var(--el-text-color-secondary); font-size: 11px; }
.user-metrics article strong { display: block; margin: 2px 0; font-size: 24px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.user-metrics article.is-active .user-metric__icon { color: var(--el-color-success); background: var(--el-color-success-light-9); }
.user-metrics article.is-warning .user-metric__icon { color: var(--el-color-warning); background: var(--el-color-warning-light-9); }
.user-metrics article.is-protected .user-metric__icon { color: var(--el-color-danger); background: var(--el-color-danger-light-9); }
.user-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 16px; padding: 14px 16px; }
.user-toolbar__search, .user-toolbar__actions { display: flex; align-items: center; gap: 9px; }
.user-toolbar__search .el-input { width: min(320px, 40vw); }
.user-toolbar__actions > span { display: flex; align-items: center; gap: 6px; margin-right: 5px; color: var(--el-text-color-secondary); font-size: 11px; }
.user-directory { min-width: 0; overflow: hidden; }
.user-directory__head { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 17px 18px; border-bottom: 1px solid var(--el-border-color-lighter); }
.user-directory__head > div { display: flex; align-items: center; gap: 11px; }
.user-directory__mark { display: grid; place-items: center; width: 38px; height: 42px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 8px; font-size: 20px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); }
.user-directory__head h2 { margin: 0; font-size: 15px; }
.user-directory__head p { margin: 4px 0 0; color: var(--el-text-color-secondary); font-size: 11px; }
.user-directory__status { display: flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 11px; }
.user-directory__status i { width: 7px; height: 7px; background: var(--el-color-success); border-radius: 50%; box-shadow: 0 0 0 4px var(--el-color-success-light-9); }
.user-directory :deep(.el-table__row) { cursor: pointer; transition: background .18s ease; }
.user-directory :deep(.el-table__row.is-selected) { background: var(--el-color-primary-light-9); }
.user-directory :deep(.el-table__row.is-selected td:first-child) { box-shadow: inset 3px 0 0 var(--el-color-primary); }
.user-identity { display: flex; align-items: center; gap: 10px; min-width: 0; }
.user-avatar { position: relative; display: grid; place-items: center; flex: 0 0 42px; height: 46px; color: var(--el-color-primary); background: linear-gradient(145deg, var(--el-bg-color-overlay), var(--el-color-primary-light-8)); border: 1px solid var(--el-color-primary-light-6); border-radius: 9px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); font-size: 13px; font-weight: 800; letter-spacing: .04em; }
.user-avatar::after { content: ''; position: absolute; right: 5px; bottom: 5px; width: 6px; height: 6px; background: var(--el-color-success); border: 1px solid var(--el-bg-color-overlay); border-radius: 50%; }
.user-avatar.is-disabled { color: var(--el-text-color-secondary); background: var(--el-fill-color-light); border-color: var(--el-border-color); box-shadow: 3px 3px 0 var(--el-fill-color-light); }
.user-avatar.is-disabled::after { background: var(--el-text-color-disabled); }
.user-identity > div { min-width: 0; }
.user-identity strong { display: block; overflow: hidden; color: var(--el-text-color-primary); font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.user-identity div span { display: block; margin-top: 3px; color: var(--el-text-color-secondary); font-size: 11px; }
.user-identity .el-tag { flex: 0 0 auto; }
.user-state { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; }
.user-state i { width: 7px; height: 7px; border-radius: 50%; }
.user-state.is-active { color: var(--el-color-success); } .user-state.is-active i { background: var(--el-color-success); box-shadow: 0 0 0 3px var(--el-color-success-light-9); }
.user-state.is-disabled { color: var(--el-text-color-secondary); } .user-state.is-disabled i { background: var(--el-text-color-disabled); }
.user-role-list { display: flex; flex-wrap: wrap; gap: 5px; }
.user-role-empty { color: var(--el-text-color-secondary); font-size: 11px; }
.user-scope { display: inline-block; padding: 4px 8px; color: var(--el-text-color-regular); background: var(--el-fill-color-light); border-radius: 5px; font-size: 11px; }
.user-login strong, .user-login span { display: block; }
.user-login strong { font-size: 11px; font-weight: 500; font-variant-numeric: tabular-nums; }
.user-login span { margin-top: 4px; color: var(--el-text-color-secondary); font-size: 10px; }
.user-row-actions { display: flex; align-items: center; justify-content: center; gap: 2px; white-space: nowrap; }
.user-row-actions :deep(.el-button) { margin-left: 0; padding: 4px 5px; font-size: 11px; }
.user-row-actions .el-icon { margin-right: 2px; }
.user-directory__footer { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 14px 18px; border-top: 1px solid var(--el-border-color-lighter); }
.user-directory__footer > span { display: flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 11px; }
.user-editor { display: grid; grid-template-columns: 280px minmax(0, 1fr); gap: 28px; }
.user-editor__preview { min-width: 0; padding-right: 26px; border-right: 1px dashed var(--el-border-color); }
.user-editor__preview > header { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 18px; }
.user-editor__preview > header span { display: flex; align-items: center; gap: 7px; font-size: 12px; font-weight: 700; }
.user-editor__preview > header i { width: 7px; height: 7px; background: var(--el-color-primary); border-radius: 50%; box-shadow: 0 0 0 4px var(--el-color-primary-light-9); }
.user-editor__preview > header small { color: var(--el-text-color-secondary); font-size: 10px; }
.identity-card { position: relative; overflow: hidden; padding: 26px 20px 20px; color: var(--el-text-color-primary); background: linear-gradient(145deg, var(--el-bg-color-overlay), var(--el-color-primary-light-9)); border: 1px solid var(--el-color-primary-light-6); border-radius: 14px; box-shadow: 8px 9px 0 var(--el-color-primary-light-9), 0 16px 30px rgba(21, 45, 52, .08); }
.identity-card::before { content: ''; position: absolute; inset: 0; opacity: .35; background-image: radial-gradient(var(--el-color-primary-light-5) .7px, transparent .7px); background-size: 12px 12px; pointer-events: none; }
.identity-card > * { position: relative; }
.identity-card__clip { position: absolute; top: 10px; right: 18px; width: 34px; height: 12px; background: var(--el-color-primary-light-7); border: 1px solid var(--el-color-primary-light-5); border-radius: 4px; }
.identity-card__avatar { display: grid; place-items: center; width: 62px; height: 68px; margin-bottom: 18px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-5); border-radius: 11px; box-shadow: 4px 4px 0 var(--el-color-primary-light-8); font-size: 20px; font-weight: 800; }
.identity-card__type { color: var(--el-color-primary); font-size: 8px; font-weight: 800; letter-spacing: .15em; }
.identity-card h3 { margin: 6px 0 3px; font-size: 19px; }
.identity-card p { margin: 0; color: var(--el-text-color-secondary); font-size: 12px; }
.identity-card__state { display: inline-flex; align-items: center; gap: 6px; margin-top: 13px; padding: 4px 8px; color: var(--el-color-success); background: var(--el-color-success-light-9); border-radius: 5px; font-size: 10px; }
.identity-card__state i { width: 6px; height: 6px; background: currentColor; border-radius: 50%; }
.identity-card.is-disabled .identity-card__state { color: var(--el-text-color-secondary); background: var(--el-fill-color-light); }
.identity-card dl { margin: 20px 0 16px; padding-top: 8px; border-top: 1px dashed var(--el-color-primary-light-6); }
.identity-card dl > div { display: flex; justify-content: space-between; gap: 10px; padding: 6px 0; font-size: 10px; }
.identity-card dt { color: var(--el-text-color-secondary); } .identity-card dd { margin: 0; font-weight: 600; }
.identity-card__barcode { display: block; width: 100%; height: 24px; opacity: .45; background: repeating-linear-gradient(90deg, var(--el-text-color-primary) 0 1px, transparent 1px 3px, var(--el-text-color-primary) 3px 5px, transparent 5px 8px); }
.protected-note, .user-preview-hint { display: flex; align-items: flex-start; gap: 9px; margin-top: 18px; padding: 12px; color: var(--el-color-warning); background: var(--el-color-warning-light-9); border: 1px solid var(--el-color-warning-light-7); border-radius: 9px; font-size: 11px; }
.protected-note .el-icon, .user-preview-hint .el-icon { flex: 0 0 auto; margin-top: 1px; }
.protected-note strong { display: block; } .protected-note p, .user-preview-hint { line-height: 1.65; }
.protected-note p { margin: 4px 0 0; color: var(--el-text-color-regular); }
.user-preview-hint { color: var(--el-text-color-secondary); background: var(--el-fill-color-light); border-color: var(--el-border-color-lighter); }
.user-form__intro { margin-bottom: 20px; }
.user-form__intro span { font-size: 16px; font-weight: 700; }
.user-form__intro p { margin: 6px 0 0; color: var(--el-text-color-secondary); font-size: 11px; line-height: 1.7; }
.user-form :deep(.el-form-item) { margin-bottom: 18px; }
.user-form-hint { display: block; margin-top: 6px; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; }
.user-status-options { display: flex; gap: 10px; }
.user-status-options :deep(.el-radio-button__inner) { display: flex; align-items: center; gap: 6px; min-width: 112px; justify-content: center; }
.role-connection { display: grid; grid-template-columns: minmax(0, 1fr) 110px 88px; align-items: center; gap: 12px; padding: 18px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; }
.role-connection__user { display: flex; align-items: center; gap: 11px; min-width: 0; }
.role-connection__user strong, .role-connection__user span { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.role-connection__user strong { font-size: 13px; } .role-connection__user div span { margin-top: 4px; color: var(--el-text-color-secondary); font-size: 11px; }
.role-connection__wire { position: relative; display: flex; align-items: center; justify-content: space-between; height: 20px; }
.role-connection__wire::before { content: ''; position: absolute; right: 0; left: 0; top: 9px; border-top: 2px dashed var(--el-border-color); }
.role-connection__wire i { position: relative; width: 7px; height: 7px; background: var(--el-color-primary); border: 2px solid var(--el-bg-color-overlay); border-radius: 50%; box-shadow: 0 0 0 1px var(--el-color-primary-light-5); }
.role-connection__hub { display: grid; place-items: center; padding: 9px; color: var(--el-text-color-secondary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color); border-radius: 10px; }
.role-connection__hub .el-icon { font-size: 16px; } .role-connection__hub strong { font-size: 19px; line-height: 1.1; } .role-connection__hub small { font-size: 9px; }
.role-connection__hub.is-connected { color: var(--el-color-primary); border-color: var(--el-color-primary-light-5); box-shadow: 3px 3px 0 var(--el-color-primary-light-9); }
.role-assignment__head { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin: 24px 0 13px; }
.role-assignment__head h3 { margin: 0; font-size: 14px; } .role-assignment__head p { margin: 5px 0 0; color: var(--el-text-color-secondary); font-size: 11px; }
.role-loading { display: flex; align-items: center; justify-content: center; gap: 8px; min-height: 150px; color: var(--el-text-color-secondary); background: var(--el-fill-color-light); border-radius: 10px; font-size: 12px; }
.role-loading.is-error { flex-wrap: wrap; color: var(--el-color-danger); }
.role-options { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; width: 100%; }
.role-options :deep(.el-checkbox) { height: auto; margin: 0; padding: 0; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; transition: border-color .18s ease, box-shadow .18s ease, transform .18s ease; }
.role-options :deep(.el-checkbox:hover) { transform: translateY(-2px); border-color: var(--el-color-primary-light-5); }
.role-options :deep(.el-checkbox.is-checked) { border-color: var(--el-color-primary); box-shadow: inset 3px 0 0 var(--el-color-primary), 0 6px 16px rgba(20, 45, 52, .05); }
.role-options :deep(.el-checkbox__label) { width: 100%; }
.role-option__card { display: flex; align-items: center; gap: 10px; width: 100%; padding: 13px; }
.role-option__icon { display: grid; place-items: center; flex: 0 0 36px; height: 40px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border-radius: 8px; }
.role-option__card > div { min-width: 0; flex: 1; }
.role-option__card strong, .role-option__card div span { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.role-option__card strong { font-size: 12px; } .role-option__card div span { margin-top: 4px; color: var(--el-text-color-secondary); font-size: 10px; }
.role-option__check { display: grid; place-items: center; flex: 0 0 19px; height: 19px; color: transparent; border: 1px solid var(--el-border-color); border-radius: 50%; }
.role-option__card.is-checked .role-option__check { color: white; background: var(--el-color-primary); border-color: var(--el-color-primary); }
.role-selection { margin: 20px 0 14px; padding: 14px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.role-selection > header { display: flex; justify-content: space-between; gap: 10px; margin-bottom: 10px; font-size: 11px; font-weight: 700; }
.role-selection > header small { color: var(--el-text-color-secondary); font-size: 10px; font-weight: 400; }
.role-selection__path { display: flex; align-items: center; gap: 9px; font-size: 11px; }
.role-selection__path > div { display: flex; flex-wrap: wrap; gap: 5px; }
.role-selection p { display: flex; align-items: center; gap: 6px; margin: 0; color: var(--el-text-color-secondary); font-size: 11px; }
.password-account { display: flex; align-items: center; gap: 13px; padding: 16px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 11px; }
.password-account > div { min-width: 0; flex: 1; }
.password-account div span, .password-account div strong, .password-account div small { display: block; }
.password-account div span { color: var(--el-text-color-secondary); font-size: 10px; } .password-account div strong { margin: 3px 0; font-size: 14px; } .password-account div small { color: var(--el-text-color-secondary); font-size: 11px; }
.password-account > .el-icon { color: var(--el-color-primary); font-size: 25px; }
.password-warning { display: flex; align-items: flex-start; gap: 10px; margin: 17px 0; padding: 13px; color: var(--el-color-danger); background: var(--el-color-danger-light-9); border: 1px solid var(--el-color-danger-light-8); border-radius: 9px; }
.password-warning strong { display: block; font-size: 12px; } .password-warning p { margin: 4px 0 0; color: var(--el-text-color-regular); font-size: 11px; line-height: 1.65; }
.password-panel :deep(.el-form-item) { margin-bottom: 16px; }
.password-rules { padding: 14px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.password-rules > header { display: flex; justify-content: space-between; gap: 10px; margin-bottom: 12px; font-size: 11px; font-weight: 700; }
.password-rules > header small { color: var(--el-text-color-secondary); font-size: 9px; font-weight: 400; }
.password-rules__grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 9px; }
.password-rules__grid span { display: flex; align-items: center; gap: 5px; color: var(--el-text-color-secondary); font-size: 10px; }
.password-rules__grid span.is-met { color: var(--el-color-success); }
.password-panel__hint { display: flex; align-items: flex-start; gap: 7px; margin: 13px 0 0; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.65; }
@media (max-width: 1100px) {
  .user-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .user-toolbar { align-items: flex-start; flex-direction: column; }
  .user-toolbar__search, .user-toolbar__actions { width: 100%; }
  .user-toolbar__search .el-input { flex: 1; width: auto; }
  .user-editor { grid-template-columns: 230px minmax(0, 1fr); gap: 20px; }
  .user-editor__preview { padding-right: 20px; }
}
@media (max-width: 760px) {
  .user-head { align-items: flex-start; }
  .user-head__seal { display: none; }
  .user-head h1 { font-size: 23px; }
  .user-metrics { gap: 10px; }
  .user-metrics article { padding: 12px; gap: 9px; }
  .user-metric__icon { flex-basis: 34px; height: 36px; font-size: 17px; }
  .user-metrics article strong { font-size: 20px; }
  .user-toolbar__actions { flex-wrap: wrap; }
  .user-toolbar__actions > span { width: 100%; margin: 0 0 3px; }
  .user-directory__head, .user-directory__footer { align-items: flex-start; flex-direction: column; }
  .user-editor { grid-template-columns: minmax(0, 1fr); }
  .user-editor__preview { padding: 0 0 20px; border-right: 0; border-bottom: 1px dashed var(--el-border-color); }
  .identity-card { max-width: 360px; }
  .role-connection { grid-template-columns: minmax(0, 1fr) 65px 74px; gap: 8px; padding: 13px; }
  .role-options { grid-template-columns: minmax(0, 1fr); }
}
@media (max-width: 480px) {
  .user-metrics { grid-template-columns: minmax(0, 1fr); }
  .user-metrics article small { display: none; }
  .user-toolbar__search { flex-wrap: wrap; }
  .user-toolbar__search .el-input { flex-basis: 100%; }
  .password-rules__grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .role-connection { grid-template-columns: minmax(0, 1fr) 74px; }
  .role-connection__wire { display: none; }
}
@media (prefers-reduced-motion: reduce) {
  .user-directory :deep(.el-table__row), .role-options :deep(.el-checkbox) { transition: none; }
  .role-options :deep(.el-checkbox:hover) { transform: none; }
}
</style>
