<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="m-shell">
    <header class="m-top">
      <div class="m-top__inner">
        <div class="m-brand">
          <el-icon :size="20"><Files /></el-icon>
          <span>会计档案 · 移动利用端</span>
        </div>
        <el-dropdown trigger="click" @command="onCommand">
          <button type="button" class="m-user" aria-label="用户菜单">
            <el-icon><User /></el-icon>
            <span>{{ user?.realName || user?.username || '用户' }}</span>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="desktop">切换到桌面版</el-dropdown-item>
              <el-dropdown-item command="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>

    <main class="m-main">
      <router-view />
    </main>

    <nav class="m-tabs" aria-label="移动端导航">
      <div class="m-tabs__inner">
        <router-link v-for="tab in tabs" :key="tab.path" :to="tab.path" class="m-tab"
                     :class="{ 'is-active': isActive(tab.path) }">
          <el-icon :size="20"><component :is="tab.icon" /></el-icon>
          <span>{{ tab.label }}</span>
        </router-link>
      </div>
    </nav>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell, Box, Checked, Download, Files, Reading, User } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { store } from '../../api/http'
import { logout } from '../../api/auth'
import { hasPerm } from '../../utils/perm'
import '../../styles/mobile.css'

const route = useRoute()
const router = useRouter()
const user = computed(() => store.user)

const ALL_TABS = [
  { path: '/m/todo', label: '待办', icon: Bell, perm: 'compliance:archive:list' },
  { path: '/m/approval', label: '审批', icon: Checked, perm: 'compliance:archiveaccess:list' },
  { path: '/m/access', label: '调阅', icon: Reading, perm: 'compliance:archiveaccess:list' },
  { path: '/m/shelf', label: '库位', icon: Box, perm: 'compliance:archive:list' },
  { path: '/m/evidence', label: '取证包', icon: Download, perm: 'compliance:archive:list' },
]
const tabs = computed(() => {
  const allowed = ALL_TABS.filter((tab) => hasPerm(tab.perm))
  return allowed.length ? allowed : ALL_TABS.slice(0, 1)
})

function isActive(path) {
  return route.path === path
}

async function onCommand(command) {
  if (command === 'desktop') {
    router.push('/dashboard')
    return
  }
  if (command === 'logout') {
    try { await logout() } catch { /* 登出接口失败也要清本地会话 */ }
    store.logout()
    ElMessage.success('已退出登录')
    router.push('/login')
  }
}
</script>

<style scoped>
.m-shell {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  background: var(--app-bg, #f4f6f5);
}

.m-top {
  position: sticky;
  top: 0;
  z-index: 20;
  background: linear-gradient(135deg, #0d4f52 0%, #0f6b66 62%, #16847a 100%);
  color: #fff;
  box-shadow: 0 4px 16px rgba(10, 65, 70, .18);
}

.m-top__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  max-width: 720px;
  height: 52px;
  margin: 0 auto;
  padding: 0 14px;
}

.m-brand {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: .4px;
  white-space: nowrap;
}

.m-brand .el-icon { color: #8ee3d5; }

.m-user {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 42vw;
  padding: 5px 10px;
  border: 1px solid rgba(255, 255, 255, .28);
  border-radius: 999px;
  background: rgba(255, 255, 255, .1);
  color: #fff;
  font-size: 12px;
  cursor: pointer;
}

.m-user span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.m-main {
  flex: 1;
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
  padding: 14px 14px calc(82px + env(safe-area-inset-bottom));
  box-sizing: border-box;
}

.m-tabs {
  position: fixed;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 30;
  padding-bottom: env(safe-area-inset-bottom);
  border-top: 1px solid var(--app-border, #e3ebe9);
  background: var(--app-panel-bg, #fff);
  box-shadow: 0 -6px 20px rgba(18, 63, 67, .07);
}

.m-tabs__inner {
  display: flex;
  max-width: 720px;
  margin: 0 auto;
}

.m-tab {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  padding: 8px 0 7px;
  color: var(--archive-muted, #738488);
  font-size: 11px;
  text-decoration: none;
}

.m-tab.is-active {
  color: var(--archive-teal, #0f6b66);
}

.m-tab.is-active span {
  font-weight: 600;
}
</style>
