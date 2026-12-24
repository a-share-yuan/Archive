<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="m-page">
    <div class="m-page-head">
      <div>
        <h1>待办</h1>
        <p>按阶段汇总待处理事项，审批与调阅可直接在手机上办理。</p>
      </div>
      <el-button size="small" icon="Refresh" :loading="loading" @click="load">刷新</el-button>
    </div>

    <div v-if="!canRead" class="m-notice">当前账号没有待办查看权限，可在「审批」「调阅」页查看授权范围内的事项。</div>

    <template v-else>
      <div class="m-metric-grid">
        <div class="m-metric"><span>待办合计</span><strong>{{ total }}</strong></div>
        <div class="m-metric"><span>未读站内信</span><strong>{{ unread }}</strong></div>
      </div>

      <div v-if="loading && !categories.length" class="m-empty">正在读取待办…</div>
      <div v-else-if="!orderedCategories.length" class="m-empty">当前没有待办事项</div>

      <section v-for="category in orderedCategories" :key="category.key" class="m-card">
        <div class="m-card__head">
          <div class="m-card__title"><el-icon><component :is="categoryIcon(category.key)" /></el-icon>{{ category.label }}</div>
          <el-tag size="small" :type="category.key === 'APPROVAL' ? 'warning' : 'info'" effect="plain">{{ category.count }} 项</el-tag>
        </div>
        <p class="m-muted">{{ category.hint }}</p>
        <div v-if="category.items?.length" class="m-list" style="margin-top: 10px">
          <button v-for="item in category.items" :key="`${category.key}-${item.id}`" type="button"
                  class="m-row m-row--button" @click="openTodo(category, item)">
            <span class="m-row__top">
              <strong>{{ item.title }}</strong>
              <el-tag v-if="item.overdue" size="small" type="danger">逾期</el-tag>
              <el-tag v-else-if="item.dueSoon" size="small" type="warning">临期</el-tag>
            </span>
            <span class="m-row__meta">
              <span>{{ item.subtitle }}</span>
              <span v-if="item.time">{{ formatDateTime(item.time) }}</span>
            </span>
          </button>
        </div>
        <div v-else class="m-empty" style="margin-top: 10px">当前阶段暂无事项</div>
      </section>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Bell, Box, Checked, CircleCheck, FolderOpened, Tickets, Upload } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { todoApi } from '@/api/archive'
import { hasPerm } from '@/utils/perm'
import { formatDateTime } from '@/utils/format'

const router = useRouter()
const canRead = hasPerm('compliance:archive:list')
const loading = ref(false)
const categories = ref([])
const total = ref(0)
const unread = ref(0)

const CATEGORY_ORDER = ['APPROVAL', 'RETURN', 'ARCHIVE', 'RECEIVE', 'SUBMIT', 'APPRAISAL']
const orderedCategories = computed(() => categories.value
  .filter((category) => Number(category.count || 0) > 0)
  .slice()
  .sort((a, b) => CATEGORY_ORDER.indexOf(a.key) - CATEGORY_ORDER.indexOf(b.key)))

async function load() {
  if (!canRead) return
  loading.value = true
  try {
    const data = await todoApi.overview(20)
    categories.value = data.categories || []
    total.value = Number(data.total || 0)
    unread.value = Number(data.unreadNoticeCount || 0)
  } catch (e) {
    ElMessage.error(e?.message || '待办读取失败')
  } finally {
    loading.value = false
  }
}

function openTodo(category, item) {
  const accessId = /accessId=(\d+)/.exec(item.route || '')?.[1]
  if (category.key === 'APPROVAL' && accessId) {
    router.push({ path: '/m/approval', query: { id: accessId } })
    return
  }
  if (category.key === 'RETURN' && accessId) {
    router.push({ path: '/m/access', query: { id: accessId } })
    return
  }
  ElMessage.info('该事项需在桌面端处理')
}

function categoryIcon(key) {
  return ({
    APPROVAL: Checked,
    RETURN: Upload,
    ARCHIVE: FolderOpened,
    RECEIVE: Box,
    SUBMIT: Tickets,
    APPRAISAL: CircleCheck,
  })[key] || Bell
}

onMounted(load)
</script>
