<template>
  <div class="archive-user-picker">
    <el-select
      :key="selectedLabelKey"
      :id="id"
      v-model="selectedIds"
      filterable
      remote
      :multiple="multiple"
      clearable
      reserve-keyword
      :disabled="disabled"
      :loading="loading"
      :remote-method="remoteSearch"
      :placeholder="placeholder"
      style="width:100%"
      @visible-change="onVisibleChange"
    >
      <el-option
        v-for="user in options"
        :key="String(user.id)"
        :value="String(user.id)"
        :label="userLabel(user)"
      >
        <div class="archive-user-picker__option">
          <strong>{{ userLabel(user) }}</strong>
          <small>{{ user.realName && user.username ? `账号 ${user.username}` : '本单位在职人员' }}</small>
        </div>
      </el-option>
    </el-select>
    <div class="archive-user-picker__hint">{{ multiple ? '可搜索姓名或账号，至少选择两名不同人员。' : '按姓名或账号搜索，仅显示可选的在职人员。' }}</div>
    <div v-if="errorMessage" class="archive-user-picker__error" role="alert">
      人员清单读取失败：{{ errorMessage }} <el-button link type="primary" @click="loadUsers(searchText)">重试</el-button>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { sysUserOptions } from '@/api/auth'

const props = defineProps({
  modelValue: { type: [Number, String, Array, null], default: null },
  multiple: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  id: { type: String, default: '' },
  placeholder: { type: String, default: '搜索姓名或账号' },
})
const emit = defineEmits(['update:modelValue'])

const knownUsers = reactive(new Map())
const remoteUsers = ref([])
const loading = ref(false)
const errorMessage = ref('')
const searchText = ref('')
let searchTimer = null
let requestSeq = 0

function userLabel(user) {
  return user.realName?.trim() || user.username?.trim() || '人员信息待同步'
}

function rememberUsers(rows) {
  for (const user of rows || []) {
    if (user && user.id !== null && user.id !== undefined) knownUsers.set(String(user.id), user)
  }
}

const selectedUserIds = computed(() => props.multiple
  ? (Array.isArray(props.modelValue) ? props.modelValue : [])
  : [props.modelValue])

const selectedIds = computed({
  get: () => props.multiple
    ? selectedUserIds.value.map(String)
    : (props.modelValue == null || props.modelValue === '' ? null : String(props.modelValue)),
  set: (values) => {
    if (props.multiple) {
      emit('update:modelValue', (Array.isArray(values) ? values : []).map(Number))
      return
    }
    emit('update:modelValue', values == null || values === '' ? null : Number(values))
  },
})

const selectedLabelKey = computed(() => selectedUserIds.value
  .filter(id => id != null && id !== '')
  .map(id => {
    const user = knownUsers.get(String(id))
    return user ? userLabel(user) : '人员信息待同步'
  })
  .join('|'))

const options = computed(() => {
  const selected = selectedUserIds.value
    .filter(id => id != null && id !== '')
    .map(id => knownUsers.get(String(id))
      || { id, realName: '人员信息待同步', username: '' })
  const merged = new Map()
  for (const user of [...remoteUsers.value, ...selected]) {
    merged.set(String(user.id), user)
  }
  return [...merged.values()]
})

watch(() => props.modelValue, (value) => {
  const ids = props.multiple ? (Array.isArray(value) ? value : []) : [value]
  const missing = ids.filter(id => id != null && id !== '' && !knownUsers.has(String(id))).map(String)
  if (missing.length) loadUsers('', missing)
}, { immediate: true, deep: true })

function remoteSearch(query) {
  searchText.value = String(query || '')
  window.clearTimeout(searchTimer)
  searchTimer = window.setTimeout(() => loadUsers(searchText.value), 220)
}

async function loadUsers(keyword = '', ids = []) {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const page = await sysUserOptions(
      { pageNum: 1, pageSize: 20, keyword: String(keyword || '').trim(), ids },
      { silent: true },
    )
    if (seq !== requestSeq) return
    remoteUsers.value = Array.isArray(page?.list) ? page.list : []
    rememberUsers(remoteUsers.value)
  } catch (error) {
    if (seq !== requestSeq) return
    remoteUsers.value = []
    errorMessage.value = error.message || '请稍后重试'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function onVisibleChange(open) {
  if (open && !remoteUsers.value.length && !loading.value) loadUsers(searchText.value)
}
</script>

<style scoped>
.archive-user-picker__option { display: grid; gap: 3px; padding: 3px 0; }
.archive-user-picker__option strong { font-size: 12px; }
.archive-user-picker__option small { color: var(--app-muted, #738488); font-size: 10px; }
.archive-user-picker__hint { margin-top: 7px; color: var(--app-muted, #738488); font-size: 10px; line-height: 1.7; }
.archive-user-picker__error { margin-top: 6px; color: var(--el-color-danger); font-size: 11px; }
</style>
