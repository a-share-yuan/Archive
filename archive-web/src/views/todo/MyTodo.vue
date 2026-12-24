<template>
  <div class="archive-page todo-page">
    <div class="archive-page-head">
      <div>
        <h1 class="archive-page-title">我的待办</h1>
        <p class="archive-page-subtitle">按业务阶段集中处理提交、归档、审批、归还与鉴定事项。</p>
      </div>
      <el-button :loading="loading" @click="load"><el-icon><Refresh /></el-icon>刷新</el-button>
    </div>

    <section class="archive-panel notice-panel">
      <div class="archive-panel__head">
        <div class="archive-panel__title"><el-icon><Message /></el-icon>站内信</div>
        <div class="notice-panel__actions">
          <span>未读 {{ unreadNoticeCount }} 条</span>
          <el-button link type="primary" :disabled="!unreadNoticeCount || noticeBusy" @click="readAllNotices">全部已读</el-button>
        </div>
      </div>
      <div class="archive-panel__body" v-loading="noticeBusy">
        <el-empty v-if="!loading && !notices.length" description="暂无站内信" :image-size="64" />
        <div v-else class="notice-list">
          <article v-for="notice in notices" :key="notice.id" class="notice-row" :class="{ unread: !notice.read, overdue: notice.noticeType === 'BORROW_OVERDUE' }">
            <div class="notice-row__main">
              <div class="notice-row__title">
                <strong>{{ notice.title }}</strong>
                <el-tag :type="notice.noticeType === 'BORROW_OVERDUE' ? 'danger' : 'warning'" size="small">{{ notice.noticeType === 'BORROW_OVERDUE' ? '逾期' : '临期' }}</el-tag>
                <span v-if="!notice.read" class="notice-row__dot" aria-label="未读" />
              </div>
              <small>{{ notice.content }}</small>
            </div>
            <time>{{ formatDateTime(notice.time) }}</time>
            <div class="notice-row__actions">
              <el-button v-if="!notice.read" link size="small" @click="markNoticeRead(notice)">标为已读</el-button>
              <el-button type="primary" plain size="small" @click="openNotice(notice)">查看</el-button>
            </div>
          </article>
        </div>
      </div>
    </section>

    <div class="todo-summary">
      <button v-for="category in categories" :key="category.key" type="button" class="todo-summary__item" :class="{ active: activeKey === category.key }" @click="activeKey = category.key">
        <span>{{ category.label }}</span>
        <strong>{{ category.count }}</strong>
        <small>{{ category.hint }}</small>
      </button>
    </div>

    <section class="archive-panel todo-panel">
      <div class="archive-panel__head">
        <div class="archive-panel__title"><el-icon><Operation /></el-icon>{{ activeCategory?.label || '待办事项' }}</div>
        <span class="todo-panel__hint">共 {{ activeCategory?.count || 0 }} 项，展示前 {{ activeItems.length }} 项</span>
      </div>
      <div class="archive-panel__body">
        <el-empty v-if="!loading && !activeItems.length" description="当前阶段暂无待办" :image-size="72" />
        <div v-else v-loading="loading" class="todo-table">
          <article v-for="todo in activeItems" :key="`${activeKey}-${todo.id}`" class="todo-row" :class="{ overdue: todo.overdue }">
            <div class="todo-row__main">
              <div class="todo-row__title">
                <strong>{{ todo.title }}</strong>
                <el-tag v-if="todo.overdue" type="danger" size="small">逾期</el-tag>
                <el-tag v-else-if="todo.dueSoon" type="warning" size="small">临期</el-tag>
              </div>
              <small>{{ todo.subtitle }}</small>
            </div>
            <time>{{ formatDateTime(todo.time) }}</time>
            <el-button type="primary" plain size="small" @click="open(todo)">前往处理</el-button>
          </article>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Message, Operation, Refresh } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { noticeApi, todoApi } from '@/api/archive'
import { formatDateTime } from '@/utils/format'

const router = useRouter()
const loading = ref(false)
const noticeBusy = ref(false)
const categories = ref([])
const notices = ref([])
const unreadNoticeCount = ref(0)
const activeKey = ref('')

const activeCategory = computed(() => categories.value.find(item => item.key === activeKey.value) || categories.value[0] || null)
const activeItems = computed(() => activeCategory.value?.items || [])

async function load() {
  loading.value = true
  try {
    const [data, noticeData] = await Promise.all([todoApi.overview(10), noticeApi.list(10)])
    categories.value = data.categories || []
    notices.value = noticeData.items || []
    unreadNoticeCount.value = Number(noticeData.unreadCount || 0)
    if (!categories.value.some(item => item.key === activeKey.value)) {
      activeKey.value = categories.value.find(item => item.count > 0)?.key || categories.value[0]?.key || ''
    }
    noticesChanged()
  } finally {
    loading.value = false
  }
}

function open(todo) {
  if (todo.route) router.push(todo.route)
}

function noticesChanged() {
  window.dispatchEvent(new Event('archive-notices-changed'))
}

async function markNoticeRead(notice) {
  if (notice.read || noticeBusy.value) return
  noticeBusy.value = true
  try {
    await noticeApi.markRead(notice.id)
    notice.read = true
    notice.readAt = new Date().toISOString()
    unreadNoticeCount.value = Math.max(0, unreadNoticeCount.value - 1)
    noticesChanged()
  } catch (e) {
    ElMessage.error(e?.message || '标记已读失败')
  } finally {
    noticeBusy.value = false
  }
}

async function readAllNotices() {
  if (!unreadNoticeCount.value || noticeBusy.value) return
  noticeBusy.value = true
  try {
    await noticeApi.markAllRead()
    notices.value.forEach((notice) => { notice.read = true })
    unreadNoticeCount.value = 0
    noticesChanged()
    ElMessage.success('全部站内信已标为已读')
  } catch (e) {
    ElMessage.error(e?.message || '全部已读失败')
  } finally {
    noticeBusy.value = false
  }
}

async function openNotice(notice) {
  if (!notice.read) await markNoticeRead(notice)
  if (notice.route) router.push(notice.route)
}

onMounted(load)
</script>

<style scoped>
.notice-panel { margin-bottom: 14px; }
.notice-panel__actions { display: flex; align-items: center; gap: 14px; color: var(--archive-muted, #849699); font-size: 12px; }
.notice-list { display: grid; }
.notice-row { display: grid; grid-template-columns: minmax(0, 1fr) 170px auto; gap: 16px; align-items: center; padding: 14px 10px; border-bottom: 1px solid var(--app-border, #edf1f4); border-left: 3px solid transparent; }
.notice-row:last-child { border-bottom: 0; }
.notice-row.unread { background: rgba(15,107,102,.045); }
.notice-row.overdue { border-left-color: #f56c6c; }
.notice-row__main { display: grid; gap: 6px; min-width: 0; }
.notice-row__title { display: flex; align-items: center; gap: 8px; }
.notice-row__title strong { color: var(--archive-ink, #17343b); font-size: 14px; }
.notice-row.overdue .notice-row__title strong { color: #c45656; }
.notice-row__main small { overflow: hidden; color: var(--app-text-secondary, #606266); font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.notice-row time { color: var(--archive-muted, #849699); font-size: 12px; }
.notice-row__actions { display: flex; align-items: center; gap: 8px; }
.notice-row__dot { width: 7px; height: 7px; border-radius: 50%; background: #f56c6c; }
.todo-summary { display: grid; grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 10px; margin-bottom: 14px; }
.todo-summary__item { display: grid; gap: 6px; padding: 14px; border: 1px solid var(--app-border, #e4e7ed); border-radius: 12px; background: var(--app-panel-bg, #fff); color: inherit; text-align: left; cursor: pointer; transition: border-color .2s, transform .2s; }
.todo-summary__item:hover { transform: translateY(-2px); border-color: rgba(15,107,102,.35); }
.todo-summary__item.active { border-color: var(--archive-teal, #0f6b66); box-shadow: 0 0 0 1px rgba(15,107,102,.12); }
.todo-summary__item span { color: var(--app-text-secondary, #606266); font-size: 12px; }
.todo-summary__item strong { color: var(--archive-teal, #0f6b66); font-size: 26px; line-height: 1; }
.todo-summary__item small { min-height: 32px; color: var(--archive-muted, #849699); font-size: 11px; line-height: 1.45; }
.todo-panel__hint { color: var(--archive-muted, #849699); font-size: 12px; }
.todo-table { display: grid; }
.todo-row { display: grid; grid-template-columns: minmax(0, 1fr) 170px auto; gap: 16px; align-items: center; padding: 14px 4px; border-bottom: 1px solid var(--app-border, #edf1f4); }
.todo-row:last-child { border-bottom: 0; }
.todo-row.overdue { border-left: 3px solid #f56c6c; padding-left: 10px; background: rgba(245,108,108,.04); }
.todo-row__main { display: grid; gap: 5px; min-width: 0; }
.todo-row__title { display: flex; align-items: center; gap: 8px; }
.todo-row__main strong { color: var(--archive-ink, #17343b); font-size: 14px; }
.todo-row.overdue .todo-row__main strong { color: #c45656; }
.todo-row__main small { overflow: hidden; color: var(--archive-muted, #849699); font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.todo-row time { color: var(--archive-muted, #849699); font-size: 12px; }
@media (max-width: 900px) { .todo-summary { grid-template-columns: repeat(3, minmax(0, 1fr)); } .todo-row, .notice-row { grid-template-columns: minmax(0, 1fr) auto; } .todo-row time, .notice-row time { display: none; } }
@media (max-width: 560px) { .todo-summary { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
</style>
