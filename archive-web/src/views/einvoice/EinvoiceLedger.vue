<template>
  <div class="archive-page einvoice-page">
    <div class="archive-page-head">
      <div>
        <h1 class="archive-page-title">电子凭证台账</h1>
        <p class="archive-page-subtitle">
          按电子凭证会计数据标准保存结构化要素与原始 XML，并核验「票面是否被改过」「票面与入账是否一致」「同一张票是否重复归档」。
        </p>
      </div>
      <div class="archive-page-actions">
        <el-button :loading="loading" @click="load"><el-icon><Refresh /></el-icon>刷新</el-button>
      </div>
    </div>

    <section class="archive-panel">
      <div class="archive-panel__head">
        <div class="archive-panel__title"><el-icon><Document /></el-icon>结构化要素清单</div>
        <div class="archive-toolbar">
          <el-select v-model="filters.kind" placeholder="全部品类" clearable size="small" style="width: 210px">
            <el-option v-for="item in kindOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <el-select v-model="filters.dedupStatus" placeholder="全部查重结论" clearable size="small" style="width: 150px">
            <el-option label="仅看疑似重复" value="SUSPECT" />
            <el-option label="正常" value="NORMAL" />
            <el-option label="已确认非重复" value="CONFIRMED" />
          </el-select>
          <el-input v-model="filters.voucherNo" placeholder="会计凭证号" clearable size="small"
                    style="width: 180px" @keyup.enter="load" />
          <el-button size="small" type="primary" @click="load">查询</el-button>
        </div>
      </div>
      <div class="archive-panel__body">
        <el-table :data="rows" v-loading="loading" size="small" stripe border>
          <el-table-column prop="voucherKind" label="凭证品类" min-width="190">
            <template #default="{ row }"><el-tag effect="plain" size="small">{{ kindLabel(row.voucherKind) }}</el-tag></template>
          </el-table-column>
          <el-table-column prop="voucherUniqueNo" label="凭证唯一号" min-width="230" show-overflow-tooltip />
          <el-table-column prop="issueDate" label="凭证日期" width="110" />
          <el-table-column prop="voucherNo" label="会计凭证号" min-width="130" show-overflow-tooltip />
          <el-table-column prop="sellerName" label="销方 / 收款方" min-width="150" show-overflow-tooltip />
          <el-table-column prop="buyerName" label="购方 / 付款方" min-width="150" show-overflow-tooltip />
          <el-table-column prop="amount" label="金额" width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
          </el-table-column>
          <el-table-column prop="taxAmount" label="税额" width="110" align="right">
            <template #default="{ row }">{{ row.taxAmount == null ? '—' : formatMoney(row.taxAmount) }}</template>
          </el-table-column>
          <el-table-column label="查重" width="110">
            <template #default="{ row }">
              <el-tooltip :disabled="!row.dedupMessage" :content="row.dedupMessage" placement="top">
                <el-tag :type="dedupTagType(row.dedupStatus)" effect="plain" size="small">
                  {{ dedupLabel(row.dedupStatus) }}
                </el-tag>
              </el-tooltip>
            </template>
          </el-table-column>
          <el-table-column label="票面/入账" width="110">
            <template #default="{ row }">
              <el-tag :type="reconcileTagType(row.reconcileStatus)" effect="plain" size="small">
                {{ reconcileLabel(row.reconcileStatus) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="解析状态" width="100">
            <template #default="{ row }">
              <el-tag :type="row.parseStatus === 'PARSED' ? 'success' : 'danger'" effect="plain" size="small">
                {{ row.parseStatus === 'PARSED' ? '成功' : '失败' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openDetail(row)">治理</el-button>
              <el-button v-if="row.dedupStatus === 'SUSPECT'" link type="warning" @click="confirmNotDuplicate(row)">
                非重复
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <TablePager :page-num="pageNum" :page-size="pageSize" :total="total"
                    @page-change="onPage" @size-change="onSize" />
      </div>
    </section>

    <el-drawer v-model="detailVisible" title="电子凭证治理" size="680px">
      <template v-if="detail">
        <div class="governance-summary">
          <span>凭证唯一号：<b>{{ detail.voucherUniqueNo || '—' }}</b></span>
          <el-tag :type="dedupTagType(detail.dedupStatus)" effect="plain" size="small">
            {{ dedupLabel(detail.dedupStatus) }}
          </el-tag>
          <el-tag :type="reconcileTagType(detail.reconcileStatus)" effect="plain" size="small">
            {{ reconcileLabel(detail.reconcileStatus) }}
          </el-tag>
        </div>
        <el-alert v-if="detail.dedupStatus === 'SUSPECT'" type="warning" :closable="false" show-icon
                  :title="detail.dedupMessage || '疑似重复归档，需人工确认'" class="governance-alert" />

        <el-tabs v-model="activeTab">
          <el-tab-pane label="要素与原文" name="base">
            <dl class="detail-list">
              <div><dt>凭证品类</dt><dd>{{ kindLabel(detail.voucherKind) }}</dd></div>
              <div><dt>会计凭证号</dt><dd>{{ detail.voucherNo || '—' }}</dd></div>
              <div><dt>凭证日期</dt><dd>{{ detail.issueDate || '—' }}</dd></div>
              <div><dt>金额 / 税额</dt><dd>{{ formatMoney(detail.amount) }} / {{ detail.taxAmount == null ? '—' : formatMoney(detail.taxAmount) }}</dd></div>
              <div><dt>销方 / 收款方</dt><dd>{{ detail.sellerName || '—' }}<span v-if="detail.sellerTin"> · {{ detail.sellerTin }}</span></dd></div>
              <div><dt>购方 / 付款方</dt><dd>{{ detail.buyerName || '—' }}<span v-if="detail.buyerTin"> · {{ detail.buyerTin }}</span></dd></div>
              <div><dt>通道验签</dt><dd>{{ detail.verifyStatus || '—' }}</dd></div>
              <div><dt>内容摘要</dt><dd>{{ detail.contentHash || '—' }}</dd></div>
              <div><dt>解析说明</dt><dd>{{ detail.parseMessage || '—' }}</dd></div>
            </dl>
            <div class="raw-xml-title">原始 XML</div>
            <pre class="raw-xml">{{ detail.rawXml || '（无原文）' }}</pre>
          </el-tab-pane>

          <el-tab-pane label="变更历史" name="changes">
            <div class="tab-toolbar">
              <el-tag v-if="chain" :type="chain.valid ? 'success' : 'danger'" effect="plain" size="small">
                {{ chain.valid ? `哈希链完整（${chain.checkedRows} 条）` : '哈希链断裂，存在被删改痕迹' }}
              </el-tag>
              <span v-if="chain && !chain.valid" class="chain-issues">{{ (chain.issues || []).join('；') }}</span>
            </div>
            <el-table :data="changes" size="small" border empty-text="尚无字段变更记录">
              <el-table-column prop="changeSeq" label="#" width="50" />
              <el-table-column prop="fieldLabel" label="字段" width="120" />
              <el-table-column prop="oldValue" label="原值" min-width="130" show-overflow-tooltip />
              <el-table-column prop="newValue" label="新值" min-width="130" show-overflow-tooltip />
              <el-table-column prop="changeReason" label="原因" min-width="150" show-overflow-tooltip />
              <el-table-column prop="changedByName" label="操作人" width="100" />
              <el-table-column prop="changedAt" label="时间" width="160">
                <template #default="{ row }">{{ formatTime(row.changedAt) }}</template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="票面/入账比对" name="reconcile">
            <div class="tab-toolbar">
              <el-button size="small" :loading="reconciling" @click="runReconcile">重新比对</el-button>
              <el-button size="small" type="warning" plain :disabled="!hasPendingDiff" @click="handleDiff">
                处置差异
              </el-button>
              <span class="tab-hint">规则：凭证关联 / 金额一致性（容差 0.01）/ 期间一致性</span>
            </div>
            <el-table :data="reconcileRows" size="small" border empty-text="尚未比对">
              <el-table-column prop="ruleName" label="规则" width="110" />
              <el-table-column prop="expectedValue" label="应为（凭证）" min-width="120" show-overflow-tooltip />
              <el-table-column prop="actualValue" label="实为（票面）" min-width="120" show-overflow-tooltip />
              <el-table-column label="结论" width="90">
                <template #default="{ row }">
                  <el-tag :type="row.status === 'PASS' ? 'success' : row.status === 'DIFF' ? 'danger' : 'info'"
                          effect="plain" size="small">{{ reconcileRuleLabel(row.status) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="处置" width="100">
                <template #default="{ row }">
                  <span v-if="row.status !== 'DIFF'">—</span>
                  <el-tag v-else :type="row.handledStatus === 'PENDING' ? 'warning' : 'success'"
                          effect="plain" size="small">
                    {{ row.handledStatus === 'PENDING' ? '待处置' : '已处置' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="message" label="说明" min-width="200" show-overflow-tooltip />
            </el-table>
            <p class="tab-hint tab-hint--block">
              比对不一致且未处置的凭证，在「执行归档」时会被拦下——这是归档前置门禁，不是提示。
            </p>
          </el-tab-pane>
        </el-tabs>

        <div class="drawer-footer">
          <el-button v-if="canEdit" @click="openCorrect">修正票面</el-button>
          <el-button v-if="canEdit" :loading="rechecking" @click="recheckDedup">重跑查重</el-button>
        </div>
      </template>
    </el-drawer>

    <el-dialog v-model="correctVisible" title="修正票面要素（留痕）" width="520px">
      <el-form :model="correctForm" label-width="96px" size="small">
        <el-form-item label="会计凭证号">
          <el-input v-model="correctForm.voucherNo" placeholder="留空表示不修改" />
        </el-form-item>
        <el-form-item label="凭证日期">
          <el-date-picker v-model="correctForm.issueDate" type="date" value-format="YYYY-MM-DD"
                          placeholder="留空表示不修改" style="width: 100%" />
        </el-form-item>
        <el-form-item label="金额">
          <el-input v-model="correctForm.amount" placeholder="留空表示不修改" />
        </el-form-item>
        <el-form-item label="税额">
          <el-input v-model="correctForm.taxAmount" placeholder="留空表示不修改" />
        </el-form-item>
        <el-form-item label="销方名称">
          <el-input v-model="correctForm.sellerName" placeholder="留空表示不修改" />
        </el-form-item>
        <el-form-item label="销方税号">
          <el-input v-model="correctForm.sellerTin" placeholder="留空表示不修改" />
        </el-form-item>
        <el-form-item label="修正原因" required>
          <el-input v-model="correctReason" type="textarea" :rows="2"
                    placeholder="必填：依据什么改（如「与发票原件核对，录入金额少一位」）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="correctVisible = false">取消</el-button>
        <el-button type="primary" :loading="correcting" @click="submitCorrect">提交并留痕</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted } from 'vue'
import { Document, Refresh } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { standardVoucherApi, voucherGovernanceApi } from '@/api/archive'
import { formatMoney } from '@/utils/format'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'

const BIZ = 'STANDARD_VOUCHER'

const kindOptions = [
  { value: 'DIGITAL_INVOICE', label: '全面数字化的电子发票' },
  { value: 'RAIL_TICKET', label: '铁路电子客票' },
  { value: 'FLIGHT_ITINERARY', label: '航空运输电子客票行程单' },
  { value: 'FISCAL_RECEIPT', label: '财政电子票据' },
  { value: 'BANK_RECEIPT', label: '银行电子回单' },
  { value: 'BANK_STATEMENT', label: '银行电子对账单' },
]
const kindLabels = Object.fromEntries(kindOptions.map((item) => [item.value, item.label]))
const loading = ref(false)
const rows = ref([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(20)
const filters = reactive({ voucherNo: '', kind: '', dedupStatus: '' })
const detailVisible = ref(false)
const detail = ref(null)
const activeTab = ref('base')
const changes = ref([])
const chain = ref(null)
const reconcileRows = ref([])
const reconciling = ref(false)
const rechecking = ref(false)
const correctVisible = ref(false)
const correcting = ref(false)
const correctReason = ref('')
const correctForm = reactive({
  voucherNo: '', issueDate: '', amount: '', taxAmount: '', sellerName: '', sellerTin: '',
})

const canEdit = computed(() => hasPerm('compliance:archive:create'))
const hasPendingDiff = computed(() => reconcileRows.value.some(
  (row) => row.status === 'DIFF' && (row.handledStatus === 'PENDING' || !row.handledStatus)))

function kindLabel(kind) { return kindLabels[kind] || kind || '—' }
function dedupLabel(status) {
  return { SUSPECT: '疑似重复', CONFIRMED: '已确认非重复', NORMAL: '正常' }[status] || '正常'
}
function dedupTagType(status) {
  return { SUSPECT: 'danger', CONFIRMED: 'success', NORMAL: 'info' }[status] || 'info'
}
function reconcileLabel(status) {
  return { MATCH: '一致', DIFF: '不一致', CONFIRMED: '已处置', SKIP: '无凭证', UNCHECKED: '未比对' }[status] || '未比对'
}
function reconcileTagType(status) {
  return { MATCH: 'success', DIFF: 'danger', CONFIRMED: 'warning', SKIP: 'info', UNCHECKED: 'info' }[status] || 'info'
}
function reconcileRuleLabel(status) {
  return { PASS: '通过', DIFF: '不符', SKIP: '跳过' }[status] || status
}
function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 19)
}

async function load() {
  loading.value = true
  try {
    const res = await standardVoucherApi.page({
      pageNum: pageNum.value, pageSize: pageSize.value,
      voucherNo: filters.voucherNo || undefined,
      kind: filters.kind || undefined,
      dedupStatus: filters.dedupStatus || undefined,
    })
    rows.value = res?.list || []
    total.value = res?.total || 0
  } finally {
    loading.value = false
  }
}

function onPage(p) { pageNum.value = p; load() }
function onSize(s) { pageSize.value = s; pageNum.value = 1; load() }

async function openDetail(row) {
  detail.value = await standardVoucherApi.detail(row.id)
  activeTab.value = 'base'
  detailVisible.value = true
  await Promise.all([loadChanges(row.id), loadReconcile(row.id)])
}

async function loadChanges(id) {
  const res = await voucherGovernanceApi.changes(BIZ, id)
  changes.value = res?.list || []
  chain.value = res?.chain || null
}

async function loadReconcile(id) {
  const res = await voucherGovernanceApi.reconcile(BIZ, id)
  reconcileRows.value = res?.list || []
}

async function runReconcile() {
  reconciling.value = true
  try {
    const res = await voucherGovernanceApi.reconcileRun(BIZ, detail.value.id)
    reconcileRows.value = res?.list || []
    detail.value.reconcileStatus = res?.status
    ElMessage.success(`比对完成：${reconcileLabel(res?.status)}`)
    load()
  } finally {
    reconciling.value = false
  }
}

async function handleDiff() {
  try {
    const { value } = await ElMessageBox.prompt(
      '请填写处置说明（谁批准、依据什么），将写入比对记录，永久保留。',
      '处置票面/入账差异', {
        inputPlaceholder: '如：汇率折算差异，经财务经理批准',
        inputValidator: (value) => (value && value.trim() ? true : '说明必填'),
      })
    const res = await voucherGovernanceApi.reconcileHandle(BIZ, detail.value.id,
      { action: 'CONFIRM', remark: value.trim() })
    reconcileRows.value = res?.list || []
    detail.value.reconcileStatus = res?.status
    ElMessage.success('已处置，归档门禁解除')
    load()
  } catch (error) {
    if (error !== 'cancel') throw error
  }
}

async function recheckDedup() {
  rechecking.value = true
  try {
    const res = await voucherGovernanceApi.dedupRecheck(BIZ, detail.value.id)
    detail.value.dedupStatus = res?.status
    detail.value.dedupMessage = res?.message
    ElMessage[res?.status === 'SUSPECT' ? 'warning' : 'success'](
      res?.status === 'SUSPECT' ? (res?.message || '仍为疑似重复') : '查重通过')
    load()
  } finally {
    rechecking.value = false
  }
}

async function confirmNotDuplicate(row) {
  try {
    const { value } = await ElMessageBox.prompt(
      '确认「同一票面属于两张不同的原始凭证」时请写明依据；确认后归档门禁解除。',
      '确认非重复', {
        inputPlaceholder: '如：一张为价税合计票、一张为红冲票，已核对原件',
        inputValidator: (value) => (value && value.trim() ? true : '依据必填'),
      })
    await voucherGovernanceApi.dedupConfirm(BIZ, row.id, { remark: value.trim() })
    ElMessage.success('已确认非重复')
    load()
    if (detail.value && detail.value.id === row.id) {
      detail.value.dedupStatus = 'CONFIRMED'
    }
  } catch (error) {
    if (error !== 'cancel') throw error
  }
}

function openCorrect() {
  correctReason.value = ''
  Object.assign(correctForm, {
    voucherNo: '', issueDate: '', amount: '', taxAmount: '', sellerName: '', sellerTin: '',
  })
  correctVisible.value = true
}

async function submitCorrect() {
  if (!correctReason.value.trim()) {
    ElMessage.warning('修正原因必填')
    return
  }
  const fields = {}
  Object.entries(correctForm).forEach(([key, value]) => {
    if (value !== '' && value !== null && value !== undefined) fields[key] = value
  })
  if (Object.keys(fields).length === 0) {
    ElMessage.warning('没有需要修改的字段')
    return
  }
  correcting.value = true
  try {
    const res = await voucherGovernanceApi.correct(BIZ, detail.value.id,
      { fields, reason: correctReason.value.trim() })
    if (res?.status === 'NO_CHANGE') {
      ElMessage.info('提交的值与原值一致，未产生变更记录')
    } else {
      ElMessage.success(`已修正 ${res?.changedFields || 0} 个字段并留痕`)
    }
    correctVisible.value = false
    detail.value = await standardVoucherApi.detail(detail.value.id)
    await Promise.all([loadChanges(detail.value.id), loadReconcile(detail.value.id)])
    load()
  } finally {
    correcting.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.einvoice-page .archive-toolbar { display: flex; align-items: center; gap: 8px; }
.detail-list { display: grid; gap: 10px; margin: 0 0 18px; font-size: 12px; }
.detail-list div { display: flex; gap: 12px; }
.detail-list dt { min-width: 96px; color: #84918c; }
.detail-list dd { margin: 0; word-break: break-all; }
.raw-xml-title { margin-bottom: 6px; font-size: 12px; font-weight: 600; }
.raw-xml { max-height: 420px; overflow: auto; padding: 12px; border: 1px solid #e2e8e4; border-radius: 8px; background: #f7f9f8; font-size: 10px; line-height: 1.5; white-space: pre-wrap; word-break: break-all; }
.governance-summary { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; font-size: 12px; }
.governance-alert { margin-bottom: 12px; }
.tab-toolbar { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.tab-hint { font-size: 11px; color: #84918c; }
.tab-hint--block { display: block; margin-top: 8px; }
.chain-issues { font-size: 11px; color: #c45656; }
.drawer-footer { display: flex; gap: 8px; margin-top: 16px; }
</style>
