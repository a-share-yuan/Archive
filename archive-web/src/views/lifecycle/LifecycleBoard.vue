<script setup>
import { ref, reactive, computed, onMounted, watch, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { lifecycleApi, SOURCE_TYPES, STAGES, PRINT_TYPES, stageIndex } from '../../api/lifecycle'
import { archiveApi, archiveAccessApi, archiveDestroyApi, shelfApi } from '../../api/archive'
import { store } from '../../api/http'
import { useTablePager } from '../../composables/useTablePager'
import { hasPerm } from '../../utils/perm'
import { archiveLocationText, resolveArchiveLocation } from '../../utils/archiveLocation'
import { archiveTypeLabel } from '../../constants/enums'
import ArchiveVolume from '../../components/archive/ArchiveVolume.vue'
import ArchiveUserPicker from '../../components/archive/ArchiveUserPicker.vue'
import ArchiveReceiptFilePicker from '../../components/archive/ArchiveReceiptFilePicker.vue'
import ArchiveBox from '../../components/archive/ArchiveBox.vue'
import FascicleBook from '../../components/archive/FascicleBook.vue'
import PrintDocument from '../../components/archive/PrintDocument.vue'
import ShelfPlacement from '../../components/archive/ShelfPlacement.vue'
import StageRail from '../../components/archive/StageRail.vue'
import WorkPanel from '../../components/common/WorkPanel.vue'
import TablePager from '../../components/common/TablePager.vue'
import FileViewer from '../../components/FileViewer.vue'

const route = useRoute()
const router = useRouter()
const selectedId = ref(null)
const scanResolving = ref(false)
const scanError = ref(false)
const stageInfo = ref(null)
const fascicles = ref([])
const boxes = ref([])
const shelves = ref([])
const boxesLoading = ref(false)
const boxesError = ref(false)
const boxingHistory = ref([])
const carriers = ref([])
const carrierVisible = ref(false)
const carrierMode = ref('paper')
const carrierLoading = ref(false)
const carrierTarget = ref(null)
const paperCopyForm = reactive({ boxId: null, remark: '' })
const electronicCopyForm = reactive({ storageSystem: '', storagePath: '', backupMediaNo: '', backupCycle: '', remark: '' })
const shelfLocation = ref(null)
const boxPhase = ref('idle')
const boxResult = ref(null)
const boxOpVisible = ref(false)
const boxOpLoading = ref(false)
const boxOpForm = reactive({ boxId: null, reason: '' })
const printJobs = ref([])
const handovers = ref([])
const accessRequests = ref([])
const accessLoading = ref(false)
const accessError = ref(false)
const borrowPhase = ref('idle')
const borrowResult = ref(null)
const handoverReturnTarget = ref(null)
const returnPhase = ref('idle')
const returnResult = ref(null)
const returnCondition = ref('INTACT')
const returnRemark = ref('')
const transferPhase = ref('idle')
const transferResult = ref(null)
const transferPrintTarget = ref(null)
const destroyRequests = ref([])
const destroyLoading = ref(false)
const destroyError = ref(false)
const supervisions = ref([])
const supervisionLoading = ref(false)
const supervisionError = ref(false)
const receiptTarget = ref(null)
const destroyPhase = ref('idle')
const destroyResult = ref(null)
const destroyConfirmed = ref(false)
const destroyPlanForm = reactive({ supervisorIds: [], method: 'SHRED', location: '', plannedCount: 1, opinion: '' })
const destroyReceiptForm = reactive({ receiptNo: '', actualCount: 1, receiptFileId: null, opinion: '' })
const detailLoading = ref(false)
const detailError = ref(false)
const submitting = ref(false)
const inspectedStage = ref(null)
let detailRequest = 0

const intakeSource = ref('FM1_1')
const intakeYear = ref(new Date().getFullYear())
const submissions = ref([])
const submissionsLoading = ref(false)
const submissionsError = ref(false)
const submissionSourceFilter = ref('')
const submissionStatusFilter = ref('ALL')
const submissionYearFilter = ref(null)
const submissionIdFilter = ref(null)
const selectedSubmissionIds = ref([])
const convertingIds = ref([])
const failedConversionIds = ref([])
const batchConverting = ref(false)
const conversionProgress = ref({ done: 0, total: 0 })
const returnReason = ref('')
const returnTarget = ref(null)
const attachmentTarget = ref(null)
const attachmentVisible = ref(false)
const attachmentFiles = ref([])
const attachmentLoading = ref(false)
const attachmentUploading = ref(false)
const attachmentDeletingId = ref(null)
const fileViewer = ref()
const archiveItems = ref([])
const fascicleWorkspaceLoading = ref(false)
const fascicleWorkspaceError = ref(false)
const splitting = ref(false)
const sealingId = ref(null)
const printData = ref(null)
const printLoading = ref(false)
const printError = ref(false)
const printing = ref(false)
const printPhase = ref('idle')
const printResult = ref(null)
let printRequest = 0

const panel = ref('')
const panelVisible = computed({
  get: () => Boolean(panel.value),
  set: (value) => { if (!value) panel.value = '' },
})
const panelTitle = computed(() => ({
  intake: '收集 · 提交单托盘',
  return: '退回提交单',
  fascicle: '分册 · 纸张与装订台',
  print: '打印套打',
  box: '实物入柜',
  borrow: '实物借出',
  returnArchive: '实物归还',
  transfer: '实物转移 · 交接单',
  destroy: '鉴定销毁 · 监销与回执',
}[panel.value] || '业务工作面板'))
const panelSize = computed(() => ['intake', 'fascicle', 'print', 'box', 'borrow', 'returnArchive', 'transfer', 'destroy'].includes(panel.value) ? 'min(760px, 92vw)' : 'min(460px, 92vw)')

const filteredSubmissions = computed(() => submissions.value.filter(row =>
  (!submissionIdFilter.value || sameId(row.id, submissionIdFilter.value))
  && (!submissionSourceFilter.value || row.sourceType === submissionSourceFilter.value)
  && (submissionStatusFilter.value === 'ALL' || row.status === submissionStatusFilter.value)
  && (!submissionYearFilter.value || Number(row.archiveYear) === Number(submissionYearFilter.value))))
const pendingSubmissions = computed(() => filteredSubmissions.value.filter(row => ['RECEIVED', 'CHECKED'].includes(row.status)))
const convertedSubmissions = computed(() => filteredSubmissions.value.filter(row => row.status === 'CONVERTED'))
const returnedSubmissions = computed(() => filteredSubmissions.value.filter(row => ['RETURNED', 'REJECTED'].includes(row.status)))
const selectedSubmissionCount = computed(() => selectedSubmissionIds.value.length)
const allPendingSelected = computed(() => pendingSubmissions.value.length > 0
  && pendingSubmissions.value.every(row => selectedSubmissionIds.value.includes(row.id)))
const hasSealedFascicles = computed(() => fascicles.value.some(row => row.sealed === 1))
const selectedPrintFascicle = computed(() => fascicles.value.find(row => row.id === form.fascicleId) || null)
const printTypeLabel = computed(() => PRINT_TYPES.find(item => item.value === form.printType)?.label || '打印预览')
const printCanSubmit = computed(() => Boolean(selectedId.value && printData.value && !printLoading.value && !printError.value && !printing.value
  && (!['ARCHIVE_COVER', 'BILL_COVER'].includes(form.printType) || selectedPrintFascicle.value)))
const printedCoverCount = computed(() => fascicles.value.filter(row => row.coverPrintedAt).length)
const sealedCount = computed(() => fascicles.value.filter(row => row.sealed === 1).length)
const printStackLayers = computed(() => Math.min(4, Math.max(1, Number(form.copies) || 1)))
const fascicleArchiveNo = computed(() => selectedArchive.value?.archiveNo || '档案号待生成')
const fasciclePreview = computed(() => {
  if (!archiveItems.value.length) return []
  const per = Math.max(1, Number(form.itemsPerFascicle) || archiveItems.value.length)
  const groups = []
  let pageCursor = 1
  for (let from = 0; from < archiveItems.value.length; from += per) {
    const items = archiveItems.value.slice(from, from + per)
    const totalPages = items.reduce((sum, item) => sum + (Number(item.pageCount) || 0), 0)
    const seqNo = groups.length + 1
    groups.push({
      seqNo,
      fascicleNo: `${fascicleArchiveNo.value}-F${String(seqNo).padStart(2, '0')}`,
      fascicleType: items.every(item => item.billType === 'INVOICE') ? 'INVOICE' : 'ARCHIVE',
      itemCount: items.length,
      pageFrom: pageCursor,
      pageTo: Math.max(pageCursor, pageCursor + totalPages - 1),
      totalPages: Math.max(1, totalPages),
      items,
    })
    pageCursor += totalPages
  }
  return groups
})

const form = reactive({
  itemsPerFascicle: 20,
  printType: 'ARCHIVE_COVER',
  fascicleId: null,
  copies: 1,
  boxId: null,
  seal: true,
  toParty: '',
  custodianId: null,
  borrowDays: 15,
  accessLogId: null,
  transferBoxId: null,
  fromParty: '',
  remark: '',
})

const {
  pageNum, pageSize, total, rows: tableData, loading: listLoading,
  load: loadRows, onPageChange, onSizeChange, resetPage: resetArchivePage,
} = useTablePager({ mode: 'server', pageSize: 10 })
const pager = { pageNum, pageSize, total, onPageChange, onSizeChange }
const archiveKeyword = ref('')
function archiveSearch() { resetArchivePage(); loadArchiveRows() }
const canCreate = hasPerm('compliance:archive:create')
const canReadDestroy = hasPerm('compliance:archivedestroy:list')
const canApproveDestroy = hasPerm('compliance:archivedestroy:approve')
const canExecuteDestroy = hasPerm('compliance:archivedestroy:execute')
const currentUserId = computed(() => store.user?.userId ?? store.user?.id ?? 0)

const selectedArchive = computed(() => tableData.value.find(row => row.id === selectedId.value) || null)
const currentStageIndex = computed(() => Math.max(0, stageIndex(stageInfo.value?.stage || 'SUBMITTED')))
const nextStageKeys = computed(() => Array.isArray(stageInfo.value?.nextStages) ? stageInfo.value.nextStages : [])
const readyToArchive = computed(() => selectedArchive.value?.carrierType === 'ELECTRONIC'
  || (fascicles.value.length > 0 && fascicles.value.every(row => row.sealed === 1)))
const stageBeingViewed = computed(() => STAGES.find(stage => stage.key === inspectedStage.value) || null)
const selectedBox = computed(() => boxes.value.find(box => sameId(box.id, form.boxId)) || null)
const selectedTransferBox = computed(() => boxes.value.find(box => sameId(box.id, form.transferBoxId)) || null)
const transferLocation = computed(() => selectedTransferBox.value
  ? resolveArchiveLocation({ ...selectedArchive.value, boxId: selectedTransferBox.value.id, boxNo: selectedTransferBox.value.boxNo }, boxes.value, shelves.value)
  : currentArchiveLocation.value)
const transferLocationText = computed(() => archiveLocationText(transferLocation.value))
const selectedShelf = computed(() => shelfOfBox(selectedBox.value))
const selectedBoxLocation = computed(() => resolveArchiveLocation({
  boxId: selectedBox.value?.id,
  boxNo: selectedBox.value?.boxNo,
  carrierType: 'PAPER',
}, boxes.value, shelves.value))
const selectedBoxLocationText = computed(() => archiveLocationText(selectedBoxLocation.value))
const shelvedBox = computed(() => boxes.value.find(box => sameId(box.id, selectedArchive.value?.boxId)) || null)
const shelfLocationData = computed(() => {
  if (typeof shelfLocation.value === 'string') return { shelfCode: shelfLocation.value }
  return shelfLocation.value && typeof shelfLocation.value === 'object' ? shelfLocation.value : {}
})
const currentShelf = computed(() => shelves.value.find(shelf => sameId(shelf.id, shelfLocationData.value.shelfId))
  || shelves.value.find(shelf => shelf.shelfCode && shelf.shelfCode === shelfLocationData.value.shelfCode)
  || shelfOfBox(shelvedBox.value) || null)
const currentArchiveLocation = computed(() => resolveArchiveLocation({
  ...(selectedArchive.value || {}),
  ...shelfLocationData.value,
}, boxes.value, shelves.value))
const currentLocationText = computed(() => archiveLocationText(currentArchiveLocation.value))
const isElectronic = computed(() => selectedArchive.value?.carrierType === 'ELECTRONIC')
const originalCarrier = computed(() => carriers.value.find(row => row.carrierRole === 'ORIGINAL') || null)
const secondaryCarriers = computed(() => carriers.value.filter(row => row.carrierRole !== 'ORIGINAL'))
const hasActivePaperCopy = computed(() => carriers.value.some(row =>
  row.carrierRole === 'PRINT_COPY' && row.status === 'ACTIVE'))
const hasActiveDigitizedCopy = computed(() => carriers.value.some(row =>
  row.carrierRole === 'DIGITIZED_COPY' && row.status === 'ACTIVE'))
const paperCopyCandidates = computed(() => boxes.value.filter(box => !boxDisabledReason(box)))
const approvalPassed = computed(() => stageInfo.value?.stage === 'ARCHIVING' && selectedArchive.value?.archiveStatus === 'ARCHIVED')
const boxPhaseLabel = computed(() => ({
  idle: '等待选择目标档案盒',
  boxing: '案卷正在装入档案盒',
  placing: '档案盒正在移入目标货架',
  shelved: '入柜完成 · 已在架',
}[boxPhase.value]))
const boxCanSubmit = computed(() => Boolean(selectedId.value && selectedBox.value && !boxDisabledReason(selectedBox.value)
  && !boxesLoading.value && !boxesError.value && !submitting.value && boxPhase.value === 'idle'))
const approvedPhysicalRequests = computed(() => accessRequests.value.filter(row =>
  sameId(row.archiveId, selectedId.value)
  && row.approvalStatus === 'APPROVED'
  && row.accessMedium === 'PHYSICAL'
  && !row.handoverId))
const selectedAccessRequest = computed(() => approvedPhysicalRequests.value.find(row => sameId(row.id, form.accessLogId)) || null)
const activeBorrow = computed(() => handovers.value.filter(row => row.action === 'BORROW'
  && ['APPROVED', 'OVERDUE'].includes(row.status)).sort((a, b) => b.id - a.id)[0] || null)
const handoverTimeline = computed(() => handovers.value.slice().sort((a, b) =>
  new Date(a.actualAt || a.createTime || 0).getTime() - new Date(b.actualAt || b.createTime || 0).getTime()))
const borrowBox = computed(() => boxes.value.find(box => sameId(box.id, activeBorrow.value?.boxId || selectedArchive.value?.boxId)) || null)
const borrowShelf = computed(() => shelves.value.find(shelf => sameId(shelf.id, activeBorrow.value?.shelfId))
  || shelves.value.find(shelf => shelf.shelfCode && shelf.shelfCode === activeBorrow.value?.shelfCode)
  || shelfOfBox(borrowBox.value) || currentShelf.value)
const borrowArchiveLocation = computed(() => resolveArchiveLocation({
  ...(selectedArchive.value || {}),
  ...shelfLocationData.value,
  ...(activeBorrow.value || {}),
}, boxes.value, shelves.value))
const borrowLocationText = computed(() => archiveLocationText(borrowArchiveLocation.value))
const borrowLocation = computed(() => borrowArchiveLocation.value?.shelfCode || null)
const returnArchiveLocation = computed(() => resolveArchiveLocation({
  ...(selectedArchive.value || {}),
  ...(handoverReturnTarget.value || {}),
}, boxes.value, shelves.value))
const returnLocationText = computed(() => archiveLocationText(returnArchiveLocation.value))
const borrowDaysOutOfRange = computed(() => {
  const days = Number(form.borrowDays)
  return !Number.isInteger(days) || days < 1 || days > 90
})
const borrowDuePreview = computed(() => {
  const due = new Date(Date.now() + (Number(form.borrowDays) || 0) * 86400000)
  return formatDateTime(due)
})
const borrowCanSubmit = computed(() => Boolean(canCreate && selectedId.value && selectedAccessRequest.value
  && borrowBox.value && borrowLocation.value && form.toParty.trim() && form.custodianId
  && !accessLoading.value && !accessError.value && !boxesError.value && !submitting.value && borrowPhase.value === 'idle'))
const returnCanSubmit = computed(() => Boolean(canCreate && handoverReturnTarget.value && !submitting.value
  && returnPhase.value === 'idle'
  && (returnCondition.value === 'INTACT' || returnRemark.value.trim())))
const transferCanSubmit = computed(() => Boolean(canCreate && selectedId.value
  && selectedArchive.value?.carrierType === 'PAPER' && stageInfo.value?.stage === 'SHELVED'
  && form.fromParty.trim() && form.toParty.trim()
  && (!selectedTransferBox.value || !boxDisabledReason(selectedTransferBox.value))
  && !boxesLoading.value && !boxesError.value && !submitting.value && transferPhase.value === 'idle'))
const handoverPrintData = computed(() => {
  const row = transferPrintTarget.value
  if (!row) return null
  let items = []
  try {
    const parsed = JSON.parse(row.itemList || '[]')
    items = Array.isArray(parsed) ? parsed.map(item => ({
      ...item,
      title: item.title || selectedArchive.value?.title || row.archiveTitle,
    })) : []
  } catch { items = [] }
  return {
    archive: { ...(selectedArchive.value || {}), archiveNo: row.archiveNo || selectedArchive.value?.archiveNo },
    handover: { ...row, actualAt: formatDateTime(row.actualAt) },
    location: resolveArchiveLocation({ ...(selectedArchive.value || {}), ...row }, boxes.value, shelves.value),
    items,
  }
})
const selectedDestroyRequest = computed(() => destroyRequests.value
  .filter(row => destroyArchiveIds(row).some(id => sameId(id, selectedId.value)))
  .sort((a, b) => Number(b.id) - Number(a.id))[0] || null)
const parsedSupervisorIds = computed(() => (Array.isArray(destroyPlanForm.supervisorIds)
  ? destroyPlanForm.supervisorIds : [])
  .map(Number).filter(value => Number.isSafeInteger(value) && value > 0))
const distinctSupervisorCount = computed(() => new Set(parsedSupervisorIds.value).size)
const destroyReceiptReady = computed(() => supervisions.value.length > 0 && supervisions.value.every(row =>
  row.receiptNo && row.receiptFileId && row.actualCount > 0
  && row.plannedCount != null && Number(row.plannedCount) === Number(row.actualCount)))
const destroyPlanCanSubmit = computed(() => Boolean(canCreate && selectedDestroyRequest.value?.approvalStatus === 'APPROVED'
  && selectedDestroyRequest.value?.secondApproverId && !selectedDestroyRequest.value?.destroyedAt
  && !supervisionError.value && !supervisions.value.length && distinctSupervisorCount.value >= 2
  && destroyPlanForm.method && destroyPlanForm.location.trim() && destroyPlanForm.plannedCount > 0
  && !submitting.value && destroyPhase.value === 'idle'))
const destroyReceiptCanSubmit = computed(() => Boolean(canCreate && receiptTarget.value
  && destroyReceiptForm.receiptNo.trim() && destroyReceiptForm.actualCount > 0
  // 负数 = 本机上传件（archive_attachment.id 取负），0/null 才是未选择
  && Number.isFinite(Number(destroyReceiptForm.receiptFileId)) && Number(destroyReceiptForm.receiptFileId) !== 0
  && Number(destroyReceiptForm.actualCount) === Number(receiptTarget.value.plannedCount)
  && !submitting.value && destroyPhase.value === 'idle'))

function sameId(left, right) {
  return left != null && right != null && String(left) === String(right)
}

function shelfOfBox(box) {
  if (!box) return null
  return shelves.value.find(shelf => sameId(shelf.id, box.shelfId))
    || shelves.value.find(shelf => box.shelfCode && shelf.shelfCode === box.shelfCode)
    || null
}

function recordedLocationText(row) {
  return archiveLocationText(resolveArchiveLocation({
    ...(selectedArchive.value || {}),
    ...(row || {}),
  }, boxes.value, shelves.value))
}

function boxDisabledReason(box) {
  if (!box) return '请选择档案盒'
  if (box.status === 'SEALED') return '已封盒'
  if (box.status === 'DESTROYED') return '已销毁'
  const shelf = shelfOfBox(box)
  if (!shelf || (!shelf.shelfCode && !box.shelfCode)) return '未分配有效库位'
  if (shelf.status === 'DISABLED') return '库位已停用'
  return ''
}

function boxingActionLabel(action) {
  return ({ BIND: '装入档案盒', UNBIND: '移出档案盒', SEAL: '封盒', SHELF: '入柜', BORROW: '离架', RETURN: '回架' })[action] || action || '—'
}

function carrierRoleLabel(role) {
  return ({ ORIGINAL: '原件', PRINT_COPY: '纸质副本', DIGITIZED_COPY: '数字化副本' })[role] || role || '—'
}

function carrierStatusLabel(status) {
  return ({ ACTIVE: '有效', PENDING_CONFIRM: '历史装盒记录，待核实', WITHDRAWN: '已撤销', DISPOSED: '已销毁' })[status] || status || '—'
}

function carrierRoleTagType(role, status) {
  if (status === 'WITHDRAWN' || status === 'DISPOSED') return 'info'
  if (status === 'PENDING_CONFIRM') return 'warning'
  return role === 'ORIGINAL' ? 'success' : 'primary'
}

function carrierLocationLabel(row) {
  if (row.carrierType === 'ELECTRONIC') {
    if (row.storageSystem && row.storagePath) return `${row.storageSystem} · ${row.storagePath}`
    return row.storageSystem || row.storagePath || '电子存储信息待补充'
  }
  return archiveLocationText(resolveArchiveLocation({
    carrierType: 'PAPER',
    boxId: row.boxId,
    boxNo: row.boxNo,
    shelfId: row.shelfId,
    shelfCode: row.shelfCode,
    areaName: row.areaName,
    rowNo: row.rowNo,
    colNo: row.colNo,
    layerNo: row.layerNo,
  }, boxes.value, shelves.value))
}

function carrierBackupLabel(row) {
  return [row.backupMediaNo, row.backupCycle].filter(Boolean).join(' · ')
}

const carrierDialogTitle = computed(() => ({
  paper: '登记纸质副本',
  electronic: '登记数字化副本',
  storage: '维护电子存储信息',
  bind: '纸质副本装盒',
}[carrierMode.value] || '载体件'))

const carrierCanSubmit = computed(() => {
  if (carrierMode.value === 'electronic') {
    return Boolean(electronicCopyForm.storageSystem.trim() || electronicCopyForm.storagePath.trim())
  }
  if (carrierMode.value === 'storage') {
    return Boolean(electronicCopyForm.storageSystem.trim() || electronicCopyForm.storagePath.trim())
  }
  if (carrierMode.value === 'bind') return Boolean(paperCopyForm.boxId)
  return true
})

function openCarrierDialog(mode, carrier = null) {
  if (!selectedId.value) return
  carrierMode.value = mode
  carrierTarget.value = carrier
  if (mode === 'electronic') {
    Object.assign(electronicCopyForm, {
      storageSystem: '', storagePath: '', backupMediaNo: '', backupCycle: '', remark: '',
    })
  } else if (mode === 'storage') {
    Object.assign(electronicCopyForm, {
      storageSystem: carrier?.storageSystem || '',
      storagePath: carrier?.storagePath || '',
      backupMediaNo: carrier?.backupMediaNo || '',
      backupCycle: carrier?.backupCycle || '',
      remark: '',
    })
  } else {
    Object.assign(paperCopyForm, { boxId: null, remark: '' })
  }
  carrierVisible.value = true
}

async function submitCarrierDialog() {
  if (!selectedId.value || carrierLoading.value || !carrierCanSubmit.value) return
  carrierLoading.value = true
  try {
    if (carrierMode.value === 'paper') {
      await lifecycleApi.addPaperCopy(selectedId.value, {
        boxId: paperCopyForm.boxId || null,
        remark: paperCopyForm.remark.trim() || null,
      })
      ElMessage.success(paperCopyForm.boxId ? '纸质副本已登记并装入档案盒' : '纸质副本已登记')
    } else if (carrierMode.value === 'electronic') {
      await lifecycleApi.addElectronicCopy(selectedId.value, {
        storageSystem: electronicCopyForm.storageSystem.trim() || null,
        storagePath: electronicCopyForm.storagePath.trim() || null,
        backupMediaNo: electronicCopyForm.backupMediaNo.trim() || null,
        backupCycle: electronicCopyForm.backupCycle.trim() || null,
        remark: electronicCopyForm.remark.trim() || null,
      })
      ElMessage.success('数字化副本已登记')
    } else if (carrierMode.value === 'storage') {
      await lifecycleApi.updateCarrierStorage(carrierTarget.value.id, {
        storageSystem: electronicCopyForm.storageSystem.trim() || null,
        storagePath: electronicCopyForm.storagePath.trim() || null,
        backupMediaNo: electronicCopyForm.backupMediaNo.trim() || null,
        backupCycle: electronicCopyForm.backupCycle.trim() || null,
      })
      ElMessage.success('存储信息已更新')
    } else if (carrierMode.value === 'bind') {
      await lifecycleApi.bindCarrierBox(carrierTarget.value.id, paperCopyForm.boxId, paperCopyForm.remark.trim() || null)
      ElMessage.success('纸质副本已装入档案盒')
    }
    carrierVisible.value = false
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
  } catch (error) {
    ElMessage.error(error?.message || '操作失败')
  } finally {
    carrierLoading.value = false
  }
}

async function doCarrierUnbind(row) {
  if (!row || submitting.value) return
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('出盒后纸质副本回到未装盒状态，盒内卷数同步减一，台账保留。', '纸质副本出盒', {
      inputPlaceholder: '出盒原因（选填）',
      confirmButtonText: '确认出盒',
      cancelButtonText: '取消',
    })
    reason = result.value || ''
  } catch {
    return
  }
  submitting.value = true
  try {
    await lifecycleApi.unbindCarrierBox(row.id, reason || null)
    ElMessage.success('纸质副本已出盒')
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
  } finally {
    submitting.value = false
  }
}

async function doCarrierWithdraw(row) {
  if (!row || submitting.value) return
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('撤销仅用于误登记的副本；若盒内仍有实物，请先出盒。', '撤销载体件', {
      inputPlaceholder: '撤销原因（选填）',
      confirmButtonText: '确认撤销',
      cancelButtonText: '取消',
    })
    reason = result.value || ''
  } catch {
    return
  }
  submitting.value = true
  try {
    await lifecycleApi.withdrawCarrier(row.id, reason || null)
    ElMessage.success('载体件已撤销')
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
  } finally {
    submitting.value = false
  }
}

async function doCarrierConfirm(row) {
  if (!row || submitting.value) return
  let note = ''
  try {
    const result = await ElMessageBox.prompt('核实盒内确有该纸质副本后确认；确认将清除“历史装盒记录待核实”标记。', '确认载体件存在', {
      inputPlaceholder: '核实说明（选填）',
      confirmButtonText: '确认存在',
      cancelButtonText: '取消',
    })
    note = result.value || ''
  } catch {
    return
  }
  submitting.value = true
  try {
    await lifecycleApi.confirmCarrier(row.id, note || null)
    ElMessage.success('已确认载体件存在')
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
  } finally {
    submitting.value = false
  }
}

function handoverActionLabel(action) {
  return ({ BORROW: '借出', RETURN: '归还', TRANSFER: '转移' })[action] || action || '—'
}

function handoverStatusLabel(status) {
  return ({ PENDING: '待交接', APPROVED: '借出中', OVERDUE: '已逾期', COMPLETED: '已完成', CANCELLED: '已取消' })[status] || status || '—'
}

function returnConditionLabel(condition) {
  return ({ INTACT: '完好', DAMAGED: '破损', MISSING: '缺失' })[condition] || condition || '—'
}

function destroyArchiveIds(row) {
  if (!row?.archiveIds) return []
  try {
    const ids = JSON.parse(row.archiveIds)
    return Array.isArray(ids) ? ids : []
  } catch {
    return []
  }
}

function destroyStatusLabel(status) {
  return ({ PENDING: '待双签', APPROVED: '已双签', REJECTED: '已驳回' })[status] || status || '待审批'
}

function destroyMethodLabel(method) {
  return ({ SHRED: '粉碎', PULP: '化浆', ERASE: '擦除' })[method] || method || '待确认'
}

function supervisorLabel(row) {
  return row.supervisorNames || '监销人待同步'
}

function isOverdue(row) {
  if (!row || row.action !== 'BORROW' || !['APPROVED', 'OVERDUE'].includes(row.status) || !row.dueAt) return false
  return row.status === 'OVERDUE' || new Date(row.dueAt).getTime() < Date.now()
}

function formatDateTime(value) {
  if (!value) return '时间待同步'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return String(value)
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false,
  }).format(date)
}

async function loadArchiveRows() {
  await loadRows(p => archiveApi.page({ pageNum: p.pageNum, pageSize: p.pageSize, keyword: archiveKeyword.value || undefined }))
  if (!tableData.value.some(row => row.id === selectedId.value)) {
    selectedId.value = tableData.value[0]?.id || null
    if (selectedId.value) await loadDetail(selectedId.value)
    else clearDetail()
  } else if (selectedId.value) {
    await loadDetail(selectedId.value)
  }
}

function clearDetail() {
  detailRequest += 1
  detailLoading.value = false
  stageInfo.value = null
  fascicles.value = []
  boxingHistory.value = []
  carriers.value = []
  shelfLocation.value = null
  printJobs.value = []
  handovers.value = []
  destroyRequests.value = []
  supervisions.value = []
  supervisionError.value = false
  receiptTarget.value = null
  destroyPhase.value = 'idle'
  destroyResult.value = null
  destroyConfirmed.value = false
  inspectedStage.value = null
  detailError.value = false
}

async function loadDetail(id) {
  const request = ++detailRequest
  detailLoading.value = true
  detailError.value = false
  inspectedStage.value = null
  try {
    const [stage, nextFascicles, jobs, records, location, history, carrierRows] = await Promise.all([
      lifecycleApi.stage(id),
      lifecycleApi.fascicles(id),
      lifecycleApi.printJobs(id),
      lifecycleApi.handovers(id),
      lifecycleApi.shelfCode(id),
      lifecycleApi.boxingHistory(id),
      lifecycleApi.carriers(id),
    ])
    if (request !== detailRequest) return
    stageInfo.value = stage
    fascicles.value = Array.isArray(nextFascicles) ? nextFascicles : []
    printJobs.value = Array.isArray(jobs) ? jobs : []
    handovers.value = Array.isArray(records) ? records : []
    shelfLocation.value = location || null
    boxingHistory.value = Array.isArray(history) ? history : []
    carriers.value = Array.isArray(carrierRows) ? carrierRows : []
    if (['DISPOSING', 'DISPOSED'].includes(stageInfo.value?.stage)) {
      await loadDestroyWorkspace()
    } else {
      destroyRequests.value = []
      supervisions.value = []
    }
  } catch {
    if (request === detailRequest) {
      stageInfo.value = null
      fascicles.value = []
      printJobs.value = []
      handovers.value = []
      destroyRequests.value = []
      supervisions.value = []
      shelfLocation.value = null
      boxingHistory.value = []
      carriers.value = []
      inspectedStage.value = null
      detailError.value = true
    }
  } finally {
    if (request === detailRequest) detailLoading.value = false
  }
}

function selectArchive(row) {
  if (!row || row.id === selectedId.value) return
  selectedId.value = row.id
  loadDetail(row.id)
}

async function loadBoxes() {
  boxesLoading.value = true
  boxesError.value = false
  try {
    const [nextBoxes, nextShelves] = await Promise.all([shelfApi.boxes(), shelfApi.list()])
    boxes.value = Array.isArray(nextBoxes) ? nextBoxes : []
    shelves.value = Array.isArray(nextShelves) ? nextShelves : []
  } catch {
    boxes.value = []
    shelves.value = []
    boxesError.value = true
  } finally {
    boxesLoading.value = false
  }
}

async function loadSubmissions() {
  submissionsLoading.value = true
  submissionsError.value = false
  try {
    submissions.value = await lifecycleApi.submissions()
    const pendingIds = new Set(submissions.value.filter(row => ['RECEIVED', 'CHECKED'].includes(row.status)).map(row => row.id))
    selectedSubmissionIds.value = selectedSubmissionIds.value.filter(id => pendingIds.has(id))
  } catch {
    submissions.value = []
    selectedSubmissionIds.value = []
    submissionsError.value = true
  } finally { submissionsLoading.value = false }
}

function sourceLabel(source) {
  return SOURCE_TYPES.find(item => item.value === source)?.label || source || '未知来源'
}

function submissionStatusLabel(status) {
  return ({ RECEIVED: '待整理', CHECKED: '已检核', CONVERTED: '已成卷', RETURNED: '已退回', REJECTED: '已驳回' })[status] || status || '未知状态'
}

function toggleSubmission(row) {
  if (!['RECEIVED', 'CHECKED'].includes(row.status) || batchConverting.value) return
  selectedSubmissionIds.value = selectedSubmissionIds.value.includes(row.id)
    ? selectedSubmissionIds.value.filter(id => id !== row.id)
    : [...selectedSubmissionIds.value, row.id]
}

function toggleAllSubmissions() {
  const ids = pendingSubmissions.value.map(row => row.id)
  selectedSubmissionIds.value = allPendingSelected.value
    ? selectedSubmissionIds.value.filter(id => !ids.includes(id))
    : [...new Set([...selectedSubmissionIds.value, ...ids])]
}

function convertSelected() {
  return convertSubmissions(submissions.value.filter(row => selectedSubmissionIds.value.includes(row.id)))
}

function openIntake() {
  panel.value = 'intake'
  loadSubmissions()
}

function canEditSubmission(row) {
  return Boolean(canCreate && row && ['RECEIVED', 'CHECKED'].includes(row.status))
}

async function openAttachments(row) {
  attachmentTarget.value = row
  attachmentVisible.value = true
  await loadAttachments()
}

async function loadAttachments() {
  const row = attachmentTarget.value
  if (!row) return
  attachmentLoading.value = true
  try {
    attachmentFiles.value = await lifecycleApi.submissionFiles(row.id)
  } catch {
    attachmentFiles.value = []
  } finally {
    attachmentLoading.value = false
  }
}

async function uploadSubmissionAttachment(options) {
  const row = attachmentTarget.value
  if (!canEditSubmission(row)) return
  if (options.file.size > 64 * 1024 * 1024) {
    ElMessage.warning('单次上传不能超过 64 MB')
    throw new Error('文件超过大小限制')
  }
  attachmentUploading.value = true
  try {
    const file = await lifecycleApi.uploadSubmissionFile(row.id, options.file, { timeout: 120000 })
    attachmentFiles.value = [...attachmentFiles.value, file]
    ElMessage.success('附件已上传')
  } finally {
    attachmentUploading.value = false
  }
}

function submissionFileUrl(row, file) {
  return `/api/tenant/archive/lifecycle/intake/submissions/${row.id}/files/${file.fileId}/download`
}

function previewAttachment(file) {
  const row = attachmentTarget.value
  if (!row) return
  const key = `submission-${row.id}-${file.fileId}`
  fileViewer.value?.open(key, `提交单附件 - ${row.submissionNo}`, {
    [key]: {
      name: file.fileName,
      url: submissionFileUrl(row, file),
      access: { recorded: true, source: file.source || '收集托盘上传', note: '本次取流操作记入服务端操作日志。' },
    },
  })
}

async function deleteSubmissionAttachment(file) {
  const row = attachmentTarget.value
  if (!row || !canEditSubmission(row)) return
  try {
    await ElMessageBox.confirm(`删除附件“${file.fileName}”？删除后无法恢复。`, '删除附件', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  attachmentDeletingId.value = file.fileId
  try {
    await lifecycleApi.deleteSubmissionFile(row.id, file.fileId)
    attachmentFiles.value = attachmentFiles.value.filter(item => item.fileId !== file.fileId)
    ElMessage.success('附件已删除')
  } finally {
    attachmentDeletingId.value = null
  }
}

function formatFileSize(value) {
  const size = Number(value)
  if (!Number.isFinite(size) || size <= 0) return '未知大小'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

function stageLabel(stage) {
  return STAGES.find(item => item.key === stage)?.label || stage || '—'
}

function stageTagType(stage) {
  return ({ SUBMITTED: 'info', SORTED: 'warning', ARCHIVING: 'primary',
    SHELVED: 'success', IN_USE: 'warning', DISPOSING: 'danger', DISPOSED: 'info' })[stage] || 'info'
}

function policyLabel(mode) {
  return ({ LEGACY_PAPER: '2014 年前 · 原办法', ELECTRONIC_ONLY: '仅电子 · 单套制',
    DUAL: '双套制', PAPER: '纸质' })[mode] || '待政策判定'
}

function waitForMotion(duration) {
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return Promise.resolve()
  return new Promise(resolve => setTimeout(resolve, duration))
}

function inspectStage(stage) {
  inspectedStage.value = stage.key
}

async function runAction(action, successMessage) {
  if (!selectedId.value || submitting.value) return
  submitting.value = true
  try {
    await action()
    ElMessage.success(successMessage)
    await loadDetail(selectedId.value)
  } finally {
    submitting.value = false
  }
}

async function doPull() {
  if (!canCreate || submitting.value) return
  submitting.value = true
  try {
    await lifecycleApi.pull({ sourceType: intakeSource.value, archiveYear: intakeYear.value })
    await loadSubmissions()
    ElMessage.success('待归档单据已拉取')
  } finally {
    submitting.value = false
  }
}

async function convertSubmissions(rows) {
  if (!rows.length || batchConverting.value || !canCreate) return
  batchConverting.value = true
  conversionProgress.value = { done: 0, total: rows.length }
  failedConversionIds.value = []
  let succeeded = 0
  let failed = 0
  try {
    for (const row of rows) {
      convertingIds.value = [...convertingIds.value, row.id]
      try {
        await lifecycleApi.approve(row.id)
        succeeded += 1
      } catch {
        failed += 1
        failedConversionIds.value = [...failedConversionIds.value, row.id]
      }
      finally {
        convertingIds.value = convertingIds.value.filter(id => id !== row.id)
        conversionProgress.value.done += 1
      }
    }
    await loadSubmissions()
    try { await loadArchiveRows() } catch { /* 转换结果已落库，列表刷新失败不改变本次统计 */ }
    if (failed) ElMessage.warning(`已提交自动归档 ${succeeded} 份，未提交 ${failed} 份，失败项已标记`)
    else ElMessage.success(`已将 ${succeeded} 份提交单提交自动归档，预检结果可在归档整理页查看`)
  } finally {
    batchConverting.value = false
    convertingIds.value = []
  }
}

function doConvert(row) {
  return convertSubmissions([row])
}

function openReturn(row) {
  returnTarget.value = row
  returnReason.value = ''
  panel.value = 'return'
}

async function doReturn() {
  if (!returnTarget.value || !returnReason.value.trim()) {
    ElMessage.warning('请填写退回原因')
    return
  }
  if (!canCreate || submitting.value) return
  submitting.value = true
  try {
    await lifecycleApi.returnBill(returnTarget.value.id, returnReason.value.trim())
    await loadSubmissions()
    ElMessage.success('已退回提交人')
    panel.value = ''
  } finally {
    submitting.value = false
  }
}

async function loadFascicleWorkspace() {
  if (!selectedId.value) return
  fascicleWorkspaceLoading.value = true
  fascicleWorkspaceError.value = false
  try {
    const [items, generated] = await Promise.all([
      archiveApi.items(selectedId.value),
      lifecycleApi.fascicles(selectedId.value),
    ])
    archiveItems.value = Array.isArray(items) ? items : []
    fascicles.value = Array.isArray(generated) ? generated : []
  } catch {
    archiveItems.value = []
    fascicles.value = []
    fascicleWorkspaceError.value = true
  } finally {
    fascicleWorkspaceLoading.value = false
  }
}

function openFascicle() {
  if (!selectedId.value) return
  form.itemsPerFascicle = 20
  splitting.value = false
  sealingId.value = null
  panel.value = 'fascicle'
  loadFascicleWorkspace()
}

async function doGenerateFascicles() {
  if (!selectedId.value || !archiveItems.value.length || !canCreate || submitting.value || hasSealedFascicles.value) return
  const per = Number(form.itemsPerFascicle)
  if (!Number.isInteger(per) || per < 1 || per > 500) {
    ElMessage.warning('每册件数须为 1～500 的整数')
    return
  }
  submitting.value = true
  splitting.value = true
  try {
    const generated = await lifecycleApi.generateFascicles(selectedId.value, form.itemsPerFascicle)
    fascicles.value = Array.isArray(generated) ? generated : []
    try {
      const items = await archiveApi.items(selectedId.value)
      archiveItems.value = Array.isArray(items) ? items : []
    } catch { /* 分册已经生成，件清单刷新失败不回滚结果 */ }
    ElMessage.success(`已按每册 ${form.itemsPerFascicle} 件生成 ${fascicles.value.length} 册`)
    try { await loadArchiveRows() } catch { /* 卷架刷新失败不改变本次分册结果 */ }
  } finally {
    splitting.value = false
    submitting.value = false
  }
}

async function doSeal(row) {
  if (row.sealed === 1 || !row.coverPrintedAt || !canCreate || submitting.value) return
  sealingId.value = row.id
  try {
    await Promise.all([
      runAction(() => lifecycleApi.seal(row.id), `${row.fascicleNo} 已装订封册`),
      waitForMotion(750),
    ])
  } finally {
    sealingId.value = null
  }
}

async function loadPrintData() {
  if (!selectedId.value) return
  const request = ++printRequest
  printLoading.value = true
  printError.value = false
  try {
    const data = await lifecycleApi.printData(selectedId.value, form.fascicleId)
    if (request === printRequest) printData.value = data || null
  } catch {
    if (request === printRequest) {
      printData.value = null
      printError.value = true
    }
  } finally {
    if (request === printRequest) printLoading.value = false
  }
}

function resetPrintPhase() {
  printPhase.value = 'idle'
  printResult.value = null
}

function changePrintType(type) {
  if (printing.value || form.printType === type) return
  form.printType = type
  resetPrintPhase()
  loadPrintData()
}

function changePrintFascicle(id) {
  if (printing.value) return
  form.fascicleId = id || null
  resetPrintPhase()
  loadPrintData()
}

function openPrint(type) {
  if (!selectedId.value || printing.value) return
  form.printType = type
  form.fascicleId = type === 'VOUCHER' ? null : fascicles.value[0]?.id || null
  form.copies = 1
  resetPrintPhase()
  panel.value = 'print'
  loadPrintData()
}

async function doPrint() {
  if (!selectedId.value || !printCanSubmit.value || submitting.value) return
  if (['ARCHIVE_COVER', 'BILL_COVER'].includes(form.printType) && !selectedPrintFascicle.value) {
    ElMessage.warning('请选择需要打印封面的实体分册')
    return
  }
  submitting.value = true
  printing.value = true
  printPhase.value = 'feeding'
  try {
    const [result] = await Promise.all([
      lifecycleApi.print(selectedId.value, {
        printType: form.printType, fascicleId: form.fascicleId, copies: form.copies,
      }),
      waitForMotion(850),
    ])
    printResult.value = result.printNo
    printPhase.value = 'printed'
    ElMessage.success(`打印批次 ${result.printNo} 已留痕`)
    await loadDetail(selectedId.value)
  } catch {
    printPhase.value = 'idle'
  } finally {
    printing.value = false
    submitting.value = false
  }
}

function finishPrint() {
  panel.value = ''
  resetPrintPhase()
}

async function openBox() {
  form.boxId = null
  form.seal = true
  boxPhase.value = 'idle'
  boxResult.value = null
  panel.value = 'box'
  await loadBoxes()
}

async function doShelve() {
  if (!canCreate || !boxCanSubmit.value) return
  const archiveId = selectedId.value
  const boxId = form.boxId
  const shouldSeal = form.seal
  const previousBox = selectedBox.value
  const previousShelf = selectedShelf.value
  submitting.value = true
  boxPhase.value = 'boxing'
  boxResult.value = null
  try {
    await Promise.all([
      lifecycleApi.shelve(archiveId, boxId, shouldSeal),
      waitForMotion(520),
    ])
    boxPhase.value = 'placing'
    await waitForMotion(680)

    let refreshedBox = previousBox
    let refreshedShelf = previousShelf
    let location = previousShelf?.shelfCode || previousBox?.shelfCode || null
    let nextLocation = null
    let history = boxingHistory.value
    try {
      const [nextBoxes, nextShelves, nextLocationResult, nextHistory] = await Promise.all([
        shelfApi.boxes(), shelfApi.list(), lifecycleApi.shelfCode(archiveId), lifecycleApi.boxingHistory(archiveId),
      ])
      if (Array.isArray(nextBoxes)) boxes.value = nextBoxes
      if (Array.isArray(nextShelves)) shelves.value = nextShelves
      refreshedBox = boxes.value.find(box => sameId(box.id, boxId)) || previousBox
      refreshedShelf = shelfOfBox(refreshedBox) || previousShelf
      nextLocation = nextLocationResult
      location = (typeof nextLocation === 'object' ? nextLocation?.shelfCode : nextLocation)
        || refreshedShelf?.shelfCode || refreshedBox?.shelfCode || location
      if (Array.isArray(nextHistory)) history = nextHistory
      boxingHistory.value = history
      shelfLocation.value = nextLocation || location
    } catch {
      ElMessage.warning('入柜已写入，库位回读失败，请重新打开工作台核对')
    }

    const placedLocation = resolveArchiveLocation({
      ...(selectedArchive.value || {}),
      boxId,
      ...(typeof nextLocation === 'object' ? nextLocation : { shelfCode: location }),
    }, boxes.value, shelves.value)
    boxResult.value = {
      boxId,
      boxNo: refreshedBox?.boxNo || previousBox?.boxNo || '档案盒号待同步',
      shelfCode: location,
      location: placedLocation,
      volumeCount: refreshedBox?.volumeCount ?? previousBox?.volumeCount ?? null,
      sealed: shouldSeal || refreshedBox?.status === 'SEALED',
      usedCount: refreshedShelf?.usedCount ?? previousShelf?.usedCount ?? null,
      capacity: refreshedShelf?.capacity ?? previousShelf?.capacity ?? null,
    }
    boxPhase.value = 'shelved'
    ElMessage.success(location ? `实物已入柜，货架号 ${location}` : '实物已入柜，货架号等待同步')
    try { await loadArchiveRows() } catch { ElMessage.warning('入柜已完成，卷架刷新失败，请重新选择该档案') }
  } catch {
    boxPhase.value = 'idle'
  } finally {
    submitting.value = false
  }
}

function finishBox() {
  panel.value = ''
  boxPhase.value = 'idle'
  boxResult.value = null
  form.boxId = null
}

async function doShelveElectronic() {
  if (!canCreate || submitting.value) return
  submitting.value = true
  try {
    await lifecycleApi.shelve(selectedId.value, null, false)
    ElMessage.success('电子档案已入柜（系统存储，不占用实体库位）')
    await loadDetail(selectedId.value)
    try { await loadArchiveRows() } catch { ElMessage.warning('入柜已完成，卷架刷新失败，请重新选择该档案') }
  } finally {
    submitting.value = false
  }
}

/** 可换入的盒：未封盒、有有效库位、非当前盒。 */
const changeBoxCandidates = computed(() => boxes.value.filter(box =>
  box.status === 'OPEN'
  && box.shelfCode
  && !sameId(box.id, shelvedBox.value?.id)))

function openChangeBox() {
  if (!selectedId.value || shelvedBox.value?.status === 'SEALED') return
  boxOpForm.boxId = null
  boxOpForm.reason = ''
  boxOpVisible.value = true
}

async function doChangeBox() {
  if (!selectedId.value || !boxOpForm.boxId) return
  boxOpLoading.value = true
  try {
    await lifecycleApi.bindBox(selectedId.value, boxOpForm.boxId, boxOpForm.reason || undefined)
    ElMessage.success('换盒完成，卷数与台账已更新')
    boxOpVisible.value = false
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
    await loadArchiveRows()
  } finally {
    boxOpLoading.value = false
  }
}

async function doUnbindBox() {
  if (!selectedId.value || shelvedBox.value?.status === 'SEALED') return
  try {
    await ElMessageBox.confirm('出盒后该卷不再占用盒位，留痕保留，可重新入柜。确认出盒？', '出盒确认', { type: 'warning' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await lifecycleApi.unbindBox(selectedId.value, '在架阶段出盒')
    ElMessage.success('已出盒，可重新入柜')
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
    await loadArchiveRows()
  } finally {
    submitting.value = false
  }
}

async function doSealBox() {
  if (!selectedId.value || !shelvedBox.value) return
  try {
    await ElMessageBox.confirm('封盒后该盒不可再装入其他案卷，需管理员拆封。确认封盒？', '封盒确认', { type: 'warning' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await lifecycleApi.sealCurrentBox(selectedId.value)
    ElMessage.success('已封盒')
    await Promise.all([loadDetail(selectedId.value), loadBoxes()])
  } finally {
    submitting.value = false
  }
}

async function loadAccessRequests() {
  if (!selectedId.value) return
  accessLoading.value = true
  accessError.value = false
  try {
    const records = await archiveAccessApi.byArchive(selectedId.value)
    accessRequests.value = Array.isArray(records) ? records : []
  } catch {
    accessRequests.value = []
    accessError.value = true
  } finally {
    accessLoading.value = false
  }
}

async function openBorrow() {
  if (!selectedId.value || submitting.value) return
  form.accessLogId = null
  form.toParty = ''
  form.custodianId = null
  form.borrowDays = 15
  form.remark = ''
  borrowPhase.value = 'idle'
  borrowResult.value = null
  panel.value = 'borrow'
  await Promise.all([loadAccessRequests(), loadBoxes()])
}

async function doCheckout() {
  const days = Number(form.borrowDays)
  if (!Number.isInteger(days) || days < 1 || days > 90) {
    // 不再静默钳制：保留用户输入并明确告知取值范围，否则用户会以为提交的是原值
    ElMessage.warning('借用天数须在 1～90 天之间，请修正后再提交')
    return
  }
  if (!borrowCanSubmit.value) {
    if (!selectedAccessRequest.value) ElMessage.warning('请选择已批准且未交接的实物调阅申请')
    else if (!form.toParty.trim() || !form.custodianId) ElMessage.warning('请填写接收方和领用人')
    else ElMessage.warning('档案盒、货架号或调阅申请尚未就绪')
    return
  }
  const archiveId = selectedId.value
  const request = selectedAccessRequest.value
  const boxNo = borrowBox.value.boxNo
  const shelfCode = borrowLocation.value
  const locationText = borrowLocationText.value
  const location = { ...(borrowArchiveLocation.value || {}), boxNo }
  submitting.value = true
  borrowPhase.value = 'handover'
  try {
    const handoverId = await lifecycleApi.checkout(archiveId, {
      accessLogId: request.id,
      toParty: form.toParty.trim(),
      custodianId: form.custodianId,
      borrowDays: form.borrowDays,
      remark: form.remark.trim(),
    })
    borrowPhase.value = 'leaving'
    await waitForMotion(650)
    try {
      await Promise.all([
        loadBoxes(),
        loadDetail(archiveId),
        loadRows(p => archiveApi.page({ pageNum: p.pageNum, pageSize: p.pageSize })),
      ])
    } catch {
      ElMessage.warning('借出已写入，卷架或库位回读失败，请重新选择该档案核对')
    }
    borrowResult.value = {
      handoverId,
      handoverNo: activeBorrow.value?.handoverNo || '交接单号待同步',
      boxNo,
      shelfCode,
      location,
      locationText,
      toParty: form.toParty.trim(),
      custodianName: activeBorrow.value?.custodianName || '领用人信息待同步',
      dueAt: activeBorrow.value?.dueAt || null,
      actualAt: activeBorrow.value?.actualAt || new Date().toISOString(),
    }
    borrowPhase.value = 'borrowed'
    ElMessage.success(`实物已借出，${boxNo} 已从 ${shelfCode} 离架`)
  } catch {
    borrowPhase.value = 'idle'
  } finally {
    submitting.value = false
  }
}

function finishBorrow() {
  panel.value = ''
  borrowPhase.value = 'idle'
  borrowResult.value = null
}

function openReturnArchive(row) {
  if (!row || !['APPROVED', 'OVERDUE'].includes(row.status) || submitting.value) return
  handoverReturnTarget.value = row
  returnCondition.value = 'INTACT'
  returnRemark.value = ''
  returnPhase.value = 'idle'
  returnResult.value = null
  panel.value = 'returnArchive'
}

async function doReturnArchive() {
  if (!returnCanSubmit.value) {
    ElMessage.warning(returnCondition.value === 'INTACT' ? '请选择可归还的交接单' : '破损或缺失归还必须填写处理备注')
    return
  }
  const target = handoverReturnTarget.value
  const archiveId = selectedId.value
  const shelfCode = returnArchiveLocation.value?.shelfCode || target.shelfCode || borrowLocation.value
  const boxNo = returnArchiveLocation.value?.boxNo || borrowBox.value?.boxNo || target.boxNo || '档案盒号待同步'
  const location = { ...(returnArchiveLocation.value || {}), boxNo, shelfCode }
  const locationText = archiveLocationText(location)
  submitting.value = true
  returnPhase.value = 'returning'
  try {
    await Promise.all([
      lifecycleApi.returnArchive(target.id, {
        condition: returnCondition.value,
        remark: returnRemark.value.trim(),
      }),
      waitForMotion(650),
    ])
    try {
      await Promise.all([
        loadBoxes(),
        loadDetail(archiveId),
        loadRows(p => archiveApi.page({ pageNum: p.pageNum, pageSize: p.pageSize })),
      ])
    } catch {
      ElMessage.warning('归还已写入，卷架或库位回读失败，请重新选择该档案核对')
    }
    const returnedHandover = handovers.value.filter(row => row.action === 'RETURN')
      .sort((a, b) => Number(b.id) - Number(a.id))[0]
    returnResult.value = {
      handoverNo: returnedHandover?.handoverNo || target.handoverNo,
      boxNo,
      shelfCode,
      location,
      locationText,
      condition: returnCondition.value,
      actualAt: returnedHandover?.actualAt || new Date().toISOString(),
    }
    returnPhase.value = 'shelved'
    ElMessage.success(`${boxNo} 已归还至 ${shelfCode || '原货架'}，档案回到在架阶段`)
  } catch {
    returnPhase.value = 'idle'
  } finally {
    submitting.value = false
  }
}

function finishReturn() {
  panel.value = ''
  handoverReturnTarget.value = null
  returnPhase.value = 'idle'
  returnResult.value = null
}

async function openTransfer() {
  if (!selectedId.value || submitting.value) return
  form.transferBoxId = null
  form.fromParty = '档案室'
  form.toParty = ''
  form.remark = ''
  transferPhase.value = 'idle'
  transferResult.value = null
  panel.value = 'transfer'
  await loadBoxes()
}

async function doTransfer() {
  if (!transferCanSubmit.value) {
    ElMessage.warning('请填写交出方、接收方，并确认目标档案盒可用')
    return
  }
  const archiveId = selectedId.value
  const targetBox = selectedTransferBox.value
  submitting.value = true
  transferPhase.value = 'handover'
  try {
    const handoverId = await lifecycleApi.transfer(archiveId, {
      fromParty: form.fromParty.trim(),
      toParty: form.toParty.trim(),
      newBoxId: targetBox?.id || null,
      remark: form.remark.trim(),
    })
    await Promise.all([loadBoxes(), loadDetail(archiveId)])
    transferResult.value = handovers.value.find(row => sameId(row.id, handoverId)) || null
    transferPhase.value = 'completed'
    ElMessage.success('实物转移已完成，交接单已生成')
    try { await loadRows(p => archiveApi.page({ pageNum: p.pageNum, pageSize: p.pageSize, keyword: archiveKeyword.value || undefined })) }
    catch { ElMessage.warning('转移已写入，卷架刷新失败，请重新查询核对') }
  } catch {
    transferPhase.value = 'idle'
  } finally {
    submitting.value = false
  }
}

function finishTransfer() {
  panel.value = ''
  transferPhase.value = 'idle'
  transferResult.value = null
}

async function printHandover(row) {
  if (!row || row.action !== 'TRANSFER') return
  transferPrintTarget.value = row
  await nextTick()
  window.print()
  transferPrintTarget.value = null
}

async function loadDestroyRequests() {
  if (!selectedId.value) return
  if (!canReadDestroy) {
    destroyRequests.value = []
    return
  }
  destroyLoading.value = true
  destroyError.value = false
  try {
    const rows = await archiveDestroyApi.list()
    destroyRequests.value = Array.isArray(rows) ? rows : []
  } catch {
    destroyRequests.value = []
    destroyError.value = true
  } finally {
    destroyLoading.value = false
  }
}

async function loadSupervisions() {
  const request = selectedDestroyRequest.value
  if (!request || !canReadDestroy) {
    supervisions.value = []
    return
  }
  supervisionLoading.value = true
  supervisionError.value = false
  try {
    const rows = await lifecycleApi.supervisions(request.id)
    supervisions.value = Array.isArray(rows) ? rows : []
  } catch {
    supervisions.value = []
    supervisionError.value = true
    ElMessage.warning('监销记录读取失败，请重新打开工作面板')
  } finally {
    supervisionLoading.value = false
  }
}

async function loadDestroyWorkspace() {
  await loadDestroyRequests()
  await loadSupervisions()
}

async function openDestroy() {
  if (!selectedId.value || submitting.value) return
  destroyPlanForm.supervisorIds = []
  destroyPlanForm.method = 'SHRED'
  destroyPlanForm.location = ''
  destroyPlanForm.plannedCount = 1
  destroyPlanForm.opinion = ''
  destroyReceiptForm.receiptNo = ''
  destroyReceiptForm.actualCount = 1
  destroyReceiptForm.receiptFileId = null
  destroyReceiptForm.opinion = ''
  receiptTarget.value = null
  destroyPhase.value = 'idle'
  destroyResult.value = null
  destroyConfirmed.value = false
  panel.value = 'destroy'
  await loadDestroyWorkspace()
  const request = selectedDestroyRequest.value
  if (request?.destroyedAt) {
    destroyPhase.value = 'destroyed'
    destroyResult.value = {
      destroyCode: request.destroyCode,
      destroyedAt: request.destroyedAt,
      archiveCount: destroyArchiveIds(request).length,
      supervisionCount: supervisions.value.length,
    }
  }
}

async function doApproveDestroy(approved) {
  const request = selectedDestroyRequest.value
  if (!request || !canApproveDestroy || !currentUserId.value || submitting.value) return
  let remark = ''
  if (!approved) {
    // 驳回必须留原因：原因写入销毁单并进入时间线，申请人据此补齐后重新申请。
    try {
      const { value } = await ElMessageBox.prompt(
        '驳回后本次销毁申请终止。请填写驳回原因（至少 5 个字），原因将写入销毁时间线。',
        '驳回销毁申请',
        {
          type: 'warning',
          confirmButtonText: '确认驳回',
          cancelButtonText: '取消',
          inputType: 'textarea',
          inputPlaceholder: '如：监销方案未落实，退回补充后重新申请',
          inputValidator: (value) => (value && value.trim().length >= 5 ? true : '驳回原因至少 5 个字'),
        },
      )
      remark = (value || '').trim()
    } catch { return }
  }
  submitting.value = true
  try {
    await archiveDestroyApi.approve(request.id, currentUserId.value, approved, remark)
    ElMessage.success(approved ? '本次复核签署已留痕' : '销毁申请已驳回')
    await loadDestroyWorkspace()
  } catch {
    // 请求拦截器已显示真实失败原因，不改变当前双签状态。
  } finally {
    submitting.value = false
  }
}

async function doPlanDestroy() {
  if (!destroyPlanCanSubmit.value) {
    ElMessage.warning('请填写两名不同监销人、销毁方式、地点和计划件数')
    return
  }
  const request = selectedDestroyRequest.value
  submitting.value = true
  try {
    await lifecycleApi.planSupervision(request.id, {
      supervisorIds: [...new Set(parsedSupervisorIds.value)],
      method: destroyPlanForm.method,
      location: destroyPlanForm.location.trim(),
      plannedCount: destroyPlanForm.plannedCount,
      opinion: destroyPlanForm.opinion.trim(),
    })
    ElMessage.success('监销方案已登记')
    await loadSupervisions()
  } catch {
    // 监销方案未写入时保留表单，便于修正后重试。
  } finally {
    submitting.value = false
  }
}

function openDestroyReceipt(row) {
  if (!row || row.receiptNo || submitting.value) return
  receiptTarget.value = row
  destroyReceiptForm.receiptNo = ''
  destroyReceiptForm.actualCount = row.plannedCount || 1
  destroyReceiptForm.receiptFileId = null
  destroyReceiptForm.opinion = ''
  destroyConfirmed.value = false
}

async function doDestroyReceipt() {
  if (!destroyReceiptCanSubmit.value) {
    ElMessage.warning('请完整填写回执号、实销件数和回执文件')
    return
  }
  submitting.value = true
  try {
    await lifecycleApi.uploadReceipt(receiptTarget.value.id, {
      receiptNo: destroyReceiptForm.receiptNo.trim(),
      actualCount: destroyReceiptForm.actualCount,
      receiptFileId: destroyReceiptForm.receiptFileId,
      opinion: destroyReceiptForm.opinion.trim(),
    })
    ElMessage.success('销毁回执已登记')
    receiptTarget.value = null
    await loadSupervisions()
  } catch {
    // 回执未写入时保留表单，不提前开放执行入口。
  } finally {
    submitting.value = false
  }
}

async function doExecuteDestroy() {
  const request = selectedDestroyRequest.value
  // 入口保持可点击：按钮 disabled 时点下去毫无反馈，测试与现场都无法判断卡在哪一步。
  if (!request || request.approvalStatus !== 'APPROVED' || !request.secondApproverId) {
    ElMessage.warning('销毁申请尚未完成双人复核，不能执行销毁')
    return
  }
  if (request.destroyedAt) {
    ElMessage.warning('该销毁申请已执行，档案处于已销毁终态')
    return
  }
  if (!supervisions.value.length) {
    ElMessage.warning('尚未登记监销方案：请先登记两名监销人、方式、地点与计划件数')
    return
  }
  if (!destroyReceiptReady.value) {
    // 逐项列出缺什么：只给“回执未齐备”现场还得翻四条监销记录才能判断
    const rows = supervisions.value
    const missing = []
    if (!rows.length) missing.push('监销方案（监销人、方式、地点与计划件数）')
    if (rows.some(row => !row.receiptNo)) missing.push('回执号')
    if (rows.some(row => !(Number(row.actualCount) > 0))) missing.push('实销件数')
    if (rows.some(row => !row.receiptFileId)) missing.push('回执文件')
    if (rows.some(row => row.plannedCount != null && Number(row.plannedCount) !== Number(row.actualCount))) {
      missing.push('实销件数与计划一致')
    }
    ElMessage.warning(`销毁前置未齐备，缺：${missing.join('、') || '监销方案或回执'}`)
    return
  }
  if (!destroyConfirmed.value) {
    ElMessage.warning('请先勾选「不可逆执行确认」，再执行销毁')
    return
  }
  try {
    await ElMessageBox.confirm(
      `即将对 ${destroyArchiveIds(request).length} 卷档案执行不可逆销毁，执行后不可撤销。确认继续？`,
      '确认执行销毁',
      { type: 'warning', confirmButtonText: '确认销毁', cancelButtonText: '取消' }
    )
  } catch { return }
  submitting.value = true
  try {
    await archiveDestroyApi.execute(request.id)
  } catch {
    submitting.value = false
    return
  }
  destroyPhase.value = 'destroying'
  await waitForMotion(720)
  try {
    await Promise.all([loadArchiveRows(), loadDestroyWorkspace()])
  } catch {
    ElMessage.warning('销毁已执行，卷架回读失败，请重新选择该档案核对')
  }
  if (destroyError.value) {
    ElMessage.warning('销毁记录回读失败，请重新打开工作面板核对实际销毁时间')
  }
  destroyResult.value = {
    destroyCode: request.destroyCode,
    destroyedAt: selectedDestroyRequest.value?.destroyedAt || null,
    archiveCount: destroyArchiveIds(request).length,
    supervisionCount: supervisions.value.length,
  }
  destroyPhase.value = 'destroyed'
  submitting.value = false
  ElMessage.success('档案已执行销毁，审批与监销记录继续保留')
}

function finishDestroy() {
  panel.value = ''
  receiptTarget.value = null
  destroyPhase.value = 'idle'
  destroyResult.value = null
  destroyConfirmed.value = false
}

async function advanceTo(target) {
  if (!nextStageKeys.value.includes(target)) return
  const labels = { SORTED: '完成整理', ARCHIVING: '提交归档审批', SUBMITTED: '退回整理' }
  if (!canCreate || submitting.value) return
  await runAction(() => lifecycleApi.advance(selectedId.value, {
    target, reason: labels[target] || `推进至${stageLabel(target)}`,
  }), `已推进至${stageLabel(target)}阶段`)
  await loadArchiveRows()
}

async function openScannedArchive(token) {
  scanResolving.value = true
  scanError.value = false
  try {
    const archive = await archiveApi.resolveScan(token)
    if (!archive?.id) throw new Error('扫码结果未找到对应档案')
    await loadBoxes()
    tableData.value = [archive]
    total.value = 1
    selectedId.value = archive.id
    await loadDetail(archive.id)
    const query = { ...route.query }
    delete query.scan
    await router.replace({ path: '/lifecycle', query })
  } catch (error) {
    scanError.value = true
    ElMessage.error(error?.message || '卷标签无效或已过期，请重新获取')
  } finally {
    scanResolving.value = false
  }
}

watch([pageNum, pageSize], loadArchiveRows)
onMounted(async () => {
  const scanToken = typeof route.query.scan === 'string' ? route.query.scan.trim() : ''
  if (scanToken) {
    await openScannedArchive(scanToken)
    return
  }
  const submissionId = Number(route.query.submissionId)
  if (Number.isSafeInteger(submissionId) && submissionId > 0) {
    submissionIdFilter.value = submissionId
    submissionStatusFilter.value = 'ALL'
    await loadSubmissions()
    panel.value = 'intake'
  }
  const status = route.query.status
  if (['RETURNED', 'RECEIVED'].includes(status)) {
    submissionIdFilter.value = null
    submissionStatusFilter.value = status
    await loadSubmissions()
    panel.value = 'intake'
  }
  await Promise.all([loadArchiveRows(), loadBoxes()])
  const archiveId = Number(route.query.archiveId)
  if (!Number.isSafeInteger(archiveId) || archiveId <= 0) return
  const archive = await archiveApi.getById(archiveId)
  if (!archive) return
  tableData.value = [archive]
  total.value = 1
  selectedId.value = archive.id
  await loadDetail(archive.id)
  if (route.query.panel === 'destroy') await openDestroy()
  if (route.query.panel === 'returnArchive') {
    const handover = handovers.value.find(row => sameId(row.id, Number(route.query.handoverId)))
      || handovers.value.find(row => row.action === 'BORROW' && ['APPROVED', 'OVERDUE'].includes(row.status))
    if (handover) openReturnArchive(handover)
  }
})
</script>

<template>
  <div class="lifecycle-board archive-page">
    <header class="archive-page-head">
      <div>
        <h1 class="archive-page-title">档案生命周期工作台</h1>
        <p class="archive-page-subtitle">从收集到销毁，每一卷档案都沿同一条受控流水线流转。</p>
      </div>
      <div class="archive-page-actions">
        <el-button icon="FolderAdd" type="primary" @click="openIntake">收集 / 提交单</el-button>
      </div>
    </header>

    <el-alert v-if="scanResolving" type="info" show-icon :closable="false" title="正在校验卷标签并打开对应档案…" />
    <el-alert v-else-if="scanError" type="error" show-icon :closable="false" title="卷标签无效或已过期，请向档案管理人员重新获取" />

    <div class="lifecycle-layout">
      <section class="archive-panel volume-panel" aria-label="档案卷列表">
        <div class="archive-panel__head">
          <div class="archive-panel__title"><span class="panel-dot" />档案卷架</div>
          <span class="panel-count">{{ total }} 卷</span>
        </div>
        <div class="volume-panel__search">
          <el-input v-model="archiveKeyword" placeholder="凭证号 / 档案号 / 关联单号 / 题名" clearable
                    @keyup.enter="archiveSearch" @clear="archiveSearch">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" plain @click="archiveSearch">查询</el-button>
        </div>
        <div v-loading="listLoading" class="volume-list">
          <button
            v-for="row in tableData"
            :key="row.id"
            type="button"
            class="volume-row"
            :class="{ 'is-selected': row.id === selectedId }"
            :aria-label="`${row.title || row.archiveNo || '未命名案卷'}，${stageLabel(row.lifecycleStage)}阶段`"
            :aria-pressed="row.id === selectedId"
            @click="selectArchive(row)"
          >
            <span class="volume-row__object" aria-hidden="true"><ArchiveVolume
              :title="row.title"
              :archive-no="row.archiveNo"
              :archive-type="archiveTypeLabel(row.archiveType)"
              :archive-year="row.archiveYear"
              :status="row.archiveStatus"
              :carrier-type="row.carrierType"
              :interactive="false"
            /></span>
            <span class="volume-row__info">
              <strong>{{ row.title || row.archiveNo || '未命名案卷' }}</strong>
              <span class="volume-row__no">{{ row.archiveNo || '待生成档案号' }}</span>
              <span class="volume-row__meta">{{ row.archiveYear || '—' }} · {{ archiveTypeLabel(row.archiveType) || '档案' }}</span>
              <span class="volume-row__tags">
                <el-tag :type="stageTagType(row.lifecycleStage)" size="small">{{ stageLabel(row.lifecycleStage) }}</el-tag>
                <span class="policy-chip">{{ policyLabel(row.policyMode) }}</span>
              </span>
            </span>
          </button>
          <div v-if="!listLoading && !tableData.length" class="archive-empty">
            <div class="archive-empty__title">档案卷架还是空的</div>
            <div class="archive-empty__desc">先从会计系统收集提交单，转成档案卷后即可进入生命周期流水线。</div>
            <el-button type="primary" @click="openIntake">开始收集</el-button>
          </div>
        </div>
        <div class="volume-panel__footer"><TablePager :pager="pager" /></div>
      </section>

      <section v-loading="detailLoading" class="archive-panel pipeline-panel" aria-label="生命周期流水线">
        <template v-if="selectedId && stageInfo">
          <div class="archive-panel__head pipeline-head">
            <div>
              <div class="pipeline-kicker">当前档案卷 · {{ selectedArchive?.archiveNo || '档案号待同步' }}</div>
              <h2>{{ selectedArchive?.title || selectedArchive?.archiveNo || '档案卷' }}</h2>
            </div>
            <el-tag :type="stageTagType(stageInfo.stage)" size="large">{{ stageInfo.stageLabel }}</el-tag>
          </div>
          <div class="pipeline-body">
            <StageRail
              :stages="STAGES"
              :active-index="currentStageIndex"
              :locked="true"
              @select="inspectStage"
            />

            <div class="context-strip">
              <div class="context-item">
                <span>归档政策</span>
                <strong>{{ policyLabel(stageInfo.policyMode) }}</strong>
              </div>
              <div class="context-item">
                <span>后端允许的下一步</span>
                <strong>{{ nextStageKeys.map(stageLabel).join(' / ') || '终态' }}</strong>
              </div>
              <div class="context-item context-item--wide">
                <span>载体</span>
                <strong>{{ selectedArchive?.carrierType === 'ELECTRONIC' ? '电子' : selectedArchive?.carrierType === 'PAPER' ? '纸质' : '待确认' }}</strong>
              </div>
            </div>

            <div v-if="stageBeingViewed" class="stage-inspector" role="status">
              <span>阶段说明</span>
              <strong>{{ stageBeingViewed.label }} · {{ stageBeingViewed.desc }}</strong>
              <el-button link type="primary" @click="inspectedStage = null">收起</el-button>
            </div>

            <div class="stage-actions">
              <template v-if="stageInfo.stage === 'SUBMITTED'">
                <div class="action-heading">
                  <div><span class="action-step">01</span><h3>整理卷内文件</h3></div>
                  <p>按件自动拆分档案册与发票册，完成后显式进入整理阶段。</p>
                </div>
                <div class="action-row">
                  <el-button type="primary" :disabled="!canCreate" :loading="submitting" @click="openFascicle">自动分册</el-button>
                  <el-button :disabled="!canCreate || !nextStageKeys.includes('SORTED')" :loading="submitting" @click="advanceTo('SORTED')">完成整理</el-button>
                </div>
                <div class="action-note">分册只生成卷内结构，不会自动改变生命周期；阶段推进仍由服务端校验政策判定结果。</div>
                <div v-if="fascicles.length" class="fascicle-preview" aria-label="已生成分册">
                  <FascicleBook v-for="item in fascicles" :key="item.id" :fascicle="item" />
                </div>
              </template>

              <template v-else-if="stageInfo.stage === 'SORTED'">
                <div class="action-heading">
                  <div><span class="action-step">02</span><h3>套打与装订</h3></div>
                  <p>打印封面形成留痕，纸质分册封册后方可提交归档审批。</p>
                </div>
                <div class="print-types">
                  <button
                    v-for="item in PRINT_TYPES"
                    :key="item.value"
                    type="button"
                    :aria-label="`套打${item.label}`"
                    @click="openPrint(item.value)"
                  >
                    <span class="print-sheet" :class="`print-sheet--${item.value.toLowerCase()}`" aria-hidden="true"><i /><i /><i /></span>
                    <span>{{ item.label }}</span>
                    <small>{{ ({ BILL_COVER: '单据封面', VOUCHER: '凭证目录', ARCHIVE_COVER: '封册依据', FASCICLE_LIST: '分册目录', INVOICE_LIST: '发票目录' })[item.value] }}</small>
                  </button>
                </div>
                <div class="binding-progress" aria-label="套打与封册进度">
                  <span><i :style="{ width: `${fascicles.length ? printedCoverCount / fascicles.length * 100 : 0}%` }" /></span>
                  <b>封面 {{ printedCoverCount }} / {{ fascicles.length }}</b>
                  <b>封册 {{ sealedCount }} / {{ fascicles.length }}</b>
                </div>
                <div class="sub-panel">
                  <div class="sub-head"><span>实体分册</span><span>{{ fascicles.length }} 册</span></div>
                  <div v-if="fascicles.length" class="fascicle-preview fascicle-preview--bind" aria-label="实体分册装订台">
                    <div v-for="item in fascicles" :key="item.id" class="fascicle-bind-item">
                      <FascicleBook :fascicle="item" :sealing="sealingId === item.id" />
                      <el-button
                        link
                        type="primary"
                        size="small"
                        :loading="sealingId === item.id"
                        :disabled="!canCreate || submitting || item.sealed === 1 || !item.coverPrintedAt"
                        @click="doSeal(item)"
                      >{{ item.sealed === 1 ? '已锁定' : item.coverPrintedAt ? '装订封册' : '先打印封面' }}</el-button>
                    </div>
                  </div>
                  <div v-else class="action-note">当前还没有实体分册，请返回整理阶段完成自动分册。</div>
                </div>
                <div class="action-row action-row--end">
                  <el-button type="primary" :disabled="!canCreate || !readyToArchive || !nextStageKeys.includes('ARCHIVING')" :loading="submitting" @click="advanceTo('ARCHIVING')">提交归档审批</el-button>
                </div>
                <div class="action-note">{{ readyToArchive ? '归档条件已具备，提交后由审批流程接管。' : '请先打印封面并封册全部纸质分册；电子卷可直接提交。' }}</div>
              </template>

              <template v-else-if="stageInfo.stage === 'ARCHIVING'">
                <div class="approval-review" :class="{ 'is-approved': approvalPassed }">
                  <div class="approval-review__object">
                    <ArchiveVolume
                      :title="selectedArchive?.title"
                      :archive-no="selectedArchive?.archiveNo"
                      :archive-type="archiveTypeLabel(selectedArchive?.archiveType)"
                      :archive-year="selectedArchive?.archiveYear"
                      :carrier-type="selectedArchive?.carrierType"
                      :interactive="false"
                    />
                    <span class="approval-review__stamp">{{ approvalPassed ? '准' : '审' }}</span>
                  </div>
                  <div class="approval-review__content">
                    <div class="approval-review__head">
                      <span>归档审批</span>
                      <el-tag :type="approvalPassed ? 'success' : 'warning'" size="small">{{ approvalPassed ? '已通过' : '审批中' }}</el-tag>
                    </div>
                    <h3>{{ approvalPassed ? (isElectronic ? '审批通过，电子档案可直接入柜' : '审批通过，等待实物入柜') : '案卷正在归档审批' }}</h3>
                    <p>{{ approvalPassed ? (isElectronic ? '电子档案存放于系统存储，不占用实体库位；确认后直接完成入柜。' : '选择已分配库位的档案盒，完成案卷入盒、封盒与货架落位。') : '服务端确认审批结果与允许的下一步后，才会开放实物入柜。' }}</p>
                    <dl class="approval-checks">
                      <div><dt>档案载体</dt><dd>{{ selectedArchive?.carrierType === 'ELECTRONIC' ? '电子' : selectedArchive?.carrierType === 'PAPER' ? '纸质' : '待确认' }}</dd></div>
                      <div><dt>实体分册</dt><dd>{{ fascicles.length ? `${sealedCount} / ${fascicles.length} 已封册` : selectedArchive?.carrierType === 'ELECTRONIC' ? '电子卷无需分册' : '尚未生成' }}</dd></div>
                      <div><dt>归档政策</dt><dd>{{ policyLabel(stageInfo.policyMode) }}</dd></div>
                    </dl>
                  </div>
                </div>
                <div v-if="approvalPassed" class="approval-release" role="status">
                  <span>准</span><div><strong>归档审批已通过</strong><small>{{ isElectronic ? '电子档案确认后直接完成入柜，不校验实体盒位。' : '当前阶段允许推进至在架，入库时将重新校验档案盒与库位状态。' }}</small></div>
                </div>
                <div v-if="approvalPassed" class="action-row">
                  <el-button v-if="isElectronic" type="primary" :disabled="!canCreate || submitting" @click="doShelveElectronic">完成入柜（电子存储）</el-button>
                  <el-button v-else type="primary" :disabled="!canCreate || submitting" @click="openBox">分配盒位并入柜</el-button>
                </div>
                <div v-else class="action-note">审批尚未放行，不能提前装盒或推进生命周期。</div>
              </template>

              <template v-else-if="stageInfo.stage === 'SHELVED'">
                <div class="action-heading">
                  <div><span class="action-step">04</span><h3>在架利用</h3></div>
                  <p>{{ isElectronic ? '电子档案存放于系统存储，可通过电子查阅授权使用。' : '档案已绑定实体盒位，可发起实物借阅并跟踪交接。' }}</p>
                </div>
                <div class="rack-location-card" aria-label="当前存放位置">
                  <div class="rack-location-card__head">
                    <div><span>{{ isElectronic ? '存放位置' : '实物位置' }}</span><strong>{{ currentLocationText }}</strong></div>
                    <el-tag type="success" size="small">已在架</el-tag>
                  </div>
                  <dl v-if="!isElectronic" class="rack-location-stats">
                    <div><dt>库房 / 区域</dt><dd>{{ currentArchiveLocation?.areaName || '待登记' }}</dd></div>
                    <div><dt>货架 / 排 / 列 / 层</dt><dd>{{ currentArchiveLocation?.shelfCode || '待登记' }} / {{ currentArchiveLocation?.rowNo ?? '—' }} / {{ currentArchiveLocation?.colNo ?? '—' }} / {{ currentArchiveLocation?.layerNo ?? '—' }}</dd></div>
                    <div><dt>档案盒</dt><dd>{{ currentArchiveLocation?.boxNo || '档案盒号待同步' }}</dd></div>
                    <div><dt>盒内纸质件数</dt><dd>{{ shelvedBox?.volumeCount ?? '—' }} 件</dd></div>
                    <div><dt>库位占用</dt><dd>{{ currentShelf?.usedCount ?? '—' }} / {{ currentShelf?.capacity ?? '—' }} 盒</dd></div>
                    <div><dt>封盒状态</dt><dd>{{ shelvedBox?.status === 'SEALED' ? '已封盒' : '未封盒' }}</dd></div>
                  </dl>
                  <p v-if="isElectronic" class="action-note">{{ hasActivePaperCopy ? '电子原件存放于系统存储；纸质副本按盒位保管，明细见下方载体构成。' : '电子档案存放于系统存储，不占用库房、货架与档案盒。' }}</p>
                </div>
                <div class="sub-panel carrier-panel">
                  <div class="sub-head">
                    <span>载体构成</span>
                    <span class="carrier-panel__toolbar">
                      <el-button
                        v-if="!hasActivePaperCopy" size="small"
                        :disabled="!canCreate || submitting" @click="openCarrierDialog('paper')"
                      >登记纸质副本</el-button>
                      <el-button
                        v-if="!isElectronic && !hasActiveDigitizedCopy" size="small"
                        :disabled="!canCreate || submitting" @click="openCarrierDialog('electronic')"
                      >登记数字化副本</el-button>
                    </span>
                  </div>
                  <div class="carrier-list">
                    <article
                      v-for="row in carriers" :key="row.id" class="carrier-row"
                      :class="{ 'is-withdrawn': row.status === 'WITHDRAWN' || row.status === 'DISPOSED' }"
                    >
                      <div class="carrier-row__head">
                        <el-tag :type="carrierRoleTagType(row.carrierRole, row.status)" size="small" effect="plain">{{ carrierRoleLabel(row.carrierRole) }}</el-tag>
                        <span class="carrier-row__type">{{ row.carrierType === 'ELECTRONIC' ? '电子' : '纸质' }}</span>
                        <el-tag v-if="row.status !== 'ACTIVE'" type="warning" size="small" effect="plain">{{ carrierStatusLabel(row.status) }}</el-tag>
                      </div>
                      <div class="carrier-row__body">
                        <strong>{{ carrierLocationLabel(row) }}</strong>
                        <small v-if="row.carrierType === 'PAPER'">装盒状态：{{ row.boxId ? (row.boxNo || '盒号待同步') : '未装盒' }}</small>
                        <small v-else>备份介质 / 周期：{{ carrierBackupLabel(row) || '待补充' }}</small>
                        <small v-if="row.remark">{{ row.remark }}</small>
                      </div>
                      <div v-if="row.status !== 'WITHDRAWN' && row.status !== 'DISPOSED' && row.carrierRole !== 'ORIGINAL'" class="carrier-row__ops">
                        <el-button
                          v-if="row.carrierType === 'PAPER' && !row.boxId" size="small"
                          :disabled="!canCreate || submitting" @click="openCarrierDialog('bind', row)"
                        >装盒</el-button>
                        <el-button
                          v-if="row.carrierType === 'PAPER' && row.boxId" size="small"
                          :disabled="!canCreate || submitting" @click="doCarrierUnbind(row)"
                        >出盒</el-button>
                        <el-button
                          v-if="row.remark && row.remark.includes('迁移')" size="small"
                          :disabled="!canCreate || submitting" @click="doCarrierConfirm(row)"
                        >确认存在</el-button>
                        <el-button
                          size="small" type="danger" plain
                          :disabled="!canCreate || submitting" @click="doCarrierWithdraw(row)"
                        >撤销</el-button>
                      </div>
                      <div v-else-if="row.carrierRole === 'ORIGINAL' && row.carrierType === 'ELECTRONIC' && row.status !== 'WITHDRAWN' && row.status !== 'DISPOSED'" class="carrier-row__ops">
                        <el-button size="small" :disabled="!canCreate || submitting" @click="openCarrierDialog('storage', row)">维护存储信息</el-button>
                      </div>
                    </article>
                  </div>
                  <div v-if="!carriers.length" class="action-note">载体信息尚未同步，请刷新后重试。</div>
                </div>
                <div v-if="!isElectronic" class="action-row box-op-row">
                  <el-button :disabled="!canCreate || submitting || shelvedBox?.status === 'SEALED'" @click="openChangeBox">换盒 / 移库</el-button>
                  <el-button :disabled="!canCreate || submitting || shelvedBox?.status === 'SEALED'" @click="doUnbindBox">出盒</el-button>
                  <!-- 已封盒时封盒动作不再成立，按状态隐藏入口（置灰按钮会被当成「可点但没反应」） -->
                  <el-button v-if="shelvedBox && shelvedBox.status !== 'SEALED'" :disabled="!canCreate || submitting" @click="doSealBox">封盒</el-button>
                  <span v-if="shelvedBox?.status === 'SEALED'" class="action-note-inline">已封盒，需管理员拆封后才能换盒或出盒</span>
                </div>
                <div v-if="!isElectronic" v-loading="boxesLoading" class="shelved-placement">
                  <ShelfPlacement
                    v-if="shelvedBox && currentShelf"
                    :shelf="currentShelf"
                    :boxes="boxes"
                    :target-box-id="shelvedBox.id"
                    :volume="selectedArchive"
                    phase="shelved"
                    :show-source="false"
                  />
                  <div v-else-if="!boxesLoading" class="action-note">实体盒或库位信息尚未同步，请刷新卷架后重试。</div>
                </div>
                <div v-if="!isElectronic && boxingHistory.length" class="sub-panel boxing-history">
                  <div class="sub-head"><span>装箱入柜留痕</span><span>{{ boxingHistory.length }} 条</span></div>
                  <div class="boxing-history__list">
                    <div v-for="row in boxingHistory.slice(0, 6)" :key="row.id">
                      <span class="boxing-history__action">{{ boxingActionLabel(row.action) }}</span>
                      <div><strong>{{ recordedLocationText(row) }}</strong><small>{{ row.boxNo || '档案盒号待同步' }} · {{ row.actedAt || '时间待同步' }}</small></div>
                    </div>
                  </div>
                </div>
                <div class="action-row">
                  <el-button type="primary" :disabled="!canCreate || selectedArchive?.carrierType !== 'PAPER' || submitting" @click="openBorrow">实物借出</el-button>
                  <el-button :disabled="!canCreate || selectedArchive?.carrierType !== 'PAPER' || submitting" @click="openTransfer">发起实物转移</el-button>
                </div>
                <div v-if="selectedArchive?.carrierType !== 'PAPER'" class="action-note">电子档案请通过电子查阅授权使用，不办理实物借出。</div>
              </template>

              <template v-else-if="stageInfo.stage === 'IN_USE'">
                <div class="stage-state stage-state--borrowed" :class="{ 'is-overdue': isOverdue(activeBorrow) }">
                  <span class="state-object"><span class="borrowed-tag">{{ isOverdue(activeBorrow) ? '逾' : '借' }}</span></span>
                  <div>
                    <h3>{{ isOverdue(activeBorrow) ? '实物借阅已逾期' : '实物利用中' }}</h3>
                    <p>{{ isOverdue(activeBorrow) ? '应还时间已过，请尽快办理归还并核验实物状况。' : '档案盒已离架；归还后回原货位，并保留完整交接时间线。' }}</p>
                  </div>
                </div>
                <div v-if="activeBorrow" class="borrow-summary" aria-label="当前借出交接摘要">
                  <dl class="rack-location-stats">
                    <div><dt>交接单号</dt><dd>{{ activeBorrow.handoverNo }}</dd></div>
                    <div><dt>接收方</dt><dd>{{ activeBorrow.toParty || '—' }}</dd></div>
                    <div><dt>领用人</dt><dd>{{ activeBorrow.custodianName || '领用人信息待同步' }}</dd></div>
                    <div><dt>应还时间</dt><dd>{{ formatDateTime(activeBorrow.dueAt) }}</dd></div>
                    <div><dt>实际借出</dt><dd>{{ formatDateTime(activeBorrow.actualAt) }}</dd></div>
                    <div><dt>原实物位置</dt><dd>{{ borrowLocationText }}</dd></div>
                    <div><dt>档案盒</dt><dd>{{ borrowArchiveLocation?.boxNo || '档案盒号待同步' }}</dd></div>
                    <div><dt>交接状态</dt><dd>{{ handoverStatusLabel(activeBorrow.status) }}</dd></div>
                  </dl>
                </div>
                <div v-loading="boxesLoading" class="borrowed-placement">
                  <ShelfPlacement
                    v-if="borrowBox"
                    :shelf="borrowShelf"
                    :boxes="boxes"
                    :target-box-id="borrowBox.id"
                    :volume="selectedArchive"
                    phase="borrowed"
                    :show-source="false"
                  />
                  <div v-else-if="!boxesLoading" class="action-note">原档案盒信息尚未同步，仍可按交接单登记归还。</div>
                </div>
                <div class="action-row">
                  <el-button type="primary" :disabled="!canCreate || !activeBorrow || submitting" @click="openReturnArchive(activeBorrow)">登记归还</el-button>
                </div>
                <div class="action-note">借出中禁止重复借出、入柜与销毁；归还状况异常时必须填写处理备注。</div>
              </template>

              <template v-else-if="stageInfo.stage === 'DISPOSING'">
                <div class="stage-state stage-state--danger">
                  <span class="state-object"><span class="destroy-stamp">鉴</span></span>
                  <div>
                    <h3>{{ selectedDestroyRequest?.approvalStatus === 'REJECTED' ? '销毁申请已驳回' : '销毁鉴定与监销中' }}</h3>
                    <p>完成双人复核、监销方案和回执登记后，才能执行不可逆销毁。</p>
                  </div>
                </div>
                <div v-if="selectedDestroyRequest" class="destroy-summary">
                  <div><span>销毁申请</span><strong>{{ selectedDestroyRequest.destroyCode || '申请编号待同步' }}</strong></div>
                  <div><span>审批状态</span><strong>{{ destroyStatusLabel(selectedDestroyRequest.approvalStatus) }}</strong></div>
                  <div><span>保管期至</span><strong>{{ selectedArchive?.destroyDate || '待同步' }}</strong></div>
                  <div><span>监销回执</span><strong>{{ destroyReceiptReady ? '已齐备' : '未齐备' }}</strong></div>
                </div>
                <div v-else-if="!destroyLoading && !destroyError" class="action-note">未找到当前档案的销毁申请，请先在鉴定销毁页发起申请。</div>
                <div class="action-row">
                  <el-button type="danger" :disabled="!canReadDestroy || !selectedDestroyRequest || submitting" @click="openDestroy">监销与回执</el-button>
                  <el-button v-if="selectedDestroyRequest?.approvalStatus === 'REJECTED' && nextStageKeys.includes('SHELVED')" :disabled="!canCreate || submitting" @click="advanceTo('SHELVED')">结束鉴定并返回在架</el-button>
                </div>
              </template>

              <template v-else-if="stageInfo.stage === 'DISPOSED'">
                <div class="stage-state stage-state--done">
                  <span class="state-object"><span class="destroy-stamp">毁</span></span>
                  <div><h3>已销毁 · 终态</h3><p>审批、监销、回执和实际销毁时间均保留，不再允许阶段跃迁。</p></div>
                </div>
                <div v-if="selectedDestroyRequest" class="destroy-summary">
                  <div><span>销毁申请</span><strong>{{ selectedDestroyRequest.destroyCode || '申请编号待同步' }}</strong></div>
                  <div><span>实际销毁</span><strong>{{ formatDateTime(selectedDestroyRequest.destroyedAt) }}</strong></div>
                  <div><span>监销记录</span><strong>{{ supervisions.length }} 条</strong></div>
                </div>
                <div class="action-row"><el-button :disabled="!canReadDestroy || !selectedDestroyRequest" @click="openDestroy">查看销毁记录</el-button></div>
              </template>

              <template v-else>
                <div class="stage-state stage-state--done">
                  <span class="state-object"><span class="approval-stamp">终</span></span>
                  <div><h3>已到达终态</h3><p>该档案已完成生命周期，不再允许阶段跃迁。</p></div>
                </div>
              </template>
            </div>

            <div v-if="['SHELVED', 'IN_USE'].includes(stageInfo.stage) && handoverTimeline.length" class="sub-panel handover-timeline">
              <div class="sub-head"><span>实物交接时间线</span><span>{{ handoverTimeline.length }} 次交接</span></div>
              <ol>
                <li v-for="row in handoverTimeline" :key="row.id" :class="`is-${row.action.toLowerCase()}`">
                  <span class="handover-timeline__point">{{ ({ BORROW: '出', RETURN: '还', TRANSFER: '转' })[row.action] || '交' }}</span>
                  <div class="handover-timeline__content">
                    <header>
                      <strong>{{ handoverActionLabel(row.action) }} · {{ row.handoverNo }}</strong>
                      <el-tag :type="isOverdue(row) ? 'danger' : row.status === 'COMPLETED' ? 'success' : 'warning'" size="small">{{ isOverdue(row) ? '已逾期' : handoverStatusLabel(row.status) }}</el-tag>
                    </header>
                    <p>{{ row.fromParty || '档案室' }} <span>→</span> {{ row.toParty || '接收方待同步' }} · {{ recordedLocationText(row) }}</p>
                    <dl>
                      <div><dt>实际交接</dt><dd>{{ formatDateTime(row.actualAt) }}</dd></div>
                      <div v-if="row.action === 'BORROW'"><dt>应还时间</dt><dd>{{ formatDateTime(row.dueAt) }}</dd></div>
                      <div v-if="row.action === 'RETURN'"><dt>归还状况</dt><dd>{{ returnConditionLabel(row.conditionCheck) }}</dd></div>
                      <div v-if="row.custodianId"><dt>经办 / 领用</dt><dd>{{ row.custodianName || '人员信息待同步' }}</dd></div>
                    </dl>
                    <small v-if="row.remark">备注：{{ row.remark }}</small>
                    <el-button v-if="row.action === 'TRANSFER'" size="small" icon="Printer" @click="printHandover(row)">打印交接单</el-button>
                  </div>
                </li>
              </ol>
            </div>

            <div v-if="printJobs.length" class="sub-panel history-panel">
              <div class="sub-head"><span>最近打印留痕</span><span>{{ printJobs.length }} 条</span></div>
              <div class="print-history">
                <div v-for="job in printJobs.slice(0, 4)" :key="job.id">
                  <strong>{{ job.printNo }}</strong>
                  <span>{{ PRINT_TYPES.find(item => item.value === job.printType)?.label || job.printType }}</span>
                  <span>{{ job.copies }} 份 · {{ job.printedAt || '时间待同步' }}</span>
                </div>
              </div>
            </div>
          </div>
        </template>
        <div v-else-if="detailError" class="archive-empty">
          <div class="archive-empty__title">无法读取生命周期</div>
          <div class="archive-empty__desc">请确认当前账号具有档案读取权限，然后重新选择该卷。</div>
          <el-button @click="loadDetail(selectedId)">重试</el-button>
        </div>
        <div v-else class="archive-empty">
          <div class="archive-empty__title">选择一卷档案</div>
          <div class="archive-empty__desc">从左侧卷架选择案卷，查看阶段、政策模式和当前可执行动作。</div>
        </div>
      </section>
    </div>

    <WorkPanel v-model="panelVisible" :title="panelTitle" :size="panelSize">
      <template v-if="panel === 'intake'">
        <div class="intake-workspace">
          <section class="intake-pull" aria-label="拉取待归档单据">
            <div class="intake-section-head">
              <div><span class="intake-step">01</span><div><strong>接收单据</strong><span>从业务系统拉取待归档单据</span></div></div>
              <span class="intake-count">{{ submissions.length }} 份提交单</span>
            </div>
            <div class="intake-pull__form">
              <el-select v-model="intakeSource" aria-label="拉取来源" style="width: 220px">
                <el-option v-for="item in SOURCE_TYPES" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
              <el-input-number v-model="intakeYear" :min="2000" :max="2100" controls-position="right" aria-label="拉取年度" />
              <el-button type="primary" icon="FolderAdd" :disabled="!canCreate" :loading="submitting" @click="doPull">拉取单据</el-button>
            </div>
          </section>

          <section class="intake-tray-zone" aria-label="提交单托盘">
            <div class="intake-section-head">
              <div><span class="intake-step">02</span><div><strong>整理托盘</strong><span>勾选纸张单据，聚合成档案卷</span></div></div>
              <div class="intake-stats">
                <span><b>{{ pendingSubmissions.length }}</b> 待整理</span>
                <span><b>{{ convertedSubmissions.length }}</b> 已成卷</span>
                <span><b>{{ returnedSubmissions.length }}</b> 已退回</span>
              </div>
            </div>
            <div class="intake-filters">
              <el-select v-model="submissionSourceFilter" clearable placeholder="全部来源" aria-label="筛选来源" style="width: 180px">
                <el-option v-for="item in SOURCE_TYPES" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
              <el-select v-model="submissionStatusFilter" aria-label="筛选状态" style="width: 130px">
                <el-option label="全部状态" value="ALL" />
                <el-option label="待整理" value="RECEIVED" />
                <el-option label="已检核" value="CHECKED" />
                <el-option label="已成卷" value="CONVERTED" />
                <el-option label="已退回" value="RETURNED" />
                <el-option label="已驳回" value="REJECTED" />
              </el-select>
              <el-input-number v-model="submissionYearFilter" clearable :min="2000" :max="2100" controls-position="right" placeholder="全部年度" aria-label="筛选年度" style="width: 145px" />
              <span class="intake-filter-result">{{ filteredSubmissions.length }} 份</span>
            </div>

            <div v-loading="submissionsLoading" class="intake-results">
              <div v-if="pendingSubmissions.length" class="submission-tray">
                <div class="tray-ruler" aria-hidden="true" />
                <div class="tray-select-all">
                  <el-checkbox :model-value="allPendingSelected" :disabled="batchConverting || !canCreate" @change="toggleAllSubmissions">全选当前待整理单据</el-checkbox>
                  <span>纸张进入托盘后可批量转卷</span>
                </div>
                <div class="submission-papers">
                  <article
                    v-for="(row, index) in pendingSubmissions"
                    :key="row.id"
                    class="submission-sheet"
                    :class="{ 'is-selected': selectedSubmissionIds.includes(row.id), 'is-converting': convertingIds.includes(row.id), 'is-failed': failedConversionIds.includes(row.id) }"
                    :style="{ '--sheet-turn': `${(index % 3 - 1) * 0.7}deg` }"
                  >
                    <el-checkbox
                      class="submission-sheet__check"
                      :model-value="selectedSubmissionIds.includes(row.id)"
                      :disabled="batchConverting || !canCreate"
                      :aria-label="`选择提交单 ${row.submissionNo}`"
                      @change="toggleSubmission(row)"
                    />
                    <div class="submission-sheet__top"><span>{{ sourceLabel(row.sourceType) }}</span><span>{{ row.archiveYear }} 年</span></div>
                    <h3>{{ row.title || row.bizNo || '未命名单据' }}</h3>
                    <strong>{{ row.submissionNo }}</strong>
                    <p>业务单号 {{ row.bizNo || '—' }}</p>
                    <div class="submission-sheet__status"><span>{{ submissionStatusLabel(row.status) }}</span><span>{{ policyLabel(row.policyMode) }}</span></div>
                    <div class="submission-sheet__lines" aria-hidden="true"><i /><i /><i /></div>
                    <div v-if="convertingIds.includes(row.id)" class="submission-sheet__motion" role="status">正在归卷</div>
                    <div v-else-if="failedConversionIds.includes(row.id)" class="submission-sheet__motion submission-sheet__motion--failed" role="status">转换未完成</div>
                    <div class="submission-sheet__actions">
                      <el-button link size="small" icon="Paperclip" @click="openAttachments(row)">附件</el-button>
                      <el-button link type="primary" size="small" :disabled="!canCreate || batchConverting" @click="doConvert(row)">审核通过并自动归档</el-button>
                      <el-button link type="danger" size="small" :disabled="!canCreate || batchConverting" @click="openReturn(row)">退回</el-button>
                    </div>
                  </article>
                </div>
              </div>

              <div v-if="convertedSubmissions.length" class="submission-track submission-track--converted">
                <div class="track-head"><span class="track-icon">卷</span><div><strong>已成卷轨道</strong><span>提交单已转入正式档案卷</span></div><b>{{ convertedSubmissions.length }}</b></div>
                <div class="track-items">
                  <div v-for="row in convertedSubmissions" :key="row.id" class="track-item">
                    <span class="track-paper" aria-hidden="true" /><span class="track-arrow" aria-hidden="true">→</span><ArchiveVolume :interactive="false" :title="row.title" :archive-no="row.archiveNo || '档案号待同步'" />
                    <div><strong>{{ row.submissionNo }}</strong><span>{{ row.bizNo }} · {{ sourceLabel(row.sourceType) }}</span></div>
                    <el-button link size="small" icon="Paperclip" @click="openAttachments(row)">附件</el-button>
                  </div>
                </div>
              </div>

              <div v-if="returnedSubmissions.length" class="submission-track submission-track--returned">
                <div class="track-head"><span class="track-icon">退</span><div><strong>退回轨道</strong><span>单据已退回提交人，不进入档案卷</span></div><b>{{ returnedSubmissions.length }}</b></div>
                <div class="return-items">
                  <div v-for="row in returnedSubmissions" :key="row.id" class="return-item">
                    <span class="return-stamp">{{ submissionStatusLabel(row.status) }}</span>
                    <div><strong>{{ row.submissionNo }} · {{ row.bizNo || '无业务单号' }}</strong><p>{{ row.returnReason || '退回原因待同步' }}</p></div>
                  </div>
                </div>
              </div>

              <el-empty v-if="submissionsError" description="提交单读取失败，请重试" :image-size="76">
                <el-button @click="loadSubmissions">重新读取</el-button>
              </el-empty>
              <el-empty v-else-if="!submissionsLoading && !filteredSubmissions.length" description="当前筛选条件下暂无提交单" :image-size="76" />
            </div>
          </section>
        </div>
      </template>

      <form v-else-if="panel === 'return'" id="lifecycle-return-form" class="panel-form" @submit.prevent="doReturn">
        <p class="panel-form__lead">提交单 <strong>{{ returnTarget?.submissionNo }}</strong> 将退回提交人，请填写原因。</p>
        <el-form-item label="退回原因" label-position="top">
          <el-input v-model="returnReason" type="textarea" :rows="4" maxlength="500" show-word-limit placeholder="必填，将随退回结果通知提交人" />
        </el-form-item>
      </form>

      <section v-else-if="panel === 'fascicle'" class="fascicle-workspace" aria-label="自动分册与实体装订台">
        <div class="fascicle-toolbar">
          <div><span>当前档案卷</span><strong>{{ selectedArchive?.title || fascicleArchiveNo }}</strong><small>{{ fascicleArchiveNo }}</small></div>
          <div class="fascicle-toolbar__stats"><span><b>{{ archiveItems.length }}</b> 件</span><span><b>{{ fasciclePreview.length }}</b> 册</span></div>
        </div>
        <div class="fascicle-controls">
          <label for="items-per-fascicle">每册件数</label>
          <el-input-number id="items-per-fascicle" v-model="form.itemsPerFascicle" :min="1" :max="500" controls-position="right" />
          <p>件号按顺序分叠，页码从上一册末页之后连续编排。</p>
        </div>
        <div v-if="hasSealedFascicles" class="fascicle-lock-note" role="status">
          <el-icon><Lock /></el-icon><span>已有分册装订封册，原分册结构已锁定，不能重新生成。</span>
        </div>

        <div v-loading="fascicleWorkspaceLoading" class="fascicle-workspace__body">
          <template v-if="!fascicleWorkspaceError">
            <div class="fascicle-section-head">
              <div><span class="intake-step">叠</span><div><strong>纸张分叠预览</strong><span>每叠对应一册，生成前即可核对件与页码</span></div></div>
              <span>{{ archiveItems.length }} 件 → {{ fasciclePreview.length }} 册</span>
            </div>
            <div v-if="fasciclePreview.length" class="fascicle-groups">
              <section v-for="group in fasciclePreview" :key="group.seqNo" class="split-group" :aria-label="`${group.fascicleNo} 分册预览`">
                <header class="split-group__head">
                  <span class="split-group__no">F{{ String(group.seqNo).padStart(2, '0') }}</span>
                  <div><strong>{{ group.fascicleNo }}</strong><span>{{ group.fascicleType === 'INVOICE' ? '发票分册' : '档案分册' }} · {{ group.itemCount }} 件</span></div>
                  <span class="split-group__pages">页码 {{ group.pageFrom }}–{{ group.pageTo }}</span>
                </header>
                <div class="split-group__ruler" aria-hidden="true" />
                <div class="sorting-papers">
                  <article v-for="item in group.items" :key="item.id" class="sorting-sheet">
                    <div class="sorting-sheet__top"><span>件 {{ String(item.seqNo).padStart(2, '0') }}</span><span>{{ item.pageCount || 0 }} 页</span></div>
                    <h3>{{ item.title || item.billNo || '未命名件' }}</h3>
                    <p>{{ item.billNo || item.voucherNo || '无来源单号' }}</p>
                    <div class="sorting-sheet__folio" aria-hidden="true"><i /><i /></div>
                  </article>
                </div>
                <div v-if="splitting" class="split-group__motion" role="status"><span />正在按此分叠装订</div>
              </section>
            </div>
            <el-empty v-else-if="!fascicleWorkspaceLoading" description="卷内还没有可整理的件" :image-size="76" />

            <div v-if="fascicles.length" class="bound-results">
              <div class="fascicle-section-head">
                <div><span class="intake-step">册</span><div><strong>已生成实体册</strong><span>封面打印后才能装订，封册后结构锁定</span></div></div>
                <span>{{ fascicles.length }} 册</span>
              </div>
              <div class="bound-results__grid">
                <div v-for="item in fascicles" :key="item.id" class="bound-result">
                  <FascicleBook :fascicle="item" :sealing="sealingId === item.id" />
                  <el-button
                    link
                    type="primary"
                    size="small"
                    :loading="sealingId === item.id"
                    :disabled="!canCreate || submitting || item.sealed === 1 || !item.coverPrintedAt"
                    @click="doSeal(item)"
                  >{{ item.sealed === 1 ? '已装订锁定' : item.coverPrintedAt ? '装订封册' : '等待打印封面' }}</el-button>
                </div>
              </div>
            </div>
          </template>
          <el-empty v-else description="分册工作台读取失败，请重试" :image-size="76">
            <el-button @click="loadFascicleWorkspace">重新读取</el-button>
          </el-empty>
        </div>
      </section>

      <section v-else-if="panel === 'print'" class="print-workspace" aria-label="打印套打工作台">
        <div class="print-toolbar">
          <div><span>当前档案卷</span><strong>{{ selectedArchive?.title || printData?.archive?.archiveNo || '档案卷' }}</strong><small>{{ printData?.archive?.archiveNo || fascicleArchiveNo }}</small></div>
          <span class="print-template"><i />{{ printTypeLabel }} · 标准模板</span>
        </div>

        <div class="print-bench">
          <section class="print-preview-zone" aria-label="套打内容预览">
            <div class="print-zone-head"><div><span class="intake-step">览</span><div><strong>套打预览</strong><span>内容来自当前档案与目标分册</span></div></div><span>A4 · 单页</span></div>
            <div v-loading="printLoading" class="print-preview-stage">
              <PrintDocument v-if="printData && !printError" :data="printData" :print-type="form.printType" :fascicle="selectedPrintFascicle" :type-label="printTypeLabel" />
              <el-empty v-else-if="printError" description="套打数据读取失败，请重试" :image-size="70"><el-button @click="loadPrintData">重新读取</el-button></el-empty>
              <div v-else class="print-preview-placeholder"><span /><span /><span /></div>
            </div>
          </section>

          <aside class="print-control-zone" aria-label="打印参数">
            <div class="print-machine" :class="`is-${printPhase}`" aria-hidden="true">
              <div class="print-machine__top"><span /><i /><i /></div>
              <div class="print-machine__slot"><b v-if="printPhase === 'feeding'" /></div>
              <div class="print-machine__tray"><i v-for="n in printStackLayers" :key="n" /></div>
              <div class="print-machine__light" />
            </div>
            <div class="print-machine-status" role="status">
              <span :class="{ 'is-active': printing }" />
              {{ ({ idle: '设备就绪', feeding: '正在走纸套打', printed: '打印完成 · 已留痕' })[printPhase] }}
            </div>
            <el-form label-position="top" :disabled="printing">
              <el-form-item label="打印类型" label-position="top">
                <el-select id="print-type" :model-value="form.printType" aria-label="打印类型" style="width: 100%" @change="changePrintType">
                  <el-option v-for="item in PRINT_TYPES" :key="item.value" :label="item.label" :value="item.value" />
                </el-select>
              </el-form-item>
              <el-form-item label="目标分册" label-position="top">
                <el-select id="print-fascicle" :model-value="form.fascicleId" aria-label="目标分册" clearable style="width: 100%" :placeholder="form.printType === 'VOUCHER' ? '整卷凭证目录' : '整卷打印'" @change="changePrintFascicle">
                  <el-option v-for="item in fascicles" :key="item.id" :label="`${item.fascicleNo} · ${item.itemCount} 件`" :value="item.id" />
                </el-select>
              </el-form-item>
              <el-form-item label="份数" label-position="top"><el-input-number id="print-copies" v-model="form.copies" aria-label="打印份数" :min="1" :max="100" controls-position="right" style="width: 100%" /></el-form-item>
            </el-form>
            <div v-if="['ARCHIVE_COVER', 'BILL_COVER'].includes(form.printType)" class="panel-hint">封面必须指定实体分册，打印成功后该册才具备装订封册条件。</div>
            <div v-else class="panel-hint">清单按当前范围生成，打印结果会进入卷内打印留痕。</div>
            <div v-if="printPhase === 'printed'" class="print-receipt" role="status">
              <span>打印批次</span><strong>{{ printResult }}</strong><small>{{ form.copies }} 份 · {{ printTypeLabel }} · 已完成</small>
              <el-button size="small" @click="resetPrintPhase">继续打印</el-button>
            </div>
          </aside>
        </div>
      </section>

      <form v-else-if="panel === 'box'" id="lifecycle-box-form" class="box-workspace" @submit.prevent="doShelve">
        <div class="box-toolbar">
          <div><span>当前档案卷</span><strong>{{ selectedArchive?.title || selectedArchive?.archiveNo || '档案卷' }}</strong><small>{{ selectedArchive?.archiveNo || '档案号待同步' }}</small></div>
          <span class="box-phase-badge" :class="`is-${boxPhase}`"><i />{{ boxPhaseLabel }}</span>
        </div>

        <ol class="box-phase-track" aria-label="入柜进度">
          <li :class="{ 'is-active': boxPhase === 'boxing', 'is-done': ['placing', 'shelved'].includes(boxPhase) }"><span>01</span><div><strong>案卷入盒</strong><small>绑定卷与实体盒</small></div></li>
          <li :class="{ 'is-active': boxPhase === 'placing', 'is-done': boxPhase === 'shelved' }"><span>02</span><div><strong>盒体落架</strong><small>移入目标库位</small></div></li>
          <li :class="{ 'is-active': boxPhase === 'shelved' }"><span>03</span><div><strong>回执留痕</strong><small>登记完整实物位置</small></div></li>
        </ol>

        <div v-loading="boxesLoading" class="box-workspace__body">
          <el-empty v-if="boxesError" description="档案盒与库位读取失败，请重试" :image-size="76">
            <el-button @click="loadBoxes">重新读取</el-button>
          </el-empty>
          <el-empty v-else-if="!boxesLoading && !boxes.length" description="暂无可用的实体档案盒" :image-size="76" />
          <template v-else>
            <ShelfPlacement
              :shelf="selectedShelf"
              :boxes="boxes"
              :target-box-id="form.boxId"
              :volume="selectedArchive"
              :phase="boxPhase"
            />

            <div class="box-controls">
              <el-form label-position="top" :disabled="submitting || boxPhase !== 'idle'">
                <el-form-item label="目标档案盒" label-position="top">
                  <el-select id="target-archive-box" v-model="form.boxId" aria-label="目标档案盒" style="width: 100%" placeholder="选择已分配库位的档案盒">
                    <el-option
                      v-for="item in boxes"
                      :key="item.id"
                      :disabled="Boolean(boxDisabledReason(item))"
                      :label="`${item.boxNo} · ${archiveLocationText(resolveArchiveLocation({ boxId: item.id, boxNo: item.boxNo, carrierType: 'PAPER' }, boxes, shelves))} · ${item.volumeCount || 0} 卷${boxDisabledReason(item) ? ` · ${boxDisabledReason(item)}` : ''}`"
                      :value="item.id"
                    />
                  </el-select>
                </el-form-item>
                <el-form-item label="入柜后封盒" label-position="top">
                  <el-switch v-model="form.seal" aria-label="入柜后封盒" />
                  <span class="box-control-note">封盒后不得再向该盒装入其他案卷</span>
                </el-form-item>
              </el-form>
              <div class="box-destination" aria-live="polite">
                <span>目标实物位置</span>
                <strong>{{ selectedBox ? selectedBoxLocationText : '待选择档案盒' }}</strong>
                <small>盒号 {{ selectedBox?.boxNo || '待同步' }} · {{ selectedShelf?.areaName || '库房区域待同步' }}</small>
                <dl>
                  <div><dt>库位占用</dt><dd>{{ selectedShelf?.usedCount ?? '—' }} / {{ selectedShelf?.capacity ?? '—' }} 盒</dd></div>
                  <div><dt>目标盒纸质件数</dt><dd>{{ selectedBox?.volumeCount ?? '—' }} 件</dd></div>
                  <div><dt>库位状态</dt><dd>{{ selectedShelf?.status === 'DISABLED' ? '已停用' : selectedShelf ? '正常' : '待核对' }}</dd></div>
                </dl>
                <p v-if="selectedBox && boxDisabledReason(selectedBox)" class="box-destination__error">{{ boxDisabledReason(selectedBox) }}，不可选择。</p>
                <p v-else>货架占用数按盒统计；本次入柜只更新盒内纸质件数（纸质原件与纸质副本各计一件）。</p>
              </div>
            </div>

            <div v-if="boxPhase === 'shelved' && boxResult" class="box-receipt" role="status">
              <div class="box-receipt__stamp">架</div>
              <div><span>入柜回执</span><strong>{{ boxResult.location ? archiveLocationText(boxResult.location) : boxResult.shelfCode || '实物位置待同步' }}</strong><small>{{ boxResult.boxNo }} · {{ boxResult.volumeCount ?? '—' }} 卷 · {{ boxResult.sealed ? '已封盒' : '未封盒' }}</small></div>
              <dl>
                <div><dt>库位占用</dt><dd>{{ boxResult.usedCount ?? '—' }} / {{ boxResult.capacity ?? '—' }} 盒</dd></div>
                <div><dt>生命周期</dt><dd>已推进至在架</dd></div>
              </dl>
            </div>
          </template>
        </div>
      </form>

      <form v-else-if="panel === 'borrow'" id="lifecycle-borrow-form" class="borrow-workspace" :data-phase="borrowPhase" @submit.prevent="doCheckout">
        <div class="borrow-toolbar">
          <div><span>当前档案卷</span><strong>{{ selectedArchive?.title || selectedArchive?.archiveNo || '档案卷' }}</strong><small>{{ selectedArchive?.archiveNo || '档案号待同步' }}</small></div>
          <span class="box-phase-badge" :class="`is-${borrowPhase}`"><i />{{ ({ idle: '等待交接', handover: '正在生成交接单', leaving: '档案盒正在离架', borrowed: '借出完成 · 已离架' })[borrowPhase] }}</span>
        </div>
        <ol class="box-phase-track" aria-label="借出进度">
          <li :class="{ 'is-active': borrowPhase === 'handover', 'is-done': ['leaving', 'borrowed'].includes(borrowPhase) }"><span>01</span><div><strong>核验申请</strong><small>关联已批准实物调阅</small></div></li>
          <li :class="{ 'is-active': borrowPhase === 'leaving', 'is-done': borrowPhase === 'borrowed' }"><span>02</span><div><strong>实物离架</strong><small>登记接收方与领用人</small></div></li>
          <li :class="{ 'is-active': borrowPhase === 'borrowed' }"><span>03</span><div><strong>交接回执</strong><small>记录实际时间与应还日</small></div></li>
        </ol>

        <ShelfPlacement
          v-if="borrowBox"
          :shelf="borrowShelf"
          :boxes="boxes"
          :target-box-id="borrowBox.id"
          :volume="selectedArchive"
          :phase="borrowPhase"
          :show-source="false"
        />
        <div v-else class="panel-hint">当前档案盒尚未同步，不能办理离架借出。</div>

        <template v-if="borrowPhase === 'idle'">
          <div class="borrow-controls">
            <el-form label-position="top" :disabled="submitting">
              <el-form-item label="实物调阅申请" label-position="top">
                <el-select id="borrow-access-request" v-model="form.accessLogId" aria-label="实物调阅申请" style="width: 100%" placeholder="选择已批准且未交接的实物申请">
                  <el-option v-for="item in approvedPhysicalRequests" :key="item.id" :label="`${item.accessNo} · ${item.accessReason || '未填写用途'}`" :value="item.id" />
                </el-select>
                <div v-if="selectedAccessRequest" class="borrow-request-note">
                  <span>申请人：{{ selectedAccessRequest.requesterName || selectedAccessRequest.requesterUserName || '申请人信息待同步' }}</span>
                  <span>批准时间：{{ formatDateTime(selectedAccessRequest.approvedAt) }}</span>
                </div>
              </el-form-item>
              <el-form-item label="接收方" label-position="top"><el-input id="borrow-to-party" v-model="form.toParty" maxlength="100" placeholder="部门 / 外部单位" /></el-form-item>
              <div class="borrow-form-row">
                <el-form-item label="领用人" label-position="top"><ArchiveUserPicker id="borrow-custodian" v-model="form.custodianId" :disabled="submitting" placeholder="搜索领用人姓名或账号" /></el-form-item>
                <el-form-item label="借用天数（1～90 天）" label-position="top"><el-input-number id="borrow-days" v-model="form.borrowDays" controls-position="right" style="width: 100%" /><div v-if="borrowDaysOutOfRange" class="panel-hint is-warning">借用天数须在 1～90 天之间，请修正后再提交。</div></el-form-item>
              </div>
              <el-form-item label="交接备注" label-position="top"><el-input id="borrow-remark" v-model="form.remark" type="textarea" :rows="2" maxlength="500" placeholder="选填，随交接单一并留痕" /></el-form-item>
            </el-form>
            <aside class="borrow-destination" aria-label="离架位置与应还时间">
              <span>离架实物位置</span>
              <strong>{{ borrowLocationText }}</strong>
              <small>盒号 {{ borrowArchiveLocation?.boxNo || '档案盒待同步' }} · {{ borrowArchiveLocation?.areaName || '库房区域待同步' }}</small>
              <dl>
                <div><dt>盒内纸质件数</dt><dd>{{ borrowBox?.volumeCount ?? '—' }} 件</dd></div>
                <div><dt>预计应还</dt><dd>{{ borrowDuePreview }}</dd></div>
                <div><dt>归还位置</dt><dd>回原盒位</dd></div>
              </dl>
              <p>借出保留原盒绑定，不重复增减盒内纸质件数或货架占用盒数。</p>
            </aside>
          </div>
          <el-empty v-if="accessError" description="调阅申请读取失败，请重试" :image-size="70"><el-button @click="loadAccessRequests">重新读取</el-button></el-empty>
          <div v-else-if="!accessLoading && !approvedPhysicalRequests.length" class="borrow-empty-note">当前没有已批准且未交接的实物调阅申请，请先在档案利用页完成申请与审批。</div>
        </template>

        <div v-else-if="borrowPhase === 'borrowed' && borrowResult" class="borrow-receipt" role="status">
          <div class="box-receipt__stamp">借</div>
          <div><span>借出交接回执</span><strong>{{ borrowResult.handoverNo }}</strong><small>{{ borrowResult.boxNo }} · {{ borrowResult.locationText || borrowResult.shelfCode }} · {{ borrowResult.custodianName }}</small></div>
          <dl>
            <div><dt>接收方</dt><dd>{{ borrowResult.toParty }}</dd></div>
            <div><dt>实际借出</dt><dd>{{ formatDateTime(borrowResult.actualAt) }}</dd></div>
            <div><dt>应还时间</dt><dd>{{ formatDateTime(borrowResult.dueAt) }}</dd></div>
          </dl>
        </div>
      </form>

      <form v-else-if="panel === 'returnArchive'" id="lifecycle-return-archive-form" class="return-workspace" :data-phase="returnPhase" @submit.prevent="doReturnArchive">
        <div class="borrow-toolbar">
          <div><span>原借出交接单</span><strong>{{ handoverReturnTarget?.handoverNo }}</strong><small>{{ handoverReturnTarget?.toParty || '接收方待同步' }} · {{ handoverReturnTarget?.custodianName || '领用人信息待同步' }}</small></div>
          <el-tag :type="isOverdue(handoverReturnTarget) ? 'danger' : 'warning'" size="small">{{ isOverdue(handoverReturnTarget) ? '已逾期' : '借出中' }}</el-tag>
        </div>
        <div v-if="isOverdue(handoverReturnTarget)" class="return-overdue" role="alert">应还时间为 {{ formatDateTime(handoverReturnTarget?.dueAt) }}，本次归还将记录为逾期交接。</div>
        <ShelfPlacement
          v-if="borrowBox"
          :shelf="borrowShelf"
          :boxes="boxes"
          :target-box-id="borrowBox.id"
          :volume="selectedArchive"
          :phase="returnPhase === 'idle' ? 'borrowed' : returnPhase"
          :show-source="false"
        />
        <div class="return-handover-meta">
          <div><span>实际借出</span><strong>{{ formatDateTime(handoverReturnTarget?.actualAt) }}</strong></div>
          <div><span>应还时间</span><strong>{{ formatDateTime(handoverReturnTarget?.dueAt) }}</strong></div>
          <div><span>原实物位置</span><strong>{{ returnLocationText }}</strong></div>
        </div>

        <template v-if="returnPhase === 'idle'">
          <el-form label-position="top" :disabled="submitting">
            <el-form-item label="归还状况" label-position="top">
              <el-radio-group id="return-condition" v-model="returnCondition" aria-label="归还状况">
                <el-radio-button value="INTACT">完好</el-radio-button>
                <el-radio-button value="DAMAGED">破损</el-radio-button>
                <el-radio-button value="MISSING">缺失</el-radio-button>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="处理备注" label-position="top">
              <el-input id="return-remark" v-model="returnRemark" type="textarea" :rows="3" maxlength="500" show-word-limit :placeholder="returnCondition === 'INTACT' ? '选填，记录本次归还交接情况' : '必填，说明破损或缺失情况及处理意见'" />
              <div v-if="returnCondition !== 'INTACT' && !returnRemark.trim()" class="panel-hint is-warning">
                归还状况为{{ returnCondition === 'DAMAGED' ? '破损' : '缺失' }}时必须填写处理备注，否则【确认归还并回架】不可提交。
              </div>
            </el-form-item>
          </el-form>
          <div class="panel-hint">系统将生成独立归还交接单，保留原借出时间，并把档案盒回架到 {{ returnArchiveLocation?.shelfCode || '原货架' }} 的原盒位。</div>
        </template>
        <div v-else-if="returnPhase === 'returning'" class="return-motion-status" role="status">正在核验归还状况并生成回架留痕…</div>
        <div v-else-if="returnPhase === 'shelved' && returnResult" class="borrow-receipt" role="status">
          <div class="box-receipt__stamp">还</div>
          <div><span>归还交接回执</span><strong>{{ returnResult.handoverNo }}</strong><small>{{ returnResult.boxNo }} · {{ returnResult.locationText || returnResult.shelfCode || '原货架' }} · {{ returnConditionLabel(returnResult.condition) }}</small></div>
          <dl>
            <div><dt>实际归还</dt><dd>{{ formatDateTime(returnResult.actualAt) }}</dd></div>
            <div><dt>归还状况</dt><dd>{{ returnConditionLabel(returnResult.condition) }}</dd></div>
            <div><dt>生命周期</dt><dd>已回到在架</dd></div>
          </dl>
        </div>
      </form>

      <form v-else-if="panel === 'transfer'" id="lifecycle-transfer-form" class="transfer-workspace" :data-phase="transferPhase" @submit.prevent="doTransfer">
        <div class="borrow-toolbar">
          <div><span>当前档案卷</span><strong>{{ selectedArchive?.title || selectedArchive?.archiveNo || '档案卷' }}</strong><small>{{ selectedArchive?.archiveNo || '档案号待生成' }}</small></div>
          <span class="box-phase-badge" :class="`is-${transferPhase}`"><i />{{ ({ idle: '等待交接', handover: '正在登记转移', completed: '转移完成 · 交接单已生成' })[transferPhase] }}</span>
        </div>

        <template v-if="transferPhase === 'idle'">
          <div class="transfer-location-summary">
            <div><span>当前实物位置</span><strong>{{ currentLocationText }}</strong></div>
            <span class="transfer-location-summary__arrow">→</span>
            <div><span>目标实物位置</span><strong>{{ transferLocationText }}</strong><small>{{ selectedTransferBox ? '已选择目标档案盒' : '保持当前档案盒，仅变更保管方' }}</small></div>
          </div>
          <el-form label-position="top" :disabled="submitting">
            <el-form-item label="交出方" label-position="top"><el-input id="transfer-from-party" v-model="form.fromParty" maxlength="100" placeholder="当前保管单位或档案室" /></el-form-item>
            <el-form-item label="接收方" label-position="top"><el-input id="transfer-to-party" v-model="form.toParty" maxlength="100" placeholder="接收单位或档案室" /></el-form-item>
            <el-form-item label="目标档案盒" label-position="top">
              <el-select id="transfer-target-box" v-model="form.transferBoxId" clearable aria-label="目标档案盒" style="width: 100%" placeholder="保持当前档案盒；如需换盒请选择">
                <el-option
                  v-for="item in boxes"
                  :key="item.id"
                  :disabled="Boolean(boxDisabledReason(item))"
                  :label="`${item.boxNo} · ${archiveLocationText(resolveArchiveLocation({ boxId: item.id, boxNo: item.boxNo, carrierType: 'PAPER' }, boxes, shelves))} · ${item.volumeCount || 0} 卷${boxDisabledReason(item) ? ` · ${boxDisabledReason(item)}` : ''}`"
                  :value="item.id"
                />
              </el-select>
              <div class="panel-hint">留空表示不换盒；目标档案盒必须已分配有效库位且未封盒、未销毁。</div>
            </el-form-item>
            <el-form-item label="交接备注" label-position="top"><el-input id="transfer-remark" v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="记录移交事由、包装核验情况等" /></el-form-item>
          </el-form>
          <el-empty v-if="boxesError" description="档案盒与库位读取失败，请重试" :image-size="70"><el-button @click="loadBoxes">重新读取</el-button></el-empty>
          <div class="panel-hint">转移完成后档案仍在架，系统生成带件清单、目标盒位和实际交接时间的交接单。</div>
        </template>

        <div v-else-if="transferPhase === 'handover'" class="return-motion-status" role="status">正在登记保管方变更并生成交接单…</div>
        <section v-else-if="transferPhase === 'completed' && transferResult" class="borrow-receipt" role="status">
          <div class="box-receipt__stamp">转</div>
          <div><span>实物转移回执</span><strong>{{ transferResult.handoverNo }}</strong><small>{{ transferResult.fromParty }} → {{ transferResult.toParty }} · {{ recordedLocationText(transferResult) }}</small></div>
          <dl>
            <div><dt>目标档案盒</dt><dd>{{ transferResult.boxNo || '保持原盒' }}</dd></div>
            <div><dt>实际交接</dt><dd>{{ formatDateTime(transferResult.actualAt) }}</dd></div>
            <div><dt>生命周期</dt><dd>保持在架</dd></div>
          </dl>
          <el-button icon="Printer" @click="printHandover(transferResult)">打印交接单</el-button>
        </section>
      </form>

      <div v-else-if="panel === 'destroy'" id="lifecycle-destroy-form" class="destroy-workspace" :data-phase="destroyPhase">
        <div class="destroy-toolbar">
          <div><span>当前档案卷</span><strong>{{ selectedArchive?.title || selectedArchive?.archiveNo || '档案卷' }}</strong><small>{{ selectedArchive?.archiveNo || '档案号待同步' }}</small></div>
          <span class="box-phase-badge" :class="`is-${destroyPhase}`"><i />{{ ({ idle: '等待监销闭环', destroying: '正在执行不可逆销毁', destroyed: '销毁完成 · 记录已保留' })[destroyPhase] }}</span>
        </div>

        <ol class="box-phase-track destroy-phase-track" aria-label="销毁闭环进度">
          <li :class="{ 'is-done': selectedDestroyRequest?.approvalStatus === 'APPROVED' || selectedDestroyRequest?.destroyedAt }"><span>01</span><div><strong>双人复核</strong><small>两名不同审批人</small></div></li>
          <li :class="{ 'is-done': supervisions.length > 0 }"><span>02</span><div><strong>监销方案</strong><small>人员、方式与地点</small></div></li>
          <li :class="{ 'is-done': destroyReceiptReady }"><span>03</span><div><strong>销毁回执</strong><small>件数核对与文件</small></div></li>
          <li :class="{ 'is-done': selectedDestroyRequest?.destroyedAt || destroyPhase === 'destroyed' }"><span>04</span><div><strong>执行留痕</strong><small>不可逆最终状态</small></div></li>
        </ol>

        <div v-loading="destroyLoading || supervisionLoading" class="destroy-workspace__body">
          <el-empty v-if="!canReadDestroy" description="当前账号没有销毁申请读取权限" :image-size="76" />
          <el-empty v-else-if="destroyError" description="销毁申请读取失败，请重试" :image-size="76"><el-button @click="loadDestroyWorkspace">重新读取</el-button></el-empty>
          <el-empty v-else-if="!destroyLoading && !selectedDestroyRequest" description="未找到当前档案的销毁申请，请先在鉴定销毁页发起申请" :image-size="76" />
          <template v-else-if="selectedDestroyRequest">
            <section class="destroy-request-card" aria-label="销毁申请摘要">
              <div><span>销毁申请</span><strong>{{ selectedDestroyRequest.destroyCode || '申请编号待同步' }}</strong><small>{{ selectedDestroyRequest.destroyReason }}</small></div>
              <el-tag :type="selectedDestroyRequest.approvalStatus === 'APPROVED' ? 'success' : selectedDestroyRequest.approvalStatus === 'REJECTED' ? 'danger' : 'warning'" size="small">{{ destroyStatusLabel(selectedDestroyRequest.approvalStatus) }}</el-tag>
              <dl class="rack-location-stats">
                <div><dt>申请人</dt><dd>{{ selectedDestroyRequest.applicantName || selectedDestroyRequest.applicantUserName || '申请人信息待同步' }}</dd></div>
                <div><dt>保管期至</dt><dd>{{ selectedArchive?.destroyDate || '待同步' }}</dd></div>
                <div><dt>第一复核</dt><dd>{{ selectedDestroyRequest.approverName || '待签署' }}</dd></div>
                <div><dt>第二复核</dt><dd>{{ selectedDestroyRequest.secondApproverName || '待签署' }}</dd></div>
              </dl>
            </section>

            <section v-if="selectedDestroyRequest.approvalStatus === 'PENDING'" class="destroy-approval">
              <div class="destroy-section-title"><span>双人复核</span><small>同一人不能完成双签，驳回后流程终止</small></div>
              <p>第一人签署后仍保持待复核；第二人必须与第一审批人不同，签署通过后才可登记监销方案。</p>
              <div class="action-row">
                <el-button type="danger" :disabled="!canApproveDestroy || !currentUserId || submitting" @click="doApproveDestroy(true)">{{ selectedDestroyRequest.approverId ? '第二复核通过' : '第一复核通过' }}</el-button>
                <el-button :disabled="!canApproveDestroy || !currentUserId || submitting" @click="doApproveDestroy(false)">驳回申请</el-button>
              </div>
            </section>

            <section v-else-if="selectedDestroyRequest.approvalStatus === 'REJECTED'" class="destroy-rejected" role="status">
              申请已驳回，未执行的档案可结束鉴定并返回在架；审批记录继续保留。
              <div class="destroy-reject-reason">
                {{ selectedDestroyRequest.rejectReason ? `驳回原因：${selectedDestroyRequest.rejectReason}` : '驳回原因：历史记录未填写' }}
              </div>
            </section>

            <template v-else>
              <section v-if="!selectedDestroyRequest.destroyedAt && !supervisions.length && !supervisionError" class="destroy-plan">
                <div class="destroy-section-title"><span>登记监销方案</span><small>审批双签完成后开放</small></div>
                <form id="lifecycle-destroy-plan-form" class="destroy-form" @submit.prevent="doPlanDestroy">
                  <el-form label-position="top" :disabled="submitting">
                    <el-form-item label="监销人" label-position="top"><ArchiveUserPicker id="destroy-supervisors" v-model="destroyPlanForm.supervisorIds" multiple :disabled="submitting" placeholder="搜索并选择至少两名监销人" /></el-form-item>
                    <div class="destroy-form-row">
                      <el-form-item label="销毁方式" label-position="top">
                        <el-select id="destroy-method" v-model="destroyPlanForm.method" aria-label="销毁方式" style="width: 100%">
                          <el-option label="粉碎" value="SHRED" /><el-option label="化浆" value="PULP" /><el-option label="擦除" value="ERASE" />
                        </el-select>
                      </el-form-item>
                      <el-form-item label="计划销毁件数" label-position="top"><el-input-number id="destroy-planned-count" v-model="destroyPlanForm.plannedCount" :min="1" controls-position="right" style="width: 100%" /></el-form-item>
                    </div>
                    <el-form-item label="销毁地点" label-position="top"><el-input id="destroy-location" v-model="destroyPlanForm.location" maxlength="200" placeholder="填写实际监销地点" /></el-form-item>
                    <el-form-item label="监销意见" label-position="top"><el-input id="destroy-plan-opinion" v-model="destroyPlanForm.opinion" type="textarea" :rows="2" maxlength="500" placeholder="选填，记录监销安排" /></el-form-item>
                  </el-form>
                  <div class="panel-hint">至少两名不同监销人；计划件数将作为回执实销件数的核对基准。</div>
                </form>
              </section>

              <el-empty v-else-if="supervisionError" description="监销记录读取失败，确认前不能重复登记方案" :image-size="70"><el-button @click="loadSupervisions">重新读取</el-button></el-empty>

              <section v-if="supervisions.length" class="destroy-records">
                <div class="destroy-section-title"><span>监销与回执记录</span><small>{{ supervisions.length }} 条 · {{ destroyReceiptReady ? '回执已齐备' : '回执待齐备' }}</small></div>
                <article v-for="row in supervisions" :key="row.id" class="destroy-record">
                  <header><strong>监销记录 · {{ destroyMethodLabel(row.destroyMethod) }}</strong><el-tag :type="row.receiptNo ? 'success' : 'warning'" size="small">{{ row.receiptNo ? '回执已登记' : '待回执' }}</el-tag></header>
                  <p>{{ supervisorLabel(row) }}</p>
                  <dl>
                    <div><dt>方式</dt><dd>{{ destroyMethodLabel(row.destroyMethod) }}</dd></div>
                    <div><dt>地点</dt><dd>{{ row.destroyLocation || '—' }}</dd></div>
                    <div><dt>计划 / 实销</dt><dd>{{ row.plannedCount ?? '—' }} / {{ row.actualCount ?? '—' }} 件</dd></div>
                    <div v-if="row.receiptNo"><dt>回执号</dt><dd>{{ row.receiptNo }}</dd></div>
                    <div v-if="row.receiptFileId"><dt>回执文件</dt><dd>{{ row.receiptFileName || '回执文件已登记' }}</dd></div>
                  </dl>
                  <small v-if="row.supervisionOpinion">监销意见：{{ row.supervisionOpinion }}</small>
                  <el-button v-if="!row.receiptNo && !selectedDestroyRequest.destroyedAt" size="small" type="primary" :disabled="!canCreate || submitting" @click="openDestroyReceipt(row)">登记回执</el-button>
                </article>
              </section>

              <section v-if="receiptTarget && !selectedDestroyRequest.destroyedAt" class="destroy-receipt-form">
                <div class="destroy-section-title"><span>登记销毁回执</span><small>监销记录 · {{ destroyMethodLabel(receiptTarget.destroyMethod) }} · 计划 {{ receiptTarget.plannedCount }} 件</small></div>
                <form id="lifecycle-destroy-receipt-form" class="destroy-form" @submit.prevent="doDestroyReceipt">
                  <el-form label-position="top" :disabled="submitting">
                    <div class="destroy-form-row">
                      <el-form-item label="回执号" label-position="top"><el-input id="destroy-receipt-no" v-model="destroyReceiptForm.receiptNo" maxlength="64" /></el-form-item>
                      <el-form-item label="实销件数" label-position="top"><el-input-number id="destroy-actual-count" v-model="destroyReceiptForm.actualCount" :min="1" controls-position="right" style="width: 100%" /></el-form-item>
                    </div>
                    <el-form-item label="回执文件" label-position="top"><ArchiveReceiptFilePicker id="destroy-receipt-file" v-model="destroyReceiptForm.receiptFileId" :destroy-id="selectedDestroyRequest.id" :disabled="submitting" /></el-form-item>
                    <el-form-item label="回执说明" label-position="top"><el-input id="destroy-receipt-opinion" v-model="destroyReceiptForm.opinion" type="textarea" :rows="2" maxlength="500" placeholder="选填，记录实物核销情况" /></el-form-item>
                  </el-form>
                  <div class="panel-hint">实销件数必须与计划一致；回执文件来自已登记的档案附件。</div>
                </form>
              </section>

              <section v-if="destroyReceiptReady && !selectedDestroyRequest.destroyedAt && destroyPhase === 'idle'" class="destroy-confirm">
                <div class="destroy-section-title"><span>不可逆执行确认</span><small>回执齐备后开放</small></div>
                <el-checkbox id="destroy-confirm" v-model="destroyConfirmed">我已核验双签、监销人员和回执文件，确认执行不可逆销毁。</el-checkbox>
                <p>执行后档案进入终态，审批、监销、回执与实际销毁时间继续保留，不允许撤销。</p>
              </section>
            </template>

            <div v-if="destroyPhase === 'destroying'" class="destroy-motion" role="status">
              <div class="destroy-motion__object"><ArchiveVolume :title="selectedArchive?.title" :archive-no="selectedArchive?.archiveNo" :interactive="false" /><span>毁</span></div>
              <strong>正在落地销毁结论</strong><small>保留审批与监销回执，不执行夸张破坏效果。</small>
            </div>

            <div v-if="destroyPhase === 'destroyed' && destroyResult" class="destroy-receipt" role="status">
              <div class="box-receipt__stamp">毁</div>
              <div><span>销毁执行回执</span><strong>{{ destroyResult.destroyCode }}</strong><small>{{ destroyResult.archiveCount }} 卷 · {{ destroyResult.supervisionCount }} 条监销记录</small></div>
              <dl><div><dt>实际销毁</dt><dd>{{ formatDateTime(destroyResult.destroyedAt) }}</dd></div><div><dt>记录状态</dt><dd>已保留</dd></div></dl>
            </div>
          </template>
        </div>
      </div>

      <template #footer>
        <el-button :disabled="submitting" @click="panelVisible = false">取消</el-button>
        <template v-if="panel === 'intake'">
          <span v-if="batchConverting" class="conversion-status" role="status">
            正在转换 {{ conversionProgress.done }} / {{ conversionProgress.total }}
          </span>
          <el-button
            v-else type="primary" icon="Collection"
            :disabled="!canCreate || !selectedSubmissionCount" @click="convertSelected"
          >批量审核通过并自动归档{{ selectedSubmissionCount ? `（${selectedSubmissionCount}）` : '' }}</el-button>
        </template>
        <el-button
          v-else-if="panel === 'return'" type="primary" native-type="submit" form="lifecycle-return-form" :loading="submitting"
        >确认退回</el-button>
        <el-button
          v-else-if="panel === 'fascicle'" type="primary" icon="Collection"
          :disabled="!canCreate || !archiveItems.length || hasSealedFascicles"
          :loading="splitting" @click="doGenerateFascicles"
        >生成分册</el-button>
        <el-button
          v-else-if="panel === 'print'" type="primary" icon="Printer"
          :disabled="!printCanSubmit" :loading="printing" @click="doPrint"
        >{{ printPhase === 'printed' ? '再次打印' : '打印并留痕' }}</el-button>
        <el-button
          v-else-if="panel === 'box' && boxPhase === 'shelved'" type="primary" icon="Check"
          @click="finishBox"
        >完成入柜</el-button>
        <el-button
          v-else-if="panel === 'box'" type="primary" native-type="submit" form="lifecycle-box-form"
          :disabled="!canCreate || !boxCanSubmit" :loading="submitting"
        >入柜并推进</el-button>
        <el-button
          v-else-if="panel === 'borrow' && borrowPhase === 'borrowed'" type="primary" icon="Check"
          @click="finishBorrow"
        >完成借出</el-button>
        <el-button
          v-else-if="panel === 'borrow'" type="primary" native-type="submit" form="lifecycle-borrow-form"
          :disabled="!borrowCanSubmit" :loading="submitting"
        >确认借出并离架</el-button>
        <el-button
          v-else-if="panel === 'returnArchive' && returnPhase === 'shelved'" type="primary" icon="Check"
          @click="finishReturn"
        >完成归还</el-button>
        <el-button
          v-else-if="panel === 'returnArchive'" type="primary" native-type="submit" form="lifecycle-return-archive-form"
          :disabled="!returnCanSubmit" :loading="submitting"
        >确认归还并回架</el-button>
        <el-button
          v-else-if="panel === 'transfer' && transferPhase === 'completed'" type="primary" icon="Check"
          :disabled="submitting" @click="finishTransfer"
        >完成转移</el-button>
        <el-button
          v-else-if="panel === 'transfer'" type="primary" native-type="submit" form="lifecycle-transfer-form"
          :disabled="!transferCanSubmit" :loading="submitting"
        >确认转移并生成交接单</el-button>
        <template v-else-if="panel === 'destroy'">
          <span
            v-if="selectedDestroyRequest && !selectedDestroyRequest.destroyedAt"
            class="destroy-footer-status"
            :class="{ 'is-ready': destroyReceiptReady }"
            role="status"
          >{{ destroyReceiptReady ? '回执已齐备，可确认执行' : '回执未齐备，点击执行会提示缺项' }}</span>
          <el-button
            v-if="destroyPhase === 'destroyed' || selectedDestroyRequest?.destroyedAt"
            type="primary" icon="Check" :disabled="submitting" @click="finishDestroy"
          >完成并关闭</el-button>
          <template v-else>
            <el-button
              v-if="receiptTarget" type="primary" native-type="submit" form="lifecycle-destroy-receipt-form"
              :disabled="!destroyReceiptCanSubmit" :loading="submitting"
            >登记回执</el-button>
            <el-button
              v-else-if="selectedDestroyRequest?.approvalStatus === 'APPROVED' && !supervisions.length && !supervisionError"
              type="primary" icon="EditPen" :disabled="!destroyPlanCanSubmit" :loading="submitting" @click="doPlanDestroy"
            >登记监销方案</el-button>
            <el-button
              v-if="canExecuteDestroy && selectedDestroyRequest?.approvalStatus === 'APPROVED' && !selectedDestroyRequest.destroyedAt"
              type="danger" icon="Delete" :loading="submitting" @click="doExecuteDestroy"
            >确认执行销毁</el-button>
          </template>
        </template>
      </template>
    </WorkPanel>

    <el-dialog v-model="boxOpVisible" title="换盒 / 移库" width="min(520px, 92vw)" append-to-body destroy-on-close>
      <el-alert type="info" :closable="false" show-icon title="换盒会同步维护新旧盒卷数，并留下 UNBIND / BIND 两条卷级台账。" />
      <el-form label-position="top" style="margin-top: 14px">
        <el-form-item label="目标档案盒">
          <el-select v-model="boxOpForm.boxId" filterable placeholder="选择未封盒且有有效库位的档案盒" style="width: 100%">
            <el-option v-for="box in changeBoxCandidates" :key="box.id"
                       :label="`${box.boxNo} · ${box.shelfCode || '待分配库位'} · ${box.volumeCount ?? 0} 卷`"
                       :value="box.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="原因（选填）">
          <el-input v-model="boxOpForm.reason" type="textarea" :rows="3" maxlength="200" show-word-limit placeholder="如：原盒破损、库位调整" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="boxOpVisible = false">取消</el-button>
        <el-button type="primary" :loading="boxOpLoading" :disabled="!boxOpForm.boxId" @click="doChangeBox">确认换盒</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="carrierVisible" :title="carrierDialogTitle" width="min(520px, 92vw)" append-to-body destroy-on-close>
      <el-alert
        v-if="carrierMode === 'paper'"
        type="info" :closable="false" show-icon
        title="纸质副本与电子原件并存：副本按盒位管理，电子原件的查阅方式不变。"
      />
      <el-alert
        v-else-if="carrierMode === 'electronic'"
        type="info" :closable="false" show-icon
        title="数字化副本用于检索与查阅；原件仍按盒位保管，并保留与电子件的对应关系。"
      />
      <el-form v-if="carrierMode === 'paper' || carrierMode === 'bind'" label-position="top" style="margin-top: 14px">
        <el-form-item :label="carrierMode === 'bind' ? '目标档案盒' : '装入档案盒（选填）'">
          <el-select v-model="paperCopyForm.boxId" filterable clearable placeholder="选择未封盒且有有效库位的档案盒" style="width: 100%">
            <el-option
              v-for="box in paperCopyCandidates" :key="box.id"
              :label="`${box.boxNo} · ${box.shelfCode || '待分配库位'} · ${box.volumeCount ?? 0} 卷`"
              :value="box.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item :label="carrierMode === 'bind' ? '原因（选填）' : '备注（选填）'">
          <el-input
            v-model="paperCopyForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit
            placeholder="如：按财会〔2020〕6号打印归档，供审计调阅"
          />
        </el-form-item>
      </el-form>
      <el-form v-else label-position="top" style="margin-top: 14px">
        <el-form-item label="存储系统（与存储路径至少填一项）">
          <el-input v-model="electronicCopyForm.storageSystem" maxlength="120" placeholder="如：本系统电子档案库、影像系统" />
        </el-form-item>
        <el-form-item label="存储路径 / 编号">
          <el-input v-model="electronicCopyForm.storagePath" maxlength="200" placeholder="如：/2026/12/AR-2026-001" />
        </el-form-item>
        <el-form-item label="备份介质（选填）">
          <el-input v-model="electronicCopyForm.backupMediaNo" maxlength="120" placeholder="如：BD-2026-12-A" />
        </el-form-item>
        <el-form-item label="备份周期（选填）">
          <el-input v-model="electronicCopyForm.backupCycle" maxlength="60" placeholder="如：每月全量 + 每日增量" />
        </el-form-item>
        <el-form-item v-if="carrierMode === 'electronic'" label="备注（选填）">
          <el-input v-model="electronicCopyForm.remark" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="carrierVisible = false">取消</el-button>
        <el-button type="primary" :loading="carrierLoading" :disabled="!carrierCanSubmit" @click="submitCarrierDialog">
          {{ carrierMode === 'bind' ? '确认装盒' : carrierMode === 'storage' ? '保存存储信息' : '确认登记' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="attachmentVisible"
      title="提交单附件"
      width="min(680px, 92vw)"
      append-to-body
      destroy-on-close
    >
      <div class="attachment-head">
        <div>
          <strong>{{ attachmentTarget?.submissionNo }}</strong>
          <span>{{ attachmentTarget?.title || attachmentTarget?.bizNo || '未命名单据' }} · {{ sourceLabel(attachmentTarget?.sourceType) }}</span>
        </div>
        <el-tag :type="canEditSubmission(attachmentTarget) ? 'warning' : 'info'" effect="plain">
          {{ submissionStatusLabel(attachmentTarget?.status) }}
        </el-tag>
      </div>
      <el-alert
        v-if="attachmentTarget && !canEditSubmission(attachmentTarget)"
        :title="`提交单${submissionStatusLabel(attachmentTarget.status)}，附件仅供查阅`"
        type="info"
        :closable="false"
        show-icon
      />
      <div class="attachment-toolbar">
        <span>{{ attachmentFiles.length }} 个附件</span>
        <el-upload
          v-if="attachmentTarget && canEditSubmission(attachmentTarget)"
          :show-file-list="false"
          :http-request="uploadSubmissionAttachment"
          :disabled="attachmentUploading"
        >
          <el-button type="primary" icon="Upload" :loading="attachmentUploading">上传附件</el-button>
        </el-upload>
      </div>
      <div v-loading="attachmentLoading" class="attachment-list">
        <div v-for="file in attachmentFiles" :key="file.fileId" class="attachment-row">
          <div class="attachment-row__meta">
            <strong :title="file.fileName">{{ file.fileName }}</strong>
            <span>{{ formatFileSize(file.fileSize) }} · {{ file.createdAt ? String(file.createdAt).replace('T', ' ').slice(0, 16) : '上传时间待同步' }}</span>
          </div>
          <div class="attachment-row__actions">
            <el-button link type="primary" icon="View" @click="previewAttachment(file)">预览</el-button>
            <el-button
              v-if="attachmentTarget && canEditSubmission(attachmentTarget)"
              link
              type="danger"
              icon="Delete"
              :loading="attachmentDeletingId === file.fileId"
              @click="deleteSubmissionAttachment(file)"
            >删除</el-button>
          </div>
        </div>
        <el-empty v-if="!attachmentLoading && !attachmentFiles.length" description="暂未上传附件" :image-size="64" />
      </div>
      <FileViewer ref="fileViewer" />
    </el-dialog>

    <div v-if="handoverPrintData" class="handover-print-root">
      <PrintDocument :data="handoverPrintData" print-type="TRANSFER_HANDOVER" type-label="实物档案交接单" />
    </div>
  </div>
</template>

<style scoped>
.lifecycle-board { padding: 4px; }
.lifecycle-layout { display: grid; grid-template-columns: minmax(300px, .82fr) minmax(0, 1.55fr); gap: 14px; align-items: start; }
.panel-dot { width: 9px; height: 9px; border-radius: 3px; background: var(--archive-brass); box-shadow: 0 0 0 4px rgba(181, 139, 67, .1); }
.attachment-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 12px; }
.attachment-head > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.attachment-head strong { font-size: 14px; }
.attachment-head span { color: var(--archive-muted); font-size: 12px; }
.attachment-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin: 14px 0 10px; }
.attachment-toolbar > span { color: var(--archive-muted); font-size: 12px; }
.attachment-list { display: grid; gap: 8px; min-height: 120px; }
.attachment-row { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 10px 12px; border: 1px solid rgba(23, 52, 59, .09); border-radius: 10px; background: var(--app-card-bg, #fff); }
.attachment-row__meta { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.attachment-row__meta strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 13px; }
.attachment-row__meta span { color: var(--archive-muted); font-size: 11px; }
.attachment-row__actions { display: flex; flex-shrink: 0; gap: 2px; }
.panel-count, .pipeline-kicker { color: var(--archive-muted); font-size: 12px; }
.volume-panel { position: sticky; top: 82px; }
.volume-panel__search { display: flex; gap: 8px; align-items: center; padding: 0 10px 10px; }
.volume-panel__search .el-input { flex: 1 1 auto; min-width: 0; }
.volume-list { height: 620px; overflow-y: auto; padding: 10px; background: linear-gradient(90deg, rgba(200, 178, 139, .08), transparent 12%); }
.volume-row { position: relative; display: grid; grid-template-columns: 86px minmax(0, 1fr); gap: 9px; width: 100%; min-height: 136px; margin-bottom: 9px; padding: 10px 12px 10px 6px; overflow: hidden; border: 1px solid rgba(23, 52, 59, .08); border-radius: 12px; background: var(--app-card-bg, #fff); color: inherit; text-align: left; cursor: pointer; transition: border-color .2s ease, transform .2s ease, box-shadow .2s ease; }
.volume-row::after { position: absolute; top: 10px; right: 0; bottom: 10px; width: 3px; border-radius: 3px 0 0 3px; background: transparent; content: ''; }
.volume-row:hover { transform: translateX(3px); border-color: rgba(15, 107, 102, .25); }
.volume-row:focus-visible { outline: 2px solid var(--archive-teal); outline-offset: 2px; }
.volume-row.is-selected { border-color: rgba(15, 107, 102, .38); box-shadow: 0 8px 22px rgba(15, 107, 102, .1); }
.volume-row.is-selected::after { background: var(--archive-teal); }
.volume-row__object { position: relative; display: block; width: 86px; height: 114px; }
.volume-row__object :deep(.archive-volume) { position: absolute; top: 0; left: 0; transform: scale(.46); transform-origin: top left; filter: drop-shadow(0 8px 8px rgba(29, 55, 58, .15)); pointer-events: none; }
.volume-row__info { display: flex; flex-direction: column; min-width: 0; padding-top: 2px; }
.volume-row__info strong { overflow: hidden; color: var(--archive-ink); font-size: 13px; line-height: 1.45; text-overflow: ellipsis; white-space: nowrap; }
.volume-row__no { margin-top: 5px; overflow: hidden; color: var(--archive-teal); font-size: 11px; font-weight: 700; text-overflow: ellipsis; white-space: nowrap; }
.volume-row__meta { margin-top: 4px; color: var(--archive-muted); font-size: 10px; }
.volume-row__tags { display: flex; flex-wrap: wrap; gap: 5px; align-items: center; margin-top: auto; }
.policy-chip { color: var(--archive-muted); font-size: 10px; }
.volume-panel__footer { padding: 0 10px 8px; }
.pipeline-panel { min-height: 680px; }
.pipeline-head { padding: 16px 18px; }
.pipeline-head h2 { margin: 5px 0 0; color: var(--archive-ink); font-size: 18px; line-height: 1.4; }
.pipeline-body { padding: 18px; }
.pipeline-body :deep(.archive-stage-rail) { margin-bottom: 15px; }
.context-strip { display: grid; grid-template-columns: 1fr 1.2fr .55fr; overflow: hidden; border: 1px solid rgba(23, 52, 59, .08); border-radius: 12px; background: rgba(15, 107, 102, .035); }
.context-item { display: flex; flex-direction: column; gap: 5px; padding: 12px 14px; border-right: 1px solid rgba(23, 52, 59, .07); }
.context-item:last-child { border-right: 0; }
.context-item span { color: var(--archive-muted); font-size: 10px; }
.context-item strong { color: var(--archive-ink); font-size: 12px; line-height: 1.5; }
.stage-inspector { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-top: 10px; padding: 8px 12px; border-radius: 9px; background: rgba(181, 139, 67, .08); color: var(--archive-muted); font-size: 11px; }
.stage-inspector strong { color: var(--archive-ink); }
.stage-actions { min-height: 365px; padding: 24px 2px 8px; }
.action-heading { margin-bottom: 20px; }
.action-heading > div { display: flex; gap: 10px; align-items: center; }
.action-heading h3, .stage-state h3 { margin: 0; color: var(--archive-ink); font-size: 18px; }
.action-heading p, .stage-state p { margin: 8px 0 0; color: var(--archive-muted); font-size: 13px; line-height: 1.7; }
.action-step { display: grid; place-items: center; width: 31px; height: 31px; border: 1px solid rgba(15, 107, 102, .25); border-radius: 9px; background: rgba(15, 107, 102, .08); color: var(--archive-teal); font-size: 11px; font-weight: 700; }
.action-row { display: flex; flex-wrap: wrap; gap: 9px; margin-top: 17px; }
.action-row--end { justify-content: flex-end; padding-top: 18px; border-top: 1px solid rgba(23, 52, 59, .08); }
.action-note, .panel-hint { margin-top: 12px; color: var(--archive-muted); font-size: 11px; line-height: 1.7; }
.panel-hint.is-warning { color: var(--el-color-warning); }
.fascicle-preview { display: flex; flex-wrap: wrap; gap: 18px 14px; margin-top: 22px; }
.fascicle-preview--bind { padding: 16px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 13px; background: linear-gradient(135deg, rgba(181, 139, 67, .07), rgba(15, 107, 102, .025)); }
.fascicle-bind-item { display: flex; flex-direction: column; align-items: center; width: 158px; }
.fascicle-bind-item > :deep(.el-button) { margin-left: 0; }
.print-types { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 9px; }
.print-types button { position: relative; display: flex; flex-direction: column; gap: 8px; align-items: center; justify-content: center; min-height: 128px; padding: 12px 5px 10px; border: 1px solid rgba(23, 52, 59, .09); border-radius: 11px; background: var(--app-card-bg, #fff); color: var(--archive-ink); font-size: 11px; cursor: pointer; transition: transform .2s ease, box-shadow .2s ease, border-color .2s ease; }
.print-types button:hover { transform: translateY(-5px) rotate(-1deg); border-color: rgba(15, 107, 102, .25); box-shadow: 0 12px 20px rgba(29, 55, 58, .1); }
.print-types button small { color: var(--archive-muted); font-size: 8px; letter-spacing: .04em; }
.print-types button::after { position: absolute; right: 8px; bottom: 7px; width: 4px; height: 4px; border-radius: 50%; background: rgba(15, 107, 102, .24); content: ''; }
.print-sheet { position: relative; display: flex; flex-direction: column; gap: 5px; width: 44px; height: 58px; padding: 11px 8px; border: 1px solid var(--archive-paper-edge); border-radius: 2px; background: linear-gradient(135deg, #fffdf7, var(--archive-paper)); box-shadow: 3px 3px 0 #e5dccb, 5px 6px 9px rgba(29, 55, 58, .1); }
.print-sheet::before { position: absolute; top: 0; bottom: 0; left: 0; width: 5px; background: var(--archive-teal); content: ''; }
.print-sheet i { display: block; width: 100%; height: 3px; border-radius: 2px; background: rgba(115, 132, 136, .25); }
.print-sheet i:nth-child(2) { width: 75%; }
.print-sheet--archive_cover::before, .print-sheet--bill_cover::before { background: var(--archive-danger); }
.print-sheet--voucher::before { background: var(--archive-brass); }
.print-sheet--fascicle_list::before, .print-sheet--invoice_list::before { background: var(--archive-teal); }
.binding-progress { display: flex; flex-wrap: wrap; gap: 8px 13px; align-items: center; margin-top: 12px; color: var(--archive-muted); font-size: 10px; }
.binding-progress > span { flex: 1; min-width: 90px; height: 5px; overflow: hidden; border-radius: 99px; background: rgba(15, 107, 102, .09); }
.binding-progress > span > i { display: block; height: 100%; border-radius: inherit; background: linear-gradient(90deg, var(--archive-teal), var(--archive-brass)); transition: width .45s ease; }
.binding-progress b { font-weight: 500; font-variant-numeric: tabular-nums; }
.sub-panel { margin-top: 22px; }
.sub-head { display: flex; justify-content: space-between; margin-bottom: 9px; color: var(--archive-ink); font-size: 12px; font-weight: 650; }
.sub-head span:last-child { color: var(--archive-muted); font-weight: 400; }
.stage-state { display: flex; gap: 22px; align-items: center; min-height: 150px; padding: 20px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 14px; background: rgba(255, 255, 255, .35); }
.state-object { display: grid; flex: 0 0 100px; place-items: center; width: 100px; height: 112px; border-radius: 5px 10px 10px 5px; background: linear-gradient(135deg, #fffdf7, #e9dfcc); box-shadow: 6px 8px 18px rgba(29, 55, 58, .14); transform: rotate(-2deg); }
.approval-stamp, .destroy-stamp { display: grid; place-items: center; width: 54px; height: 54px; border: 3px double var(--archive-warning); border-radius: 50%; color: var(--archive-warning); font-size: 26px; font-weight: 700; transform: rotate(-12deg); }
.stage-state--danger .approval-stamp, .destroy-stamp { border-color: var(--archive-danger); color: var(--archive-danger); }
.borrowed-tag { padding: 12px 16px; border: 2px solid var(--archive-teal); color: var(--archive-teal); font-size: 25px; font-weight: 700; transform: rotate(-8deg); }
.print-history { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.print-history > div { display: flex; flex-direction: column; gap: 4px; padding: 11px 12px; border: 1px solid rgba(23, 52, 59, .07); border-radius: 9px; background: rgba(15, 107, 102, .025); }
.print-history strong { color: var(--archive-teal); font-size: 11px; }
.print-history span { color: var(--archive-muted); font-size: 10px; }
.approval-review { display: grid; grid-template-columns: 150px minmax(0, 1fr); gap: 21px; padding: 20px; border: 1px solid rgba(23, 52, 59, .09); border-radius: 14px; background: linear-gradient(135deg, rgba(181, 139, 67, .08), rgba(15, 107, 102, .035)); }
.approval-review__object { position: relative; display: grid; min-height: 178px; place-items: center; border-right: 1px solid rgba(23, 52, 59, .08); }
.approval-review__object :deep(.archive-volume) { transform: scale(.72) rotate(-2deg); transform-origin: center; pointer-events: none; }
.approval-review__stamp { position: absolute; right: 7px; bottom: 8px; display: grid; place-items: center; width: 46px; height: 46px; border: 3px double var(--archive-warning); border-radius: 50%; color: var(--archive-warning); font-size: 22px; font-weight: 750; transform: rotate(-12deg); }
.approval-review.is-approved { border-color: rgba(15, 107, 102, .25); }
.approval-review.is-approved .approval-review__stamp { border-color: var(--archive-teal); color: var(--archive-teal); animation: approval-stamp-in .5s cubic-bezier(.2, .8, .25, 1) both; }
.approval-review__head { display: flex; gap: 10px; align-items: center; justify-content: space-between; color: var(--archive-muted); font-size: 10px; }
.approval-review__content h3 { margin: 12px 0 0; color: var(--archive-ink); font-size: 17px; line-height: 1.45; }
.approval-review__content > p { margin: 8px 0 15px; color: var(--archive-muted); font-size: 12px; line-height: 1.7; }
.approval-checks { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin: 0; }
.approval-checks > div { min-width: 0; padding: 9px 10px; border: 1px solid rgba(23, 52, 59, .07); border-radius: 8px; background: var(--app-card-bg, #fff); }
.approval-checks dt, .rack-location-stats dt, .box-destination dt, .box-receipt dt { color: var(--archive-muted); font-size: 9px; }
.approval-checks dd { margin: 5px 0 0; overflow: hidden; color: var(--archive-ink); font-size: 10px; line-height: 1.45; text-overflow: ellipsis; white-space: nowrap; }
.approval-release { display: flex; gap: 11px; align-items: center; margin-top: 13px; padding: 11px 13px; border: 1px solid rgba(15, 107, 102, .18); border-radius: 10px; background: rgba(15, 107, 102, .055); }
.approval-release > span { display: grid; flex: 0 0 34px; place-items: center; width: 34px; height: 34px; border: 2px double var(--archive-teal); border-radius: 50%; color: var(--archive-teal); font-size: 15px; font-weight: 700; transform: rotate(-9deg); }
.approval-release > div { display: flex; flex-direction: column; gap: 4px; }
.approval-release strong { color: var(--archive-teal); font-size: 11px; }
.approval-release small { color: var(--archive-muted); font-size: 9px; line-height: 1.55; }
.rack-location-card { overflow: hidden; border: 1px solid rgba(15, 107, 102, .17); border-radius: 13px; background: linear-gradient(120deg, rgba(15, 107, 102, .07), rgba(181, 139, 67, .04)); }
.rack-location-card__head { display: flex; gap: 12px; align-items: center; justify-content: space-between; padding: 13px 15px; border-bottom: 1px solid rgba(23, 52, 59, .07); }
.rack-location-card__head > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.rack-location-card__head span { color: var(--archive-muted); font-size: 9px; }
.rack-location-card__head strong { overflow: hidden; color: var(--archive-teal); font-family: Arial, sans-serif; font-size: 19px; letter-spacing: .05em; text-overflow: ellipsis; white-space: nowrap; }
.rack-location-stats { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); margin: 0; }
.rack-location-stats > div { min-width: 0; padding: 11px 13px; border-right: 1px solid rgba(23, 52, 59, .06); }
.rack-location-stats > div:last-child { border-right: 0; }
.rack-location-stats dd { margin: 5px 0 0; overflow: hidden; color: var(--archive-ink); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.shelved-placement { margin-top: 13px; }
.shelved-placement .action-note { margin-top: 0; }
.boxing-history__list { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.boxing-history__list > div { display: flex; gap: 9px; align-items: center; min-width: 0; padding: 9px 10px; border: 1px solid rgba(23, 52, 59, .07); border-radius: 9px; background: rgba(15, 107, 102, .025); }
.boxing-history__action { flex: 0 0 auto; padding: 4px 6px; border-radius: 5px; background: rgba(15, 107, 102, .09); color: var(--archive-teal); font-size: 9px; }
.boxing-history__list > div > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.boxing-history__list strong { overflow: hidden; color: var(--archive-ink); font-family: Arial, sans-serif; font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.boxing-history__list small { overflow: hidden; color: var(--archive-muted); font-size: 8px; text-overflow: ellipsis; white-space: nowrap; }
.carrier-panel__toolbar { display: flex; gap: 8px; align-items: center; }
.carrier-list { display: grid; gap: 8px; }
.carrier-row { display: grid; grid-template-columns: auto minmax(0, 1fr) auto; gap: 12px; align-items: center; padding: 10px 12px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 10px; background: rgba(15, 107, 102, .025); }
.carrier-row.is-withdrawn { opacity: .62; }
.carrier-row__head { display: flex; flex-direction: column; gap: 5px; align-items: flex-start; }
.carrier-row__type { color: var(--archive-muted); font-size: 9px; }
.carrier-row__body { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.carrier-row__body strong { overflow: hidden; color: var(--archive-ink); font-family: Arial, sans-serif; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.carrier-row__body small { overflow: hidden; color: var(--archive-muted); font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.carrier-row__ops { display: flex; flex-wrap: wrap; gap: 6px; justify-content: flex-end; }
@media (max-width: 720px) {
  .carrier-row { grid-template-columns: minmax(0, 1fr); }
  .carrier-row__ops { justify-content: flex-start; }
}
@keyframes approval-stamp-in { from { opacity: 0; transform: scale(1.5) rotate(-20deg); } to { opacity: 1; transform: scale(1) rotate(-12deg); } }
html.dark .approval-checks > div { background: rgba(255, 255, 255, .035); }
.intake-workspace { display: grid; gap: 24px; padding-bottom: 24px; }
.intake-pull, .intake-tray-zone { min-width: 0; }
.intake-section-head { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; margin-bottom: 15px; }
.intake-section-head > div:first-child { display: flex; gap: 11px; align-items: center; }
.intake-section-head > div:first-child > div { display: flex; flex-direction: column; gap: 3px; }
.intake-section-head strong { color: var(--archive-ink); font-size: 14px; }
.intake-section-head > div:first-child > div > span, .intake-count, .intake-filter-result { color: var(--archive-muted); font-size: 11px; }
.intake-step { display: grid; flex: 0 0 32px; place-items: center; width: 32px; height: 32px; border: 1px solid rgba(15, 107, 102, .22); border-radius: 9px; background: rgba(15, 107, 102, .07); color: var(--archive-teal); font-size: 11px; font-weight: 700; }
.intake-pull { padding-bottom: 21px; border-bottom: 1px solid rgba(23, 52, 59, .09); }
.intake-pull__form { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; padding: 14px; border: 1px solid rgba(23, 52, 59, .07); border-radius: 12px; background: rgba(15, 107, 102, .03); }
.intake-stats { display: flex; flex-wrap: wrap; gap: 7px; }
.intake-stats span { padding: 5px 8px; border: 1px solid rgba(23, 52, 59, .07); border-radius: 999px; background: var(--app-card-bg, #fff); color: var(--archive-muted); font-size: 10px; }
.intake-stats b { color: var(--archive-teal); font-size: 12px; }
.intake-filters { display: flex; flex-wrap: wrap; gap: 9px; align-items: center; margin-bottom: 17px; }
.intake-filter-result { margin-left: auto; }
.intake-results { display: grid; gap: 24px; min-height: 210px; }
.submission-tray { position: relative; padding: 48px 17px 19px; overflow: hidden; border: 1px solid var(--archive-cardboard-dark); border-radius: 9px; background: linear-gradient(135deg, rgba(213, 190, 151, .36), rgba(181, 150, 102, .23)); box-shadow: inset 0 3px 10px rgba(85, 68, 46, .13), inset 0 -4px 0 rgba(85, 68, 46, .09); }
.tray-ruler { position: absolute; top: 11px; right: 17px; left: 17px; height: 19px; opacity: .38; background: repeating-linear-gradient(90deg, #6d5c44 0 1px, transparent 1px 12px); mask-image: linear-gradient(to bottom, #000 0 6px, transparent 6px); }
.tray-select-all { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; justify-content: space-between; margin-bottom: 17px; color: #5e503c; }
.tray-select-all > span { font-size: 10px; }
.submission-papers { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 20px 14px; align-items: start; }
.submission-sheet { position: relative; display: flex; flex-direction: column; min-width: 0; min-height: 248px; padding: 17px 15px 13px; border: 1px solid #d9ceba; border-radius: 2px; background: linear-gradient(135deg, #fffef9, #f5efdf); color: #253d40; box-shadow: 2px 3px 0 #e6ddcc, 6px 8px 14px rgba(57, 46, 29, .13); transform: rotate(var(--sheet-turn, 0deg)); transform-origin: center top; transition: transform .25s ease, box-shadow .25s ease, border-color .25s ease; }
.submission-sheet::before { position: absolute; z-index: -1; inset: 4px -4px -4px 4px; border: 1px solid #ddd3c1; background: #eee6d6; content: ''; transform: rotate(1.5deg); }
.submission-sheet:hover { transform: translateY(-4px) rotate(0); box-shadow: 2px 3px 0 #e6ddcc, 10px 15px 21px rgba(57, 46, 29, .17); }
.submission-sheet.is-selected { border-color: rgba(15, 107, 102, .58); box-shadow: 0 0 0 2px rgba(15, 107, 102, .12), 7px 10px 17px rgba(57, 46, 29, .17); transform: translateY(-7px) rotate(0); }
.submission-sheet.is-converting { animation: sheet-to-volume .75s ease-in-out infinite alternate; }
.submission-sheet.is-failed { border-color: rgba(183, 70, 62, .55); }
.submission-sheet__check { position: absolute; top: 11px; right: 10px; height: 20px; }
.submission-sheet__top { display: flex; gap: 6px; align-items: center; padding-right: 25px; color: #7a776b; font-size: 9px; line-height: 1.4; }
.submission-sheet__top span:last-child { flex-shrink: 0; margin-left: auto; }
.submission-sheet h3 { display: -webkit-box; overflow: hidden; min-height: 34px; margin: 13px 0 8px; font-size: 13px; line-height: 1.35; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.submission-sheet > strong { color: #0f6b66; font-size: 11px; }
.submission-sheet > p { margin: 6px 0 10px; overflow: hidden; color: #77766e; font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.submission-sheet__status { display: flex; flex-wrap: wrap; gap: 5px; }
.submission-sheet__status span { padding: 3px 6px; border: 1px solid rgba(15, 107, 102, .16); border-radius: 4px; background: rgba(15, 107, 102, .05); color: #49716c; font-size: 9px; }
.submission-sheet__lines { display: grid; gap: 5px; margin: 12px 0 9px; opacity: .26; }
.submission-sheet__lines i { height: 2px; background: #758582; }
.submission-sheet__lines i:nth-child(2) { width: 88%; }
.submission-sheet__lines i:nth-child(3) { width: 65%; }
.submission-sheet__actions { display: flex; gap: 5px; align-items: center; justify-content: flex-end; margin-top: auto; padding-top: 8px; border-top: 1px dashed rgba(23, 52, 59, .13); }
.submission-sheet__actions :deep(.el-button) { margin-left: 0; padding: 2px 0; font-size: 10px; }
.submission-sheet__motion { position: absolute; right: 12px; bottom: 49px; left: 12px; padding: 6px; border-radius: 5px; background: rgba(15, 107, 102, .9); color: #fff; font-size: 10px; text-align: center; box-shadow: 0 4px 12px rgba(15, 107, 102, .2); }
.submission-sheet__motion--failed { background: rgba(183, 70, 62, .9); }
.submission-track { padding: 15px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 12px; background: var(--app-card-bg, #fff); }
.submission-track--converted { background: linear-gradient(120deg, rgba(15, 107, 102, .04), var(--app-card-bg, #fff) 60%); }
.submission-track--returned { background: linear-gradient(120deg, rgba(183, 70, 62, .04), var(--app-card-bg, #fff) 60%); }
.track-head { display: flex; gap: 10px; align-items: center; margin-bottom: 14px; }
.track-icon { display: grid; flex: 0 0 33px; place-items: center; width: 33px; height: 33px; border: 1px solid rgba(15, 107, 102, .22); border-radius: 8px; background: rgba(15, 107, 102, .07); color: var(--archive-teal); font-size: 12px; font-weight: 700; }
.track-head > div { display: flex; flex: 1; flex-direction: column; gap: 3px; min-width: 0; }
.track-head strong { color: var(--archive-ink); font-size: 12px; }
.track-head > div > span { color: var(--archive-muted); font-size: 10px; }
.track-head > b { color: var(--archive-teal); font-size: 17px; }
.track-items, .return-items { display: grid; gap: 8px; }
.track-item { display: grid; grid-template-columns: 21px 18px 63px minmax(0, 1fr); gap: 8px; align-items: center; min-height: 89px; padding: 5px 12px 5px 7px; border: 1px solid rgba(23, 52, 59, .06); border-radius: 9px; background: rgba(15, 107, 102, .025); }
.track-item > :deep(.archive-volume) { width: 63px; height: 80px; transform: scale(.36) rotate(-1deg); transform-origin: top left; pointer-events: none; }
.track-item > div { display: flex; flex-direction: column; gap: 6px; min-width: 0; }
.track-item strong { overflow: hidden; color: var(--archive-ink); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.track-item > div > span { overflow: hidden; color: var(--archive-muted); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.track-paper { width: 19px; height: 27px; border: 1px solid #d9ceba; background: #fffdf5; box-shadow: 2px 2px 0 #e5dccb; transform: rotate(-7deg); }
.track-arrow { color: var(--archive-teal); font-size: 17px; }
.submission-track--returned .track-icon { border-color: rgba(183, 70, 62, .24); background: rgba(183, 70, 62, .06); color: var(--archive-danger); }
.submission-track--returned .track-head > b { color: var(--archive-danger); }
.return-item { display: flex; gap: 13px; align-items: center; padding: 11px 12px; border-left: 2px solid rgba(183, 70, 62, .25); border-radius: 3px 8px 8px 3px; background: rgba(183, 70, 62, .025); }
.return-stamp { display: grid; flex: 0 0 42px; place-items: center; width: 42px; height: 42px; border: 2px double rgba(183, 70, 62, .6); border-radius: 50%; color: var(--archive-danger); font-size: 10px; font-weight: 700; transform: rotate(-9deg); }
.return-item > div { min-width: 0; }
.return-item strong { color: var(--archive-ink); font-size: 11px; }
.return-item p { margin: 5px 0 0; color: var(--archive-muted); font-size: 10px; line-height: 1.5; }
.conversion-status { margin-right: auto; color: var(--archive-teal); font-size: 12px; font-variant-numeric: tabular-nums; }
@keyframes sheet-to-volume { from { transform: translateY(-5px) rotate(-2deg) scale(.99); } to { transform: translateY(-9px) rotate(1deg) scale(1.015); } }
html.dark .submission-tray { border-color: #68583f; background: linear-gradient(135deg, #4a3f2e, #342e24); }
html.dark .submission-sheet { border-color: #7b715f; background: linear-gradient(135deg, #e8e0cf, #c9bea8); }
html.dark .tray-select-all { color: #d8c8aa; }
html.dark .intake-stats span { background: rgba(255, 255, 255, .035); }
.fascicle-workspace { display: grid; gap: 20px; padding-bottom: 24px; }
.fascicle-toolbar { display: flex; flex-wrap: wrap; gap: 14px; align-items: center; justify-content: space-between; padding: 15px 16px; border: 1px solid rgba(15, 107, 102, .13); border-radius: 12px; background: linear-gradient(120deg, rgba(15, 107, 102, .065), rgba(181, 139, 67, .045)); }
.fascicle-toolbar > div:first-child { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.fascicle-toolbar > div:first-child > span, .fascicle-toolbar small { color: var(--archive-muted); font-size: 10px; }
.fascicle-toolbar strong { overflow: hidden; color: var(--archive-ink); font-size: 14px; text-overflow: ellipsis; white-space: nowrap; }
.fascicle-toolbar__stats { display: flex; gap: 7px; }
.fascicle-toolbar__stats span { padding: 6px 10px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 999px; background: var(--app-card-bg, #fff); color: var(--archive-muted); font-size: 10px; }
.fascicle-toolbar__stats b { color: var(--archive-teal); font-size: 14px; }
.fascicle-controls { display: flex; flex-wrap: wrap; gap: 10px 12px; align-items: center; padding: 12px 14px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 11px; background: var(--app-card-bg, #fff); }
.fascicle-controls label { color: var(--archive-ink); font-size: 12px; font-weight: 650; }
.fascicle-controls :deep(.el-input-number) { width: 138px; }
.fascicle-controls p { flex: 1; min-width: 180px; margin: 0; color: var(--archive-muted); font-size: 10px; line-height: 1.6; }
.fascicle-lock-note { display: flex; gap: 8px; align-items: center; padding: 10px 12px; border: 1px solid rgba(183, 70, 62, .2); border-radius: 9px; background: rgba(183, 70, 62, .055); color: var(--archive-danger); font-size: 11px; line-height: 1.6; }
.fascicle-lock-note .el-icon { flex-shrink: 0; }
.fascicle-workspace__body { display: grid; gap: 19px; min-height: 220px; }
.fascicle-section-head { display: flex; flex-wrap: wrap; gap: 10px; align-items: center; justify-content: space-between; }
.fascicle-section-head > div { display: flex; gap: 10px; align-items: center; }
.fascicle-section-head > div > div { display: flex; flex-direction: column; gap: 3px; }
.fascicle-section-head strong { color: var(--archive-ink); font-size: 13px; }
.fascicle-section-head span { color: var(--archive-muted); font-size: 10px; }
.fascicle-section-head .intake-step { color: var(--archive-teal); font-size: 11px; }
.fascicle-groups { display: grid; gap: 20px; }
.split-group { position: relative; padding: 48px 15px 16px; overflow: hidden; border: 1px solid var(--archive-cardboard-dark); border-radius: 8px; background: linear-gradient(135deg, rgba(213, 190, 151, .34), rgba(181, 150, 102, .2)); box-shadow: inset 0 3px 9px rgba(85, 68, 46, .12); }
.split-group__head { position: relative; z-index: 2; display: grid; grid-template-columns: 41px minmax(0, 1fr) auto; gap: 10px; align-items: center; margin-bottom: 15px; }
.split-group__no { display: grid; place-items: center; width: 41px; height: 41px; border: 1px solid rgba(15, 107, 102, .3); border-radius: 5px; background: rgba(255, 253, 247, .62); color: var(--archive-teal); font-size: 13px; font-weight: 750; }
.split-group__head > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.split-group__head strong { overflow: hidden; color: #3f493f; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.split-group__head > div > span { color: #756b59; font-size: 10px; }
.split-group__pages { padding: 4px 7px; border: 1px solid rgba(85, 68, 46, .22); border-radius: 4px; background: rgba(255, 253, 247, .55); color: #65563f; font-size: 10px; white-space: nowrap; }
.split-group__ruler { position: absolute; top: 14px; right: 17px; left: 17px; height: 20px; opacity: .35; background: repeating-linear-gradient(90deg, #6d5c44 0 1px, transparent 1px 11px); mask-image: linear-gradient(to bottom, #000 0 6px, transparent 6px); }
.sorting-papers { position: relative; display: grid; grid-template-columns: repeat(auto-fill, minmax(118px, 1fr)); gap: 14px 11px; align-items: start; }
.sorting-sheet { position: relative; min-width: 0; min-height: 132px; padding: 12px 11px 10px; border: 1px solid #d9ceba; border-radius: 2px; background: linear-gradient(135deg, #fffef9, #f2ead9); color: #253d40; box-shadow: 2px 3px 0 #e4dac8, 5px 7px 11px rgba(57, 46, 29, .13); }
.sorting-sheet:nth-child(3n + 1) { transform: translateY(2px) rotate(-.8deg); }
.sorting-sheet:nth-child(3n + 2) { transform: translateY(-2px) rotate(.4deg); }
.sorting-sheet__top { display: flex; justify-content: space-between; color: #7a776b; font-size: 9px; }
.sorting-sheet h3 { display: -webkit-box; min-height: 32px; margin: 11px 0 6px; overflow: hidden; font-size: 11px; line-height: 1.45; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.sorting-sheet p { margin: 0; overflow: hidden; color: #77766e; font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.sorting-sheet__folio { display: grid; gap: 5px; margin-top: 13px; opacity: .23; }
.sorting-sheet__folio i { height: 2px; background: #758582; }
.sorting-sheet__folio i:last-child { width: 72%; }
.split-group__motion { position: absolute; right: 15px; bottom: 15px; left: 15px; display: flex; gap: 8px; align-items: center; justify-content: center; padding: 9px; border-radius: 6px; background: rgba(15, 107, 102, .9); color: #fff; font-size: 11px; box-shadow: 0 6px 16px rgba(15, 107, 102, .2); }
.split-group__motion span { width: 12px; height: 12px; border: 2px solid rgba(255, 255, 255, .35); border-top-color: #fff; border-radius: 50%; animation: fascicle-spin .7s linear infinite; }
.bound-results { display: grid; gap: 16px; padding-top: 19px; border-top: 1px solid rgba(23, 52, 59, .09); }
.bound-results__grid { display: flex; flex-wrap: wrap; gap: 17px 13px; }
.bound-result { display: flex; flex-direction: column; align-items: center; width: 158px; }
.bound-result > :deep(.el-button) { margin-left: 0; }
html.dark .fascicle-controls, html.dark .fascicle-toolbar__stats span { background: rgba(255, 255, 255, .035); }
html.dark .split-group { border-color: #68583f; background: linear-gradient(135deg, #4a3f2e, #342e24); }
html.dark .sorting-sheet { border-color: #7b715f; background: linear-gradient(135deg, #e8e0cf, #c9bea8); }
html.dark .split-group__no, html.dark .split-group__pages { border-color: #8c7b60; background: rgba(255, 253, 247, .16); color: #eadfc9; }
html.dark .split-group__head strong, html.dark .split-group__head > div > span { color: #d8c8aa; }
@keyframes fascicle-spin { to { transform: rotate(360deg); } }
.print-workspace { display: grid; gap: 20px; padding-bottom: 24px; }
.print-toolbar { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; padding: 14px 16px; border: 1px solid rgba(15, 107, 102, .13); border-radius: 12px; background: linear-gradient(120deg, rgba(15, 107, 102, .065), rgba(181, 139, 67, .045)); }
.print-toolbar > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.print-toolbar > div > span, .print-toolbar small { color: var(--archive-muted); font-size: 10px; }
.print-toolbar strong { overflow: hidden; color: var(--archive-ink); font-size: 14px; text-overflow: ellipsis; white-space: nowrap; }
.print-template { display: flex; gap: 7px; align-items: center; padding: 6px 9px; border: 1px solid rgba(15, 107, 102, .14); border-radius: 99px; background: var(--app-card-bg, #fff); color: var(--archive-teal); font-size: 10px; }
.print-template i { width: 6px; height: 6px; border-radius: 50%; background: var(--archive-teal); box-shadow: 0 0 0 3px rgba(15, 107, 102, .1); }
.print-bench { display: grid; grid-template-columns: minmax(0, 1fr) 218px; gap: 17px; align-items: start; }
.print-preview-zone, .print-control-zone { min-width: 0; }
.print-zone-head { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.print-zone-head > div { display: flex; gap: 9px; align-items: center; }
.print-zone-head > div > div { display: flex; flex-direction: column; gap: 3px; }
.print-zone-head strong { color: var(--archive-ink); font-size: 12px; }
.print-zone-head span { color: var(--archive-muted); font-size: 9px; }
.print-zone-head .intake-step { color: var(--archive-teal); font-size: 11px; }
.print-preview-stage { display: grid; min-height: 450px; padding: 17px; place-items: center; overflow: hidden; border: 1px solid rgba(23, 52, 59, .08); border-radius: 12px; background: linear-gradient(135deg, rgba(181, 139, 67, .1), rgba(15, 107, 102, .035)); box-shadow: inset 0 2px 8px rgba(29, 55, 58, .05); }
.print-preview-placeholder { display: grid; gap: 11px; width: 70%; padding: 35px 25px; border: 1px solid var(--archive-paper-edge); background: #fffdf7; }
.print-preview-placeholder span { height: 8px; background: #e8e2d5; }
.print-preview-placeholder span:nth-child(2) { width: 75%; }
.print-preview-placeholder span:nth-child(3) { width: 45%; }
.print-control-zone { position: sticky; top: 0; display: grid; gap: 11px; padding: 13px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 12px; background: var(--app-card-bg, #fff); }
.print-machine { position: relative; width: 172px; height: 115px; margin: 3px auto 0; border: 1px solid #71817d; border-radius: 13px 13px 8px 8px; background: linear-gradient(145deg, #e5ebe7, #bccac4); box-shadow: inset 0 2px 0 rgba(255, 255, 255, .7), 0 10px 18px rgba(29, 55, 58, .16); }
.print-machine::after { position: absolute; right: 11px; bottom: -7px; left: 11px; height: 9px; border-radius: 0 0 5px 5px; background: #70817c; content: ''; }
.print-machine__top { position: absolute; top: 14px; right: 14px; left: 14px; display: flex; gap: 6px; align-items: center; height: 28px; padding: 0 9px; border: 1px solid rgba(23, 52, 59, .19); border-radius: 5px; background: linear-gradient(#d6dfda, #c4d0ca); box-shadow: inset 0 2px 4px rgba(23, 52, 59, .1); }
.print-machine__top span { flex: 1; height: 5px; border-radius: 3px; background: repeating-linear-gradient(90deg, #83958e 0 2px, transparent 2px 6px); opacity: .5; }
.print-machine__top i { width: 6px; height: 6px; border-radius: 50%; background: #8da098; }
.print-machine__top i:last-child { background: var(--archive-teal); box-shadow: 0 0 5px rgba(15, 107, 102, .5); }
.print-machine__slot { position: absolute; z-index: 3; top: 49px; right: 20px; left: 20px; height: 9px; overflow: hidden; border: 1px solid #61746e; border-radius: 3px; background: #3e514c; box-shadow: inset 0 2px 3px rgba(0, 0, 0, .35); }
.print-machine__slot b { position: absolute; top: -15px; right: 0; left: 0; height: 23px; background: repeating-linear-gradient(to bottom, #fffef9 0 2px, #ddd6c7 2px 3px); animation: print-feed .65s linear infinite; }
.print-machine__tray { position: absolute; right: 13px; bottom: 8px; left: 13px; height: 42px; border: 1px solid #91a29b; border-radius: 4px 4px 9px 9px; background: linear-gradient(#b5c4bd, #dce4df); transform: perspective(100px) rotateX(12deg); }
.print-machine__tray i { position: absolute; inset: 5px 12px; border: 1px solid #d5cebf; background: #fffdf7; box-shadow: 0 2px 3px rgba(29, 55, 58, .13); }
.print-machine__tray i:nth-child(1) { transform: translate(0, 0); }
.print-machine__tray i:nth-child(2) { transform: translate(2px, -2px); }
.print-machine__tray i:nth-child(3) { transform: translate(4px, -4px); }
.print-machine__tray i:nth-child(4) { transform: translate(6px, -6px); }
.print-machine.is-printed .print-machine__tray i { animation: print-stack .55s ease-out both; }
.print-machine.is-printed .print-machine__tray i:nth-child(2) { animation-delay: .07s; }
.print-machine.is-printed .print-machine__tray i:nth-child(3) { animation-delay: .14s; }
.print-machine.is-printed .print-machine__tray i:nth-child(4) { animation-delay: .21s; }
.print-machine__light { position: absolute; right: 18px; bottom: 18px; width: 7px; height: 7px; border-radius: 50%; background: #7d9489; }
.print-machine.is-feeding .print-machine__light { background: #e2ad4f; box-shadow: 0 0 8px #e2ad4f; animation: print-light .55s ease-in-out infinite alternate; }
.print-machine.is-printed .print-machine__light { background: var(--archive-teal); box-shadow: 0 0 7px rgba(15, 107, 102, .5); }
.print-machine-status { display: flex; gap: 7px; align-items: center; justify-content: center; color: var(--archive-muted); font-size: 10px; }
.print-machine-status > span { width: 6px; height: 6px; border-radius: 50%; background: var(--archive-teal); }
.print-machine-status > span.is-active { background: var(--archive-brass); animation: print-light .55s ease-in-out infinite alternate; }
.print-control-zone :deep(.el-form-item) { margin-bottom: 13px; }
.print-control-zone .panel-hint { margin-top: 0; font-size: 10px; }
.print-receipt { display: grid; gap: 5px; padding: 11px; border: 1px solid rgba(15, 107, 102, .19); border-radius: 9px; background: rgba(15, 107, 102, .055); }
.print-receipt > span { color: var(--archive-muted); font-size: 9px; }
.print-receipt strong { color: var(--archive-teal); font-size: 13px; }
.print-receipt small { color: var(--archive-muted); font-size: 9px; line-height: 1.5; }
.print-receipt :deep(.el-button) { margin: 5px 0 0; }
@keyframes print-feed { from { transform: translateY(0); } to { transform: translateY(31px); } }
@keyframes print-stack { from { opacity: .2; transform: translate(0, -20px); } to { opacity: 1; } }
@keyframes print-light { to { opacity: .45; } }
html.dark .print-toolbar, html.dark .print-control-zone { background: rgba(255, 255, 255, .035); }
html.dark .print-template { background: rgba(255, 255, 255, .04); }
html.dark .print-preview-stage { border-color: rgba(255, 255, 255, .08); background: linear-gradient(135deg, #40382b, #263b3b); }
html.dark .print-machine { filter: brightness(.73); }
.panel-form { display: grid; gap: 17px; }
.panel-form__lead { margin: 0; color: var(--archive-muted); font-size: 13px; line-height: 1.7; }
.panel-form__lead strong { color: var(--archive-ink); }
.box-workspace { display: grid; gap: 18px; padding-bottom: 24px; }
.box-toolbar { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; padding: 14px 16px; border: 1px solid rgba(15, 107, 102, .13); border-radius: 12px; background: linear-gradient(120deg, rgba(15, 107, 102, .065), rgba(181, 139, 67, .045)); }
.box-toolbar > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.box-toolbar > div > span, .box-toolbar small { color: var(--archive-muted); font-size: 10px; }
.box-toolbar strong { overflow: hidden; color: var(--archive-ink); font-size: 14px; text-overflow: ellipsis; white-space: nowrap; }
.box-phase-badge { display: flex; gap: 7px; align-items: center; max-width: 100%; padding: 6px 9px; border: 1px solid rgba(23, 52, 59, .09); border-radius: 99px; background: var(--app-card-bg, #fff); color: var(--archive-muted); font-size: 10px; }
.box-phase-badge i { width: 6px; height: 6px; border-radius: 50%; background: var(--archive-muted); }
.box-phase-badge.is-boxing, .box-phase-badge.is-placing, .box-phase-badge.is-handover, .box-phase-badge.is-leaving { color: var(--archive-brass); }
.box-phase-badge.is-boxing i, .box-phase-badge.is-placing i, .box-phase-badge.is-handover i, .box-phase-badge.is-leaving i { background: var(--archive-brass); box-shadow: 0 0 0 4px rgba(181, 139, 67, .1); animation: print-light .55s ease-in-out infinite alternate; }
.box-phase-badge.is-shelved, .box-phase-badge.is-borrowed { border-color: rgba(15, 107, 102, .18); color: var(--archive-teal); }
.box-phase-badge.is-shelved i, .box-phase-badge.is-borrowed i { background: var(--archive-teal); }
.box-phase-track { position: relative; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 9px; margin: 0; padding: 0; list-style: none; }
.box-phase-track > li { position: relative; display: flex; gap: 9px; align-items: center; min-width: 0; padding: 10px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 10px; background: var(--app-card-bg, #fff); }
.box-phase-track > li > span { display: grid; flex: 0 0 28px; place-items: center; width: 28px; height: 28px; border: 1px solid rgba(23, 52, 59, .12); border-radius: 50%; color: var(--archive-muted); font-family: Arial, sans-serif; font-size: 9px; }
.box-phase-track > li > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.box-phase-track strong { color: var(--archive-ink); font-size: 10px; }
.box-phase-track small { overflow: hidden; color: var(--archive-muted); font-size: 8px; text-overflow: ellipsis; white-space: nowrap; }
.box-phase-track > li.is-active { border-color: rgba(181, 139, 67, .3); background: rgba(181, 139, 67, .07); }
.box-phase-track > li.is-active > span { border-color: var(--archive-brass); color: var(--archive-brass); }
.box-phase-track > li.is-done > span { border-color: rgba(15, 107, 102, .25); background: rgba(15, 107, 102, .1); color: var(--archive-teal); }
.box-workspace__body { display: grid; gap: 17px; min-height: 220px; }
.box-controls { display: grid; grid-template-columns: minmax(0, 1fr) minmax(220px, .85fr); gap: 14px; align-items: start; }
.box-controls :deep(.el-form-item) { margin-bottom: 14px; }
.box-control-note { display: block; margin-top: 7px; color: var(--archive-muted); font-size: 9px; line-height: 1.55; }
.box-destination { display: flex; flex-direction: column; gap: 5px; min-width: 0; padding: 14px; border: 1px solid rgba(15, 107, 102, .14); border-radius: 11px; background: rgba(15, 107, 102, .04); }
.box-destination > span { color: var(--archive-muted); font-size: 9px; }
.box-destination > strong { overflow: hidden; color: var(--archive-teal); font-family: Arial, sans-serif; font-size: 18px; letter-spacing: .04em; text-overflow: ellipsis; white-space: nowrap; }
.box-destination > small { color: var(--archive-muted); font-size: 9px; }
.box-destination dl { display: grid; gap: 7px; margin: 9px 0 0; padding-top: 9px; border-top: 1px solid rgba(23, 52, 59, .07); }
.box-destination dl > div { display: flex; gap: 10px; align-items: center; justify-content: space-between; }
.box-destination dd { margin: 0; color: var(--archive-ink); font-size: 10px; }
.box-destination p { margin: 9px 0 0; color: var(--archive-muted); font-size: 9px; line-height: 1.6; }
.box-destination p.box-destination__error { color: var(--archive-danger); }
.box-receipt { display: grid; grid-template-columns: 48px minmax(0, 1fr) minmax(160px, .65fr); gap: 13px; align-items: center; padding: 15px; border: 1px solid rgba(15, 107, 102, .23); border-radius: 12px; background: linear-gradient(120deg, rgba(15, 107, 102, .09), rgba(181, 139, 67, .04)); animation: box-receipt-in .4s ease-out both; }
.box-receipt__stamp { display: grid; place-items: center; width: 44px; height: 44px; border: 3px double var(--archive-teal); border-radius: 50%; color: var(--archive-teal); font-size: 21px; font-weight: 750; transform: rotate(-10deg); }
.box-receipt > div:nth-child(2) { display: flex; flex-direction: column; gap: 5px; min-width: 0; }
.box-receipt > div:nth-child(2) > span { color: var(--archive-muted); font-size: 9px; }
.box-receipt > div:nth-child(2) > strong { overflow: hidden; color: var(--archive-teal); font-family: Arial, sans-serif; font-size: 18px; letter-spacing: .04em; text-overflow: ellipsis; white-space: nowrap; }
.box-receipt > div:nth-child(2) > small { color: var(--archive-muted); font-size: 9px; line-height: 1.5; }
.box-receipt dl { display: grid; gap: 8px; margin: 0; padding-left: 14px; border-left: 1px solid rgba(23, 52, 59, .08); }
.box-receipt dl > div { display: flex; gap: 10px; align-items: center; justify-content: space-between; }
.box-receipt dd { margin: 0; color: var(--archive-ink); font-size: 10px; }
@keyframes box-receipt-in { from { opacity: 0; transform: translateY(8px); } to { opacity: 1; transform: translateY(0); } }
html.dark .box-phase-badge, html.dark .box-phase-track > li { background: rgba(255, 255, 255, .035); }
html.dark .box-destination { background: rgba(15, 107, 102, .07); }
.borrow-workspace, .return-workspace, .transfer-workspace { display: grid; gap: 18px; padding-bottom: 24px; }
.transfer-location-summary { display: grid; grid-template-columns: minmax(0, 1fr) auto minmax(0, 1fr); gap: 12px; align-items: center; padding: 16px; border: 1px solid rgba(15, 107, 102, .16); border-radius: 12px; background: rgba(15, 107, 102, .045); }
.transfer-location-summary > div { display: flex; flex-direction: column; gap: 6px; min-width: 0; }
.transfer-location-summary span { color: var(--archive-muted); font-size: 10px; }
.transfer-location-summary strong { color: var(--archive-teal); font-size: 13px; line-height: 1.5; }
.transfer-location-summary small { color: var(--archive-muted); font-size: 10px; line-height: 1.5; }
.transfer-location-summary__arrow { color: var(--archive-brass); font-size: 20px; }
.box-phase-badge.is-completed { border-color: rgba(15, 107, 102, .18); color: var(--archive-teal); }
.box-phase-badge.is-completed i { background: var(--archive-teal); }
.handover-print-root { display: none; }
.borrow-toolbar { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; padding: 14px 16px; border: 1px solid rgba(15, 107, 102, .13); border-radius: 12px; background: linear-gradient(120deg, rgba(15, 107, 102, .065), rgba(181, 139, 67, .045)); }
.borrow-toolbar > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.borrow-toolbar > div > span, .borrow-toolbar small { color: var(--archive-muted); font-size: 10px; }
.borrow-toolbar strong { overflow: hidden; color: var(--archive-ink); font-size: 14px; text-overflow: ellipsis; white-space: nowrap; }
.borrow-controls { display: grid; grid-template-columns: minmax(0, 1fr) minmax(220px, .85fr); gap: 14px; align-items: start; }
.borrow-controls :deep(.el-form-item) { margin-bottom: 14px; }
.borrow-form-row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.borrow-request-note { display: flex; flex-wrap: wrap; gap: 4px 12px; margin-top: 7px; color: var(--archive-muted); font-size: 9px; line-height: 1.5; }
.borrow-destination { display: flex; flex-direction: column; gap: 5px; min-width: 0; padding: 14px; border: 1px solid rgba(15, 107, 102, .14); border-radius: 11px; background: rgba(15, 107, 102, .04); }
.borrow-destination > span { color: var(--archive-muted); font-size: 9px; }
.borrow-destination > strong { overflow: hidden; color: var(--archive-teal); font-family: Arial, sans-serif; font-size: 18px; letter-spacing: .04em; text-overflow: ellipsis; white-space: nowrap; }
.borrow-destination > small { color: var(--archive-muted); font-size: 9px; line-height: 1.5; }
.borrow-destination dl { display: grid; gap: 7px; margin: 9px 0 0; padding-top: 9px; border-top: 1px solid rgba(23, 52, 59, .07); }
.borrow-destination dl > div { display: flex; gap: 10px; align-items: center; justify-content: space-between; }
.borrow-destination dt { color: var(--archive-muted); font-size: 9px; }
.borrow-destination dd { margin: 0; color: var(--archive-ink); font-size: 10px; text-align: right; }
.borrow-destination p { margin: 9px 0 0; color: var(--archive-muted); font-size: 9px; line-height: 1.6; }
.borrow-empty-note, .return-motion-status { padding: 12px 14px; border: 1px dashed rgba(181, 139, 67, .3); border-radius: 10px; background: rgba(181, 139, 67, .06); color: var(--archive-muted); font-size: 11px; line-height: 1.7; }
.return-motion-status { text-align: center; }
.borrow-receipt { display: grid; grid-template-columns: 48px minmax(0, 1fr) minmax(170px, .7fr); gap: 13px; align-items: center; padding: 15px; border: 1px solid rgba(15, 107, 102, .23); border-radius: 12px; background: linear-gradient(120deg, rgba(15, 107, 102, .09), rgba(181, 139, 67, .04)); animation: box-receipt-in .4s ease-out both; }
.borrow-receipt > div:nth-child(2) { display: flex; flex-direction: column; gap: 5px; min-width: 0; }
.borrow-receipt > div:nth-child(2) > span { color: var(--archive-muted); font-size: 9px; }
.borrow-receipt > div:nth-child(2) > strong { overflow: hidden; color: var(--archive-teal); font-family: Arial, sans-serif; font-size: 17px; text-overflow: ellipsis; white-space: nowrap; }
.borrow-receipt > div:nth-child(2) > small { color: var(--archive-muted); font-size: 9px; line-height: 1.5; }
.borrow-receipt dl { display: grid; gap: 8px; margin: 0; padding-left: 14px; border-left: 1px solid rgba(23, 52, 59, .08); }
.borrow-receipt dl > div { display: flex; gap: 10px; align-items: center; justify-content: space-between; }
.borrow-receipt dt { color: var(--archive-muted); font-size: 9px; }
.borrow-receipt dd { margin: 0; color: var(--archive-ink); font-size: 10px; text-align: right; }
.borrow-summary { overflow: hidden; margin-top: 14px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 12px; background: rgba(15, 107, 102, .03); }
.borrow-summary .rack-location-stats > div { border-bottom: 1px solid rgba(23, 52, 59, .06); }
.borrow-summary .rack-location-stats > div:nth-last-child(-n + 2) { border-bottom: 0; }
.borrow-summary .rack-location-stats dd { white-space: normal; overflow-wrap: anywhere; }
.borrowed-placement { margin-top: 14px; }
.stage-state--borrowed.is-overdue { border-color: rgba(183, 70, 62, .35); background: rgba(183, 70, 62, .055); }
.stage-state--borrowed.is-overdue .borrowed-tag { border-color: var(--archive-danger); color: var(--archive-danger); }
.return-overdue { padding: 10px 12px; border: 1px solid rgba(183, 70, 62, .25); border-radius: 9px; background: rgba(183, 70, 62, .06); color: var(--archive-danger); font-size: 11px; line-height: 1.6; }
.return-handover-meta { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); overflow: hidden; border: 1px solid rgba(23, 52, 59, .08); border-radius: 10px; }
.return-handover-meta > div { display: flex; flex-direction: column; gap: 5px; min-width: 0; padding: 10px 12px; border-right: 1px solid rgba(23, 52, 59, .07); }
.return-handover-meta > div:last-child { border-right: 0; }
.return-handover-meta span { color: var(--archive-muted); font-size: 9px; }
.return-handover-meta strong { overflow: hidden; color: var(--archive-ink); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.handover-timeline ol { display: grid; gap: 0; margin: 0; padding: 0 0 0 7px; list-style: none; }
.handover-timeline li { position: relative; display: grid; grid-template-columns: 34px minmax(0, 1fr); gap: 11px; padding-bottom: 15px; }
.handover-timeline li:not(:last-child)::before { position: absolute; top: 31px; bottom: 0; left: 16px; width: 1px; background: rgba(15, 107, 102, .18); content: ''; }
.handover-timeline__point { z-index: 1; display: grid; place-items: center; width: 32px; height: 32px; border: 2px solid rgba(15, 107, 102, .25); border-radius: 50%; background: var(--app-card-bg, #fff); color: var(--archive-teal); font-size: 11px; font-weight: 700; }
.handover-timeline li.is-return .handover-timeline__point { border-color: rgba(181, 139, 67, .35); color: var(--archive-brass); }
.handover-timeline__content { min-width: 0; padding: 10px 12px; border: 1px solid rgba(23, 52, 59, .07); border-radius: 10px; background: rgba(15, 107, 102, .025); }
.handover-timeline__content header { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; justify-content: space-between; }
.handover-timeline__content header strong { color: var(--archive-ink); font-size: 11px; }
.handover-timeline__content p { margin: 7px 0 0; color: var(--archive-muted); font-size: 10px; line-height: 1.6; overflow-wrap: anywhere; }
.handover-timeline__content p span { padding: 0 4px; color: var(--archive-teal); }
.handover-timeline__content dl { display: flex; flex-wrap: wrap; gap: 6px 15px; margin: 8px 0 0; }
.handover-timeline__content dl > div { display: flex; gap: 6px; }
.handover-timeline__content dt, .handover-timeline__content dd { margin: 0; font-size: 9px; }
.handover-timeline__content dt { color: var(--archive-muted); }
.handover-timeline__content dd { color: var(--archive-ink); }
.handover-timeline__content > small { display: block; margin-top: 7px; color: var(--archive-muted); font-size: 9px; line-height: 1.5; overflow-wrap: anywhere; }
html.dark .borrow-toolbar, html.dark .borrow-destination { background: rgba(255, 255, 255, .035); }
html.dark .borrow-summary, html.dark .handover-timeline__content { background: rgba(255, 255, 255, .025); }
html.dark .handover-timeline__point { background: #10272b; }
html.dark .volume-row,
html.dark .print-types button { background: rgba(255, 255, 255, .035); }
html.dark .state-object { filter: brightness(.72); }
.destroy-workspace { display: grid; gap: 18px; min-width: 0; padding-bottom: 24px; }
.destroy-toolbar { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; padding: 14px 16px; border: 1px solid rgba(183, 70, 62, .18); border-radius: 12px; background: linear-gradient(120deg, rgba(183, 70, 62, .065), rgba(181, 139, 67, .035)); }
.destroy-toolbar > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.destroy-toolbar > div > span, .destroy-toolbar small { color: var(--archive-muted); font-size: 10px; }
.destroy-toolbar strong { overflow: hidden; color: var(--archive-ink); font-size: 14px; text-overflow: ellipsis; white-space: nowrap; }
.destroy-phase-track { grid-template-columns: repeat(4, minmax(0, 1fr)); }
.destroy-workspace__body { display: grid; gap: 16px; min-width: 0; }
.destroy-request-card { overflow: hidden; border: 1px solid rgba(23, 52, 59, .09); border-radius: 12px; background: var(--app-card-bg, #fff); }
.destroy-request-card > div:first-child { display: flex; flex-direction: column; gap: 5px; padding: 14px 16px 10px; }
.destroy-request-card > div:first-child > span, .destroy-section-title small { color: var(--archive-muted); font-size: 10px; }
.destroy-request-card > div:first-child > strong { color: var(--archive-ink); font-family: Arial, sans-serif; font-size: 16px; }
.destroy-request-card > div:first-child > small { color: var(--archive-muted); font-size: 10px; line-height: 1.6; overflow-wrap: anywhere; }
.destroy-request-card > .el-tag { margin: 0 16px 12px; }
.destroy-request-card .rack-location-stats { border-top: 1px solid rgba(23, 52, 59, .07); background: rgba(15, 107, 102, .025); }
.destroy-section-title { display: flex; flex-wrap: wrap; gap: 5px 12px; align-items: center; justify-content: space-between; margin-bottom: 10px; }
.destroy-section-title > span { color: var(--archive-ink); font-size: 12px; font-weight: 700; }
.destroy-approval, .destroy-rejected, .destroy-plan, .destroy-receipt-form, .destroy-confirm { padding: 15px 16px; border: 1px solid rgba(23, 52, 59, .09); border-radius: 12px; background: rgba(181, 139, 67, .035); }
.destroy-approval p, .destroy-rejected, .destroy-confirm p { margin: 0; color: var(--archive-muted); font-size: 11px; line-height: 1.75; }
.destroy-rejected { border-color: rgba(183, 70, 62, .2); background: rgba(183, 70, 62, .05); color: var(--archive-danger); }
.destroy-reject-reason { margin-top: 6px; color: var(--archive-ink); font-size: 12px; line-height: 1.7; }
.destroy-confirm { border-color: rgba(183, 70, 62, .23); background: rgba(183, 70, 62, .045); }
.destroy-confirm :deep(.el-checkbox) { align-items: flex-start; color: var(--archive-ink); white-space: normal; }
.destroy-confirm :deep(.el-checkbox__label) { white-space: normal; line-height: 1.6; }
.destroy-confirm p { margin-top: 10px; }
.destroy-form :deep(.el-form-item) { margin-bottom: 14px; }
.destroy-form-row { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.destroy-records { display: grid; gap: 10px; }
.destroy-record { display: grid; gap: 9px; min-width: 0; padding: 13px 14px; border: 1px solid rgba(23, 52, 59, .09); border-radius: 11px; background: var(--app-card-bg, #fff); }
.destroy-record header { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; justify-content: space-between; }
.destroy-record header strong { color: var(--archive-ink); font-size: 11px; }
.destroy-record p { margin: 0; color: var(--archive-teal); font-size: 10px; line-height: 1.6; overflow-wrap: anywhere; }
.destroy-record dl { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 14px; margin: 0; }
.destroy-record dl > div { display: flex; gap: 8px; justify-content: space-between; min-width: 0; }
.destroy-record dt { color: var(--archive-muted); font-size: 9px; white-space: nowrap; }
.destroy-record dd { margin: 0; overflow: hidden; color: var(--archive-ink); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.destroy-record > small { color: var(--archive-muted); font-size: 9px; line-height: 1.6; overflow-wrap: anywhere; }
.destroy-record > .el-button { justify-self: start; }
.destroy-motion { display: flex; flex-direction: column; gap: 8px; align-items: center; justify-content: center; min-height: 210px; padding: 22px; border: 1px solid rgba(183, 70, 62, .16); border-radius: 12px; background: linear-gradient(135deg, rgba(183, 70, 62, .045), rgba(23, 52, 59, .025)); text-align: center; }
.destroy-motion__object { position: relative; width: 176px; height: 176px; margin-bottom: 4px; animation: destroy-object-settle .72s ease-in both; }
.destroy-motion__object :deep(.archive-volume) { position: absolute; top: 18px; left: 38px; transform: scale(.74); transform-origin: top left; filter: grayscale(.7) drop-shadow(0 10px 12px rgba(29, 55, 58, .12)); }
.destroy-motion__object > span { position: absolute; right: 23px; bottom: 22px; display: grid; place-items: center; width: 42px; height: 42px; border: 3px double var(--archive-danger); border-radius: 50%; color: var(--archive-danger); font-size: 19px; font-weight: 750; transform: rotate(-9deg); }
.destroy-motion > strong { color: var(--archive-ink); font-size: 13px; }
.destroy-motion > small { color: var(--archive-muted); font-size: 10px; }
.destroy-receipt { border-color: rgba(183, 70, 62, .25); background: linear-gradient(120deg, rgba(183, 70, 62, .07), rgba(181, 139, 67, .035)); }
.destroy-receipt .box-receipt__stamp { border-color: var(--archive-danger); color: var(--archive-danger); }
.destroy-receipt > div:nth-child(2) > strong { color: var(--archive-danger); }
.destroy-summary { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 1px; overflow: hidden; margin-top: 14px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 10px; background: rgba(23, 52, 59, .07); }
.destroy-summary > div { display: flex; flex-direction: column; gap: 5px; min-width: 0; padding: 10px 12px; background: var(--app-card-bg, #fff); }
.destroy-summary span { color: var(--archive-muted); font-size: 9px; }
.destroy-summary strong { overflow: hidden; color: var(--archive-ink); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.destroy-footer-status { margin-right: auto; color: var(--archive-muted); font-size: 11px; line-height: 1.6; }
.destroy-footer-status.is-ready { color: var(--archive-danger); font-weight: 650; }
@keyframes destroy-object-settle { from { opacity: 1; transform: translateY(-5px) rotate(-1deg); } to { opacity: .64; transform: translateY(0) rotate(0); } }
html.dark .destroy-toolbar, html.dark .destroy-approval, html.dark .destroy-rejected, html.dark .destroy-plan, html.dark .destroy-receipt-form, html.dark .destroy-confirm, html.dark .destroy-motion { background: rgba(255, 255, 255, .035); }
html.dark .destroy-request-card, html.dark .destroy-record { border-color: rgba(255, 255, 255, .09); background: rgba(255, 255, 255, .035); }
html.dark .destroy-request-card .rack-location-stats, html.dark .destroy-summary { background: rgba(255, 255, 255, .06); }
html.dark .destroy-summary > div { background: #172c31; }
html.dark .destroy-motion__object :deep(.archive-volume) { filter: grayscale(.8) brightness(.72); }
@media (max-width: 1200px) {
  .lifecycle-layout { grid-template-columns: minmax(280px, .78fr) minmax(0, 1.3fr); }
  .print-types { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .context-strip { grid-template-columns: 1fr 1fr; }
  .context-item--wide { display: none; }
  .context-item:nth-child(2) { border-right: 0; }
}
@media (max-width: 900px) {
  .lifecycle-layout { grid-template-columns: 1fr; }
  .volume-panel { position: static; }
  .volume-list { height: 360px; }
  .pipeline-panel { min-height: 570px; }
}
@media (max-width: 760px) {
  .print-bench { grid-template-columns: minmax(0, 1fr); }
  .print-control-zone { position: static; grid-template-columns: minmax(150px, .8fr) minmax(0, 1.2fr); align-items: start; }
  .print-machine-status { grid-column: 1; }
  .print-control-zone :deep(.el-form) { grid-column: 2; grid-row: 1 / span 3; }
  .print-control-zone .panel-hint, .print-receipt { grid-column: 1 / -1; }
  .print-preview-stage { min-height: 420px; padding: 12px; }
  .approval-review { grid-template-columns: 120px minmax(0, 1fr); gap: 15px; padding: 15px; }
  .approval-review__object { min-height: 165px; }
  .approval-review__object :deep(.archive-volume) { transform: scale(.62) rotate(-2deg); }
  .approval-checks { grid-template-columns: 1fr; }
  .rack-location-stats { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .rack-location-stats > div { border-bottom: 1px solid rgba(23, 52, 59, .06); }
  .rack-location-stats > div:nth-child(2) { border-right: 0; }
  .rack-location-stats > div:nth-last-child(-n + 2) { border-bottom: 0; }
  .box-controls, .borrow-controls { grid-template-columns: minmax(0, 1fr); }
  .box-receipt, .borrow-receipt { grid-template-columns: 44px minmax(0, 1fr); }
  .box-receipt dl, .borrow-receipt dl { grid-column: 1 / -1; padding: 10px 0 0; border-top: 1px solid rgba(23, 52, 59, .08); border-left: 0; }
  .destroy-phase-track { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .destroy-record dl { grid-template-columns: 1fr; }
  .destroy-receipt { grid-template-columns: 44px minmax(0, 1fr); }
  .destroy-receipt dl { grid-column: 1 / -1; padding: 10px 0 0; border-top: 1px solid rgba(23, 52, 59, .08); border-left: 0; }
  .return-handover-meta { grid-template-columns: 1fr; }
  .return-handover-meta > div { border-right: 0; border-bottom: 1px solid rgba(23, 52, 59, .07); }
  .return-handover-meta > div:last-child { border-bottom: 0; }
}
@media (max-width: 600px) {
  .archive-page-head { gap: 12px; }
  .pipeline-body { padding: 13px; }
  .pipeline-head { align-items: flex-start; }
  .pipeline-head h2 { font-size: 15px; }
  .stage-actions { min-height: 330px; padding-top: 20px; }
  .print-types { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .print-types button { min-height: 112px; }
  .print-control-zone { grid-template-columns: minmax(0, 1fr); }
  .print-machine-status, .print-control-zone :deep(.el-form), .print-control-zone .panel-hint, .print-receipt { grid-column: 1; grid-row: auto; }
  .print-machine { width: 158px; }
  .print-toolbar { align-items: flex-start; }
  .print-template { max-width: 100%; }
  .print-preview-stage { min-height: 405px; padding: 9px; }
  .print-history { grid-template-columns: 1fr; }
  .stage-state { gap: 15px; padding: 15px; }
  .state-object { flex-basis: 76px; width: 76px; height: 92px; }
  .action-heading h3, .stage-state h3 { font-size: 16px; }
  .approval-review { grid-template-columns: minmax(0, 1fr); }
  .approval-review__object { min-height: 140px; border-right: 0; border-bottom: 1px solid rgba(23, 52, 59, .08); }
  .approval-review__object :deep(.archive-volume) { transform: scale(.58) rotate(-2deg); }
  .approval-review__stamp { right: calc(50% - 92px); bottom: 4px; }
  .approval-review__content h3 { font-size: 15px; }
  .rack-location-card__head strong { font-size: 17px; }
  .boxing-history__list { grid-template-columns: 1fr; }
  .box-phase-track { gap: 6px; }
  .box-phase-track > li { gap: 6px; padding: 8px 6px; }
  .box-phase-track > li > span { flex-basis: 24px; width: 24px; height: 24px; }
  .box-phase-track small { display: none; }
  .box-toolbar, .borrow-toolbar, .destroy-toolbar { align-items: flex-start; }
  .box-receipt, .borrow-receipt { grid-template-columns: 38px minmax(0, 1fr); padding: 12px; }
  .box-receipt__stamp { width: 36px; height: 36px; font-size: 17px; }
  .box-receipt > div:nth-child(2) > strong, .borrow-receipt > div:nth-child(2) > strong { font-size: 16px; }
  .destroy-receipt { grid-template-columns: 38px minmax(0, 1fr); padding: 12px; }
  .destroy-receipt .box-receipt__stamp { width: 36px; height: 36px; font-size: 17px; }
  .destroy-receipt > div:nth-child(2) > strong { font-size: 16px; }
  .destroy-form-row { grid-template-columns: 1fr; gap: 0; }
  .destroy-approval, .destroy-rejected, .destroy-plan, .destroy-receipt-form, .destroy-confirm { padding: 13px; }
  .destroy-footer-status { flex-basis: 100%; }
  .borrow-form-row { grid-template-columns: 1fr; gap: 0; }
  .handover-timeline li { grid-template-columns: 29px minmax(0, 1fr); gap: 8px; }
  .handover-timeline__point { width: 28px; height: 28px; }
  .handover-timeline li:not(:last-child)::before { left: 13px; top: 27px; }
  .handover-timeline__content dl { display: grid; }
  .volume-row { grid-template-columns: 82px minmax(0, 1fr); }
  .intake-workspace { gap: 21px; }
  .fascicle-toolbar { align-items: flex-start; }
  .fascicle-controls { align-items: stretch; }
  .fascicle-controls :deep(.el-input-number) { width: 100%; }
  .fascicle-controls p { flex-basis: 100%; min-width: 0; }
  .split-group { padding: 46px 10px 13px; }
  .split-group__head { grid-template-columns: 36px minmax(0, 1fr); gap: 8px; }
  .split-group__no { width: 36px; height: 36px; }
  .split-group__pages { grid-column: 2; justify-self: start; }
  .sorting-papers { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px 9px; }
  .sorting-sheet { min-height: 126px; padding: 10px 9px; }
  .fascicle-preview--bind { padding: 11px; }
  .fascicle-bind-item, .bound-result { width: 145px; }
  .intake-pull__form { align-items: stretch; padding: 12px; }
  .intake-pull__form .el-select { width: 100% !important; }
  .intake-pull__form .el-input-number { width: 100% !important; }
  .intake-pull__form .el-button { width: 100%; margin-left: 0; }
  .intake-stats { width: 100%; }
  .intake-filter-result { margin-left: 0; }
  .submission-tray { padding: 45px 12px 15px; }
  .submission-papers { grid-template-columns: minmax(0, 1fr); }
  .submission-sheet { min-height: 238px; }
  .track-item { grid-template-columns: 17px 14px 51px minmax(0, 1fr); gap: 5px; padding-right: 8px; }
  .track-item > :deep(.archive-volume) { width: 51px; height: 65px; transform: scale(.29) rotate(-1deg); }
  .return-item { align-items: flex-start; }
}
@media (prefers-reduced-motion: reduce) {
  .submission-sheet, .submission-sheet:hover, .submission-sheet.is-selected { transform: none; transition: none; }
  .submission-sheet.is-converting { animation: none; }
  .sorting-sheet, .split-group__motion span { animation: none; }
  .sorting-sheet:nth-child(n) { transform: none; }
  .print-machine__slot b, .print-machine__tray i, .print-machine__light, .print-machine-status > span { animation: none !important; }
  .binding-progress > span > i, .print-types button { transition: none; }
  .approval-review.is-approved .approval-review__stamp, .box-phase-badge i, .box-receipt, .borrow-receipt { animation: none !important; }
  .destroy-motion__object { animation: none !important; opacity: .64; transform: none; }
  .destroy-receipt { animation: none !important; }
}
@media print {
  :global(body) * { visibility: hidden !important; }
  .handover-print-root, .handover-print-root * { visibility: visible !important; }
  .handover-print-root { position: absolute; top: 0; left: 0; display: block; width: 100%; padding: 0; }
  .handover-print-root :deep(.print-document) { width: 100%; min-height: 0; border: 0; box-shadow: none; }
}
</style>
