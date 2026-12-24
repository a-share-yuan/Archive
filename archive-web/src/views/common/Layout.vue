<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <el-container class="layout">
    <!-- PC 侧边栏（≥768px 显示） -->
    <el-aside width="224px" class="aside desktop-menu">
      <div class="logo">
        <el-icon :size="24" color="#74c7ad"><Files /></el-icon>
        <span class="logo-text">会计档案系统</span>
      </div>
      <el-menu
        :default-active="$route.path"
        router
        :background-color="isDark ? '#0b2327' : '#123f43'"
        :text-color="isDark ? '#9eb7b0' : '#bcd0cb'"
        active-text-color="#74c7ad"
      >
        <el-menu-item v-for="m in menus" :key="m.path" :index="m.path">
          <el-icon><component :is="m.icon" /></el-icon>
          <span>{{ m.title }}</span>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <!-- 移动端菜单按钮 -->
        <el-button v-if="isMobile" link class="hamburger" @click="drawer = true">
          <el-icon :size="20"><Menu /></el-icon>
        </el-button>
        <span v-if="!isMobile" class="product-title">会计档案管理系统</span>
        <span class="page-title">{{ $route.meta.title || '当前页' }}</span>

        <div class="global-search">
          <el-input
            v-model="searchKeyword"
            class="global-search__input"
            placeholder="搜索凭证号 / 档案号 / 发票号 / 题名"
            clearable
            @focus="searchPanel = true"
            @input="searchPanel = true"
            @keyup.enter="runSearch"
            @clear="clearSearch"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <div v-if="searchPanel" class="global-search__panel" @mousedown.prevent>
            <div v-loading="searchLoading" class="global-search__body">
              <div v-if="searchKeyword.trim().length < 2" class="global-search__tip">输入至少 2 个字符开始搜索</div>
              <el-empty v-else-if="!searchLoading && !searchResult" description="未找到匹配结果" :image-size="48" />
              <template v-else-if="searchResult">
                <div v-for="group in searchResult.groups" :key="group.type" class="global-search__group">
                  <div class="global-search__group-title">{{ group.label }}<span>{{ group.items.length }}</span></div>
                  <button v-for="result in group.items" :key="`${group.type}-${result.id}`" type="button" @click="openSearchResult(result)">
                    <strong>{{ result.title }}</strong>
                    <small>{{ result.subtitle }}</small>
                  </button>
                </div>
                <div v-if="!searchResult.total" class="global-search__tip">未找到匹配结果</div>
              </template>
            </div>
            <div class="global-search__footer"><span>凭证为首要入口，全局搜索用于辅助定位</span><el-button link type="primary" @click="router.push('/voucher/trace')">凭证穿透</el-button></div>
          </div>
        </div>

        <div class="header-right">
          <el-button link class="header-btn todo-entry" title="我的待办" @click="router.push('/my-todo')">
            <el-icon :size="19"><Bell /></el-icon>
            <el-badge v-if="todoTotal" :value="todoTotal" :max="99" :title="`待办 ${todoCount} 项，未读站内信 ${unreadNoticeCount} 条`" />
          </el-button>
          <!-- 暗色模式切换 -->
          <el-button link class="header-btn" @click="toggleTheme" title="切换深/浅色模式">
            <el-icon :size="18"><Sunny v-if="!isDark" /><Moon v-else /></el-icon>
          </el-button>
          <el-dropdown @command="onCommand">
            <span class="user">
              <el-icon><User /></el-icon>
              {{ user?.realName || user?.username || '用户' }}
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">退出</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <!-- 面包屑导航 -->
      <div class="breadcrumb-bar">
        <el-breadcrumb :separator-icon="ArrowRight">
          <el-breadcrumb-item :to="{ path: '/dashboard' }">档案工作台</el-breadcrumb-item>
          <el-breadcrumb-item v-if="route.meta.title && route.path !== '/dashboard'">{{ route.meta.title }}</el-breadcrumb-item>
        </el-breadcrumb>
      </div>

      <!-- 移动端抽屉菜单 -->
      <el-drawer v-model="drawer" direction="ltr" size="70%" :with-header="false">
        <el-menu
          :default-active="$route.path"
          router
          :background-color="isDark ? '#0b2327' : '#fff'"
          :text-color="isDark ? '#e0e0e0' : undefined"
          @select="drawer = false"
        >
          <el-menu-item v-for="m in menus" :key="m.path" :index="m.path">
            <el-icon><component :is="m.icon" /></el-icon>
            <span>{{ m.title }}</span>
          </el-menu-item>
        </el-menu>
      </el-drawer>

      <el-main class="main">
        <!-- key=$route.path：防止「同组件不同菜单」（如 归档整理 / 档案库 共用 ArchiveBoard）
             复用同一实例导致旧数据残留 -->
        <router-view :key="$route.path" />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowRight, Bell, Box, DataAnalysis, Delete, EditPen, Files, FolderOpened, HomeFilled, List, Lock, Menu, Moon,
  Operation, Reading, RefreshLeft, Search, SetUp, Setting, Sunny, Tickets, User, Van, Warning,
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { store } from '../../api/http'
import { logout } from '../../api/auth'
import { globalSearchApi, todoApi } from '../../api/archive'
import { useTheme } from '../../composables/useTheme'
import { hasPerm } from '../../utils/perm'

const route = useRoute()
const router = useRouter()
const user = computed(() => store.user)
const drawer = ref(false)
const isMobile = ref(false)
const { isDark, toggle: toggleTheme } = useTheme()
const searchKeyword = ref('')
const searchPanel = ref(false)
const searchLoading = ref(false)
const searchResult = ref(null)
const todoCount = ref(0)
const unreadNoticeCount = ref(0)
const todoTotal = computed(() => todoCount.value + unreadNoticeCount.value)
let searchTimer = null
let searchSequence = 0

async function loadTodoCount() {
  if (!hasPerm('compliance:archive:list')) {
    todoCount.value = 0
    unreadNoticeCount.value = 0
    return
  }
  try {
    const data = await todoApi.overview(1)
    todoCount.value = Number(data.total || 0)
    unreadNoticeCount.value = Number(data.unreadNoticeCount || 0)
  } catch {
    todoCount.value = 0
    unreadNoticeCount.value = 0
  }
}

async function runSearch() {
  const keyword = searchKeyword.value.trim()
  searchPanel.value = true
  if (keyword.length < 2) { searchResult.value = null; return }
  const sequence = ++searchSequence
  searchLoading.value = true
  try {
    const result = await globalSearchApi.search(keyword, 8)
    if (sequence === searchSequence) searchResult.value = result
  } catch {
    if (sequence === searchSequence) searchResult.value = null
  } finally {
    if (sequence === searchSequence) searchLoading.value = false
  }
}

function clearSearch() {
  searchKeyword.value = ''
  searchResult.value = null
  searchLoading.value = false
  searchSequence += 1
}

function openSearchResult(result) {
  searchPanel.value = false
  if (result.route) router.push(result.route)
}

watch(searchKeyword, () => {
  clearTimeout(searchTimer)
  if (!searchPanel.value || searchKeyword.value.trim().length < 2) return
  searchTimer = setTimeout(runSearch, 280)
})
watch(() => route.fullPath, () => {
  searchPanel.value = false
  loadTodoCount()
})

/**
 * 侧栏菜单 —— 档案系统只有这几条路由，静态列即可。
 *
 * <p>菜单在前端按 perms 过滤：无权的人看不到入口，而不是点了才吃「缺少权限」红字。</p>
 */
const ALL_MENUS = [
  { path: '/dashboard', title: '档案工作台', icon: HomeFilled, perms: '' },
  { path: '/my-todo', title: '我的待办', icon: Bell, perms: 'compliance:archive:list' },
  { path: '/voucher/trace', title: '凭证穿透', icon: Search, perms: 'compliance:archive:list' },
  { path: '/lifecycle', title: '生命周期工作台', icon: Operation, perms: 'compliance:archive:list' },
  { path: '/archive/filing', title: '归档整理', icon: FolderOpened, perms: 'compliance:archive:list' },
  { path: '/archive/manual', title: '手动录入', icon: EditPen, perms: 'compliance:archive:create' },
  { path: '/archive/library', title: '档案库', icon: Files, perms: 'compliance:archive:list' },
  { path: '/archive/access', title: '借阅利用', icon: Reading, perms: 'compliance:archiveaccess:list' },
  { path: '/archive/destroy', title: '鉴定销毁', icon: Delete, perms: 'compliance:archivedestroy:list' },
  { path: '/einvoice', title: '电子凭证台账', icon: Tickets, perms: 'compliance:archive:list' },
  { path: '/shelf', title: '库位与档案盒', icon: Box, perms: 'compliance:archive:list' },
  { path: '/logistics', title: '实物物流', icon: Van, perms: 'compliance:archive:list' },
  { path: '/recycle', title: '回收站', icon: RefreshLeft, perms: 'compliance:archiveattachment:list' },
  { path: '/reports', title: '报表中心', icon: DataAnalysis, perms: 'compliance:archive:list' },
  { path: '/receipts', title: '档案接收', icon: Tickets, perms: 'compliance:archive:list', role: 'ADMIN' },
  { path: '/inventory', title: '档案盘点', icon: List, perms: 'compliance:archive:list', role: 'ADMIN' },
  { path: '/preservation', title: '长期保存', icon: FolderOpened, perms: 'compliance:archive:list' },
  { path: '/integrity-inspection', title: '完整性巡检', icon: Warning, perms: 'compliance:archive:list' },
  { path: '/rule', title: '归档规则', icon: SetUp, perms: 'compliance:archive:list' },
  // 后台管理（照搬 BCP）：用户/角色/菜单/权限/日志，仅授权账号可见
  { path: '/sys', title: '系统管理', icon: Setting, perms: 'sys:user:list' },
  { path: '/security/audit', title: '操作审计', icon: Lock, perms: 'sys:audit:list', role: 'SECURITY_AUDITOR' },
]
const menus = computed(() => ALL_MENUS.filter((m) => {
  if (!hasPerm(m.perms)) return false
  if (!m.role) return true
  const roles = user.value?.roles || []
  return (Array.isArray(roles) ? roles : String(roles).split(',')).includes(m.role)
}))

const mq = window.matchMedia('(max-width: 767px)')
function onMq(e) { isMobile.value = e.matches }

onMounted(() => {
  isMobile.value = mq.matches
  mq.addEventListener('change', onMq)
  window.addEventListener('archive-notices-changed', loadTodoCount)
  loadTodoCount()
})
onBeforeUnmount(() => {
  clearTimeout(searchTimer)
  mq.removeEventListener('change', onMq)
  window.removeEventListener('archive-notices-changed', loadTodoCount)
})

/** 退出登录：调后端登出记日志并清前端 Token。 */
async function onCommand(cmd) {
  if (cmd === 'logout') {
    try { await logout() } catch { /* 登出接口失败也要清本地会话 */ }
    store.logout()
    ElMessage.success('已退出登录')
    router.push('/login')
  }
}
</script>

<style scoped>
.layout { height: 100%; }
.aside { background: var(--app-sidebar-bg, #1f2d3d); }
.desktop-menu { display: none; }
.logo {
  height: 56px; display: flex; align-items: center; justify-content: flex-start;
  gap: 5px; padding: 0 20px; color: #fff;
  border-bottom: 1px solid rgba(255, 255, 255, .08);
}
.logo-text {
  font-size: 15px; font-weight: 600;
  min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.aside :deep(.el-menu) { border-right: none; padding-top: 6px; }
.header {
  display: flex; align-items: center;
  background: var(--app-header-bg, #fff);
  color: var(--app-text, #303133);
  border-bottom: 1px solid var(--app-border, #e4e7ed);
  height: 56px; padding: 0 16px; gap: 8px;
}
.product-title {
  font-size: 15px; font-weight: 600; flex: none; white-space: nowrap;
  padding-right: 12px; margin-right: 4px;
  border-right: 1px solid var(--app-border, #e4e7ed);
  color: var(--app-text, #303133);
}
.page-title { font-size: 16px; font-weight: 600; flex: 1; }
.global-search { position: relative; width: min(360px, 32vw); }
.global-search__input :deep(.el-input__wrapper) { background: var(--app-bg, #f5f7fa); }
.global-search__panel { position: absolute; z-index: 3000; top: calc(100% + 10px); right: 0; width: min(620px, 86vw); overflow: hidden; border: 1px solid var(--app-border, #e4e7ed); border-radius: 12px; background: var(--app-panel-bg, #fff); box-shadow: 0 16px 42px rgba(20,45,48,.16); }
.global-search__body { max-height: min(62vh, 560px); overflow: auto; padding: 8px; }
.global-search__tip { padding: 22px 12px; color: var(--archive-muted, #849699); font-size: 12px; text-align: center; }
.global-search__group + .global-search__group { margin-top: 6px; }
.global-search__group-title { display: flex; justify-content: space-between; padding: 7px 9px; color: var(--archive-muted, #849699); font-size: 11px; font-weight: 600; }
.global-search__group button { display: grid; gap: 3px; width: 100%; padding: 9px 10px; border: 0; border-radius: 8px; background: transparent; color: inherit; text-align: left; cursor: pointer; }
.global-search__group button:hover { background: rgba(15,107,102,.08); }
.global-search__group strong { overflow: hidden; color: var(--archive-ink, #17343b); font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.global-search__group small { overflow: hidden; color: var(--archive-muted, #849699); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.global-search__footer { display: flex; align-items: center; justify-content: space-between; padding: 8px 12px; border-top: 1px solid var(--app-border, #e4e7ed); color: var(--archive-muted, #849699); font-size: 11px; }
.header-right { display: flex; align-items: center; gap: 8px; }
.todo-entry { position: relative; }
.todo-entry :deep(.el-badge) { position: absolute; top: 2px; right: 0; }
.header-btn { color: var(--app-text-secondary, #606266); }
.header-btn:hover { color: var(--archive-teal, #0f6b66); }
.user {
  cursor: pointer; color: var(--archive-teal, #0f6b66);
  display: inline-flex; align-items: center; gap: 4px;
}
.breadcrumb-bar {
  padding: 8px 16px;
  background: var(--app-bg, #f5f7fa);
  border-bottom: 1px solid var(--app-border, #e4e7ed);
}
.main {
  padding: 16px;
  background: var(--app-bg, #f5f7fa);
  color: var(--app-text, #303133);
}

/* ≥768px 显示侧边栏 */
@media (min-width: 768px) {
  .desktop-menu { display: block; }
}
@media (max-width: 767px) {
  .main { padding: 10px; }
  .page-title { font-size: 15px; }
  .global-search { display: none; }
}
</style>
