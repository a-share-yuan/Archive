<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="inventory-page">
    <header class="inventory-head">
      <div>
        <span class="inventory-eyebrow">档案盘点</span>
        <h1>账实核对，差异留痕</h1>
        <p>按库位或档案盒创建盘点任务，扫码或手输档案号逐卷核对，自动输出在架、错架、缺失、多出四类清单。</p>
      </div>
      <div class="inventory-head__actions">
        <el-button :loading="loading" @click="loadTasks"><el-icon><Refresh /></el-icon>刷新</el-button>
        <el-button type="primary" :disabled="!canCreate" @click="openCreate"><el-icon><Plus /></el-icon>新建盘点</el-button>
      </div>
    </header>

    <section class="inventory-tasks">
      <el-table :data="tasks" v-loading="loading" size="small" empty-text="暂无盘点任务">
        <el-table-column prop="taskNo" label="任务号" min-width="170" />
        <el-table-column label="范围" min-width="150"><template #default="{ row }">{{ row.scopeType === 'SHELF' ? '按库位' : '按盒' }} · {{ row.scopeName }}</template></el-table-column>
        <el-table-column label="状态" width="100" align="center"><template #default="{ row }"><el-tag :type="statusTag(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag></template></el-table-column>
        <el-table-column label="应盘/已盘" width="110" align="center"><template #default="{ row }">{{ row.expectedCount ?? 0 }} / {{ row.scannedCount ?? 0 }}</template></el-table-column>
        <el-table-column label="在架" width="70" align="center"><template #default="{ row }">{{ row.presentCount ?? 0 }}</template></el-table-column>
        <el-table-column label="错架" width="70" align="center"><template #default="{ row }"><span :class="{ 'is-warn': row.misplacedCount }">{{ row.misplacedCount ?? 0 }}</span></template></el-table-column>
        <el-table-column label="缺失" width="70" align="center"><template #default="{ row }"><span :class="{ 'is-danger': row.missingCount }">{{ row.missingCount ?? 0 }}</span></template></el-table-column>
        <el-table-column label="多出" width="70" align="center"><template #default="{ row }"><span :class="{ 'is-warn': row.extraCount }">{{ row.extraCount ?? 0 }}</span></template></el-table-column>
        <el-table-column prop="startedByName" label="发起人" width="100" align="center" />
        <el-table-column label="开始时间" width="165" align="center"><template #default="{ row }">{{ formatTime(row.startedAt) }}</template></el-table-column>
        <el-table-column label="操作" width="220" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'RUNNING'" link type="primary" size="small" :disabled="!canCreate" @click="openScan(row)">继续盘点</el-button>
            <el-button v-else link type="primary" size="small" @click="openResult(row)">查看结果</el-button>
            <el-button link type="primary" size="small" @click="exportTask(row)">导出</el-button>
            <el-button v-if="row.status === 'RUNNING'" link type="danger" size="small" :disabled="!canCreate" @click="cancelTask(row)">取消</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <el-dialog v-model="createVisible" title="新建盘点任务" width="min(560px, 92vw)" append-to-body destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="盘点范围">
          <el-radio-group v-model="createForm.scopeType" @change="onScopeTypeChange">
            <el-radio value="SHELF">按库位</el-radio>
            <el-radio value="BOX">按档案盒</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="createForm.scopeType === 'SHELF' ? '选择库位' : '选择档案盒'">
          <el-select v-model="createForm.scopeId" filterable style="width:100%" :placeholder="createForm.scopeType === 'SHELF' ? '请选择库位' : '请选择档案盒'">
            <template v-if="createForm.scopeType === 'SHELF'">
              <el-option v-for="shelf in shelves" :key="shelf.id" :label="`${shelf.shelfCode} · ${shelf.areaName || '未分区'}`" :value="shelf.id" />
            </template>
            <template v-else>
              <el-option v-for="box in boxes" :key="box.id" :label="`${box.boxNo} · ${box.shelfCode || '未分配库位'} · ${box.volumeCount ?? 0} 卷`" :value="box.id" />
            </template>
          </el-select>
        </el-form-item>
        <el-form-item label="预计卷数">
          <strong class="inventory-estimate">{{ estimateCount }} 卷</strong>
          <small class="inventory-hint">按当前盒位快照计算，创建后不会随后续变动调整。</small>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="createForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" :disabled="!createForm.scopeId" @click="doCreate">创建任务</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="scanVisible" :title="`盘点执行 · ${currentTask?.taskNo || ''}`" width="min(760px, 94vw)" append-to-body destroy-on-close @opened="focusScanInput">
      <div class="inventory-scan">
        <div class="inventory-scan__input">
          <el-input ref="scanInputRef" v-model="scanCode" size="large" clearable
                    placeholder="扫描二维码或输入档案号，回车提交"
                    @keyup.enter="doScan" />
          <el-button type="primary" size="large" :loading="scanning" @click="doScan">盘点</el-button>
        </div>
        <div class="inventory-scan__stats">
          <article><span>已盘 / 应盘</span><strong>{{ currentTask?.scannedCount ?? 0 }} / {{ currentTask?.expectedCount ?? 0 }}</strong></article>
          <article><span>在架</span><strong>{{ currentTask?.presentCount ?? 0 }}</strong></article>
          <article><span>错架</span><strong class="is-warn">{{ currentTask?.misplacedCount ?? 0 }}</strong></article>
          <article><span>缺失</span><strong class="is-danger">{{ currentTask?.missingCount ?? 0 }}</strong></article>
          <article><span>多出</span><strong class="is-warn">{{ currentTask?.extraCount ?? 0 }}</strong></article>
        </div>
        <div class="inventory-scan__recent">
          <h3>最近扫描</h3>
          <div v-for="(row, index) in recentScans" :key="`${row.at}-${index}`" class="inventory-scan__row">
            <el-tag :type="resultTag(row.result)" size="small">{{ resultLabel(row.result) }}</el-tag>
            <span>{{ row.archiveNo || '—' }}</span>
            <small>{{ row.message }}</small>
          </div>
          <el-empty v-if="!recentScans.length" description="尚未扫描" :image-size="56" />
        </div>
      </div>
      <template #footer>
        <el-button @click="scanVisible = false">稍后继续</el-button>
        <el-button type="primary" :loading="finishing" @click="finishTask">结束盘点</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="copyVisible" title="缺失清单（浏览器禁止自动复制，请手动复制）" width="min(560px, 92vw)" append-to-body destroy-on-close @opened="focusCopyText">
      <el-input ref="copyTextRef" v-model="copyText" type="textarea" :rows="10" readonly />
      <template #footer>
        <el-button @click="copyVisible = false">关闭</el-button>
        <el-button type="primary" @click="retryCopy">再次复制</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resultVisible" :title="`盘点结果 · ${currentTask?.taskNo || ''}`" width="min(900px, 94vw)" append-to-body destroy-on-close>
      <div class="inventory-result__toolbar">
        <el-radio-group v-model="resultFilter" size="small" @change="loadItems">
          <el-radio-button value="">全部</el-radio-button>
          <el-radio-button value="PRESENT">在架</el-radio-button>
          <el-radio-button value="MISPLACED">错架</el-radio-button>
          <el-radio-button value="MISSING">缺失</el-radio-button>
          <el-radio-button value="EXTRA">多出</el-radio-button>
        </el-radio-group>
        <el-button size="small" @click="copyMissing">复制缺失清单</el-button>
      </div>
      <el-table :data="items" v-loading="itemsLoading" size="small" empty-text="暂无明细">
        <el-table-column label="结果" width="90" align="center"><template #default="{ row }"><el-tag :type="resultTag(row.result)" size="small">{{ resultLabel(row.result) }}</el-tag></template></el-table-column>
        <el-table-column prop="archiveNo" label="档案号" min-width="150" />
        <el-table-column prop="title" label="题名" min-width="200" show-overflow-tooltip />
        <el-table-column prop="expectedBoxNo" label="期望盒号" min-width="130" />
        <el-table-column prop="expectedShelfCode" label="期望库位" min-width="120" />
        <el-table-column prop="actualShelfCode" label="实际库位" min-width="120" />
        <el-table-column label="扫描时间" width="160" align="center"><template #default="{ row }">{{ formatTime(row.scannedAt) }}</template></el-table-column>
        <el-table-column prop="operatorName" label="操作人" width="100" align="center" />
      </el-table>
      <TablePager :pager="itemPager" @change="loadItems" />
      <template #footer>
        <el-button @click="resultVisible = false">关闭</el-button>
        <el-button type="primary" plain @click="exportTask(currentTask)">导出 CSV</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { archiveApi, shelfApi } from '@/api/archive'
import { inventoryApi } from '@/api/inventory'
import { saveBlob } from '@/api/report'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'
import { useTablePager } from '@/composables/useTablePager'

const loading = ref(false)
const tasks = ref([])
const shelves = ref([])
const boxes = ref([])
const creating = ref(false)
const createVisible = ref(false)
const createForm = ref({ scopeType: 'SHELF', scopeId: null, remark: '' })
const scanVisible = ref(false)
const scanning = ref(false)
const finishing = ref(false)
const scanCode = ref('')
const scanInputRef = ref()
const currentTask = ref(null)
const recentScans = ref([])
const resultVisible = ref(false)
const items = ref([])
const itemsLoading = ref(false)
const resultFilter = ref('')
const missingCache = ref([])
const copyVisible = ref(false)
const copyText = ref('')
const copyTextRef = ref()
const itemPager = useTablePager()

const canCreate = computed(() => hasPerm('compliance:archive:create'))
const estimateCount = computed(() => {
  if (!createForm.value.scopeId) return 0
  if (createForm.value.scopeType === 'SHELF') {
    const boxIds = boxes.value.filter(box => String(box.shelfId) === String(createForm.value.scopeId)).map(box => box.id)
    const boxSet = new Set(boxIds.map(String))
    return boxes.value.filter(box => boxSet.has(String(box.id))).reduce((sum, box) => sum + Number(box.volumeCount || 0), 0)
  }
  const box = boxes.value.find(item => String(item.id) === String(createForm.value.scopeId))
  return Number(box?.volumeCount || 0)
})

function statusLabel(status) {
  return ({ RUNNING: '进行中', DONE: '已完成', CANCELLED: '已取消' })[status] || status || '—'
}
function statusTag(status) {
  return ({ RUNNING: 'warning', DONE: 'success', CANCELLED: 'info' })[status] || 'info'
}
function resultLabel(result) {
  return ({ PRESENT: '在架', MISPLACED: '错架', MISSING: '缺失', EXTRA: '多出' })[result] || result || '—'
}
function resultTag(result) {
  return ({ PRESENT: 'success', MISPLACED: 'warning', MISSING: 'danger', EXTRA: 'warning' })[result] || 'info'
}
function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}

async function loadTasks() {
  loading.value = true
  try {
    const data = await inventoryApi.page({ pageNum: 1, pageSize: 50 })
    tasks.value = data?.list || []
  } finally {
    loading.value = false
  }
}
async function loadScopeOptions() {
  try {
    const [nextShelves, nextBoxes] = await Promise.all([shelfApi.list(), shelfApi.boxes()])
    shelves.value = Array.isArray(nextShelves) ? nextShelves : []
    boxes.value = Array.isArray(nextBoxes) ? nextBoxes : []
  } catch {
    shelves.value = []
    boxes.value = []
  }
}
function openCreate() {
  createForm.value = { scopeType: 'SHELF', scopeId: null, remark: '' }
  createVisible.value = true
  loadScopeOptions()
}
function onScopeTypeChange() {
  createForm.value.scopeId = null
}
async function doCreate() {
  creating.value = true
  try {
    const task = await inventoryApi.create(createForm.value)
    ElMessage.success(`盘点任务 ${task.taskNo} 已创建，应盘 ${task.expectedCount} 卷`)
    createVisible.value = false
    await loadTasks()
    openScan(task)
  } finally {
    creating.value = false
  }
}
async function openScan(task) {
  currentTask.value = task
  recentScans.value = []
  scanCode.value = ''
  scanVisible.value = true
  await loadItemsForScan(task)
}
async function focusScanInput() {
  await nextTick()
  scanInputRef.value?.focus()
}
async function loadItemsForScan(task) {
  try {
    const data = await inventoryApi.items(task.id, { pageNum: 1, pageSize: 5, result: 'PRESENT' })
    const rows = data?.list || []
    const extra = await inventoryApi.items(task.id, { pageNum: 1, pageSize: 5, result: 'EXTRA' })
    recentScans.value = [...rows, ...(extra?.list || [])]
      .filter(row => row.scannedAt)
      .sort((a, b) => String(b.scannedAt).localeCompare(String(a.scannedAt)))
      .slice(0, 5)
      .map(row => ({ archiveNo: row.archiveNo, result: row.result, message: '历史扫描', at: row.scannedAt }))
  } catch {
    recentScans.value = []
  }
}
async function doScan() {
  const code = scanCode.value.trim()
  if (!code || !currentTask.value) return
  scanning.value = true
  try {
    const data = await inventoryApi.scan(currentTask.value.id, code)
    currentTask.value = data.task
    recentScans.value.unshift({ archiveNo: code, result: data.result, message: data.message, at: Date.now() })
    recentScans.value = recentScans.value.slice(0, 6)
    ElMessage({ type: data.result === 'PRESENT' ? 'success' : 'warning', message: data.message })
    scanCode.value = ''
  } finally {
    scanning.value = false
    focusScanInput()
  }
}
async function finishTask() {
  if (!currentTask.value) return
  try {
    await ElMessageBox.confirm('结束后未扫描的卷将记为缺失，且不能继续扫描。确认结束？', '结束盘点', { type: 'warning' })
  } catch {
    return
  }
  finishing.value = true
  try {
    currentTask.value = await inventoryApi.finish(currentTask.value.id)
    ElMessage.success('盘点已结束')
    scanVisible.value = false
    await loadTasks()
    openResult(currentTask.value)
  } finally {
    finishing.value = false
  }
}
async function cancelTask(task) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('请填写取消原因（至少 3 个字）', '取消盘点任务', {
      inputType: 'textarea',
      inputValidator: (value) => (value && value.trim().length >= 3) || '原因至少 3 个字',
      type: 'warning',
    })
    reason = result.value
  } catch {
    return
  }
  await inventoryApi.cancel(task.id, reason.trim())
  ElMessage.success('盘点任务已取消')
  await loadTasks()
}
async function openResult(task) {
  currentTask.value = task
  resultFilter.value = ''
  resultVisible.value = true
  itemPager.resetPage()
  await loadItems()
  await loadMissingCache(task)
}
async function loadItems() {
  if (!currentTask.value) return
  itemsLoading.value = true
  try {
    const data = await inventoryApi.items(currentTask.value.id, {
      pageNum: itemPager.pageNum.value,
      pageSize: itemPager.pageSize.value,
      result: resultFilter.value || undefined,
    })
    items.value = data?.list || []
    itemPager.total.value = Number(data?.total || 0)
  } finally {
    itemsLoading.value = false
  }
}
async function loadMissingCache(task) {
  try {
    const data = await inventoryApi.items(task.id, { pageNum: 1, pageSize: 500, result: 'MISSING' })
    missingCache.value = data?.list || []
  } catch {
    missingCache.value = []
  }
}
/** HTTP（非安全上下文）下 navigator.clipboard 不可用，退回临时文本框 + execCommand。 */
function fallbackCopy(text) {
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', '')
  area.style.position = 'fixed'
  area.style.opacity = '0'
  document.body.appendChild(area)
  area.select()
  let copied = false
  try {
    copied = document.execCommand('copy')
  } catch {
    copied = false
  }
  document.body.removeChild(area)
  return copied
}
async function copyMissing() {
  if (!missingCache.value.length) {
    ElMessage.info('没有缺失清单')
    return
  }
  const text = missingCache.value.map(row => `${row.archiveNo || ''} ${row.title || ''} ${row.expectedBoxNo || ''} ${row.expectedShelfCode || ''}`).join('\n')
  let copied = false
  if (window.isSecureContext && navigator.clipboard?.writeText) {
    try {
      await navigator.clipboard.writeText(text)
      copied = true
    } catch {
      copied = false
    }
  }
  if (!copied) copied = fallbackCopy(text)
  if (copied) {
    ElMessage.success('缺失清单已复制')
    return
  }
  copyText.value = text
  copyVisible.value = true
  ElMessage.warning('浏览器禁止自动复制，已显示清单，请手动复制')
}
async function focusCopyText() {
  await nextTick()
  copyTextRef.value?.select()
}
async function retryCopy() {
  if (fallbackCopy(copyText.value)) {
    copyVisible.value = false
    ElMessage.success('缺失清单已复制')
  } else {
    ElMessage.warning('仍无法复制，请点击文本框后按 Ctrl+C')
  }
}
async function exportTask(task) {
  if (!task) return
  const blob = await inventoryApi.exportCsv(task.id)
  saveBlob(blob, `盘点结果-${task.taskNo || task.id}.csv`)
}

onMounted(() => {
  loadTasks()
  loadScopeOptions()
})
</script>

<style scoped>
.inventory-page { padding: 20px 24px 40px; }
.inventory-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 16px; margin-bottom: 18px; }
.inventory-eyebrow { font-size: 12px; letter-spacing: .18em; color: #7a8b90; text-transform: uppercase; }
.inventory-head h1 { margin: 6px 0 8px; font-size: 26px; color: #17343b; }
.inventory-head p { margin: 0; color: #5c7076; font-size: 13px; max-width: 760px; }
.inventory-head__actions { display: flex; gap: 8px; }
.inventory-tasks { background: #fff; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; padding: 16px 18px; }
.is-warn { color: #b07b2c; font-weight: 600; }
.is-danger { color: #c0392b; font-weight: 600; }
.inventory-estimate { font-size: 20px; color: #17343b; margin-right: 8px; }
.inventory-hint { color: #7a8b90; font-size: 12px; }
.inventory-scan__input { display: flex; gap: 10px; }
.inventory-scan__stats { display: grid; grid-template-columns: repeat(auto-fit, minmax(110px, 1fr)); gap: 10px; margin: 16px 0; }
.inventory-scan__stats article { background: #f7faf9; border-radius: 10px; padding: 10px 12px; display: flex; flex-direction: column; gap: 4px; }
.inventory-scan__stats span { font-size: 12px; color: #7a8b90; }
.inventory-scan__stats strong { font-size: 20px; color: #17343b; }
.inventory-scan__recent h3 { font-size: 13px; color: #17343b; margin: 0 0 8px; }
.inventory-scan__row { display: flex; align-items: center; gap: 10px; padding: 7px 0; border-bottom: 1px dashed rgba(23, 52, 59, .08); font-size: 13px; }
.inventory-scan__row small { color: #7a8b90; margin-left: auto; }
.inventory-result__toolbar { display: flex; justify-content: space-between; align-items: center; margin-bottom: 10px; gap: 10px; }
</style>
