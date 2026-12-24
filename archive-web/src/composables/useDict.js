// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 字典读取层 —— 本地常量版。
 *
 * <p>archive-server 没有字典端点，档案域枚举都是编译期常量，
 * 因此本模块不发任何远端请求，只从本地兜底常量取数。
 *
 * <p>对外契约保持同名导出与同样的调用形态：
 * <ul>
 *   <li>{@link dictLabelOf} / {@link dictCssClassOf} 一律返回 {@code null}
 *       ⇒ 调用方（enums.js / billStatus.js）自动回落到本地常量表；</li>
 *   <li>{@link useDict} / {@link useDicts} 返回的选项列表只来自本地常量。</li>
 * </ul>
 */
import { ref, computed } from 'vue'

/** dict_type → 本地兜底常量的全局缓存（保留扩展位） */
const store = ref({})
const loaded = {}

/** 把本地常量对象转成 {value,label,cssClass} 形态 */
function constToOptions(map) {
  return Object.keys(map || {}).map((k) => ({ value: k, label: map[k], cssClass: '' }))
}

/**
 * 远端字典通道：独立档案后端无字典端点，恒定返回空数组。
 * 保留这个函数是为了让「双通道」的结构在文件里可见，将来补端点时只改这一处。
 */
async function fetchDict() {
  return []
}

/**
 * @param {string} dictType 字典类型（如 'wf_node_multi_type'）
 * @param {object} fallback 本地兜底常量（必填 —— 它是"零风险"的保障）
 */
export function useDict(dictType, fallback) {
  const fbOptions = constToOptions(fallback)

  // 本地常量即最终答案（无远端字典通道）。
  const options = computed(() => {
    const rows = store.value[dictType]
    if (rows && rows.length) return rows
    return fbOptions
  })

  function label(value, fallbackText = '') {
    if (value == null || value === '') return fallbackText
    const hit = options.value.find((o) => o.value === value)
    if (hit && hit.label) return hit.label
    return String(value)
  }

  function cssClass(value) {
    const hit = options.value.find((o) => o.value === value)
    return hit ? hit.cssClass : ''
  }

  async function load(force = false) {
    if (loaded[dictType] && !force) return store.value[dictType] || []
    const rows = await fetchDict()
    if (rows.length) {
      store.value = { ...store.value, [dictType]: rows }
      loaded[dictType] = true
    }
    return store.value[dictType] || []
  }

  return { options, label, cssClass, load, loaded, failed: {} }
}

/** 组件内一次性加载多个字典（本工程无远端通道，直接就绪） */
export function useDicts(map) {
  const entries = Object.entries(map || {})
  const handles = entries.map(([t, fb]) => useDict(t, fb))
  const ready = () => Promise.all(handles.map((h) => h.load()))
  return { ready, ...Object.fromEntries(entries.map(([t], i) => [t, handles[i]])) }
}

/** 供非组件场景（工具函数内）同步取值：未加载时返回 null 表示"走本地常量" */
export function dictLoaded(dictType) {
  return !!loaded[dictType]
}

/**
 * 全局预热：档案后端无字典端点，直接返回 0（不抛错）。
 * 保留此函数以保持 App.vue 的启动流程不变。
 */
export async function preloadBuiltinDicts() {
  return 0
}

/**
 * 同步取某个字典里某值的标签（供 billStatus.js 这类纯函数使用）。
 * 本工程无远端字典 ⇒ 恒返回 null，由调用方回落到本地常量。
 */
export function dictLabelOf(dictType, value) {
  if (value == null || value === '') return null
  const rows = store.value[dictType]
  if (!rows || !rows.length) return null
  const hit = rows.find((o) => o.value === value)
  return hit && hit.label ? hit.label : null
}

/**
 * 同步取某个字典里某值的 css_class（el-tag 的 type）。
 * 本工程无远端字典 ⇒ 恒返回 null，由调用方回落到本地常量。
 */
export function dictCssClassOf(dictType, value) {
  if (value == null || value === '') return null
  const rows = store.value[dictType]
  if (!rows || !rows.length) return null
  const hit = rows.find((o) => o.value === value)
  return hit ? hit.cssClass : null
}
