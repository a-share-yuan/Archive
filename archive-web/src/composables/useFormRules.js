// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * useFormRules - 表单联动校验 composable（会计档案管理系统 · 档案域）
 *
 * 只包含档案业务用得到的部分：
 *   - commonRules：通用规则工厂（required/select/date/amount/multiSelect/requiredWhen 等）
 *   - 档案域规则组：ARCHIVE_ACCESS / ARCHIVE_DESTROY / ARCHIVE_CREATE
 *   - useFormRules() / validateForm() / focusFirstError()
 *
 * 提示语直接内联中文，不走 i18n，避免为规则引入 i18n 循环依赖。
 *
 * 用法：
 *   import { useFormRules } from '@/composables/useFormRules'
 *   const { rules } = useFormRules('ARCHIVE_ACCESS')
 *   // 在 el-form :rules="rules"
 */

import { computed } from 'vue'

function isBlank(v) {
  return v === null || v === undefined || (typeof v === 'string' && !v.trim())
}

// 必填判定一律走自定义 validator：async-validator 只在 rule 的键恰好只剩 required 时才用类型无关的
// required 校验器，多任何一个键（trigger / whitespace / min）它就改走 string 校验器，于是下拉选中的
// 年度（数字）、开关选"否"（布尔）这些合法值会被判为不合法，表单永远提交不过。
// 自定义 validator 既保留红星（EP 只看 rule.required 标志），又能顺手判空白文本。
const requiredValidator = (msg) => (rule, value, cb) => (isBlank(value) ? cb(new Error(msg)) : cb())

// 通用校验规则（页面级 el-form 的 rules 从这里取，导出以便弹窗直接拼字段→规则映射）
export const commonRules = {
  required: (msg = '此字段为必填') => [{ required: true, message: msg, validator: requiredValidator(msg) }],
  amount: (msg = '金额必须大于 0') => [
    { required: true, type: 'number', min: 0.01, message: msg },
  ],
  // 金额绑在 el-input 上时值是字符串，type:number 会把 "1000" 判成非法，故按文本判数字形态
  amountText: (msg = '请输入金额') => [{
    required: true,
    message: msg,
    validator: (rule, value, cb) => {
      if (isBlank(value)) return cb(new Error(msg))
      if (!isFinite(Number(value)) || Number(value) <= 0) return cb(new Error(`${msg}（须为大于 0 的数字）`))
      cb()
    },
  }],
  // 允许 0 与负数的数字文本（税额可为 0/红字为负），只拦"没填"和"不是数字"
  numberText: (msg = '请输入数字') => [{
    required: true,
    message: msg,
    validator: (rule, value, cb) => {
      if (isBlank(value)) return cb(new Error(msg))
      if (!isFinite(Number(value))) return cb(new Error(`${msg}（须为数字）`))
      cb()
    },
  }],
  amountAllowZero: () => [
    { type: 'number', min: 0, message: '金额不能为负' },
  ],
  // 多选下拉：空数组也算未填（required 校验器只认 null/''，数组要单独判）
  multiSelect: (msg = '请选择') => [{
    required: true,
    message: msg,
    validator: (rule, value, cb) => {
      const empty = Array.isArray(value) ? value.length === 0 : isBlank(value)
      if (empty) return cb(new Error(msg))
      cb()
    },
  }],
  date: (msg = '请选择日期') => [{ required: true, message: msg, validator: requiredValidator(msg) }],
  select: (msg = '请选择') => [{ required: true, message: msg, validator: requiredValidator(msg) }],
  maxLength: (n, msg) => [{ max: n, message: msg || `最多 ${n} 个字符`, trigger: 'blur' }],
  // 条件必填 / 依赖校验基元：predicate() 为真且字段为空才报错。
  // 用法：rules.xxx = commonRules.requiredWhen(() => form.warehouse === 'SCRAP', '报废仓必须填写报废原因')
  requiredWhen: (predicate, msg = '此字段在当前条件下为必填') => [{
    validator: (rule, value, cb) => (predicate() && isBlank(value)) ? cb(new Error(msg)) : cb(),
  }],
  // 数值范围校验（金额/数量通用）：空值放行（是否必填由调用方另配 required），越界报错
  amountRange: (min = 0, max = null, msg) => [{
    validator: (rule, value, cb) => {
      if (isBlank(value)) return cb()
      const n = Number(value)
      if (!isFinite(n)) return cb(new Error('请输入数字'))
      if (n < min) return cb(new Error(msg || `不能小于 ${min}`))
      if (max != null && n > max) return cb(new Error(msg || `不能大于 ${max}`))
      cb()
    },
  }],
}

// 按表单类型的联动规则（档案域）
const formTypeRules = {
  // 调阅申请（ArchiveAccessController POST /request）
  ARCHIVE_ACCESS: {
    archiveId: commonRules.select('请选择调阅档案'),
    reason: commonRules.required('请填写申请理由'),
  },
  // 鉴定销毁申请（ArchiveDestroyController POST /create）
  ARCHIVE_DESTROY: {
    archiveIds: commonRules.multiSelect('请选择要销毁的档案'),
    destroyReason: commonRules.required('请填写销毁理由'),
  },
  // 立卷建档（ArchiveController POST /create）
  ARCHIVE_CREATE: {
    archiveType: commonRules.select('请选择档案类型'),
    billIds: commonRules.multiSelect('请选择入卷单据'),
    archiveYear: [{ required: true, type: 'number', min: 2000, message: '请输入年度' }],
    archivePeriod: [{ required: true, message: '请输入期间', validator: requiredValidator('请输入期间') },
      { pattern: /^\d{4}-\d{2}$/, message: '期间格式应为 yyyy-MM' }],
    retentionPeriod: commonRules.select('请选择保管期限'),
  },
}

/**
 * 校验失败时把视线带到第一个出错的字段。
 *
 * 存在理由：EP 的 validate() reject 之后只是给表单项加 .is-error 红字，页面该停在哪它不管。
 * 字段一多（尤其是弹窗里滚到底才看到提交按钮），人只看到"还有未填项"却找不到是哪一项——
 * 通行做法是保存失败直接定位到第一个不合格字段，这里补齐这一步。
 * @returns {{label: string, prop: string} | null}
 */
export function focusFirstError(formRef) {
  const inst = formRef && typeof formRef.validate === 'function' ? formRef : formRef && formRef.value
  const root = inst && inst.$el
  if (!root || typeof root.querySelector !== 'function') return null
  const item = root.querySelector('.el-form-item.is-error')
  if (!item) return null
  const label = (item.querySelector('.el-form-item__label') || {}).textContent || ''
  const prop = item.getAttribute('data-prop') || ''
  if (typeof item.scrollIntoView === 'function') {
    item.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }
  const input = item.querySelector('input:not([type="hidden"]), textarea, .el-select__wrapper')
  if (input && typeof input.focus === 'function') input.focus({ preventScroll: true })
  return { label: String(label).replace(/[:：*＊\s]+$/, ''), prop }
}

/** 等 Vue 把 .is-error 刷到 DOM 上再定位（validate reject 时 DOM 还没更新）。 */
function nextFrame() {
  return new Promise((resolve) => {
    if (typeof requestAnimationFrame === 'function') requestAnimationFrame(() => resolve())
    else setTimeout(resolve, 16)
  })
}

/**
 * 跑 el-form 校验，失败时错误自动落到对应表单项（EP 行为），并滚到第一处。
 * @returns {Promise<boolean>} true=通过；false=有字段不合法（已向用户展示）
 */
export async function validateForm(formRef) {
  if (!formRef) return true
  const inst = typeof formRef.validate === 'function' ? formRef : formRef.value
  if (!inst) return true
  try {
    await inst.validate()
    return true
  } catch {
    await nextFrame()
    await nextFrame()
    focusFirstError(inst)
    return false
  }
}

/**
 * 取某个表单类型的规则组。
 * @param {string} formType 规则组名（ARCHIVE_ACCESS / ARCHIVE_DESTROY / ARCHIVE_CREATE）
 */
export function useFormRules(formType) {
  const customRules = computed(() => formTypeRules[formType] || {})

  function getRule(field) {
    return customRules.value[field] || []
  }

  return {
    rules: customRules,
    getRule,
    commonRules,
  }
}
