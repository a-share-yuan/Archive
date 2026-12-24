// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * i18n 基座。
 *
 * <p>本工程只保留中文档案域词条（见 locales/zh-CN.js），故此处只注册一个 locale。
 * 语言切换器、Element Plus locale 跟随等能力保留在结构里，
 * 将来补 en-US 时只需再加一份语言包并在 SUPPORT_LOCALES 里登记。</p>
 */
import { createI18n } from 'vue-i18n'
import zhCN from './locales/zh-CN'
// Element Plus 组件文案走 vue-i18n 的 $t('el.xxx')（globalInjection: true 时）。
// 必须把 EP 中文包的 el.* 命名空间并入消息树，否则分页器 layout 里的
// total/sizes/jumper 找不到 key，会原样显示成 "el.pagination.total"。
import elementZhCn from 'element-plus/es/locale/lang/zh-cn'

const zhMessages = { ...zhCN, el: elementZhCn.el }

export const SUPPORT_LOCALES = [
  { value: 'zh-CN', label: '简体中文', short: '中' },
]

export const DEFAULT_LOCALE = 'zh-CN'
const STORAGE_KEY = 'archive-locale'

/** 探测初始语言：localStorage > 浏览器语言 > 默认 */
export function detectLocale() {
  try {
    const saved = localStorage.getItem(STORAGE_KEY)
    if (saved && SUPPORT_LOCALES.some((l) => l.value === saved)) return saved
  } catch {
    /* localStorage 不可用（隐私模式）→ 继续探测 */
  }
  const nav = typeof navigator !== 'undefined' ? navigator.language || '' : ''
  if (nav.toLowerCase().startsWith('en')) return 'en-US'
  return DEFAULT_LOCALE
}

export const i18n = createI18n({
  legacy: false, // Composition API（与项目 Vue 3 + <script setup> 写法一致）
  globalInjection: true, // 允许模板里直接用 $t，无需每页 import
  locale: detectLocale(),
  fallbackLocale: DEFAULT_LOCALE,
  missingWarn: import.meta.env?.DEV ?? false,
  fallbackWarn: false,
  messages: {
    'zh-CN': zhMessages,
  },
})

// 首访即把 <html lang> 同步为当前语言（无障碍朗读 / 浏览器翻译识别）
if (typeof document !== 'undefined') {
  document.documentElement.setAttribute('lang', i18n.global.locale.value)
}

/** 切换语言并持久化。返回实际生效的 locale。 */
export function setLocale(locale) {
  if (!SUPPORT_LOCALES.some((l) => l.value === locale)) return i18n.global.locale.value
  i18n.global.locale.value = locale
  try {
    localStorage.setItem(STORAGE_KEY, locale)
  } catch {
    /* 忽略：仅丢失偏好记忆，不影响切换 */
  }
  if (typeof document !== 'undefined') {
    document.documentElement.setAttribute('lang', locale)
  }
  return locale
}

export function getLocale() {
  return i18n.global.locale.value
}

/** Element Plus 组件文案跟随应用语言（本工程只有中文）。
 *  必须返回 locale 对象而非字符串：app.use(ElementPlus, { locale }) 期望的是
 *  { name, el } 结构，传字符串 'zh-cn' 会让 EP 内置 translator 取不到 el.*。
 *  同时 el.* 已并入 vue-i18n 消息树，两条翻译路径都能拿到中文。 */
export function elementLocaleOf(locale) {
  return elementZhCn
}

export default i18n
