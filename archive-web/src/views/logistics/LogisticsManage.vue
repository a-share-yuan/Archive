<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="logistics-page">
    <header class="logistics-head">
      <div>
        <span class="logistics-eyebrow">实物物流</span>
        <h1>让每一次档案离架都有运单、轨迹与签收</h1>
        <p>登记借阅邮寄、移交与销毁出库的实物运单；揽收、运输、签收、拒收、退回全流程留痕，签收人与时间写入轨迹。</p>
      </div>
      <div class="logistics-head__actions">
        <el-button :loading="loading" @click="loadList"><el-icon><Refresh /></el-icon>刷新</el-button>
        <el-button v-if="canCreate" type="primary" @click="openCreate"><el-icon><Plus /></el-icon>登记物流单</el-button>
      </div>
    </header>

    <section class="logistics-metrics" aria-label="物流状态概览">
      <article v-for="item in metrics" :key="item.status" :class="`is-${item.tone}`">
        <span>{{ item.label }}</span><strong>{{ item.count }}</strong><small>{{ item.hint }}</small>
      </article>
    </section>

    <section class="logistics-panel">
      <header class="logistics-panel__head">
        <div><span>物流台账</span><small>共 {{ pager.total.value }} 条</small></div>
        <div class="logistics-filters">
          <el-select v-model="filters.status" clearable placeholder="全部状态" style="width:120px" @change="search">
            <el-option v-for="(label, value) in STATUS_LABELS" :key="value" :label="label" :value="value" />
          </el-select>
          <el-select v-model="filters.bizType" clearable placeholder="全部业务" style="width:120px" @change="search">
            <el-option v-for="(label, value) in BIZ_LABELS" :key="value" :label="label" :value="value" />
          </el-select>
          <el-input v-model="filters.keyword" clearable placeholder="物流单号 / 运单号 / 案卷号 / 寄收件人"
                    style="width:260px" @keyup.enter="search" @clear="search" />
          <el-button @click="search">查询</el-button>
        </div>
      </header>

      <el-table :data="rows" v-loading="loading" row-key="id" size="small" empty-text="暂无物流单" @row-click="openDetail">
        <el-table-column prop="logisticsNo" label="物流单号" min-width="165" />
        <el-table-column prop="archiveNo" label="关联案卷" min-width="140">
          <template #default="{ row }">{{ row.archiveNo || `#${row.archiveId}` }}</template>
        </el-table-column>
        <el-table-column label="业务" width="86" align="center">
          <template #default="{ row }">{{ BIZ_LABELS[row.bizType] || row.bizType }}</template>
        </el-table-column>
        <el-table-column label="承运 / 运单号" min-width="170">
          <template #default="{ row }">{{ carrierLabel(row.carrier) }} · {{ row.waybillNo || '待补录' }}</template>
        </el-table-column>
        <el-table-column label="寄件 → 收件" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.sender }} → {{ row.receiver }}</template>
        </el-table-column>
        <el-table-column label="状态" width="96" align="center">
          <template #default="{ row }"><el-tag size="small" :type="statusTag(row.status)">{{ STATUS_LABELS[row.status] || row.status }}</el-tag></template>
        </el-table-column>
        <el-table-column label="登记时间" width="150" align="center">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="86" align="center" fixed="right">
          <template #default="{ row }"><el-button link type="primary" size="small" @click.stop="openDetail(row)">处理</el-button></template>
        </el-table-column>
      </el-table>
      <TablePager :pager="pager" @change="loadList" />
    </section>

    <WorkPanel v-model="createVisible" title="登记实物物流单" size="min(640px, 100vw)">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-position="top">
        <el-form-item label="关联案卷" prop="archiveId">
          <el-select v-model="createForm.archiveId" filterable remote clearable reserve-keyword
                     :remote-method="searchArchives" :loading="archiveLoading"
                     placeholder="输入凭证号 / 档案号 / 题名搜索案卷" style="width:100%">
            <el-option v-for="a in archiveOptions" :key="a.id" :value="a.id"
                       :label="`${a.archiveNo || '待生成档案号'} · ${a.title || '未命名案卷'}`" />
          </el-select>
        </el-form-item>
        <div class="logistics-form-grid">
          <el-form-item label="业务类型" prop="bizType">
            <el-select v-model="createForm.bizType" style="width:100%">
              <el-option v-for="(label, value) in BIZ_LABELS" :key="value" :label="label" :value="value" />
            </el-select>
          </el-form-item>
          <el-form-item label="承运商" prop="carrier">
            <el-select v-model="createForm.carrier" style="width:100%">
              <el-option v-for="(label, value) in CARRIER_LABELS" :key="value" :label="label" :value="value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="快递运单号（揽收前可补录）" prop="waybillNo">
          <el-input v-model="createForm.waybillNo" placeholder="如 SF1234567890（可空，登记揽收前必须补录）" maxlength="64" />
        </el-form-item>
        <div class="logistics-form-grid">
          <el-form-item label="寄件人 / 移交方" prop="sender">
            <el-input v-model="createForm.sender" placeholder="如 档案室 张三" maxlength="100" />
          </el-form-item>
          <el-form-item label="收件人 / 接收方" prop="receiver">
            <el-input v-model="createForm.receiver" placeholder="如 审计部 李四" maxlength="100" />
          </el-form-item>
        </div>
        <div class="logistics-form-grid">
          <el-form-item label="寄出地点"><el-input v-model="createForm.fromLocation" placeholder="如 一号库房" maxlength="255" /></el-form-item>
          <el-form-item label="收件地点"><el-input v-model="createForm.toLocation" placeholder="如 集团总部" maxlength="255" /></el-form-item>
        </div>
        <el-form-item label="备注"><el-input v-model="createForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">保存物流单</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="detailVisible" :title="current ? `物流单 ${current.logisticsNo}` : '物流单详情'" size="min(720px, 100vw)">
      <div v-if="current" class="logistics-detail">
        <header class="logistics-detail__head">
          <div><span>运单号</span><strong>{{ current.waybillNo || '待补录' }}</strong>
            <small>{{ carrierLabel(current.carrier) }} · {{ BIZ_LABELS[current.bizType] || current.bizType }} · 案卷 {{ current.archiveNo || `#${current.archiveId}` }}</small></div>
          <el-tag :type="statusTag(current.status)" effect="dark">{{ STATUS_LABELS[current.status] || current.status }}</el-tag>
        </header>
        <dl class="logistics-facts">
          <div><dt>寄件人</dt><dd>{{ current.sender }}</dd></div>
          <div><dt>收件人</dt><dd>{{ current.receiver }}</dd></div>
          <div><dt>寄出地点</dt><dd>{{ current.fromLocation || '—' }}</dd></div>
          <div><dt>收件地点</dt><dd>{{ current.toLocation || '—' }}</dd></div>
          <div><dt>签收人</dt><dd>{{ current.signer || '—' }}</dd></div>
          <div><dt>签收时间</dt><dd>{{ formatTime(current.signedAt) }}</dd></div>
          <div><dt>登记时间</dt><dd>{{ formatTime(current.createdAt) }}</dd></div>
          <div><dt>备注</dt><dd>{{ current.remark || '—' }}</dd></div>
        </dl>

        <section v-if="canCreate && !isTerminal(current)" class="logistics-ops">
          <h3>推进物流 / 追加轨迹</h3>
          <div class="logistics-form-grid">
            <el-form-item v-if="current.status === 'CREATED'" label="补录运单号">
              <el-input v-model="opForm.waybillNo" placeholder="登记揽收前必须填写" maxlength="64" />
            </el-form-item>
            <el-form-item v-if="current.status === 'CREATED' || current.status === 'PICKED' || current.status === 'IN_TRANSIT'" label="签收人（签收时必填）">
              <el-input v-model="opForm.signer" placeholder="如 李四" maxlength="100" />
            </el-form-item>
          </div>
          <el-form-item label="说明 / 拒收原因">
            <el-input v-model="opForm.note" type="textarea" :rows="2" maxlength="500" placeholder="拒收时必填；其他动作选填" />
          </el-form-item>
          <div class="logistics-ops__buttons">
            <el-button v-if="current.status === 'CREATED'" type="primary" :loading="acting" @click="doAction('DISPATCH')">登记揽收</el-button>
            <el-button v-if="current.status === 'PICKED'" type="primary" :loading="acting" @click="doAction('TRANSIT')">推进运输中</el-button>
            <el-button v-if="['PICKED', 'IN_TRANSIT'].includes(current.status)" type="success" :loading="acting" @click="doAction('SIGN')">确认签收</el-button>
            <el-button v-if="['PICKED', 'IN_TRANSIT'].includes(current.status)" type="danger" plain :loading="acting" @click="doAction('REJECT')">登记拒收</el-button>
            <el-button v-if="['PICKED', 'IN_TRANSIT', 'REJECTED'].includes(current.status)" :loading="acting" @click="doAction('RETURN')">退回完成</el-button>
            <el-button :loading="acting" @click="doAction('TRACE')">追加轨迹</el-button>
          </div>
        </section>

        <section class="logistics-timeline">
          <h3>物流轨迹（{{ traceEvents(current).length }}）</h3>
          <ol v-if="traceEvents(current).length">
            <li v-for="(event, index) in traceEvents(current)" :key="index">
              <i /><div><strong>{{ TRACE_LABELS[event.action] || event.action }}</strong>
                <span>{{ event.note || '—' }}</span>
                <small>{{ event.at }}<template v-if="event.actor"> · {{ event.actor }}</template></small></div>
            </li>
          </ol>
          <el-empty v-else description="暂无轨迹" :image-size="60" />
        </section>
      </div>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { archiveApi } from '@/api/archive'
import { logisticsApi } from '@/api/logistics'
import { hasPerm } from '@/utils/perm'
import TablePager from '@/components/common/TablePager.vue'
import { useTablePager } from '@/composables/useTablePager'
import WorkPanel from '@/components/common/WorkPanel.vue'

const STATUS_LABELS = { CREATED: '待揽收', PICKED: '已揽收', IN_TRANSIT: '运输中', SIGNED: '已签收', REJECTED: '已拒收', RETURNED: '已退回' }
const BIZ_LABELS = { BORROW: '借阅邮寄', HANDOVER: '移交', DESTROY: '销毁出库' }
const CARRIER_LABELS = { SF: '顺丰', EMS: '中国邮政EMS', ZTO: '中通', YTO: '圆通', STO: '申通', BEST: '百世', OTHER: '其他/手工' }
const TRACE_LABELS = { CREATED: '登记物流单', DISPATCH: '登记揽收', TRANSIT: '运输中', SIGN: '确认签收', REJECT: '登记拒收', RETURN: '退回完成', TRACE: '轨迹更新' }

const canCreate = computed(() => hasPerm('compliance:archive:create'))
const loading = ref(false)
const rows = ref([])
const pager = useTablePager()
const filters = ref({ status: '', bizType: '', keyword: '' })

const createVisible = ref(false)
const creating = ref(false)
const createFormRef = ref()
const createForm = ref(defaultCreateForm())
const createRules = {
  archiveId: [{ required: true, message: '请选择关联案卷', trigger: 'change' }],
  bizType: [{ required: true, message: '请选择业务类型', trigger: 'change' }],
  carrier: [{ required: true, message: '请选择承运商', trigger: 'change' }],
  sender: [{ required: true, message: '请填写寄件人', trigger: 'blur' }],
  receiver: [{ required: true, message: '请填写收件人', trigger: 'blur' }],
}
const archiveOptions = ref([])
const archiveLoading = ref(false)

const detailVisible = ref(false)
const current = ref(null)
const acting = ref(false)
const opForm = ref({ waybillNo: '', signer: '', note: '' })

const metrics = computed(() => {
  const count = (status) => rows.value.filter(row => row.status === status).length
  return [
    { status: 'CREATED', label: '待揽收', count: count('CREATED'), tone: 'warning', hint: '已登记，待承运商揽收' },
    { status: 'PICKED', label: '已揽收', count: count('PICKED'), tone: 'info', hint: '已揽收，待发运' },
    { status: 'IN_TRANSIT', label: '运输中', count: count('IN_TRANSIT'), tone: 'primary', hint: '在途，待签收' },
    { status: 'SIGNED', label: '已签收', count: count('SIGNED'), tone: 'success', hint: '签收凭证已留痕' },
  ]
})

function defaultCreateForm() {
  return { archiveId: null, bizType: 'BORROW', carrier: 'SF', waybillNo: '', sender: '', receiver: '', fromLocation: '', toLocation: '', remark: '' }
}
function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}
function carrierLabel(code) {
  return CARRIER_LABELS[code] || code || '—'
}
function statusTag(status) {
  return ({ CREATED: 'warning', PICKED: 'info', IN_TRANSIT: 'primary', SIGNED: 'success', REJECTED: 'danger', RETURNED: 'info' })[status] || 'info'
}
function isTerminal(row) {
  return ['SIGNED', 'RETURNED'].includes(row?.status)
}
function traceEvents(row) {
  try {
    const list = JSON.parse(row?.traceJson || '[]')
    return Array.isArray(list) ? list : []
  } catch {
    return []
  }
}
async function loadList() {
  loading.value = true
  try {
    const data = await logisticsApi.page({
      pageNum: pager.pageNum.value,
      pageSize: pager.pageSize.value,
      status: filters.value.status || undefined,
      bizType: filters.value.bizType || undefined,
      keyword: filters.value.keyword || undefined,
    })
    rows.value = data?.list || []
    pager.total.value = Number(data?.total || 0)
  } catch (e) {
    ElMessage.error(e?.message || '物流台账加载失败')
  } finally {
    loading.value = false
  }
}
function search() {
  pager.pageNum.value = 1
  loadList()
}
async function searchArchives(query = '') {
  archiveLoading.value = true
  try {
    const data = await archiveApi.page({ pageNum: 1, pageSize: 20, keyword: String(query || '').trim() || undefined })
    archiveOptions.value = data?.list || []
  } catch (e) {
    ElMessage.error(e?.message || '案卷检索失败')
  } finally {
    archiveLoading.value = false
  }
}
function openCreate() {
  createForm.value = defaultCreateForm()
  archiveOptions.value = []
  createFormRef.value?.clearValidate()
  createVisible.value = true
  searchArchives('')
}
async function submitCreate() {
  if (creating.value) return
  if (!await createFormRef.value?.validate().catch(() => false)) return
  if (createForm.value.waybillNo && createForm.value.waybillNo.trim().length > 64) {
    ElMessage.warning('运单号不能超过 64 个字符')
    return
  }
  creating.value = true
  try {
    const row = await logisticsApi.create({
      ...createForm.value,
      waybillNo: createForm.value.waybillNo.trim(),
      sender: createForm.value.sender.trim(),
      receiver: createForm.value.receiver.trim(),
      fromLocation: createForm.value.fromLocation.trim(),
      toLocation: createForm.value.toLocation.trim(),
      remark: createForm.value.remark.trim(),
    })
    ElMessage.success(`物流单已登记：${row.logisticsNo}`)
    createVisible.value = false
    await loadList()
    openDetail(row)
  } catch (e) {
    ElMessage.error(e?.message || '物流单登记失败')
  } finally {
    creating.value = false
  }
}
async function openDetail(row) {
  if (!row?.id) return
  try {
    current.value = await logisticsApi.detail(row.id)
  } catch {
    current.value = row
  }
  opForm.value = { waybillNo: '', signer: '', note: '' }
  detailVisible.value = true
}
async function doAction(action) {
  if (!current.value || acting.value) return
  const note = opForm.value.note.trim()
  const signer = opForm.value.signer.trim()
  const waybillNo = opForm.value.waybillNo.trim()
  if (action === 'DISPATCH' && !waybillNo && !current.value.waybillNo) {
    ElMessage.warning('登记揽收前必须填写快递运单号')
    return
  }
  if (action === 'SIGN' && !signer) {
    ElMessage.warning('确认签收必须填写签收人')
    return
  }
  if (action === 'REJECT' && !note) {
    ElMessage.warning('登记拒收必须填写原因')
    return
  }
  acting.value = true
  try {
    const updated = await logisticsApi.transition(current.value.id, {
      action,
      waybillNo: waybillNo || undefined,
      signer: signer || undefined,
      note: note || undefined,
    })
    current.value = updated
    opForm.value = { waybillNo: '', signer: '', note: '' }
    ElMessage.success(`${TRACE_LABELS[action] || action}已记录`)
    await loadList()
  } catch (e) {
    ElMessage.error(e?.message || '物流状态更新失败')
  } finally {
    acting.value = false
  }
}

onMounted(loadList)
</script>

<style scoped>
.logistics-page { display: flex; flex-direction: column; gap: 16px; padding-bottom: 24px; color: #243d3b; }
.logistics-head { display: flex; gap: 20px; align-items: center; justify-content: space-between; padding: 8px 2px 2px; }
.logistics-eyebrow { color: #246e67; font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.logistics-head h1 { margin: 7px 0 8px; font-size: clamp(24px, 2.3vw, 34px); line-height: 1.2; letter-spacing: -.04em; }
.logistics-head p { margin: 0; color: #71817d; font-size: 13px; line-height: 1.7; }
.logistics-head__actions { display: flex; flex-wrap: wrap; gap: 9px; flex-shrink: 0; }
.logistics-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.logistics-metrics article { display: flex; flex-direction: column; min-width: 0; padding: 17px 19px; border: 1px solid rgba(39, 73, 68, .12); border-radius: 15px; background: rgba(255, 255, 252, .92); box-shadow: 0 8px 25px rgba(29, 55, 58, .045); }
.logistics-metrics article > span { color: #71817d; font-size: 11px; font-weight: 700; }
.logistics-metrics strong { margin: 8px 0 6px; font-family: Arial, sans-serif; font-size: 30px; line-height: 1; }
.logistics-metrics small { color: #71817d; font-size: 10px; }
.logistics-metrics .is-warning strong { color: #997038; }
.logistics-metrics .is-primary strong { color: #246e67; }
.logistics-metrics .is-success strong { color: #2b7a4b; }
.logistics-panel { min-width: 0; overflow: hidden; border: 1px solid rgba(39, 73, 68, .12); border-radius: 18px; background: rgba(255, 255, 252, .92); box-shadow: 0 10px 30px rgba(29, 55, 58, .05); }
.logistics-panel__head { display: flex; gap: 12px; align-items: center; justify-content: space-between; min-height: 66px; padding: 14px 18px; border-bottom: 1px solid rgba(39, 73, 68, .12); }
.logistics-panel__head > div:first-child { display: flex; flex-direction: column; gap: 5px; }
.logistics-panel__head span { font-size: 14px; font-weight: 800; }
.logistics-panel__head small { color: #71817d; font-size: 10px; }
.logistics-filters { display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }
.logistics-form-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.logistics-detail { display: flex; flex-direction: column; gap: 16px; }
.logistics-detail__head { display: flex; gap: 12px; align-items: flex-start; justify-content: space-between; }
.logistics-detail__head > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.logistics-detail__head span { color: #71817d; font-size: 10px; }
.logistics-detail__head strong { font-family: Arial, sans-serif; font-size: 22px; overflow-wrap: anywhere; }
.logistics-detail__head small { color: #71817d; font-size: 11px; }
.logistics-facts { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 9px 18px; margin: 0; padding: 14px; border: 1px solid rgba(39, 73, 68, .1); border-radius: 12px; background: rgba(42, 112, 103, .04); }
.logistics-facts div { display: grid; grid-template-columns: 76px minmax(0, 1fr); gap: 8px; font-size: 11px; }
.logistics-facts dt { color: #71817d; }
.logistics-facts dd { margin: 0; overflow-wrap: anywhere; text-align: right; }
.logistics-ops { padding-top: 4px; border-top: 1px dashed rgba(39, 73, 68, .16); }
.logistics-ops h3, .logistics-timeline h3 { margin: 12px 0 10px; font-size: 13px; }
.logistics-ops__buttons { display: flex; flex-wrap: wrap; gap: 8px; }
.logistics-timeline ol { margin: 0; padding: 0 0 0 6px; list-style: none; }
.logistics-timeline li { position: relative; display: flex; gap: 12px; padding: 0 0 14px 14px; border-left: 2px solid rgba(42, 112, 103, .2); }
.logistics-timeline li:last-child { border-left-color: transparent; padding-bottom: 0; }
.logistics-timeline li > i { position: absolute; left: -5px; top: 4px; width: 8px; height: 8px; border-radius: 50%; background: #246e67; }
.logistics-timeline li > div { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.logistics-timeline strong { font-size: 12px; }
.logistics-timeline span { font-size: 11px; color: #526560; }
.logistics-timeline small { color: #849699; font-size: 10px; }
@media (max-width: 980px) {
  .logistics-head { align-items: flex-start; flex-direction: column; }
  .logistics-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .logistics-panel__head { align-items: flex-start; flex-direction: column; }
  .logistics-filters { justify-content: flex-start; }
  .logistics-form-grid, .logistics-facts { grid-template-columns: minmax(0, 1fr); }
}
</style>
