// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 是否手机/平板等移动客户端。
 *
 * <p>登录成功与已登录访问登录页时，移动客户端进入只读利用端（/m/todo），
 * 桌面浏览器仍进入管理端工作台。只按 User-Agent 判定，不用视口宽度——
 * 桌面把窗口拉窄不应被当成手机端。</p>
 */
export function isMobileClient() {
  if (typeof navigator === 'undefined') return false
  const ua = navigator.userAgent || ''
  if (/Android|iPhone|iPod|HarmonyOS|Mobile/i.test(ua)) return true
  // iPadOS 13+ 默认使用桌面版 Safari 的 UA
  return /Macintosh/i.test(ua) && (navigator.maxTouchPoints || 0) > 1
}
