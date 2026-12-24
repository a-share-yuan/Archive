<template>
  <div class="sys-admin">
    <el-tabs v-model="tab" class="sys-tabs">
      <el-tab-pane v-if="canUser" name="user">
        <template #label>
          <span class="sys-tabs__label"><el-icon><User /></el-icon><span>用户管理</span></span>
        </template>
        <SysUserPage />
      </el-tab-pane>
      <el-tab-pane v-if="canRole" name="role">
        <template #label>
          <span class="sys-tabs__label"><el-icon><Avatar /></el-icon><span>角色管理</span></span>
        </template>
        <SysRolePage />
      </el-tab-pane>
      <el-tab-pane v-if="canMenu" name="menu">
        <template #label>
          <span class="sys-tabs__label"><el-icon><Menu /></el-icon><span>菜单与权限</span></span>
        </template>
        <SysMenuPermPage />
      </el-tab-pane>
      <el-tab-pane v-if="canLog" name="log">
        <template #label>
          <span class="sys-tabs__label"><el-icon><Tickets /></el-icon><span>登录日志</span></span>
        </template>
        <SysLoginLogPage />
      </el-tab-pane>
      <el-tab-pane v-if="canArchiveType" name="archiveType">
        <template #label>
          <span class="sys-tabs__label"><el-icon><Files /></el-icon><span>档案类型</span></span>
        </template>
        <SysArchiveTypePage />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>
<script setup>
import { computed, ref } from 'vue'
import { Files } from '@element-plus/icons-vue'
import SysUserPage from './SysUserPage.vue'
import SysRolePage from './SysRolePage.vue'
import SysMenuPermPage from './SysMenuPermPage.vue'
import SysLoginLogPage from './SysLoginLogPage.vue'
import SysArchiveTypePage from './SysArchiveTypePage.vue'
import { hasPerm } from '../../utils/perm'

// 页签按权限显隐：没有 sys:menu:list 的岗位（如安全保密岗）打开该页签只会
// 拿到 4030，页面静默显示 0 菜单 / 0 权限点，看起来像数据丢了。
const canUser = hasPerm('sys:user:list')
const canRole = hasPerm('sys:role:list')
const canMenu = hasPerm('sys:menu:list') || hasPerm('sys:permission:list')
const canLog = hasPerm('sys:loginlog:list')
const canArchiveType = hasPerm('sys:archive-type:list') || hasPerm('sys:user:list')
const tab = ref(canUser ? 'user' : canRole ? 'role' : canMenu ? 'menu' : canLog ? 'log' : 'archiveType')
</script>

<style>
/* 系统管理导航：分段胶囊 + 墨绿实底选中（未 scoped，统一以 .sys-admin 限定作用域） */
.sys-admin .sys-tabs > .el-tabs__header {
  display: inline-block;
  margin: 0 0 18px;
  padding: 5px;
  border-radius: 13px;
  background: #e8efec;
  box-shadow: inset 0 1px 3px rgba(23, 52, 59, .08);
}

/* 隐藏默认的细分隔线与下划线指示条 */
.sys-admin .sys-tabs > .el-tabs__header .el-tabs__nav-wrap::after,
.sys-admin .sys-tabs > .el-tabs__header .el-tabs__active-bar {
  display: none;
}

.sys-admin .sys-tabs > .el-tabs__header .el-tabs__nav {
  gap: 4px;
  border: 0;
}

.sys-admin .sys-tabs > .el-tabs__header .el-tabs__item {
  height: 38px;
  line-height: 38px;
  padding: 0 20px !important;
  border: 0 !important;
  border-radius: 9px;
  color: #5d7276;
  font-size: 14px;
  font-weight: 600;
  letter-spacing: .2px;
  transition: color .18s ease, background .18s ease, box-shadow .18s ease, transform .18s ease;
}

.sys-admin .sys-tabs > .el-tabs__header .el-tabs__item:hover {
  color: var(--archive-teal, #0f6b66);
  background: rgba(255, 255, 255, .78);
}

.sys-admin .sys-tabs > .el-tabs__header .el-tabs__item.is-active {
  color: #fff !important;
  background: linear-gradient(135deg, #0f6b66 0%, #2f7d66 100%) !important;
  box-shadow: 0 6px 16px rgba(15, 107, 102, .32), inset 0 1px 0 rgba(255, 255, 255, .2);
}

.sys-admin .sys-tabs > .el-tabs__header .el-tabs__item.is-active .el-icon {
  color: #d9f0e6 !important;
}

.sys-tabs__label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.sys-tabs__label .el-icon {
  font-size: 15px;
  transition: color .18s ease;
}

/* 深色模式 */
html.dark .sys-admin .sys-tabs > .el-tabs__header {
  background: rgba(255, 255, 255, .06);
  box-shadow: inset 0 1px 3px rgba(0, 0, 0, .35);
}

html.dark .sys-admin .sys-tabs > .el-tabs__header .el-tabs__item {
  color: #a7bbb5;
}

html.dark .sys-admin .sys-tabs > .el-tabs__header .el-tabs__item:hover {
  color: #74c7ad;
  background: rgba(255, 255, 255, .09);
}

html.dark .sys-admin .sys-tabs > .el-tabs__header .el-tabs__item.is-active {
  color: #0d2a28 !important;
  background: linear-gradient(135deg, #74c7ad 0%, #5fb79c 100%) !important;
  box-shadow: 0 6px 16px rgba(0, 0, 0, .35);
}

html.dark .sys-admin .sys-tabs > .el-tabs__header .el-tabs__item.is-active .el-icon {
  color: #0d2a28 !important;
}
</style>
