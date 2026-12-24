// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

import { createApp, watch } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import './styles/archive-ui.css'
// 暗色模式令牌：html.dark 下才生效，提供 --el-text-color-*/--el-bg-color-*/--el-border-color-*。
// 不引这份，组件文字仍是浅色主题的深色值，深底上就看不清。
import 'element-plus/theme-chalk/dark/css-vars.css'
// 深色主题对比度补丁：修正各页面作用域里残留的浅色主题色值（深底上的深字/浅底上的浅字）
import './styles/dark-overrides.css'
// 统一文件预览组件 @open-file-viewer 的全局样式（图片/PDF/Office 等在线预览）
import '@open-file-viewer/core/style.css'
import * as Icons from '@element-plus/icons-vue'
import App from './App.vue'
import router from './router'
import { captureTokenFromUrl, store } from './api/http'
import { applyStoredTheme } from './composables/useTheme'
// 国际化基座：i18n 实例 + 语言切换器 + Element Plus locale 跟随
import i18n, { getLocale, elementLocaleOf } from './i18n'

const app = createApp(App)
app.use(createPinia())
app.use(router)
// 域8A：注册 i18n（Composition API + 全局注入，模板可直接用 $t）
app.use(i18n)
// EP locale 跟随应用语言：切换时重新 install（Element Plus 支持后 install 覆盖 locale）
app.use(ElementPlus, { locale: elementLocaleOf(getLocale()) })
watch(
  () => i18n.global.locale.value,
  (loc) => {
    app.use(ElementPlus, { locale: elementLocaleOf(loc) })
  },
)
// 图标一律用 @element-plus/icons-vue 全局注册
for (const [name, comp] of Object.entries(Icons)) {
  app.component(name, comp)
}

/**
 * 专项五(WCAG)全局无障碍修补:
 * 1) 图标-only 按钮自动回填 aria-label（从 el-icon 子类的图标名推导）
 * 2) 表格滚动容器补 tabindex=0，支持键盘聚焦
 */
;(function () {
  const labelFor = (btn) => {
    if (btn.getAttribute('aria-label')) return
    if ((btn.innerText || '').trim()) return
    const icon = btn.querySelector('[class*="el-icon"], svg')
    const cls = icon && (icon.getAttribute('class') || '')
    const m = cls && cls.match(/(?:el-icon--)?([A-Za-z]+)/)
    if (m) btn.setAttribute('aria-label', m[1])
  }
  const SEL = 'button, .el-table__body-wrapper, .el-scrollbar__wrap, input[placeholder]'
  const scan = (root) => {
    try {
      const targets = []
      if (root.matches && root.matches(SEL)) targets.push(root)
      if (root.querySelectorAll) targets.push(...root.querySelectorAll(SEL))
      targets.forEach((el) => {
        if (el.tagName === 'BUTTON') labelFor(el)
        else if (el.tagName === 'INPUT') {
          const unlabelled = !el.getAttribute('aria-label') && (!el.labels || el.labels.length === 0)
          if (unlabelled) el.setAttribute('aria-label', el.getAttribute('placeholder') || '')
        } else if (el.getAttribute('tabindex') !== '0') el.setAttribute('tabindex', '0')
      })
    } catch (e) { /* 静默 */ }
  }
  document.addEventListener('DOMContentLoaded', () => {
    scan(document.body)
    new MutationObserver((muts) => muts.forEach((m) => m.addedNodes.forEach((n) => n.nodeType === 1 && scan(n))))
      .observe(document.body, { childList: true, subtree: true })
  })
})()

/**
 * 启动前的登录态处理。
 *
 * <p>档案系统支持本地应急登录与可配置 OIDC 统一登录，
 * 并兼容与会计系统共享密钥签发的 JWT。三条落地路径：
 * <ol>
 *   <li>OIDC 回调带本地 JWT → 落地即存并从地址栏抹掉；</li>
 *   <li>SSO 跳转带 {@code ?token=xxx} → 落地即存并从地址栏抹掉；</li>
 *   <li>同域部署 → 复用会计系统写在 localStorage 的 {@code fssc_token}。</li>
 * </ol>
 * 有登录态才套主题偏好，登录页保持浅色不受影响。
 */
captureTokenFromUrl()
if (store.token) applyStoredTheme()

app.mount('#app')
