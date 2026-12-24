<!-- SPDX-License-Identifier: AGPL-3.0-or-later
     Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="role-manage archive-page">
    <header class="role-head">
      <div>
        <span class="role-eyebrow">角色与授权中枢</span>
        <h1>把权限边界画成一张清晰可核对的角色地图</h1>
        <p>角色身份、菜单入口、权限点与继承关系在同一授权工作台中预览，保存后由服务端校验并记录。</p>
      </div>
      <div class="role-head__seal" aria-hidden="true"><span>在册角色</span><strong>{{ rows.length }}</strong><small>ROLE DIRECTORY</small></div>
    </header>

    <section class="role-metrics" aria-label="角色概览">
      <article><span class="role-metric__icon"><el-icon><User /></el-icon></span><div><span>角色总数</span><strong>{{ rows.length }}</strong><small>当前角色目录</small></div></article>
      <article class="is-active"><span class="role-metric__icon"><el-icon><CircleCheck /></el-icon></span><div><span>可用角色</span><strong>{{ activeCount }}</strong><small>状态正常的角色</small></div></article>
      <article class="is-business"><span class="role-metric__icon"><el-icon><Connection /></el-icon></span><div><span>业务角色</span><strong>{{ businessCount }}</strong><small>可继承通用角色</small></div></article>
      <article class="is-protected"><span class="role-metric__icon"><el-icon><Lock /></el-icon></span><div><span>内置保护</span><strong>{{ builtinCount }}</strong><small>基础信息不可删除</small></div></article>
    </section>

    <section class="role-toolbar archive-panel">
      <div class="role-toolbar__search">
        <el-input v-model="keyword" placeholder="检索角色名称、编码或说明" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
      </div>
      <div class="role-toolbar__actions">
        <span><el-icon><InfoFilled /></el-icon>业务角色最多沿父角色继承 5 层</span>
        <el-button :loading="loading" @click="loadRoles"><el-icon><RefreshRight /></el-icon>刷新</el-button>
        <el-button type="success" @click="openCreate"><el-icon><Plus /></el-icon>新增角色</el-button>
      </div>
    </section>

    <section class="role-directory" aria-label="角色目录">
      <div v-if="rows.length && !filteredRoles.length" class="role-empty archive-panel">
        <el-icon><Search /></el-icon><strong>没有匹配的角色</strong><span>请调整检索条件后重试。</span>
      </div>
      <article
        v-for="role in filteredRoles"
        :key="role.roleCode"
        class="role-card archive-panel"
        :class="{ 'is-builtin': role.builtin === 1, 'is-disabled': role.status !== 'ACTIVE', 'is-open': authVisible && current?.roleCode === role.roleCode }"
      >
        <div class="role-card__top">
          <span class="role-card__state"><i />{{ role.status === 'ACTIVE' ? '可用' : '停用' }}</span>
          <el-tag v-if="role.builtin === 1" size="small" type="warning" effect="plain"><el-icon><Lock /></el-icon>内置保护</el-tag>
          <el-tag v-else size="small" :type="role.roleType === 'BUSINESS' ? 'primary' : 'info'" effect="plain">{{ roleTypeLabel(role.roleType) }}</el-tag>
        </div>
        <div class="role-card__identity">
          <div class="role-emblem"><span>{{ roleCodeMark(role.roleCode) }}</span><i /></div>
          <div><h2>{{ role.roleName }}</h2><code>{{ role.roleCode }}</code></div>
        </div>
        <p class="role-card__description">{{ role.description || '尚未填写角色职责说明。' }}</p>
        <div class="role-card__inheritance">
          <span>继承关系</span>
          <div v-if="role.parentRoleCode"><strong>{{ role.parentRoleCode }}</strong><el-icon><ArrowRight /></el-icon><b>{{ role.roleCode }}</b></div>
          <div v-else><b>{{ role.roleCode }}</b><small>无上级角色</small></div>
        </div>
        <div class="role-card__footer">
          <button class="role-card__open" type="button" @click="openAuthorization(role)"><el-icon><Key /></el-icon>打开授权工作台<el-icon><ArrowRight /></el-icon></button>
          <div class="role-card__actions">
            <el-button link type="primary" :disabled="role.builtin === 1" @click="openEdit(role)"><el-icon><EditPen /></el-icon>{{ role.builtin === 1 ? '受保护' : '编辑' }}</el-button>
            <el-button link type="danger" :disabled="role.builtin === 1" @click="remove(role)"><el-icon><Delete /></el-icon>{{ role.builtin === 1 ? '不可删除' : '删除' }}</el-button>
          </div>
        </div>
      </article>
      <div v-if="!loading && !rows.length" class="role-empty archive-panel">
        <el-icon><User /></el-icon><strong>尚未建立角色</strong><span>点击“新增角色”开始配置权限边界。</span>
      </div>
    </section>

    <WorkPanel v-model="editVisible" :title="editing.id ? '编辑角色身份' : '新增角色身份'" size="min(900px, 100vw)">
      <div class="role-editor">
        <aside class="role-editor__preview">
          <header><span><i />实时角色凭证</span><small>{{ editing.id ? '保存后更新目录' : '尚未写入目录' }}</small></header>
          <div class="role-charter" :class="{ 'is-disabled': editing.status !== 'ACTIVE' }">
            <span class="role-charter__clip"></span>
            <div class="role-charter__icon"><el-icon><Key /></el-icon></div>
            <span class="role-charter__type">ARCHIVE ROLE CHARTER</span>
            <h3>{{ editing.roleName || '待登记角色' }}</h3>
            <code>{{ editing.roleCode || 'ROLE_CODE' }}</code>
            <div class="role-charter__state"><i />{{ editing.status === 'ACTIVE' ? '角色可用' : '角色停用' }}</div>
            <dl>
              <div><dt>角色类型</dt><dd>{{ roleTypeLabel(editing.roleType) }}</dd></div>
              <div><dt>继承来源</dt><dd>{{ editing.parentRoleCode || '无' }}</dd></div>
              <div><dt>保护状态</dt><dd>{{ editing.builtin === 1 ? '内置保护' : '可维护' }}</dd></div>
            </dl>
            <span class="role-charter__barcode"></span>
          </div>
          <div v-if="editing.builtin === 1" class="role-protected-note"><el-icon><Lock /></el-icon><div><strong>内置角色保护</strong><p>基础信息与删除操作锁定，菜单和权限授权仍可在授权工作台维护。</p></div></div>
          <p v-else class="role-preview-hint"><el-icon><InfoFilled /></el-icon>业务角色仅向上继承通用角色，服务端最多展开 5 层并防止循环。</p>
        </aside>

        <el-form ref="editFormRef" :model="editing" label-position="top" class="role-form">
          <div class="role-form__intro"><span>{{ editing.id ? '维护既有角色' : '登记新的角色' }}</span><p>角色编码创建后锁定，授权关系在“打开授权工作台”中单独维护。</p></div>
          <el-form-item label="角色编码" prop="roleCode">
            <el-input v-model="editing.roleCode" :disabled="!!editing.id" maxlength="64" placeholder="例如 ARCHIVE_REVIEWER" />
          </el-form-item>
          <el-form-item label="角色名称" prop="roleName"><el-input v-model="editing.roleName" maxlength="100" placeholder="请输入角色名称" /></el-form-item>
          <div class="role-form__row">
            <el-form-item label="角色类型">
              <el-select v-model="editing.roleType" style="width: 100%">
                <el-option label="通用角色" value="GENERIC" />
                <el-option label="业务角色" value="BUSINESS" />
              </el-select>
            </el-form-item>
            <el-form-item label="账号状态">
              <el-radio-group v-model="editing.status" class="role-status-options">
                <el-radio-button value="ACTIVE"><el-icon><CircleCheck /></el-icon>可用</el-radio-button>
                <el-radio-button value="DISABLED"><el-icon><Lock /></el-icon>停用</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </div>
          <el-form-item label="继承通用角色">
            <el-select v-model="editing.parentRoleCode" clearable style="width: 100%" placeholder="不继承">
              <el-option v-for="role in parentRoleOptions" :key="role.roleCode" :label="`${role.roleName} · ${role.roleCode}`" :value="role.roleCode" />
            </el-select>
            <small class="role-form-hint">仅业务角色参与继承；选择后将并入该通用角色的菜单与权限。</small>
          </el-form-item>
          <el-form-item label="职责说明"><el-input v-model="editing.description" type="textarea" :rows="4" maxlength="255" placeholder="说明该角色的职责边界与适用场景" /></el-form-item>
          <el-alert title="角色权限变更需要账号重新登录后完整生效" type="warning" :closable="false" show-icon />
        </el-form>
      </div>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveRole"><el-icon><Check /></el-icon>保存角色</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="authVisible" :title="`角色授权工作台 · ${current?.roleName || ''}`" size="min(1120px, 100vw)">
      <template v-if="current">
        <div class="auth-loading" v-if="authLoading"><el-icon class="is-loading"><Loading /></el-icon><strong>正在汇总角色、继承关系与授权目录</strong></div>
        <div class="auth-error" v-else-if="authError"><el-icon><Warning /></el-icon><strong>{{ authError }}</strong><el-button type="primary" @click="loadAuthorization">重新读取</el-button></div>
        <div class="auth-workspace" v-else>
          <header class="auth-identity">
            <div class="auth-identity__mark"><el-icon><Key /></el-icon></div>
            <div><span>当前授权角色</span><h3>{{ current.roleName }} <code>{{ current.roleCode }}</code></h3></div>
            <el-tag :type="current.status === 'ACTIVE' ? 'success' : 'info'" effect="plain">{{ current.status === 'ACTIVE' ? '可用' : '停用' }}</el-tag>
            <el-tag v-if="current.builtin === 1" type="warning" effect="plain"><el-icon><Lock /></el-icon>内置角色</el-tag>
            <div class="auth-identity__summary"><span><b>{{ directMenuCount }}</b> 直接菜单</span><i /><span><b>{{ directPermCount }}</b> 直接权限</span><i /><span><b>{{ inheritedAddedMenuCount + inheritedAddedPermCount }}</b> 继承新增</span></div>
          </header>

          <div class="auth-workspace__grid">
            <section class="auth-main">
              <el-tabs v-model="activeAuthTab" class="auth-tabs">
                <el-tab-pane name="menus">
                  <template #label><el-icon><Menu /></el-icon><span>菜单树授权</span><b>{{ directMenuCount }}</b></template>
                  <div class="auth-pane__head"><div><h4>选择可见菜单入口</h4><p>父子节点会同步勾选，保存时保留当前完整勾选结果。</p></div><el-tag effect="plain">{{ menuTreeData.length }} 个顶层分组</el-tag></div>
                  <el-tree
                    ref="menuTreeRef"
                    :data="menuTreeData"
                    show-checkbox
                    node-key="menuCode"
                    :props="{ label: 'menuName', children: 'children' }"
                    default-expand-all
                    class="menu-tree"
                    empty-text="暂无菜单目录"
                    @check="syncMenuSelection"
                  >
                    <template #default="{ data }">
                      <div class="menu-tree__node"><el-icon><FolderOpened v-if="data.children?.length" /><Document v-else /></el-icon><strong>{{ data.menuName }}</strong><code>{{ data.path || data.menuCode }}</code><el-tag v-if="inheritedMenuSet.has(data.menuCode)" size="small" type="info" effect="plain">继承</el-tag></div>
                    </template>
                  </el-tree>
                </el-tab-pane>
                <el-tab-pane name="perms">
                  <template #label><el-icon><Key /></el-icon><span>权限点分组</span><b>{{ directPermCount }}</b></template>
                  <div class="auth-pane__head"><div><h4>按业务域分配权限点</h4><p>继承权限仅参与结果预览，不会自动写入当前角色。</p></div><el-tag effect="plain">{{ permGroups.length }} 个权限域</el-tag></div>
                  <div class="perm-search">
                    <el-input v-model="permKeyword" placeholder="权限名称 / 权限码 / 接口 / 说明" clearable>
                      <template #prefix><el-icon><Search /></el-icon></template>
                    </el-input>
                  </div>
                  <div class="perm-groups">
                    <section v-for="group in filteredPermGroups" :key="group.code" class="perm-group">
                      <header>
                        <el-checkbox :model-value="groupState(group).all" :indeterminate="groupState(group).some" @change="value => togglePermGroup(group, value)">
                          <strong>{{ group.label }}</strong><span>{{ group.items.length }} 个权限点</span>
                        </el-checkbox>
                        <b>{{ groupState(group).selected }} / {{ group.items.length }}</b>
                      </header>
                      <el-checkbox-group v-model="selectedPermCodes" class="perm-options">
                        <el-checkbox v-for="perm in group.items" :key="perm.permCode" :value="perm.permCode" class="perm-option">
                          <div><strong>{{ perm.permName }}</strong><code>{{ perm.permCode }}</code><small>{{ perm.httpMethod || perm.permType || 'API' }}</small></div>
                          <el-tag v-if="inheritedPermSet.has(perm.permCode)" size="small" type="info" effect="plain">继承</el-tag>
                        </el-checkbox>
                      </el-checkbox-group>
                    </section>
                    <div v-if="!filteredPermGroups.length" class="perm-empty">没有匹配的权限点。</div>
                  </div>
                </el-tab-pane>
              </el-tabs>
            </section>

            <aside class="auth-summary">
              <section class="inheritance-card">
                <header><el-icon><Connection /></el-icon><strong>继承链</strong><small>最多 5 层</small></header>
                <div class="inheritance-chain">
                  <div v-for="(role, index) in currentChain" :key="role.roleCode" :class="{ 'is-current': index === 0 }">
                    <span>{{ index === 0 ? '当前' : `第 ${index} 层` }}</span><strong>{{ role.roleName }}</strong><code>{{ role.roleCode }}</code>
                  </div>
                </div>
                <p v-if="currentChain.length === 1">当前角色没有可继承的通用角色。</p>
              </section>

              <section class="result-card">
                <header><el-icon><CircleCheck /></el-icon><strong>授权结果预览</strong><small>含继承</small></header>
                <div class="result-numbers">
                  <div><span>直接菜单</span><strong>{{ directMenuCount }}</strong></div><div><span>继承新增</span><strong>{{ inheritedAddedMenuCount }}</strong></div><div><span>可见合计</span><strong>{{ effectiveMenuCount }}</strong></div>
                  <div><span>直接权限</span><strong>{{ directPermCount }}</strong></div><div><span>继承新增</span><strong>{{ inheritedAddedPermCount }}</strong></div><div><span>权限合计</span><strong>{{ effectivePermCount }}</strong></div>
                </div>
                <div class="result-preview">
                  <span>菜单预览</span>
                  <div v-if="isAdminRole"><el-tag type="warning" effect="plain">系统管理员拥有全量菜单</el-tag></div>
                  <div v-else><el-tag v-for="code in effectiveMenuCodes.slice(0, 7)" :key="code" size="small" :type="inheritedAddedMenuSet.has(code) ? 'info' : 'primary'" effect="plain">{{ menuByCode.get(code)?.menuName || code }}</el-tag><small v-if="effectiveMenuCodes.length > 7">另有 {{ effectiveMenuCodes.length - 7 }} 项</small></div>
                  <span>权限预览</span>
                  <div v-if="isAdminRole"><el-tag type="warning" effect="plain">系统管理员拥有全量权限</el-tag></div>
                  <div v-else><el-tag v-for="code in effectivePermCodes.slice(0, 6)" :key="code" size="small" :type="inheritedAddedPermSet.has(code) ? 'info' : 'success'" effect="plain">{{ permByCode.get(code)?.permName || code }}</el-tag><small v-if="effectivePermCodes.length > 6">另有 {{ effectivePermCodes.length - 6 }} 项</small></div>
                </div>
              </section>
              <p class="auth-summary__hint"><el-icon><InfoFilled /></el-icon>预览按服务端规则补全父菜单并合并继承权限；最终生效仍以服务端配置为准。</p>
            </aside>
          </div>
        </div>
      </template>
      <template #footer>
        <el-button @click="authVisible = false">关闭</el-button>
        <el-button type="primary" :loading="savingAuth" :disabled="authLoading || !!authError || !authDirty" @click="saveAuthorization"><el-icon><Check /></el-icon>{{ activeAuthTab === 'menus' ? '保存菜单授权' : '保存权限授权' }}</el-button>
      </template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowRight, Check, CircleCheck, Connection, Delete, Document, EditPen, FolderOpened,
  InfoFilled, Key, Loading, Lock, Menu, Plus, RefreshRight, Search, User, Warning,
} from '@element-plus/icons-vue'
import {
  sysRoleList, sysRoleCreate, sysRoleUpdate, sysRoleDelete,
  sysRoleMenus, sysRoleAssignMenus, sysRolePerms, sysRoleAssignPerms, sysMenuList, sysPermList,
} from '../../api/auth'
import WorkPanel from '@/components/common/WorkPanel.vue'

const keyword = ref('')
const rows = ref([])
const loading = ref(false)
const editVisible = ref(false)
const editing = ref({})
const editFormRef = ref()
const saving = ref(false)
const authVisible = ref(false)
const current = ref(null)
const activeAuthTab = ref('menus')
const authLoading = ref(false)
const authError = ref('')
const savingAuth = ref(false)
const menus = ref([])
const allPerms = ref([])
const menuTreeRef = ref()
const selectedMenuCodes = ref([])
const initialMenuCodes = ref([])
const inheritedMenuCodes = ref([])
const selectedPermCodes = ref([])
const initialPermCodes = ref([])
const inheritedPermCodes = ref([])
const permKeyword = ref('')

const activeCount = computed(() => rows.value.filter(role => role.status === 'ACTIVE').length)
const businessCount = computed(() => rows.value.filter(role => role.roleType === 'BUSINESS').length)
const builtinCount = computed(() => rows.value.filter(role => role.builtin === 1).length)
const filteredRoles = computed(() => {
  const query = keyword.value.trim().toLowerCase()
  if (!query) return rows.value
  return rows.value.filter(role => [role.roleName, role.roleCode, role.description].some(value => String(value || '').toLowerCase().includes(query)))
})
const parentRoleOptions = computed(() => rows.value.filter(role => role.roleCode !== editing.value.roleCode
  && role.status === 'ACTIVE'
  && (role.roleType !== 'BUSINESS' || role.roleCode === editing.value.parentRoleCode)))
const menuByCode = computed(() => new Map(menus.value.map(menu => [menu.menuCode, menu])))
const permByCode = computed(() => new Map(allPerms.value.map(perm => [perm.permCode, perm])))
const inheritedMenuSet = computed(() => new Set(inheritedMenuCodes.value))
const inheritedPermSet = computed(() => new Set(inheritedPermCodes.value))
const isAdminRole = computed(() => current.value?.roleCode === 'ADMIN')
const currentChain = computed(() => current.value ? roleChain(current.value) : [])
const menuTreeData = computed(() => buildMenuTree(menus.value))
const permGroups = computed(() => buildPermGroups(allPerms.value))
const filteredPermGroups = computed(() => {
  const query = permKeyword.value.trim().toLowerCase()
  if (!query) return permGroups.value
  return permGroups.value.map(group => ({ ...group, items: group.items.filter(perm => `${perm.permName} ${perm.permCode}`.toLowerCase().includes(query)) })).filter(group => group.items.length)
})

const directMenuSet = computed(() => completeMenuAncestors(selectedMenuCodes.value))
const inheritedMenuComplete = computed(() => completeMenuAncestors(inheritedMenuCodes.value))
const effectiveMenuSet = computed(() => {
  if (isAdminRole.value) return new Set(menuByCode.value.keys())
  return new Set([...directMenuSet.value, ...inheritedMenuComplete.value])
})
const effectiveMenuCodes = computed(() => [...effectiveMenuSet.value])
const inheritedAddedMenuSet = computed(() => new Set([...effectiveMenuSet.value].filter(code => !directMenuSet.value.has(code))))
const inheritedAddedMenuCount = computed(() => inheritedAddedMenuSet.value.size)
const directMenuCount = computed(() => directMenuSet.value.size)
const effectiveMenuCount = computed(() => effectiveMenuSet.value.size)

const directPermSet = computed(() => new Set(selectedPermCodes.value))
const inheritedPermComplete = computed(() => new Set(inheritedPermCodes.value))
const effectivePermSet = computed(() => {
  if (isAdminRole.value) return new Set(allPerms.value.map(perm => perm.permCode))
  return new Set([...directPermSet.value, ...inheritedPermComplete.value])
})
const effectivePermCodes = computed(() => [...effectivePermSet.value])
const inheritedAddedPermSet = computed(() => new Set([...effectivePermSet.value].filter(code => !directPermSet.value.has(code))))
const inheritedAddedPermCount = computed(() => inheritedAddedPermSet.value.size)
const directPermCount = computed(() => directPermSet.value.size)
const effectivePermCount = computed(() => effectivePermSet.value.size)
const menuDirty = computed(() => !sameCodes(selectedMenuCodes.value, initialMenuCodes.value))
const permDirty = computed(() => !sameCodes(selectedPermCodes.value, initialPermCodes.value))
const authDirty = computed(() => activeAuthTab.value === 'menus' ? menuDirty.value : permDirty.value)

function roleTypeLabel(type) { return type === 'BUSINESS' ? '业务角色' : '通用角色' }
function roleCodeMark(code) { return String(code || 'ROLE').replace(/[^A-Za-z0-9]/g, '').slice(0, 2).toUpperCase() }
function sameCodes(left, right) {
  const a = [...new Set(left)].sort()
  const b = [...new Set(right)].sort()
  return a.length === b.length && a.every((code, index) => code === b[index])
}
function roleChain(role) {
  const chain = []
  const seen = new Set()
  let cursor = role
  for (let depth = 0; depth < 6 && cursor && !seen.has(cursor.roleCode); depth += 1) {
    chain.push(cursor)
    seen.add(cursor.roleCode)
    if (cursor.roleType !== 'BUSINESS' || !cursor.parentRoleCode) break
    cursor = rows.value.find(item => item.roleCode === cursor.parentRoleCode)
  }
  return chain
}
function buildMenuTree(list) {
  const sorted = [...list].sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
  const nodes = new Map(sorted.map(menu => [menu.menuCode, { ...menu, children: [] }]))
  const roots = []
  for (const node of nodes.values()) {
    const parent = nodes.get(node.parentCode)
    if (parent && parent !== node && node.parentCode !== 'ROOT') parent.children.push(node)
    else roots.push(node)
  }
  return roots
}
function completeMenuAncestors(codes) {
  const complete = new Set(codes)
  for (const code of [...complete]) {
    let menu = menuByCode.value.get(code)
    const seen = new Set([code])
    while (menu?.parentCode && menu.parentCode !== 'ROOT' && !seen.has(menu.parentCode) && menuByCode.value.has(menu.parentCode)) {
      complete.add(menu.parentCode)
      seen.add(menu.parentCode)
      menu = menuByCode.value.get(menu.parentCode)
    }
  }
  return complete
}
const PERM_DOMAIN_LABELS = { sys: '系统管理', compliance: '合规档案', archive: '档案业务' }
function buildPermGroups(list) {
  const sorted = [...list].sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
  const groups = new Map()
  for (const perm of sorted) {
    const domain = String(perm.permCode || 'other').split(':')[0] || 'other'
    if (!groups.has(domain)) groups.set(domain, { code: domain, label: PERM_DOMAIN_LABELS[domain] || domain, items: [] })
    groups.get(domain).items.push(perm)
  }
  return [...groups.values()]
}
function groupState(group) {
  const selected = group.items.filter(perm => selectedPermCodes.value.includes(perm.permCode)).length
  return { selected, all: selected === group.items.length, some: selected > 0 && selected < group.items.length }
}
function togglePermGroup(group, checked) {
  const codes = group.items.map(perm => perm.permCode)
  selectedPermCodes.value = checked
    ? [...new Set([...selectedPermCodes.value, ...codes])]
    : selectedPermCodes.value.filter(code => !codes.includes(code))
}
function syncMenuSelection() {
  if (!menuTreeRef.value) return
  selectedMenuCodes.value = [...new Set([...menuTreeRef.value.getCheckedKeys(), ...menuTreeRef.value.getHalfCheckedKeys()])]
}

async function loadRoles() {
  loading.value = true
  try { rows.value = await sysRoleList() || [] } finally { loading.value = false }
}
function openCreate() {
  editing.value = { roleType: 'BUSINESS', status: 'ACTIVE', parentRoleCode: '' }
  editVisible.value = true
}
function openEdit(role) {
  if (role.builtin === 1) { ElMessage.warning('内置角色不可编辑基础信息'); return }
  editing.value = { ...role }
  editVisible.value = true
}
async function saveRole() {
  if (editing.value.builtin === 1) { ElMessage.warning('内置角色不可修改基础信息'); return }
  const roleCode = String(editing.value.roleCode || '').trim()
  const roleName = String(editing.value.roleName || '').trim()
  if (!roleCode || !roleName) { ElMessage.warning('请填写角色编码和名称'); return }
  saving.value = true
  try {
    const payload = { ...editing.value, roleCode, roleName }
    if (editing.value.id) await sysRoleUpdate(editing.value.id, payload)
    else await sysRoleCreate(payload)
    ElMessage.success('角色身份已保存')
    editVisible.value = false
    await loadRoles()
  } finally { saving.value = false }
}
async function remove(role) {
  if (role.builtin === 1) { ElMessage.warning('内置角色不可删除'); return }
  await ElMessageBox.confirm(`确认删除角色 ${role.roleName}？该角色的菜单与权限关系将一并移除。`, '删除角色', { type: 'warning' })
  await sysRoleDelete(role.id)
  ElMessage.success('角色已删除')
  await loadRoles()
}
async function openAuthorization(role) {
  current.value = role
  activeAuthTab.value = 'menus'
  authVisible.value = true
  await loadAuthorization()
}
async function loadAuthorization() {
  if (!current.value) return
  authLoading.value = true
  authError.value = ''
  try {
    const [menuList, permList, assignedMenus, assignedPerms] = await Promise.all([
      sysMenuList(), sysPermList(), sysRoleMenus(current.value.roleCode), sysRolePerms(current.value.roleCode),
    ])
    menus.value = menuList || []
    allPerms.value = permList || []
    const ancestors = roleChain(current.value).slice(1)
    const inherited = await Promise.all(ancestors.map(async role => {
      const [ancestorMenus, ancestorPerms] = await Promise.all([sysRoleMenus(role.roleCode), sysRolePerms(role.roleCode)])
      return { menus: ancestorMenus || [], perms: ancestorPerms || [] }
    }))
    inheritedMenuCodes.value = [...new Set(inherited.flatMap(item => item.menus))]
    inheritedPermCodes.value = [...new Set(inherited.flatMap(item => item.perms))]
    selectedMenuCodes.value = [...new Set(assignedMenus || [])]
    initialMenuCodes.value = [...selectedMenuCodes.value]
    selectedPermCodes.value = [...new Set(assignedPerms || [])]
    initialPermCodes.value = [...selectedPermCodes.value]
    authLoading.value = false
    await nextTick()
    menuTreeRef.value?.setCheckedKeys(selectedMenuCodes.value)
  } catch (error) {
    authError.value = error?.message || '授权目录读取失败'
  } finally { authLoading.value = false }
}
async function saveAuthorization() {
  if (!authDirty.value || authLoading.value || authError.value) return
  savingAuth.value = true
  try {
    if (activeAuthTab.value === 'menus') {
      syncMenuSelection()
      await sysRoleAssignMenus(current.value.roleCode, selectedMenuCodes.value)
      initialMenuCodes.value = [...selectedMenuCodes.value]
      ElMessage.success('菜单授权已保存')
    } else {
      await sysRoleAssignPerms(current.value.roleCode, selectedPermCodes.value)
      initialPermCodes.value = [...selectedPermCodes.value]
      ElMessage.success('权限授权已保存')
    }
  } finally { savingAuth.value = false }
}

onMounted(loadRoles)
</script>

<style scoped>
.role-manage { min-width: 0; }
.role-head { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 22px; }
.role-head > div:first-child { min-width: 0; }
.role-eyebrow { display: block; margin-bottom: 8px; color: var(--el-color-primary); font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.role-head h1 { margin: 0; color: var(--el-text-color-primary); font-size: clamp(22px, 2.3vw, 32px); line-height: 1.3; }
.role-head p { max-width: 780px; margin: 9px 0 0; color: var(--el-text-color-secondary); font-size: 13px; line-height: 1.8; }
.role-head__seal { position: relative; display: grid; place-items: center; flex: 0 0 136px; min-height: 122px; padding: 14px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 14px; box-shadow: inset 0 0 0 5px var(--el-bg-color-overlay), 5px 6px 0 var(--el-color-primary-light-9); transform: rotate(-2deg); }
.role-head__seal::before, .role-head__seal::after { content: ''; position: absolute; top: 50%; width: 18px; border-top: 1px dashed var(--el-color-primary-light-5); }
.role-head__seal::before { left: -9px; } .role-head__seal::after { right: -9px; }
.role-head__seal span, .role-head__seal small { font-size: 10px; font-weight: 700; letter-spacing: .08em; }
.role-head__seal strong { font-size: 36px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.role-head__seal small { color: var(--el-text-color-secondary); font-size: 8px; }
.role-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin-bottom: 18px; }
.role-metrics article { display: flex; align-items: center; gap: 13px; min-width: 0; padding: 16px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; box-shadow: 0 7px 20px rgba(22, 46, 52, .04); }
.role-metric__icon { display: grid; place-items: center; flex: 0 0 42px; height: 42px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-8); border-radius: 10px; font-size: 21px; }
.role-metrics article > div { min-width: 0; }
.role-metrics article div > span, .role-metrics article small { display: block; color: var(--el-text-color-secondary); font-size: 11px; }
.role-metrics article strong { display: block; margin: 2px 0; font-size: 24px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.role-metrics article.is-active .role-metric__icon { color: var(--el-color-success); background: var(--el-color-success-light-9); }
.role-metrics article.is-business .role-metric__icon { color: var(--el-color-warning); background: var(--el-color-warning-light-9); }
.role-metrics article.is-protected .role-metric__icon { color: var(--el-color-danger); background: var(--el-color-danger-light-9); }
.role-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 16px; padding: 14px 16px; }
.role-toolbar__search, .role-toolbar__actions { display: flex; align-items: center; gap: 9px; }
.role-toolbar__search .el-input { width: min(360px, 42vw); }
.role-toolbar__actions > span { display: flex; align-items: center; gap: 6px; margin-right: 5px; color: var(--el-text-color-secondary); font-size: 11px; }
.role-directory { display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 16px; }
.role-card { position: relative; min-width: 0; overflow: hidden; padding: 18px; transition: border-color .18s ease, box-shadow .18s ease, transform .18s ease; }
.role-card::before { content: ''; position: absolute; top: 0; right: 0; left: 0; height: 3px; background: linear-gradient(90deg, var(--el-color-primary), var(--el-color-primary-light-5)); }
.role-card.is-builtin::before { background: linear-gradient(90deg, var(--el-color-warning), var(--el-color-warning-light-5)); }
.role-card.is-disabled { filter: saturate(.55); }
.role-card.is-open { border-color: var(--el-color-primary); box-shadow: 0 12px 28px rgba(22, 46, 52, .1); }
.role-card__top { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-height: 24px; }
.role-card__state { display: inline-flex; align-items: center; gap: 6px; color: var(--el-text-color-secondary); font-size: 11px; }
.role-card__state i { width: 7px; height: 7px; background: var(--el-text-color-disabled); border-radius: 50%; }
.role-card:not(.is-disabled) .role-card__state { color: var(--el-color-success); }
.role-card:not(.is-disabled) .role-card__state i { background: var(--el-color-success); box-shadow: 0 0 0 3px var(--el-color-success-light-9); }
.role-card__identity { display: flex; align-items: center; gap: 14px; margin-top: 18px; }
.role-emblem { position: relative; display: grid; place-items: center; flex: 0 0 62px; height: 68px; color: var(--el-color-primary); background: linear-gradient(145deg, var(--el-bg-color-overlay), var(--el-color-primary-light-8)); border: 1px solid var(--el-color-primary-light-6); border-radius: 12px; box-shadow: 5px 5px 0 var(--el-color-primary-light-9); font-size: 21px; font-weight: 800; }
.role-emblem::before, .role-emblem::after { content: ''; position: absolute; top: 8px; width: 5px; height: 5px; border: 1px solid var(--el-color-primary-light-6); border-radius: 50%; }
.role-emblem::before { left: 8px; } .role-emblem::after { right: 8px; }
.role-emblem i { position: absolute; right: 9px; bottom: 9px; width: 8px; height: 8px; background: var(--el-color-success); border: 2px solid var(--el-bg-color-overlay); border-radius: 50%; }
.role-card__identity > div:last-child { min-width: 0; }
.role-card__identity h2 { overflow: hidden; margin: 0; color: var(--el-text-color-primary); font-size: 17px; text-overflow: ellipsis; white-space: nowrap; }
.role-card__identity code { display: block; overflow: hidden; margin-top: 6px; color: var(--el-text-color-secondary); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.role-card__description { display: -webkit-box; min-height: 42px; margin: 17px 0; overflow: hidden; color: var(--el-text-color-regular); font-size: 12px; line-height: 1.75; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.role-card__inheritance { display: flex; align-items: center; justify-content: space-between; gap: 10px; min-height: 38px; padding: 9px 11px; background: var(--el-fill-color-light); border-radius: 8px; font-size: 10px; }
.role-card__inheritance > span { color: var(--el-text-color-secondary); }
.role-card__inheritance > div { display: flex; align-items: center; gap: 6px; min-width: 0; }
.role-card__inheritance strong, .role-card__inheritance b { overflow: hidden; max-width: 130px; font-weight: 600; text-overflow: ellipsis; white-space: nowrap; }
.role-card__inheritance small { color: var(--el-text-color-secondary); }
.role-card__footer { margin-top: 16px; }
.role-card__open { display: flex; align-items: center; justify-content: center; gap: 7px; width: 100%; padding: 9px 12px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 8px; cursor: pointer; font-size: 12px; font-weight: 700; }
.role-card__open .el-icon:last-child { margin-left: auto; }
.role-card__open:hover { background: var(--el-color-primary-light-8); }
.role-card__actions { display: flex; align-items: center; justify-content: flex-end; gap: 8px; margin-top: 8px; }
.role-card__actions :deep(.el-button) { margin-left: 0; font-size: 11px; }
.role-empty { display: grid; place-items: center; grid-column: 1 / -1; min-height: 220px; padding: 30px; color: var(--el-text-color-secondary); text-align: center; }
.role-empty .el-icon { margin-bottom: 10px; color: var(--el-color-primary); font-size: 34px; }
.role-empty strong { color: var(--el-text-color-primary); font-size: 15px; }
.role-empty span { margin-top: 7px; font-size: 12px; }
.role-editor { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 30px; }
.role-editor__preview { min-width: 0; padding-right: 28px; border-right: 1px dashed var(--el-border-color); }
.role-editor__preview > header { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 18px; }
.role-editor__preview > header span { display: flex; align-items: center; gap: 7px; font-size: 12px; font-weight: 700; }
.role-editor__preview > header i { width: 7px; height: 7px; background: var(--el-color-primary); border-radius: 50%; box-shadow: 0 0 0 4px var(--el-color-primary-light-9); }
.role-editor__preview > header small { color: var(--el-text-color-secondary); font-size: 10px; }
.role-charter { position: relative; overflow: hidden; padding: 28px 22px 22px; background: linear-gradient(145deg, var(--el-bg-color-overlay), var(--el-color-primary-light-9)); border: 1px solid var(--el-color-primary-light-6); border-radius: 15px; box-shadow: 8px 9px 0 var(--el-color-primary-light-9), 0 16px 30px rgba(21, 45, 52, .08); }
.role-charter::before { content: ''; position: absolute; inset: 0; opacity: .35; background-image: radial-gradient(var(--el-color-primary-light-5) .7px, transparent .7px); background-size: 12px 12px; pointer-events: none; }
.role-charter > * { position: relative; }
.role-charter__clip { position: absolute; top: 11px; right: 20px; width: 38px; height: 13px; background: var(--el-color-primary-light-7); border: 1px solid var(--el-color-primary-light-5); border-radius: 4px; }
.role-charter__icon { display: grid; place-items: center; width: 64px; height: 70px; margin-bottom: 19px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-5); border-radius: 12px; box-shadow: 4px 4px 0 var(--el-color-primary-light-8); font-size: 28px; }
.role-charter__type { color: var(--el-color-primary); font-size: 8px; font-weight: 800; letter-spacing: .14em; }
.role-charter h3 { margin: 7px 0 5px; font-size: 19px; }
.role-charter code { color: var(--el-text-color-secondary); font-size: 11px; }
.role-charter__state { display: inline-flex; align-items: center; gap: 6px; margin-top: 14px; padding: 4px 8px; color: var(--el-color-success); background: var(--el-color-success-light-9); border-radius: 5px; font-size: 10px; }
.role-charter__state i { width: 6px; height: 6px; background: currentColor; border-radius: 50%; }
.role-charter.is-disabled .role-charter__state { color: var(--el-text-color-secondary); background: var(--el-fill-color-light); }
.role-charter dl { margin: 20px 0 16px; padding-top: 8px; border-top: 1px dashed var(--el-color-primary-light-6); }
.role-charter dl > div { display: flex; justify-content: space-between; gap: 10px; padding: 6px 0; font-size: 10px; }
.role-charter dt { color: var(--el-text-color-secondary); } .role-charter dd { margin: 0; font-weight: 600; }
.role-charter__barcode { display: block; width: 100%; height: 24px; opacity: .45; background: repeating-linear-gradient(90deg, var(--el-text-color-primary) 0 1px, transparent 1px 3px, var(--el-text-color-primary) 3px 5px, transparent 5px 8px); }
.role-protected-note, .role-preview-hint { display: flex; align-items: flex-start; gap: 9px; margin-top: 18px; padding: 12px; color: var(--el-color-warning); background: var(--el-color-warning-light-9); border: 1px solid var(--el-color-warning-light-7); border-radius: 9px; font-size: 11px; }
.role-protected-note .el-icon, .role-preview-hint .el-icon { flex: 0 0 auto; margin-top: 1px; }
.role-protected-note strong { display: block; } .role-protected-note p, .role-preview-hint { line-height: 1.65; }
.role-protected-note p { margin: 4px 0 0; color: var(--el-text-color-regular); }
.role-preview-hint { color: var(--el-text-color-secondary); background: var(--el-fill-color-light); border-color: var(--el-border-color-lighter); }
.role-form__intro { margin-bottom: 20px; }
.role-form__intro span { font-size: 16px; font-weight: 700; }
.role-form__intro p { margin: 6px 0 0; color: var(--el-text-color-secondary); font-size: 11px; line-height: 1.7; }
.role-form :deep(.el-form-item) { margin-bottom: 18px; }
.role-form__row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.role-form-hint { display: block; margin-top: 6px; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; }
.role-status-options { display: flex; gap: 8px; }
.role-status-options :deep(.el-radio-button__inner) { display: flex; align-items: center; gap: 6px; min-width: 100px; justify-content: center; }
.auth-loading, .auth-error { display: flex; align-items: center; justify-content: center; gap: 10px; min-height: 480px; color: var(--el-text-color-secondary); }
.auth-loading .el-icon { color: var(--el-color-primary); font-size: 26px; }
.auth-error { flex-direction: column; color: var(--el-color-danger); }
.auth-workspace { min-width: 0; }
.auth-identity { display: flex; align-items: center; gap: 12px; padding: 16px 18px; background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; }
.auth-identity__mark { display: grid; place-items: center; flex: 0 0 48px; height: 52px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-6); border-radius: 10px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); font-size: 24px; }
.auth-identity > div:nth-child(2) { min-width: 0; }
.auth-identity > div:nth-child(2) span { color: var(--el-text-color-secondary); font-size: 10px; }
.auth-identity h3 { margin: 4px 0 0; font-size: 16px; }
.auth-identity h3 code { margin-left: 8px; color: var(--el-text-color-secondary); font-size: 11px; font-weight: 400; }
.auth-identity__summary { display: flex; align-items: center; gap: 12px; margin-left: auto; color: var(--el-text-color-secondary); font-size: 11px; }
.auth-identity__summary b { color: var(--el-color-primary); font-size: 16px; }
.auth-identity__summary i { height: 20px; border-left: 1px solid var(--el-border-color); }
.auth-workspace__grid { display: grid; grid-template-columns: minmax(0, 1fr) 300px; gap: 20px; margin-top: 18px; }
.auth-main { min-width: 0; }
.auth-tabs :deep(.el-tabs__header) { margin-bottom: 14px; }
.auth-tabs :deep(.el-tabs__item) { gap: 6px; }
.auth-tabs :deep(.el-tabs__item b) { padding: 1px 6px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border-radius: 8px; font-size: 10px; }
.auth-pane__head { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 12px; }
.auth-pane__head h4 { margin: 0; font-size: 14px; }
.auth-pane__head p { margin: 5px 0 0; color: var(--el-text-color-secondary); font-size: 10px; }
.menu-tree { padding: 12px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.menu-tree :deep(.el-tree-node__content) { height: 36px; border-radius: 6px; }
.menu-tree :deep(.el-tree-node__content:hover) { background: var(--el-color-primary-light-9); }
.menu-tree__node { display: flex; align-items: center; gap: 7px; min-width: 0; }
.menu-tree__node .el-icon { color: var(--el-color-primary); }
.menu-tree__node strong { font-size: 12px; }
.menu-tree__node code { overflow: hidden; color: var(--el-text-color-secondary); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.menu-tree__node .el-tag { margin-left: auto; }
.perm-search { margin-bottom: 12px; }
.perm-groups { display: grid; gap: 12px; }
.perm-group { overflow: hidden; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.perm-group > header { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 11px 13px; background: var(--el-fill-color-light); border-bottom: 1px solid var(--el-border-color-lighter); }
.perm-group > header .el-checkbox { height: auto; }
.perm-group > header strong { margin-right: 8px; font-size: 12px; }
.perm-group > header span, .perm-group > header b { color: var(--el-text-color-secondary); font-size: 10px; font-weight: 400; }
.perm-options { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 1px; padding: 8px; background: var(--el-border-color-lighter); }
.perm-option { height: auto; margin: 0; padding: 9px; background: var(--el-bg-color-overlay); }
.perm-option :deep(.el-checkbox__label) { display: flex; align-items: center; justify-content: space-between; gap: 8px; width: 100%; }
.perm-option > div { min-width: 0; }
.perm-option strong, .perm-option code, .perm-option small { display: block; }
.perm-option strong { font-size: 11px; }
.perm-option code { overflow: hidden; margin-top: 4px; color: var(--el-text-color-secondary); font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.perm-option small { margin-top: 4px; color: var(--el-text-color-placeholder); font-size: 9px; }
.perm-empty { padding: 30px; color: var(--el-text-color-secondary); text-align: center; font-size: 12px; }
.auth-summary { display: flex; flex-direction: column; gap: 12px; min-width: 0; }
.inheritance-card, .result-card { padding: 14px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.inheritance-card > header, .result-card > header { display: flex; align-items: center; gap: 7px; margin-bottom: 13px; }
.inheritance-card > header .el-icon, .result-card > header .el-icon { color: var(--el-color-primary); }
.inheritance-card > header strong, .result-card > header strong { font-size: 12px; }
.inheritance-card > header small, .result-card > header small { margin-left: auto; color: var(--el-text-color-secondary); font-size: 9px; }
.inheritance-chain { display: grid; gap: 7px; }
.inheritance-chain > div { position: relative; display: grid; grid-template-columns: 44px minmax(0, 1fr); gap: 2px 8px; padding: 9px 10px; background: var(--el-fill-color-light); border-radius: 7px; }
.inheritance-chain > div:not(:last-child)::after { content: ''; position: absolute; bottom: -8px; left: 28px; height: 7px; border-left: 1px dashed var(--el-color-primary-light-5); }
.inheritance-chain span { grid-row: 1 / 3; align-self: center; color: var(--el-text-color-secondary); font-size: 9px; }
.inheritance-chain strong { overflow: hidden; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.inheritance-chain code { overflow: hidden; color: var(--el-text-color-secondary); font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.inheritance-chain > div.is-current { color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); }
.inheritance-card > p { margin: 12px 0 0; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; }
.result-numbers { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 7px; }
.result-numbers > div { padding: 9px 6px; background: var(--el-fill-color-light); border-radius: 7px; text-align: center; }
.result-numbers span { display: block; color: var(--el-text-color-secondary); font-size: 9px; }
.result-numbers strong { display: block; margin-top: 4px; color: var(--el-color-primary); font-size: 19px; line-height: 1.1; }
.result-preview { display: grid; gap: 7px; margin-top: 14px; }
.result-preview > span { color: var(--el-text-color-secondary); font-size: 10px; }
.result-preview > div { display: flex; flex-wrap: wrap; gap: 5px; }
.result-preview small { color: var(--el-text-color-secondary); font-size: 9px; }
.auth-summary__hint { display: flex; align-items: flex-start; gap: 6px; margin: 0; color: var(--el-text-color-secondary); font-size: 9px; line-height: 1.6; }
.auth-summary__hint .el-icon { flex: 0 0 auto; margin-top: 1px; }
@media (max-width: 1100px) {
  .role-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .role-toolbar { align-items: flex-start; flex-direction: column; }
  .role-toolbar__search, .role-toolbar__actions { width: 100%; }
  .role-toolbar__search .el-input { flex: 1; width: auto; }
  .role-editor { grid-template-columns: 250px minmax(0, 1fr); gap: 22px; }
  .role-editor__preview { padding-right: 22px; }
  .auth-workspace__grid { grid-template-columns: minmax(0, 1fr) 260px; gap: 14px; }
  .auth-identity__summary { display: none; }
  .perm-options { grid-template-columns: minmax(0, 1fr); }
}
@media (max-width: 760px) {
  .role-head { align-items: flex-start; }
  .role-head__seal { display: none; }
  .role-head h1 { font-size: 23px; }
  .role-directory { grid-template-columns: minmax(0, 1fr); }
  .role-toolbar__actions { flex-wrap: wrap; }
  .role-toolbar__actions > span { width: 100%; margin: 0 0 3px; }
  .role-editor { grid-template-columns: minmax(0, 1fr); }
  .role-editor__preview { padding: 0 0 20px; border-right: 0; border-bottom: 1px dashed var(--el-border-color); }
  .role-charter { max-width: 360px; }
  .role-form__row { grid-template-columns: minmax(0, 1fr); gap: 0; }
  .auth-identity { flex-wrap: wrap; }
  .auth-workspace__grid { grid-template-columns: minmax(0, 1fr); }
  .auth-summary { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .auth-summary__hint { grid-column: 1 / -1; }
  .menu-tree__node code { display: none; }
}
@media (max-width: 480px) {
  .role-metrics { grid-template-columns: minmax(0, 1fr); gap: 10px; }
  .role-metrics article { padding: 12px; gap: 9px; }
  .role-metrics article small { display: none; }
  .role-toolbar__search .el-input { flex-basis: 100%; }
  .auth-summary { grid-template-columns: minmax(0, 1fr); }
  .role-card__inheritance { align-items: flex-start; flex-direction: column; }
}
@media (prefers-reduced-motion: reduce) {
  .role-card, .menu-tree :deep(.el-tree-node__content) { transition: none; }
}
</style>
