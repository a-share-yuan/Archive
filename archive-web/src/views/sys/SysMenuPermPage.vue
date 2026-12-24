<!-- SPDX-License-Identifier: AGPL-3.0-or-later
     Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="access-manage archive-page">
    <header class="access-head">
      <div>
        <span class="access-eyebrow">菜单与权限点中枢</span>
        <h1>把系统入口与操作边界整理成一座可核对的权限档案室</h1>
        <p>菜单承载页面入口，权限点约束接口、按钮与字段；目录关系和保护状态在保存前即可核对。</p>
      </div>
      <div class="access-head__seal" aria-hidden="true"><span>访问控制对象</span><strong>{{ menus.length + perms.length }}</strong><small>ACCESS CATALOG</small></div>
    </header>

    <section class="access-metrics" aria-label="访问控制概览">
      <article><span class="access-metric__icon"><Menu /></span><div><span>菜单节点</span><strong>{{ menus.length }}</strong><small>当前完整菜单目录</small></div></article>
      <article class="is-visible"><span class="access-metric__icon"><View /></span><div><span>可见菜单</span><strong>{{ visibleMenuCount }}</strong><small>启用导航展示的入口</small></div></article>
      <article class="is-permission"><span class="access-metric__icon"><Key /></span><div><span>权限点</span><strong>{{ perms.length }}</strong><small>{{ permDomains.length }} 个权限域</small></div></article>
      <article class="is-protected"><span class="access-metric__icon"><Lock /></span><div><span>内置保护</span><strong>{{ builtinPermCount }}</strong><small>不可删除的权限点</small></div></article>
    </section>

    <section class="access-toolbar archive-panel">
      <div class="access-tabs" role="tablist" aria-label="访问控制目录">
        <button type="button" :class="{ 'is-active': tab === 'menu' }" @click="tab = 'menu'"><el-icon><FolderOpened /></el-icon><span>菜单目录</span><b>{{ menus.length }}</b></button>
        <button type="button" :class="{ 'is-active': tab === 'perm' }" @click="tab = 'perm'"><el-icon><Key /></el-icon><span>权限点目录</span><b>{{ perms.length }}</b></button>
      </div>
      <div class="access-toolbar__tools">
        <el-input v-model="activeKeyword" :placeholder="tab === 'menu' ? '检索菜单名称、编码或路径' : '检索权限名称、权限码或接口'" clearable>
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <el-button :loading="loading" @click="loadAll"><el-icon><RefreshRight /></el-icon>刷新</el-button>
        <el-button type="success" @click="tab === 'menu' ? openMenuCreate() : openPermCreate()"><el-icon><Plus /></el-icon>{{ tab === 'menu' ? '新增菜单' : '新增权限点' }}</el-button>
      </div>
    </section>

    <section v-if="tab === 'menu'" class="menu-catalog" aria-label="菜单目录">
      <div class="catalog-note"><span><el-icon><Connection /></el-icon>目录支持任意层级，当前最大 {{ maxMenuDepth }} 层</span><span><el-icon><Hide /></el-icon>{{ menus.length - visibleMenuCount }} 个菜单隐藏</span></div>
      <div v-if="!loading && !menus.length" class="access-empty archive-panel"><el-icon><FolderOpened /></el-icon><strong>尚未建立菜单</strong><span>点击“新增菜单”登记第一个系统入口。</span></div>
      <div v-else-if="!loading && !filteredMenuTree.length" class="access-empty archive-panel"><el-icon><Search /></el-icon><strong>没有匹配的菜单</strong><span>请调整检索条件后重试。</span></div>
      <el-tree
        :key="menuKeyword"
        :data="filteredMenuTree"
        node-key="menuCode"
        :props="{ label: 'menuName', children: 'children' }"
        default-expand-all
        :expand-on-click-node="false"
        class="menu-tree"
        empty-text="暂无菜单目录"
      >
        <template #default="{ data }">
          <div class="menu-node" :class="{ 'is-folder': data.children?.length, 'is-hidden': data.visible !== 1 }">
            <div class="menu-node__identity">
              <span class="menu-node__icon"><el-icon><FolderOpened v-if="data.children?.length" /><Document v-else /></el-icon></span>
              <div><h3>{{ data.menuName }}</h3><code>{{ data.menuCode }}</code></div>
              <el-tag size="small" :type="data.children?.length ? 'primary' : 'info'" effect="plain">{{ data.children?.length ? '目录' : '入口' }}</el-tag>
              <el-tag size="small" :type="data.visible === 1 ? 'success' : 'warning'" effect="plain">{{ data.visible === 1 ? '可见' : '隐藏' }}</el-tag>
            </div>
            <div class="menu-node__meta"><span><b>路径</b><code>{{ data.path || '目录节点' }}</code></span><span><b>父级</b>{{ menuByCode.get(data.parentCode)?.menuName || '根目录' }}</span><span><b>排序</b>{{ data.sortNo ?? 100 }}</span><span v-if="data.children?.length"><b>子项</b>{{ data.children.length }}</span></div>
            <div class="menu-node__actions">
              <el-button v-if="data.children?.length" link type="primary" @click.stop="openMenuCreate(data.menuCode)"><el-icon><Plus /></el-icon>子菜单</el-button>
              <el-button link type="primary" @click.stop="openMenuEdit(data)"><el-icon><EditPen /></el-icon>编辑</el-button>
              <el-tooltip :disabled="!data.children?.length" :content="`请先处理 ${data.children.length} 个直接子菜单`" placement="top">
                <span><el-button link type="danger" :disabled="!!data.children?.length" @click.stop="removeMenu(data)"><el-icon><Delete /></el-icon>删除</el-button></span>
              </el-tooltip>
            </div>
          </div>
        </template>
      </el-tree>
    </section>

    <section v-else class="perm-catalog" aria-label="权限点目录">
      <div class="catalog-note"><span><el-icon><Key /></el-icon>按权限码首段归入权限域</span><span><el-icon><Lock /></el-icon>内置权限点锁定基础信息与删除操作</span></div>
      <div v-if="!loading && !perms.length" class="access-empty archive-panel"><el-icon><Key /></el-icon><strong>尚未建立权限点</strong><span>点击“新增权限点”登记第一个操作边界。</span></div>
      <div v-else-if="!loading && !filteredPermDomains.length" class="access-empty archive-panel"><el-icon><Search /></el-icon><strong>没有匹配的权限点</strong><span>请调整检索条件后重试。</span></div>
      <section v-for="domain in filteredPermDomains" :key="domain.code" class="perm-domain archive-panel">
        <header class="perm-domain__head">
          <div class="perm-domain__mark"><el-icon><Key /></el-icon><i /></div>
          <div><span>PERMISSION DOMAIN</span><h2>{{ domain.label }}</h2><code>{{ domain.code }}</code></div>
          <strong>{{ domain.items.length }}<small>权限点</small></strong>
        </header>
        <div class="perm-shelf">
          <article v-for="perm in domain.items" :key="perm.permCode" class="perm-card" :class="{ 'is-builtin': perm.builtin === 1 }">
            <div class="perm-card__top"><el-tag size="small" :type="permTypeTag(perm.permType)" effect="plain">{{ permTypeLabel(perm.permType) }}</el-tag><el-tag v-if="perm.builtin === 1" size="small" type="warning" effect="plain"><el-icon><Lock /></el-icon>内置保护</el-tag><span>#{{ String(perm.sortNo ?? 100).padStart(3, '0') }}</span></div>
            <div class="perm-card__identity"><span class="perm-card__key"><el-icon><Key /></el-icon></span><div><h3>{{ perm.permName }}</h3><code>{{ perm.permCode }}</code></div></div>
            <dl class="perm-card__details">
              <div v-if="perm.urlPattern"><dt>接口模式</dt><dd><code>{{ perm.urlPattern }}</code></dd></div>
              <div v-else><dt>接口模式</dt><dd>未登记</dd></div>
              <div><dt>请求方式</dt><dd><b>{{ perm.httpMethod || 'ALL' }}</b></dd></div>
              <div v-if="perm.fieldOwner"><dt>字段归属</dt><dd>{{ perm.fieldOwner }}</dd></div>
              <div v-if="perm.parentCode"><dt>父权限</dt><dd><code>{{ perm.parentCode }}</code></dd></div>
            </dl>
            <p class="perm-card__description">{{ perm.description || '尚未填写权限用途说明。' }}</p>
            <footer><span :class="{ 'is-locked': perm.builtin === 1 }"><i />{{ perm.builtin === 1 ? '基础信息锁定' : '可维护权限点' }}</span><div><el-button link type="primary" :disabled="perm.builtin === 1" @click="openPermEdit(perm)"><el-icon><EditPen /></el-icon>{{ perm.builtin === 1 ? '受保护' : '编辑' }}</el-button><el-button link type="danger" :disabled="perm.builtin === 1" @click="removePerm(perm)"><el-icon><Delete /></el-icon>{{ perm.builtin === 1 ? '不可删除' : '删除' }}</el-button></div></footer>
          </article>
        </div>
      </section>
    </section>

    <WorkPanel v-model="menuPanelVisible" :title="menuEditing.id ? '编辑菜单入口' : '登记菜单入口'" size="min(940px, 100vw)">
      <div class="access-editor">
        <aside class="access-editor__preview">
          <header><span><i />实时菜单凭证</span><small>{{ menuEditing.id ? '保存后更新目录' : '尚未写入目录' }}</small></header>
          <div class="menu-charter" :class="{ 'is-hidden': menuEditing.visible !== 1 }">
            <span class="menu-charter__clip"></span>
            <div class="menu-charter__icon"><el-icon><FolderOpened v-if="menuHasChildren(menuEditing.menuCode)" /><Document v-else /></el-icon></div>
            <span class="menu-charter__type">ARCHIVE MENU CHARTER</span>
            <h3>{{ menuEditing.menuName || '待登记菜单' }}</h3>
            <code>{{ menuEditing.menuCode || 'MENU_CODE' }}</code>
            <div class="menu-charter__state"><i />{{ menuEditing.visible === 1 ? '导航可见' : '导航隐藏' }}</div>
            <dl><div><dt>父级目录</dt><dd>{{ menuParentName(menuEditing.parentCode) }}</dd></div><div><dt>路由路径</dt><dd>{{ menuEditing.path || '无独立路径' }}</dd></div><div><dt>节点类型</dt><dd>{{ menuHasChildren(menuEditing.menuCode) ? '目录节点' : '入口节点' }}</dd></div></dl>
            <span class="menu-charter__barcode"></span>
          </div>
          <p class="access-preview-hint"><el-icon><InfoFilled /></el-icon>菜单编码用于前端路由匹配，创建后锁定；隐藏菜单不会从授权目录中移除。</p>
        </aside>

        <el-form ref="menuFormRef" :model="menuEditing" label-position="top" class="access-form">
          <div class="access-form__intro"><span>{{ menuEditing.id ? '维护既有菜单' : '登记新的菜单' }}</span><p>父级不能选择自身或其后代，目录可保存不带独立路径。</p></div>
          <div class="access-form__row">
            <el-form-item label="菜单编码" prop="menuCode"><el-input v-model="menuEditing.menuCode" :disabled="!!menuEditing.id" maxlength="64" placeholder="例如 archiveReport" /></el-form-item>
            <el-form-item label="菜单名称" prop="menuName"><el-input v-model="menuEditing.menuName" maxlength="64" placeholder="请输入菜单名称" /></el-form-item>
          </div>
          <el-form-item label="父级目录"><el-select v-model="menuEditing.parentCode" style="width: 100%" placeholder="根目录 ROOT"><el-option label="根目录 · ROOT" value="ROOT" /><el-option v-for="menu in menuParentOptions" :key="menu.menuCode" :label="menuTreeLabel(menu)" :value="menu.menuCode" /></el-select></el-form-item>
          <el-form-item label="路由路径"><el-input v-model="menuEditing.path" maxlength="128" placeholder="目录节点可留空，入口填写 /archive/report" /></el-form-item>
          <div class="access-form__row">
            <el-form-item label="图标标识"><el-input v-model="menuEditing.icon" maxlength="64" placeholder="fa-folder" /></el-form-item>
            <el-form-item label="排序值"><el-input-number v-model="menuEditing.sortNo" :min="0" :max="99999" style="width: 100%" /></el-form-item>
          </div>
          <el-form-item label="导航显示"><el-radio-group v-model="menuEditing.visible" class="access-status"><el-radio-button :value="1"><el-icon><View /></el-icon>可见</el-radio-button><el-radio-button :value="0"><el-icon><Hide /></el-icon>隐藏</el-radio-button></el-radio-group><small class="access-form-hint">隐藏只影响导航展示，不影响已获得的菜单授权。</small></el-form-item>
          <el-alert title="菜单变更后，账号需重新登录以刷新前端导航缓存" type="warning" :closable="false" show-icon />
        </el-form>
      </div>
      <template #footer><el-button @click="menuPanelVisible = false">取消</el-button><el-button type="primary" :loading="savingMenu" @click="saveMenu"><el-icon><Check /></el-icon>保存菜单</el-button></template>
    </WorkPanel>

    <WorkPanel v-model="permPanelVisible" :title="permEditing.id ? '编辑权限点' : '登记权限点'" size="min(940px, 100vw)">
      <div class="access-editor">
        <aside class="access-editor__preview">
          <header><span><i />实时权限凭证</span><small>{{ permEditing.id ? '保存后更新目录' : '尚未写入目录' }}</small></header>
          <div class="perm-charter" :class="{ 'is-builtin': permEditing.builtin === 1 }">
            <span class="perm-charter__clip"></span>
            <div class="perm-charter__icon"><el-icon><Key /></el-icon></div>
            <span class="perm-charter__type">ARCHIVE ACCESS KEY</span>
            <h3>{{ permEditing.permName || '待登记权限点' }}</h3>
            <code>{{ permEditing.permCode || 'DOMAIN:RESOURCE:ACTION' }}</code>
            <div class="perm-charter__state"><i />{{ permTypeLabel(permEditing.permType) }}权限</div>
            <dl><div><dt>权限域</dt><dd>{{ permDomain(permEditing.permCode) }}</dd></div><div><dt>请求方式</dt><dd>{{ permEditing.httpMethod || 'ALL' }}</dd></div><div><dt>保护状态</dt><dd>{{ permEditing.builtin === 1 ? '内置保护' : '可维护' }}</dd></div></dl>
            <span class="perm-charter__barcode"></span>
          </div>
          <p class="access-preview-hint"><el-icon><InfoFilled /></el-icon>权限编码用于后端接口鉴权，创建后锁定；内置权限点不可编辑或删除。</p>
        </aside>

        <el-form ref="permFormRef" :model="permEditing" label-position="top" class="access-form">
          <div class="access-form__intro"><span>{{ permEditing.id ? '维护既有权限点' : '登记新的权限点' }}</span><p>接口权限可登记 URL 模式与请求方式，字段权限可登记字段归属。</p></div>
          <el-form-item label="权限编码" prop="permCode"><el-input v-model="permEditing.permCode" :disabled="!!permEditing.id" maxlength="96" placeholder="例如 sys:report:export" /></el-form-item>
          <el-form-item label="权限名称" prop="permName"><el-input v-model="permEditing.permName" maxlength="128" placeholder="请输入权限名称" /></el-form-item>
          <div class="access-form__row">
            <el-form-item label="权限类型"><el-select v-model="permEditing.permType" style="width: 100%"><el-option v-for="item in permTypes" :key="item.value" :label="item.label" :value="item.value" /></el-select></el-form-item>
            <el-form-item label="父权限编码"><el-select v-model="permEditing.parentCode" clearable filterable style="width: 100%" placeholder="无父权限"><el-option v-for="perm in permParentOptions" :key="perm.permCode" :label="`${perm.permName} · ${perm.permCode}`" :value="perm.permCode" /></el-select></el-form-item>
          </div>
          <el-form-item label="接口 URL 模式"><el-input v-model="permEditing.urlPattern" maxlength="256" placeholder="例如 /tenant/archive/report/**" /></el-form-item>
          <div class="access-form__row">
            <el-form-item label="请求方式"><el-select v-model="permEditing.httpMethod" clearable style="width: 100%" placeholder="ALL"><el-option v-for="method in ['GET', 'POST', 'PUT', 'DELETE', 'PATCH']" :key="method" :label="method" :value="method" /></el-select></el-form-item>
            <el-form-item label="字段归属"><el-input v-model="permEditing.fieldOwner" maxlength="64" placeholder="例如 archive" /></el-form-item>
          </div>
          <div class="access-form__row">
            <el-form-item label="排序值"><el-input-number v-model="permEditing.sortNo" :min="0" :max="99999" style="width: 100%" /></el-form-item>
            <el-form-item label="保护状态"><div class="access-protection"><el-icon><Lock v-if="permEditing.builtin === 1" /><CircleCheck v-else /></el-icon><span>{{ permEditing.builtin === 1 ? '内置权限，禁止修改与删除' : '普通权限，可维护' }}</span></div></el-form-item>
          </div>
          <el-form-item label="权限说明"><el-input v-model="permEditing.description" type="textarea" :rows="3" maxlength="256" placeholder="说明该权限允许的操作与适用范围" /></el-form-item>
        </el-form>
      </div>
      <template #footer><el-button @click="permPanelVisible = false">取消</el-button><el-button type="primary" :loading="savingPerm" @click="savePerm"><el-icon><Check /></el-icon>保存权限点</el-button></template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Check, CircleCheck, Connection, Delete, Document, EditPen, FolderOpened, Hide,
  InfoFilled, Key, Lock, Menu, Plus, RefreshRight, Search, View,
} from '@element-plus/icons-vue'
import { sysMenuList, sysMenuSave, sysMenuDelete, sysPermList, sysPermSave, sysPermDelete } from '../../api/auth'
import WorkPanel from '@/components/common/WorkPanel.vue'

const tab = ref('menu')
const loading = ref(false)
const menus = ref([])
const perms = ref([])
const menuKeyword = ref('')
const permKeyword = ref('')
const menuPanelVisible = ref(false)
const permPanelVisible = ref(false)
const menuEditing = ref({})
const permEditing = ref({})
const savingMenu = ref(false)
const savingPerm = ref(false)
const permTypes = [
  { label: '接口权限 API', value: 'API' },
  { label: '按钮权限 BUTTON', value: 'BUTTON' },
  { label: '菜单权限 MENU', value: 'MENU' },
  { label: '字段权限 FIELD', value: 'FIELD' },
]

const activeKeyword = computed({ get: () => tab.value === 'menu' ? menuKeyword.value : permKeyword.value, set: value => { if (tab.value === 'menu') menuKeyword.value = value; else permKeyword.value = value } })
const visibleMenuCount = computed(() => menus.value.filter(menu => menu.visible === 1).length)
const builtinPermCount = computed(() => perms.value.filter(perm => perm.builtin === 1).length)
const menuByCode = computed(() => new Map(menus.value.map(menu => [menu.menuCode, menu])))
const menuTree = computed(() => buildMenuTree(menus.value))
const filteredMenuTree = computed(() => filterMenuTree(menuTree.value, menuKeyword.value))
const maxMenuDepth = computed(() => {
  let max = 0
  for (const menu of menus.value) max = Math.max(max, menuDepth(menu))
  return max
})
const permDomains = computed(() => buildPermDomains(perms.value))
const filteredPermDomains = computed(() => {
  const query = permKeyword.value.trim().toLowerCase()
  if (!query) return permDomains.value
  return permDomains.value.map(domain => ({ ...domain, items: domain.items.filter(perm => [perm.permName, perm.permCode, perm.urlPattern, perm.description].some(value => String(value || '').toLowerCase().includes(query))) })).filter(domain => domain.items.length)
})
const menuParentOptions = computed(() => menus.value.filter(menu => !createsMenuCycle(menu.menuCode, menuEditing.value.menuCode)))
const permParentOptions = computed(() => perms.value.filter(perm => perm.permCode !== permEditing.value.permCode))

function buildMenuTree(list) {
  const sorted = [...list].sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0) || String(a.menuCode).localeCompare(String(b.menuCode)))
  const nodes = new Map(sorted.map(menu => [menu.menuCode, { ...menu, children: [] }]))
  const roots = []
  for (const node of nodes.values()) {
    const parent = nodes.get(node.parentCode)
    if (parent && parent !== node && node.parentCode !== 'ROOT') parent.children.push(node)
    else roots.push(node)
  }
  return roots
}
function filterMenuTree(nodes, queryText) {
  const query = queryText.trim().toLowerCase()
  if (!query) return nodes
  const result = []
  for (const node of nodes) {
    const children = filterMenuTree(node.children, query)
    const matched = [node.menuName, node.menuCode, node.path].some(value => String(value || '').toLowerCase().includes(query))
    if (matched || children.length) result.push(matched ? node : { ...node, children })
  }
  return result
}
function menuDepth(menu) {
  let depth = 1
  let cursor = menu
  const seen = new Set([menu.menuCode])
  while (cursor?.parentCode && cursor.parentCode !== 'ROOT' && !seen.has(cursor.parentCode) && menuByCode.value.has(cursor.parentCode)) {
    seen.add(cursor.parentCode)
    cursor = menuByCode.value.get(cursor.parentCode)
    depth += 1
  }
  return depth
}
function menuTreeLabel(menu) {
  const labels = [menu.menuName]
  let cursor = menu
  const seen = new Set([menu.menuCode])
  while (cursor?.parentCode && cursor.parentCode !== 'ROOT' && !seen.has(cursor.parentCode) && menuByCode.value.has(cursor.parentCode)) {
    seen.add(cursor.parentCode)
    cursor = menuByCode.value.get(cursor.parentCode)
    labels.unshift(cursor.menuName)
  }
  return labels.join(' / ')
}
function createsMenuCycle(parentCode, childCode) {
  if (!parentCode || !childCode || parentCode === childCode) return parentCode === childCode
  let cursor = menuByCode.value.get(parentCode)
  const seen = new Set()
  while (cursor && !seen.has(cursor.menuCode)) {
    if (cursor.menuCode === childCode) return true
    seen.add(cursor.menuCode)
    cursor = menuByCode.value.get(cursor.parentCode)
  }
  return false
}
function menuHasChildren(code) { return !!code && menus.value.some(menu => menu.parentCode === code) }
function menuParentName(code) { return menuByCode.value.get(code)?.menuName || '根目录' }
const PERM_DOMAIN_LABELS = { sys: '系统管理', compliance: '合规档案', archive: '档案业务', auth: '认证安全' }
function permDomain(code) { return String(code || 'other').split(':')[0] || 'other' }
function buildPermDomains(list) {
  const sorted = [...list].sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0) || String(a.permCode).localeCompare(String(b.permCode)))
  const groups = new Map()
  for (const perm of sorted) {
    const code = permDomain(perm.permCode)
    if (!groups.has(code)) groups.set(code, { code, label: PERM_DOMAIN_LABELS[code] || code, items: [] })
    groups.get(code).items.push(perm)
  }
  return [...groups.values()]
}
function permTypeLabel(type) { return ({ API: '接口', BUTTON: '按钮', MENU: '菜单', FIELD: '字段' })[type] || type || '接口' }
function permTypeTag(type) { return ({ API: 'primary', BUTTON: 'success', MENU: 'info', FIELD: 'warning' })[type] || 'info' }

async function loadAll() {
  loading.value = true
  try {
    const [menuList, permList] = await Promise.all([sysMenuList(), sysPermList()])
    menus.value = menuList || []
    perms.value = permList || []
  } finally { loading.value = false }
}
function openMenuCreate(parentCode = 'ROOT') {
  menuEditing.value = { parentCode, path: '', icon: 'fa-folder', sortNo: nextSortNo(menus.value), visible: 1 }
  menuPanelVisible.value = true
}
function openMenuEdit(menu) {
  menuEditing.value = { ...menu, parentCode: menu.parentCode || 'ROOT', visible: menu.visible === 1 ? 1 : 0, sortNo: menu.sortNo ?? 100 }
  menuPanelVisible.value = true
}
async function saveMenu() {
  const code = String(menuEditing.value.menuCode || '').trim()
  const name = String(menuEditing.value.menuName || '').trim()
  const parentCode = menuEditing.value.parentCode || 'ROOT'
  if (!code || !name) { ElMessage.warning('请填写菜单编码和名称'); return }
  if (menus.value.some(menu => menu.menuCode === code && menu.id !== menuEditing.value.id)) { ElMessage.warning('菜单编码已存在'); return }
  if (parentCode !== 'ROOT' && !menuByCode.value.has(parentCode)) { ElMessage.warning('父级菜单不存在，请重新选择'); return }
  if (createsMenuCycle(parentCode, code)) { ElMessage.warning('父级不能选择自身或其后代'); return }
  savingMenu.value = true
  try {
    const payload = {
      id: menuEditing.value.id || null,
      menuCode: code,
      menuName: name,
      parentCode,
      path: menuEditing.value.path || '',
      icon: menuEditing.value.icon || '',
      sortNo: menuEditing.value.sortNo ?? 100,
      visible: menuEditing.value.visible === 1 ? 1 : 0,
    }
    await sysMenuSave(payload)
    ElMessage.success('菜单已保存')
    menuPanelVisible.value = false
    await loadAll()
  } finally { savingMenu.value = false }
}
async function removeMenu(menu) {
  const children = menus.value.filter(item => item.parentCode === menu.menuCode)
  if (children.length) { ElMessage.warning('请先删除或移动全部子菜单'); return }
  await ElMessageBox.confirm(`确认删除菜单“${menu.menuName}”？删除后不可恢复，请先核对角色授权。`, '删除菜单', { type: 'warning' })
  await sysMenuDelete(menu.id)
  ElMessage.success('菜单已删除')
  await loadAll()
}
function openPermCreate() {
  permEditing.value = { permType: 'API', parentCode: '', urlPattern: '', httpMethod: '', fieldOwner: '', description: '', builtin: 0, sortNo: nextSortNo(perms.value) }
  permPanelVisible.value = true
}
function openPermEdit(perm) {
  if (perm.builtin === 1) { ElMessage.warning('内置权限点不可修改'); return }
  permEditing.value = { ...perm, permType: perm.permType || 'API', sortNo: perm.sortNo ?? 100 }
  permPanelVisible.value = true
}
async function savePerm() {
  if (permEditing.value.builtin === 1) { ElMessage.warning('内置权限点不可修改'); return }
  const code = String(permEditing.value.permCode || '').trim()
  const name = String(permEditing.value.permName || '').trim()
  if (!code || !name) { ElMessage.warning('请填写权限编码和名称'); return }
  if (perms.value.some(perm => perm.permCode === code && perm.id !== permEditing.value.id)) { ElMessage.warning('权限编码已存在'); return }
  if (permEditing.value.parentCode && !perms.value.some(perm => perm.permCode === permEditing.value.parentCode)) { ElMessage.warning('父权限不存在，请重新选择'); return }
  savingPerm.value = true
  try {
    await sysPermSave({ ...permEditing.value, permCode: code, permName: name, builtin: 0, sortNo: permEditing.value.sortNo ?? 100 })
    ElMessage.success('权限点已保存')
    permPanelVisible.value = false
    await loadAll()
  } finally { savingPerm.value = false }
}
async function removePerm(perm) {
  if (perm.builtin === 1) { ElMessage.warning('内置权限点不可删除'); return }
  await ElMessageBox.confirm(`确认删除权限点“${perm.permName}”？删除后不可恢复，请先核对角色授权。`, '删除权限点', { type: 'warning' })
  await sysPermDelete(perm.id)
  ElMessage.success('权限点已删除')
  await loadAll()
}
function nextSortNo(list) { return list.length ? Math.max(...list.map(item => item.sortNo ?? 0)) + 10 : 100 }

onMounted(loadAll)
</script>

<style scoped>
.access-manage { min-width: 0; }
.access-head { display: flex; align-items: center; justify-content: space-between; gap: 24px; margin-bottom: 22px; }
.access-head > div:first-child { min-width: 0; }
.access-eyebrow { display: block; margin-bottom: 8px; color: var(--el-color-primary); font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.access-head h1 { margin: 0; color: var(--el-text-color-primary); font-size: clamp(22px, 2.3vw, 32px); line-height: 1.3; }
.access-head p { max-width: 780px; margin: 9px 0 0; color: var(--el-text-color-secondary); font-size: 13px; line-height: 1.8; }
.access-head__seal { position: relative; display: grid; place-items: center; flex: 0 0 150px; min-height: 122px; padding: 14px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 14px; box-shadow: inset 0 0 0 5px var(--el-bg-color-overlay), 5px 6px 0 var(--el-color-primary-light-9); transform: rotate(-2deg); }
.access-head__seal::before, .access-head__seal::after { content: ''; position: absolute; top: 50%; width: 18px; border-top: 1px dashed var(--el-color-primary-light-5); }
.access-head__seal::before { left: -9px; } .access-head__seal::after { right: -9px; }
.access-head__seal span, .access-head__seal small { font-size: 10px; font-weight: 700; letter-spacing: .08em; }
.access-head__seal strong { font-size: 36px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.access-head__seal small { color: var(--el-text-color-secondary); font-size: 8px; }
.access-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; margin-bottom: 18px; }
.access-metrics article { display: flex; align-items: center; gap: 13px; min-width: 0; padding: 16px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; box-shadow: 0 7px 20px rgba(22, 46, 52, .04); }
.access-metric__icon { display: grid; place-items: center; flex: 0 0 42px; height: 42px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-8); border-radius: 10px; font-size: 21px; }
.access-metrics article > div { min-width: 0; }
.access-metrics article div > span, .access-metrics article small { display: block; color: var(--el-text-color-secondary); font-size: 11px; }
.access-metrics article strong { display: block; margin: 2px 0; font-size: 24px; line-height: 1.15; font-variant-numeric: tabular-nums; }
.access-metrics article.is-visible .access-metric__icon { color: var(--el-color-success); background: var(--el-color-success-light-9); }
.access-metrics article.is-permission .access-metric__icon { color: var(--el-color-warning); background: var(--el-color-warning-light-9); }
.access-metrics article.is-protected .access-metric__icon { color: var(--el-color-danger); background: var(--el-color-danger-light-9); }
.access-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-bottom: 14px; padding: 12px 14px; }
.access-tabs { display: flex; gap: 6px; padding: 4px; background: var(--el-fill-color-light); border-radius: 10px; }
.access-tabs button { display: flex; align-items: center; gap: 7px; min-height: 38px; padding: 0 13px; color: var(--el-text-color-regular); background: transparent; border: 0; border-radius: 8px; cursor: pointer; font-size: 12px; font-weight: 700; transition: background .18s ease, color .18s ease, box-shadow .18s ease; }
.access-tabs button b { min-width: 21px; padding: 1px 6px; color: var(--el-text-color-secondary); background: var(--el-bg-color-overlay); border-radius: 8px; font-size: 10px; }
.access-tabs button.is-active { color: var(--el-color-primary); background: var(--el-bg-color-overlay); box-shadow: 0 3px 10px rgba(22, 46, 52, .08); }
.access-tabs button.is-active b { color: var(--el-color-primary); background: var(--el-color-primary-light-9); }
.access-toolbar__tools { display: flex; align-items: center; gap: 9px; }
.access-toolbar__tools .el-input { width: min(330px, 35vw); }
.catalog-note { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin: 0 2px 12px; color: var(--el-text-color-secondary); font-size: 11px; }
.catalog-note span { display: flex; align-items: center; gap: 6px; }
.catalog-note .el-icon { color: var(--el-color-primary); }
.menu-tree { padding: 10px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; }
.menu-tree :deep(.el-tree-node__content) { height: auto; min-height: 54px; margin: 5px 0; padding: 7px 9px; border: 1px solid transparent; border-radius: 9px; transition: background .18s ease, border-color .18s ease; }
.menu-tree :deep(.el-tree-node__content:hover) { background: var(--el-color-primary-light-9); border-color: var(--el-color-primary-light-8); }
.menu-tree :deep(.el-tree-node__expand-icon) { color: var(--el-text-color-secondary); }
.menu-node { display: flex; align-items: center; gap: 16px; width: 100%; min-width: 0; }
.menu-node.is-hidden { background: repeating-linear-gradient(135deg, transparent 0 10px, var(--el-fill-color-light) 10px 11px); }
.menu-node__identity { display: flex; align-items: center; gap: 9px; flex: 0 1 310px; min-width: 0; }
.menu-node__icon { display: grid; place-items: center; flex: 0 0 37px; height: 40px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 8px; box-shadow: 2px 2px 0 var(--el-color-primary-light-9); font-size: 19px; }
.menu-node__identity > div { min-width: 0; }
.menu-node__identity h3 { overflow: hidden; margin: 0; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.menu-node__identity code { display: block; overflow: hidden; margin-top: 4px; color: var(--el-text-color-secondary); font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.menu-node__identity .el-tag { flex: 0 0 auto; }
.menu-node__meta { display: flex; align-items: center; justify-content: flex-end; gap: 13px; flex: 1; min-width: 0; color: var(--el-text-color-secondary); font-size: 9px; }
.menu-node__meta span { display: flex; align-items: center; gap: 5px; min-width: 0; }
.menu-node__meta span:first-child { flex: 1; }
.menu-node__meta b { color: var(--el-text-color-placeholder); font-weight: 500; }
.menu-node__meta code { overflow: hidden; max-width: 200px; color: var(--el-text-color-regular); text-overflow: ellipsis; white-space: nowrap; }
.menu-node__actions { display: flex; align-items: center; justify-content: flex-end; gap: 7px; flex: 0 0 auto; }
.menu-node__actions :deep(.el-button) { margin-left: 0; font-size: 10px; }
.perm-catalog { display: grid; gap: 16px; }
.perm-domain { overflow: hidden; padding: 0; }
.perm-domain__head { display: flex; align-items: center; gap: 13px; padding: 16px 18px; background: linear-gradient(90deg, var(--el-color-primary-light-9), var(--el-bg-color-overlay)); border-bottom: 1px solid var(--el-border-color-lighter); }
.perm-domain__mark { position: relative; display: grid; place-items: center; flex: 0 0 46px; height: 48px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-6); border-radius: 10px; box-shadow: 3px 3px 0 var(--el-color-primary-light-9); font-size: 23px; }
.perm-domain__mark i { position: absolute; right: 6px; bottom: 6px; width: 7px; height: 7px; background: var(--el-color-success); border: 2px solid var(--el-bg-color-overlay); border-radius: 50%; }
.perm-domain__head > div:nth-child(2) { min-width: 0; }
.perm-domain__head span { color: var(--el-color-primary); font-size: 8px; font-weight: 800; letter-spacing: .14em; }
.perm-domain__head h2 { margin: 3px 0; font-size: 17px; }
.perm-domain__head code { color: var(--el-text-color-secondary); font-size: 10px; }
.perm-domain__head > strong { display: flex; align-items: baseline; gap: 5px; margin-left: auto; color: var(--el-color-primary); font-size: 25px; }
.perm-domain__head > strong small { color: var(--el-text-color-secondary); font-size: 10px; font-weight: 400; }
.perm-shelf { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; padding: 14px; background: var(--el-fill-color-light); }
.perm-card { position: relative; min-width: 0; overflow: hidden; padding: 14px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 10px; box-shadow: 0 4px 0 var(--el-border-color-extra-light); transition: transform .18s ease, box-shadow .18s ease, border-color .18s ease; }
.perm-card::before { content: ''; position: absolute; top: 0; right: 0; width: 34px; height: 34px; background: linear-gradient(135deg, transparent 48%, var(--el-color-primary-light-8) 49%); }
.perm-card.is-builtin::before { background: linear-gradient(135deg, transparent 48%, var(--el-color-warning-light-7) 49%); }
.perm-card:hover { border-color: var(--el-color-primary-light-6); box-shadow: 0 8px 0 var(--el-color-primary-light-9); transform: translateY(-2px); }
.perm-card__top { position: relative; display: flex; align-items: center; gap: 6px; }
.perm-card__top > span:last-child { margin-left: auto; color: var(--el-text-color-placeholder); font-size: 9px; font-variant-numeric: tabular-nums; }
.perm-card__identity { display: flex; align-items: center; gap: 10px; margin-top: 14px; }
.perm-card__key { display: grid; place-items: center; flex: 0 0 38px; height: 40px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-7); border-radius: 9px; font-size: 19px; }
.perm-card.is-builtin .perm-card__key { color: var(--el-color-warning); background: var(--el-color-warning-light-9); border-color: var(--el-color-warning-light-7); }
.perm-card__identity > div { min-width: 0; }
.perm-card__identity h3 { overflow: hidden; margin: 0; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.perm-card__identity code { display: block; overflow: hidden; margin-top: 5px; color: var(--el-text-color-secondary); font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.perm-card__details { display: grid; gap: 6px; margin: 14px 0 0; padding: 10px; background: var(--el-fill-color-light); border-radius: 7px; }
.perm-card__details > div { display: flex; align-items: center; justify-content: space-between; gap: 8px; min-width: 0; font-size: 9px; }
.perm-card__details dt { flex: 0 0 auto; color: var(--el-text-color-secondary); }
.perm-card__details dd { overflow: hidden; margin: 0; text-overflow: ellipsis; white-space: nowrap; }
.perm-card__details code { color: var(--el-text-color-regular); }
.perm-card__description { display: -webkit-box; min-height: 34px; margin: 11px 0; overflow: hidden; color: var(--el-text-color-regular); font-size: 10px; line-height: 1.7; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.perm-card footer { display: flex; align-items: center; justify-content: space-between; gap: 6px; padding-top: 9px; border-top: 1px dashed var(--el-border-color); }
.perm-card footer > span { display: flex; align-items: center; gap: 5px; color: var(--el-color-success); font-size: 9px; }
.perm-card footer > span i { width: 6px; height: 6px; background: currentColor; border-radius: 50%; }
.perm-card footer > span.is-locked { color: var(--el-color-warning); }
.perm-card footer > div { display: flex; gap: 4px; }
.perm-card footer :deep(.el-button) { margin-left: 0; font-size: 9px; }
.access-empty { display: grid; place-items: center; grid-column: 1 / -1; min-height: 240px; padding: 30px; color: var(--el-text-color-secondary); text-align: center; }
.access-empty .el-icon { margin-bottom: 10px; color: var(--el-color-primary); font-size: 34px; }
.access-empty strong { color: var(--el-text-color-primary); font-size: 15px; }
.access-empty span { margin-top: 7px; font-size: 12px; }
.access-editor { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 30px; }
.access-editor__preview { min-width: 0; padding-right: 28px; border-right: 1px dashed var(--el-border-color); }
.access-editor__preview > header { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-bottom: 18px; }
.access-editor__preview > header span { display: flex; align-items: center; gap: 7px; font-size: 12px; font-weight: 700; }
.access-editor__preview > header i { width: 7px; height: 7px; background: var(--el-color-primary); border-radius: 50%; box-shadow: 0 0 0 4px var(--el-color-primary-light-9); }
.access-editor__preview > header small { color: var(--el-text-color-secondary); font-size: 10px; }
.menu-charter, .perm-charter { position: relative; overflow: hidden; padding: 28px 22px 22px; background: linear-gradient(145deg, var(--el-bg-color-overlay), var(--el-color-primary-light-9)); border: 1px solid var(--el-color-primary-light-6); border-radius: 15px; box-shadow: 8px 9px 0 var(--el-color-primary-light-9), 0 16px 30px rgba(21, 45, 52, .08); }
.menu-charter::before, .perm-charter::before { content: ''; position: absolute; inset: 0; opacity: .35; background-image: radial-gradient(var(--el-color-primary-light-5) .7px, transparent .7px); background-size: 12px 12px; pointer-events: none; }
.menu-charter > *, .perm-charter > * { position: relative; }
.menu-charter__clip, .perm-charter__clip { position: absolute; top: 11px; right: 20px; width: 38px; height: 13px; background: var(--el-color-primary-light-7); border: 1px solid var(--el-color-primary-light-5); border-radius: 4px; }
.menu-charter__icon, .perm-charter__icon { display: grid; place-items: center; width: 64px; height: 70px; margin-bottom: 19px; color: var(--el-color-primary); background: var(--el-bg-color-overlay); border: 1px solid var(--el-color-primary-light-5); border-radius: 12px; box-shadow: 4px 4px 0 var(--el-color-primary-light-8); font-size: 28px; }
.menu-charter__type, .perm-charter__type { color: var(--el-color-primary); font-size: 8px; font-weight: 800; letter-spacing: .14em; }
.menu-charter h3, .perm-charter h3 { margin: 7px 0 5px; overflow-wrap: anywhere; font-size: 19px; line-height: 1.4; }
.menu-charter code, .perm-charter code { display: block; overflow-wrap: anywhere; color: var(--el-text-color-secondary); font-size: 11px; line-height: 1.6; }
.menu-charter__state, .perm-charter__state { display: inline-flex; align-items: center; gap: 6px; margin-top: 14px; padding: 4px 8px; color: var(--el-color-success); background: var(--el-color-success-light-9); border-radius: 5px; font-size: 10px; }
.menu-charter__state i, .perm-charter__state i { width: 6px; height: 6px; background: currentColor; border-radius: 50%; }
.menu-charter.is-hidden .menu-charter__state { color: var(--el-color-warning); background: var(--el-color-warning-light-9); }
.perm-charter.is-builtin { border-color: var(--el-color-warning-light-6); }
.perm-charter.is-builtin .perm-charter__state { color: var(--el-color-warning); background: var(--el-color-warning-light-9); }
.menu-charter dl, .perm-charter dl { margin: 20px 0 16px; padding-top: 8px; border-top: 1px dashed var(--el-color-primary-light-6); }
.menu-charter dl > div, .perm-charter dl > div { display: flex; justify-content: space-between; gap: 10px; padding: 6px 0; font-size: 10px; }
.menu-charter dt, .perm-charter dt { flex: 0 0 auto; color: var(--el-text-color-secondary); }
.menu-charter dd, .perm-charter dd { min-width: 0; margin: 0; overflow-wrap: anywhere; font-weight: 600; text-align: right; }
.menu-charter__barcode, .perm-charter__barcode { display: block; width: 100%; height: 24px; opacity: .45; background: repeating-linear-gradient(90deg, var(--el-text-color-primary) 0 1px, transparent 1px 3px, var(--el-text-color-primary) 3px 5px, transparent 5px 8px); }
.access-preview-hint { display: flex; align-items: flex-start; gap: 8px; margin: 18px 0 0; padding: 12px; color: var(--el-text-color-secondary); background: var(--el-fill-color-light); border: 1px solid var(--el-border-color-lighter); border-radius: 9px; font-size: 11px; line-height: 1.7; }
.access-preview-hint .el-icon { flex: 0 0 auto; margin-top: 2px; }
.access-form__intro { margin-bottom: 20px; }
.access-form__intro span { font-size: 16px; font-weight: 700; }
.access-form__intro p { margin: 6px 0 0; color: var(--el-text-color-secondary); font-size: 11px; line-height: 1.7; }
.access-form :deep(.el-form-item) { margin-bottom: 18px; }
.access-form__row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.access-form-hint { display: block; margin-top: 7px; color: var(--el-text-color-secondary); font-size: 10px; line-height: 1.6; }
.access-status { display: flex; gap: 8px; }
.access-status :deep(.el-radio-button__inner) { display: flex; align-items: center; gap: 6px; min-width: 100px; justify-content: center; }
.access-protection { display: flex; align-items: center; gap: 8px; min-height: 32px; color: var(--el-text-color-regular); font-size: 11px; }
.access-protection .el-icon { color: var(--el-color-primary); font-size: 16px; }
@media (max-width: 1200px) {
  .perm-shelf { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .menu-node { align-items: flex-start; flex-wrap: wrap; gap: 8px 14px; }
  .menu-node__identity { flex: 1 1 280px; }
  .menu-node__meta { order: 3; flex: 1 1 100%; justify-content: flex-start; }
  .menu-node__meta span:first-child { flex: 1 1 auto; }
}
@media (max-width: 1000px) {
  .access-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .access-toolbar { align-items: flex-start; flex-direction: column; }
  .access-toolbar__tools { width: 100%; }
  .access-toolbar__tools .el-input { flex: 1; width: auto; }
  .access-editor { grid-template-columns: 250px minmax(0, 1fr); gap: 22px; }
  .access-editor__preview { padding-right: 22px; }
}
@media (max-width: 760px) {
  .access-head { align-items: flex-start; }
  .access-head__seal { display: none; }
  .access-head h1 { font-size: 23px; }
  .access-toolbar__tools { flex-wrap: wrap; }
  .access-toolbar__tools .el-input { flex-basis: 100%; }
  .access-editor { grid-template-columns: minmax(0, 1fr); }
  .access-editor__preview { padding: 0 0 20px; border-right: 0; border-bottom: 1px dashed var(--el-border-color); }
  .menu-charter, .perm-charter { max-width: 380px; }
  .access-form__row { grid-template-columns: minmax(0, 1fr); gap: 0; }
  .menu-node__actions { margin-left: auto; }
  .catalog-note { align-items: flex-start; flex-direction: column; gap: 7px; }
}
@media (max-width: 560px) {
  .access-metrics { grid-template-columns: minmax(0, 1fr); gap: 10px; }
  .access-metrics article { padding: 12px; gap: 9px; }
  .access-metrics article small { display: none; }
  .access-tabs { width: 100%; }
  .access-tabs button { flex: 1; justify-content: center; padding: 0 8px; }
  .access-tabs button .el-icon { display: none; }
  .perm-shelf { grid-template-columns: minmax(0, 1fr); padding: 10px; }
  .perm-domain__head { padding: 13px; }
  .menu-tree { padding: 5px; }
  .menu-node__identity { flex-basis: 100%; }
  .menu-node__identity .el-tag { font-size: 9px; }
  .menu-node__actions { width: 100%; margin-left: 45px; }
  .menu-node__meta { margin-left: 45px; flex-wrap: wrap; }
  .menu-node__meta span:first-child { flex-basis: 100%; }
}
@media (prefers-reduced-motion: reduce) {
  .access-tabs button, .menu-tree :deep(.el-tree-node__content), .perm-card { transition: none; }
  .perm-card:hover { transform: none; }
}
</style>
