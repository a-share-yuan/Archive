<template>
  <div class="archive-page dashboard-page">
    <div class="archive-page-head">
      <div>
        <h1 class="archive-page-title">档案工作台</h1>
        <p class="archive-page-subtitle">从凭证穿透到电子凭证治理，统一掌握纸电双轨下每一卷、每一盒与全生命周期流转。</p>
      </div>
      <div v-if="canViewArchives" class="archive-page-actions">
        <el-button :loading="loading" @click="loadAll"><el-icon><Refresh /></el-icon>刷新</el-button>
        <el-button type="primary" @click="router.push('/voucher/trace')"><el-icon><Search /></el-icon>凭证穿透</el-button>
      </div>
    </div>

    <el-result v-if="!canViewArchives" icon="info" title="当前账号无档案业务查看权限" sub-title="安全审计员可从左侧进入操作审计，查看日志与完整性验证结果。" />

    <template v-if="canViewArchives">
    <div class="archive-metric-grid">
      <article class="archive-metric">
        <div class="archive-metric__label">待归档</div>
        <div class="archive-metric__value">{{ metrics.pending ?? '—' }}</div>
        <div class="archive-metric__hint">等待整理或执行归档</div>
      </article>
      <article class="archive-metric">
        <div class="archive-metric__label">归档中</div>
        <div class="archive-metric__value">{{ metrics.archiving ?? '—' }}</div>
        <div class="archive-metric__hint">审批与定稿进行中</div>
      </article>
      <article class="archive-metric">
        <div class="archive-metric__label">已归档</div>
        <div class="archive-metric__value">{{ metrics.archived ?? '—' }}</div>
        <div class="archive-metric__hint">已进入正式档案库</div>
      </article>
      <article class="archive-metric">
        <div class="archive-metric__label">库位占用率</div>
        <div class="archive-metric__value">{{ occupancyRate === null ? '—' : `${occupancyRate}%` }}</div>
        <div class="archive-metric__hint">{{ occupancyText }}</div>
      </article>
    </div>

    <div class="dashboard-main">
      <section class="archive-panel room-panel">
        <div class="archive-panel__head">
          <div class="archive-panel__title"><el-icon><Box /></el-icon>数字档案室</div>
          <div class="archive-toolbar">
            <el-select v-model="areaFilter" placeholder="全部库房" clearable size="small" style="width: 150px" @change="loadRoom">
              <el-option v-for="area in areas" :key="area" :label="area" :value="area" />
            </el-select>
            <el-button size="small" @click="router.push('/shelf')">管理库位</el-button>
          </div>
        </div>
        <div class="archive-panel__body">
          <ArchiveRoomScene
            :shelves="filteredShelves"
            :boxes="boxes"
            :selected-shelf-code="selectedShelf?.shelfCode || ''"
            :selected-box-no="selectedBox?.boxNo || ''"
            :focus-code="focusCode"
            @select-rack="openRack"
            @select-box="openBox"
            @select-empty="openEmptySlot"
          >
            <template #toolbar>
              <span class="archive-status archive-status--info">{{ shelves.length }} 个货架</span>
              <span class="archive-status archive-status--neutral">{{ boxes.length }} 个档案盒</span>
            </template>
          </ArchiveRoomScene>
        </div>
      </section>

      <aside class="dashboard-side">
        <section class="archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Operation /></el-icon>生命周期待办</div>
            <el-button link type="primary" size="small" @click="router.push('/my-todo')">查看全部</el-button>
          </div>
          <div class="archive-panel__body">
            <StageRail :stages="stages" :active-index="0" :locked="true" @select="goLifecycle" />
            <div class="todo-list">
              <button v-for="todo in todos" :key="todo.key" type="button" class="todo-item" @click="router.push(todo.path)">
                <span class="todo-item__icon"><el-icon><component :is="todo.icon" /></el-icon></span>
                <span class="todo-item__body">
                  <strong>{{ todo.label }}</strong>
                  <small>{{ todo.hint }}</small>
                </span>
                <span class="todo-item__count">{{ todo.count ?? '—' }}</span>
              </button>
            </div>
          </div>
        </section>

        <section class="archive-panel quick-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Grid /></el-icon>快捷办理</div>
          </div>
          <div class="archive-panel__body quick-grid">
            <button type="button" @click="router.push('/archive/filing')"><el-icon><FolderOpened /></el-icon><span>归档整理</span></button>
            <button type="button" @click="router.push('/archive/access')"><el-icon><Reading /></el-icon><span>借阅利用</span></button>
            <button type="button" @click="router.push('/rule')"><el-icon><SetUp /></el-icon><span>归档规则</span></button>
            <button type="button" @click="router.push('/shelf')"><el-icon><Location /></el-icon><span>按档案查位置</span></button>
          </div>
        </section>
      </aside>
    </div>

    <section class="archive-panel stats-panel">
      <div class="archive-panel__head">
        <div class="archive-panel__title"><el-icon><DataAnalysis /></el-icon>档案结构分析</div>
        <span class="stats-panel__hint">按当前租户实时聚合</span>
      </div>
      <div class="archive-panel__body stats-grid">
        <div class="stats-block">
          <h4>档案类型结构</h4>
          <div v-if="statsType.length" class="stats-bars">
            <div v-for="it in statsType" :key="it.key" class="stats-bar">
              <span class="stats-bar__label">{{ archiveTypeLabel(it.key) }}</span>
              <span class="stats-bar__track"><i :style="{ width: barPct(it.value) }" /></span>
              <span class="stats-bar__value">{{ it.value }}</span>
            </div>
          </div>
          <div v-else class="stats-empty">暂无归档数据</div>
        </div>
        <div class="stats-block">
          <h4>近 6 个月归档趋势</h4>
          <svg v-if="stats.monthly && stats.monthly.length" class="stats-trend" viewBox="0 0 320 120" preserveAspectRatio="none" role="img" aria-label="近六个月归档量趋势">
            <polyline :points="trendArea" fill="rgba(15,107,102,.10)" stroke="none" />
            <polyline :points="trendPoints" fill="none" stroke="#0f6b66" stroke-width="2.2" stroke-linejoin="round" stroke-linecap="round" />
            <circle v-for="(pt, i) in trendDots" :key="i" :cx="pt.x" :cy="pt.y" r="3" fill="#0f6b66" />
          </svg>
          <div v-if="stats.monthly && stats.monthly.length" class="stats-trend-labels">
            <span v-for="it in stats.monthly" :key="it.key">{{ it.key.slice(5) }}月</span>
          </div>
        </div>
        <div class="stats-block">
          <h4>到期处置压力</h4>
          <div class="stats-expiry">
            <button type="button" class="stats-expiry__item is-danger" @click="goExpiring(0)"><strong>{{ expiry.expired || 0 }}</strong><span>已到期</span></button>
            <button type="button" class="stats-expiry__item is-warn" @click="goExpiring(30)"><strong>{{ expiry.within30 || 0 }}</strong><span>30 天内</span></button>
            <div class="stats-expiry__item"><strong>{{ expiry.within90 || 0 }}</strong><span>31-90 天</span></div>
            <div class="stats-expiry__item is-muted"><strong>{{ expiry.beyond90 || 0 }}</strong><span>90 天以上</span></div>
          </div>
          <p class="stats-expiry__hint">点击卡片直达待处置案卷，可就地发起鉴定销毁，避免超期保管。</p>
        </div>
      </div>
    </section>

    <div class="dashboard-bottom">
      <section class="archive-panel">
        <div class="archive-panel__head">
          <div class="archive-panel__title"><el-icon><Files /></el-icon>最近档案</div>
          <el-button link type="primary" size="small" @click="router.push('/archive/library')">查看档案库</el-button>
        </div>
        <div class="archive-panel__body">
          <div v-if="recentArchives.length" class="recent-grid">
            <ArchiveVolume
              v-for="archive in recentArchives"
              :key="archive.id"
              :title="archive.title"
              :archive-no="archive.archiveNo"
              :archive-type="archiveTypeLabel(archive.archiveType)"
              :archive-year="archive.archiveYear"
              :status="archive.archiveStatus"
              :carrier-type="archive.carrierType"
              @click="openArchive(archive)"
            />
          </div>
          <div v-else class="archive-empty">
            <el-icon :size="38"><FolderOpened /></el-icon>
            <div class="archive-empty__title">暂无最近档案</div>
            <div class="archive-empty__desc">完成归档后，最近案卷会出现在这里。</div>
          </div>
        </div>
      </section>

      <section class="archive-panel">
        <div class="archive-panel__head">
          <div class="archive-panel__title"><el-icon><Bell /></el-icon>办理提醒</div>
        </div>
        <div class="archive-panel__body">
          <ul class="archive-timeline">
            <li v-for="notice in notices" :key="notice.key" class="archive-timeline__item" :class="`archive-timeline__item--${notice.tone}`">
              <span class="archive-timeline__dot" />
              <div>
                <div class="archive-timeline__title">{{ notice.title }}</div>
                <div class="archive-timeline__meta">{{ notice.desc }}</div>
              </div>
            </li>
          </ul>
        </div>
      </section>
    </div>

    </template>

    <WorkPanel v-model="detailVisible" :title="detailTitle" size="440px">
      <template v-if="detailKind === 'rack' && selectedShelf">
        <span class="archive-status" :class="selectedShelf.status === 'DISABLED' ? 'archive-status--neutral' : 'archive-status--success'">
          {{ selectedShelf.status === 'DISABLED' ? '停用' : '正常' }}
        </span>
        <dl class="archive-detail-list detail-list">
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">货架号</dt><dd class="archive-detail-list__value">{{ selectedShelf.shelfCode }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">库房 / 区域</dt><dd class="archive-detail-list__value">{{ selectedShelf.areaName || '未分区' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">排 / 列 / 层</dt><dd class="archive-detail-list__value">{{ selectedShelf.rowNo ?? '—' }} / {{ selectedShelf.colNo ?? '—' }} / {{ selectedShelf.layerNo ?? '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">容量</dt><dd class="archive-detail-list__value">{{ selectedShelf.capacity ?? '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">已占用</dt><dd class="archive-detail-list__value">{{ selectedShelf.usedCount ?? boxesFor(selectedShelf).length }}</dd></div>
        </dl>
        <el-button type="primary" style="margin-top: 18px" @click="router.push('/shelf')">进入库位管理</el-button>
      </template>

      <template v-else-if="detailKind === 'box' && selectedBox">
        <span class="archive-status" :class="selectedBox.status === 'SEALED' ? 'archive-status--warning' : 'archive-status--success'">
          {{ selectedBox.status === 'SEALED' ? '已封' : '在架' }}
        </span>
        <dl class="archive-detail-list detail-list">
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">盒号</dt><dd class="archive-detail-list__value">{{ selectedBox.boxNo }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">年度</dt><dd class="archive-detail-list__value">{{ selectedBox.archiveYear || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">类型</dt><dd class="archive-detail-list__value">{{ archiveTypeLabel(selectedBox.archiveType) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">库房</dt><dd class="archive-detail-list__value">{{ selectedBoxLocation?.areaName || '未登记' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">货架号</dt><dd class="archive-detail-list__value">{{ selectedBoxLocation?.shelfCode || '未分配' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">排</dt><dd class="archive-detail-list__value">{{ selectedBoxLocation?.rowNo ?? '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">列</dt><dd class="archive-detail-list__value">{{ selectedBoxLocation?.colNo ?? '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">层</dt><dd class="archive-detail-list__value">{{ selectedBoxLocation?.layerNo ?? '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">方案编号</dt><dd class="archive-detail-list__value">{{ selectedBox.schemeNo || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">备注</dt><dd class="archive-detail-list__value">{{ selectedBox.remark || '—' }}</dd></div>
        </dl>
        <el-button type="primary" style="margin-top: 18px" @click="router.push('/archive/library')">查看档案库</el-button>
      </template>

      <template v-else-if="detailKind === 'archive' && selectedArchive">
        <dl class="archive-detail-list detail-list">
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">档案号</dt><dd class="archive-detail-list__value">{{ selectedArchive.archiveNo || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">题名</dt><dd class="archive-detail-list__value">{{ selectedArchive.title || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">类型</dt><dd class="archive-detail-list__value">{{ archiveTypeLabel(selectedArchive.archiveType) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">年度</dt><dd class="archive-detail-list__value">{{ selectedArchive.archiveYear || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">状态</dt><dd class="archive-detail-list__value">{{ archiveStatusLabel(selectedArchive.archiveStatus) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">实物位置</dt><dd class="archive-detail-list__value">{{ archiveLocationText(selectedArchiveLocation) }}</dd></div>
        </dl>
        <el-button type="primary" style="margin-top: 18px" @click="router.push('/archive/library')">进入档案库</el-button>
      </template>

      <template v-else-if="detailKind === 'empty'">
        <div class="archive-empty">
          <el-icon :size="42"><Box /></el-icon>
          <div class="archive-empty__title">空库位</div>
          <div class="archive-empty__desc">该位置可放入档案盒。请进入库位管理完成新增或分配。</div>
          <el-button type="primary" @click="router.push('/shelf')">新增档案盒</el-button>
        </div>
      </template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Box, Operation, Grid, FolderOpened, Reading, SetUp, Location, Files, Bell, Refresh, Search } from '@element-plus/icons-vue'
import ArchiveRoomScene from '@/components/archive/ArchiveRoomScene.vue'
import ArchiveVolume from '@/components/archive/ArchiveVolume.vue'
import StageRail from '@/components/archive/StageRail.vue'
import WorkPanel from '@/components/common/WorkPanel.vue'
import { archiveApi, shelfApi, archiveStatsApi, todoApi } from '@/api/archive'
import { STAGES } from '@/api/lifecycle'
import { resolveArchiveLocation, archiveLocationText } from '@/utils/archiveLocation'
import { hasPerm } from '@/utils/perm'

const router = useRouter()
const canViewArchives = computed(() => hasPerm('compliance:archive:list'))
const loading = ref(false)
const stats = ref({ total: 0, byType: [], monthly: [], expiry: {} })
const statsType = computed(() => (stats.value.byType || []).slice(0, 8))
const statsTypeMax = computed(() => Math.max(1, ...statsType.value.map(i => i.value || 0)))
const expiry = computed(() => stats.value.expiry || {})
function barPct(v) {
  return Math.max(2, Math.round((v || 0) / statsTypeMax.value * 100)) + '%'
}
const trendPoints = computed(() => {
  const arr = stats.value.monthly || []
  if (!arr.length) return ''
  const max = Math.max(1, ...arr.map(i => i.value || 0))
  return arr.map((it, i) => {
    const x = arr.length === 1 ? 160 : (i / (arr.length - 1)) * 296 + 12
    const y = 100 - ((it.value || 0) / max) * 78
    return `${x.toFixed(1)},${y.toFixed(1)}`
  }).join(' ')
})
const trendDots = computed(() => {
  const arr = stats.value.monthly || []
  if (!arr.length) return []
  const max = Math.max(1, ...arr.map(i => i.value || 0))
  return arr.map((it, i) => ({
    x: arr.length === 1 ? 160 : (i / (arr.length - 1)) * 296 + 12,
    y: 100 - ((it.value || 0) / max) * 78,
  }))
})
const trendArea = computed(() => {
  const pts = trendDots.value
  if (!pts.length) return ''
  const first = pts[0]
  const last = pts[pts.length - 1]
  return `${first.x},104 ${pts.map(p => `${p.x},${p.y}`).join(' ')} ${last.x},104`
})

const shelves = ref([])
const boxes = ref([])
const recentArchives = ref([])
const areaFilter = ref('')
const metrics = ref({ pending: null, archiving: null, archived: null })
const todoCategories = ref([])
const detailVisible = ref(false)
const detailKind = ref('')
const selectedShelf = ref(null)
const selectedBox = ref(null)
const selectedArchive = ref(null)
const focusCode = ref('')

const stages = STAGES
const areas = computed(() => [...new Set(shelves.value.map((shelf) => shelf.areaName).filter(Boolean))])
const filteredShelves = computed(() => areaFilter.value ? shelves.value.filter((shelf) => shelf.areaName === areaFilter.value) : shelves.value)
const totalCapacity = computed(() => shelves.value.reduce((sum, shelf) => sum + Number(shelf.capacity || 0), 0))
const totalUsed = computed(() => shelves.value.reduce((sum, shelf) => sum + Number(shelf.usedCount || 0), 0))
const occupancyRate = computed(() => totalCapacity.value ? Math.min(100, Math.round(totalUsed.value / totalCapacity.value * 100)) : null)
const occupancyText = computed(() => totalCapacity.value ? `已用 ${totalUsed.value} / 总容量 ${totalCapacity.value}` : '尚未配置库位容量')
const selectedBoxLocation = computed(() => resolveArchiveLocation(selectedBox.value, boxes.value, shelves.value))
const selectedArchiveLocation = computed(() => resolveArchiveLocation(selectedArchive.value, boxes.value, shelves.value))

const todoIcons = { SUBMIT: 'FolderAdd', RECEIVE: 'FolderChecked', ARCHIVE: 'FolderOpened', APPROVAL: 'Operation', RETURN: 'Reading', APPRAISAL: 'Delete' }
const todos = computed(() => todoCategories.value.map(item => ({
  key: item.key,
  label: item.label,
  hint: item.hint,
  count: item.count,
  icon: todoIcons[item.key] || 'Operation',
  path: '/my-todo',
})))

const notices = computed(() => [
  { key: 'archive', title: metrics.value.pending ? `有 ${metrics.value.pending} 卷待归档` : '归档队列已加载', desc: '建议先核对卷内件与纸质编页，再执行归档。', tone: metrics.value.pending ? 'warning' : 'info' },
  { key: 'shelf', title: occupancyRate.value === null ? '库位容量尚未配置' : `库位占用率 ${occupancyRate.value}%`, desc: occupancyRate.value === null ? '新增货架后即可在数字档案室中查看占用情况。' : occupancyText.value, tone: occupancyRate.value !== null && occupancyRate.value >= 85 ? 'warning' : 'info' },
  { key: 'integrity', title: '完整性校验留痕', desc: '已归档案卷可随时校验，异常结果会单独标记。', tone: 'info' },
])

const detailTitle = computed(() => {
  if (detailKind.value === 'rack') return `货架 ${selectedShelf.value?.shelfCode || ''}`
  if (detailKind.value === 'box') return `档案盒 ${selectedBox.value?.boxNo || ''}`
  if (detailKind.value === 'archive') return '案卷详情'
  return '空库位'
})

function archiveTypeLabel(type) {
  return ({ BILL: '单据档案', VOUCHER: '凭证档案', EXPENSE: '报销凭证', PAYMENT: '付款凭证', CONTRACT: '合同', INVOICE: '发票', REPORT: '报表', LEDGER: '会计账簿', OTHER: '其他' })[type] || type || '—'
}

function goExpiring(days) {
  // 直达档案库的到期处置视图；days=0 表示只看已过期
  router.push({ path: '/archive/library', query: { expiring: days } })
}

function archiveStatusLabel(status) {
  return ({ ARCHIVED: '已归档', ARCHIVING: '归档中', DISPOSED: '已销毁', PENDING: '待归档' })[status] || status || '—'
}

function boxesFor(shelf) {
  return boxes.value.filter((box) => String(box.shelfCode || '') === String(shelf.shelfCode || '') || String(box.shelfId || '') === String(shelf.id || ''))
}

async function safeLoad(key, loader) {
  try {
    return await loader()
  } catch {
    return null
  }
}

async function loadAll() {
  if (!canViewArchives.value) {
    metrics.value = { pending: null, archiving: null, archived: null }
    shelves.value = []
    boxes.value = []
    recentArchives.value = []
    todoCategories.value = []
    stats.value = { total: 0, byType: [], monthly: [], expiry: {} }
    return
  }
  loading.value = true
  try {
    const [pending, archiving, archived, recent, shelfList, boxList, todo, statsResp] = await Promise.all([
      safeLoad('pending', () => archiveApi.page({ pageNum: 1, pageSize: 1, archiveStatus: 'PENDING' })),
      safeLoad('archiving', () => archiveApi.page({ pageNum: 1, pageSize: 1, archiveStatus: 'ARCHIVING' })),
      safeLoad('archived', () => archiveApi.page({ pageNum: 1, pageSize: 1, archiveStatus: 'ARCHIVED' })),
      safeLoad('recent', () => archiveApi.page({ pageNum: 1, pageSize: 5 })),
      safeLoad('shelves', () => shelfApi.list()),
      safeLoad('boxes', () => shelfApi.boxes()),
      safeLoad('todo', () => todoApi.overview(5)),
      safeLoad('stats', () => archiveStatsApi.overview(6)),
    ])
    if (statsResp) stats.value = statsResp
    metrics.value = {
      pending: pending?.total ?? null,
      archiving: archiving?.total ?? null,
      archived: archived?.total ?? null,
    }
    shelves.value = shelfList || []
    boxes.value = boxList || []
    recentArchives.value = recent?.list || []
    todoCategories.value = todo?.categories || []
  } finally {
    loading.value = false
  }
}

async function loadRoom() {
  if (!canViewArchives.value) return
  loading.value = true
  try {
    shelves.value = await shelfApi.list(areaFilter.value || undefined) || []
  } catch {
    ElMessage.error('库位加载失败')
  } finally {
    loading.value = false
  }
}

function openRack(rack) {
  if (rack.placeholder) {
    focusCode.value = ''
    return
  }
  selectedShelf.value = shelves.value.find((shelf) => String(shelf.id) === String(rack.id)) || rack
  selectedBox.value = null
  selectedArchive.value = null
  detailKind.value = 'rack'
  detailVisible.value = true
}

function openBox({ box, rack }) {
  selectedBox.value = box
  selectedShelf.value = shelves.value.find((shelf) => String(shelf.id) === String(rack.id)) || rack
  selectedArchive.value = null
  detailKind.value = 'box'
  detailVisible.value = true
}

function openEmptySlot() {
  selectedShelf.value = null
  selectedBox.value = null
  selectedArchive.value = null
  detailKind.value = 'empty'
  detailVisible.value = true
}

function openArchive(archive) {
  selectedArchive.value = archive
  selectedShelf.value = null
  selectedBox.value = null
  detailKind.value = 'archive'
  detailVisible.value = true
}

function goLifecycle() {
  router.push('/lifecycle')
}

onMounted(loadAll)
</script>

<style scoped>
.dashboard-main {
  display: grid;
  grid-template-columns: minmax(0, 1.75fr) minmax(330px, .8fr);
  gap: 14px;
  margin-top: 14px;
}

.dashboard-side {
  display: grid;
  align-content: start;
  gap: 14px;
}

.room-panel .archive-room {
  border: 0;
  border-radius: 12px;
}

.todo-list {
  display: grid;
  gap: 8px;
  margin-top: 14px;
}

.todo-item {
  display: grid;
  grid-template-columns: 38px minmax(0, 1fr) auto;
  gap: 10px;
  align-items: center;
  width: 100%;
  padding: 10px;
  border: 1px solid rgba(23, 52, 59, .08);
  border-radius: 10px;
  background: rgba(255, 255, 255, .56);
  color: inherit;
  text-align: left;
  cursor: pointer;
  transition: transform .2s ease, border-color .2s ease, background .2s ease;
}

.todo-item:hover {
  transform: translateX(3px);
  border-color: rgba(15, 107, 102, .25);
  background: rgba(237, 245, 241, .9);
}

.todo-item__icon {
  display: grid;
  place-items: center;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  color: var(--archive-teal);
  background: rgba(15, 107, 102, .09);
  font-size: 18px;
}

.todo-item__body { display: grid; gap: 3px; }
.todo-item__body strong { color: var(--archive-ink); font-size: 13px; }
.todo-item__body small { color: var(--archive-muted); font-size: 11px; }
.todo-item__count { color: var(--archive-teal); font-size: 20px; font-weight: 700; font-variant-numeric: tabular-nums; }

.quick-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.quick-grid button {
  display: grid;
  place-items: center;
  gap: 8px;
  min-height: 74px;
  border: 1px solid rgba(23, 52, 59, .08);
  border-radius: 10px;
  background: rgba(255, 255, 255, .56);
  color: var(--archive-ink);
  cursor: pointer;
  transition: transform .2s ease, border-color .2s ease;
}

.quick-grid button:hover { transform: translateY(-2px); border-color: rgba(15, 107, 102, .28); }
.quick-grid .el-icon { color: var(--archive-teal); font-size: 22px; }
.quick-grid span { font-size: 12px; }

.dashboard-bottom {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(330px, .65fr);
  gap: 14px;
  margin-top: 14px;
}

.recent-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 28px;
  justify-content: center;
  padding: 10px 0 16px;
}

.detail-list { margin-top: 18px; }

html.dark .todo-item,
html.dark .quick-grid button { background: rgba(255, 255, 255, .025); }

@media (max-width: 1180px) {
  .dashboard-main,
  .dashboard-bottom { grid-template-columns: 1fr; }
}

@media (max-width: 767px) {
  .dashboard-main { gap: 10px; }
  .dashboard-side { gap: 10px; }
  .recent-grid { gap: 22px; }
}

/* ── 档案结构分析 ── */
.stats-panel { margin-top: 16px; }
.stats-panel__hint { color: var(--archive-muted, #738488); font-size: 11.5px; }
.stats-grid { display: grid; grid-template-columns: 1.15fr 1fr .85fr; gap: 22px; align-items: start; }
.stats-block h4 { margin: 0 0 12px; font-size: 12.5px; font-weight: 600; color: #47605f; letter-spacing: .04em; }
.stats-bars { display: flex; flex-direction: column; gap: 9px; }
.stats-bar { display: grid; grid-template-columns: 74px 1fr 42px; align-items: center; gap: 9px; }
.stats-bar__label { font-size: 12px; color: #5d7276; }
.stats-bar__track { height: 9px; border-radius: 5px; background: #edf2f0; overflow: hidden; }
.stats-bar__track i { display: block; height: 100%; border-radius: 5px; background: linear-gradient(90deg, #0f6b66, #4fa58c); }
.stats-bar__value { font-size: 12px; text-align: right; color: #17343b; font-variant-numeric: tabular-nums; }
.stats-trend { width: 100%; height: 120px; display: block; }
.stats-trend-labels { display: flex; justify-content: space-between; margin-top: 4px; color: #849699; font-size: 10.5px; }
.stats-expiry { display: grid; grid-template-columns: repeat(2, 1fr); gap: 9px; }
.stats-expiry__item { border-radius: 9px; padding: 10px 12px; background: #f3f7f5; border: 1px solid #e4ece9; }
.stats-expiry__item strong { display: block; font-size: 20px; line-height: 1.15; color: #17343b; font-variant-numeric: tabular-nums; }
.stats-expiry__item span { font-size: 11px; color: #5c6f74; }
.stats-expiry__item.is-danger { background: #fbebea; border-color: #f3d6d3; }
.stats-expiry__item.is-danger strong { color: #a33636; }
.stats-expiry__item.is-warn { background: #fdf4e6; border-color: #f3e2c6; }
.stats-expiry__item.is-warn strong { color: #a56a12; }
.stats-expiry__item.is-muted strong { color: #6b7c80; }
.stats-expiry__hint { margin: 10px 0 0; font-size: 11.5px; color: #6b7f83; line-height: 1.6; }
.stats-empty { color: #96a5a7; font-size: 12px; padding: 18px 0; }

.stats-expiry__item { text-align: left; font: inherit; cursor: pointer; transition: transform .15s ease, box-shadow .15s ease; }
.stats-expiry__item:hover { transform: translateY(-1px); box-shadow: 0 6px 16px rgba(29,55,58,.10); }
.stats-expiry__item:focus-visible { outline: 2px solid #0f6b66; outline-offset: 2px; }
</style>
