<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <section class="manual-entry">
    <header class="manual-hero">
      <div>
        <span class="manual-hero__eyebrow">独立档案登记</span>
        <h1>手动录入</h1>
        <p>直接登记案卷和卷内文件，不要求先与会计系统对接，也不需要来源单据。</p>
      </div>
      <el-button icon="FolderOpened" @click="$router.push('/archive/filing')">前往归档整理</el-button>
    </header>

    <el-alert
      title="“收集 · 提交单托盘”用于接收或拉取外部来源单据，不是独立使用本系统的唯一入口。"
      type="success"
      :closable="false"
      show-icon
      class="manual-notice"
    />

    <div class="manual-route-grid">
      <article class="manual-route-card is-current">
        <span class="manual-route-card__icon"><el-icon><EditPen /></el-icon></span>
        <div>
          <strong>自行登记的档案</strong>
          <p>适合没有系统对接、合同、报告、银行回单或其它自行保管的档案。</p>
        </div>
        <el-tag type="success" effect="plain">当前入口</el-tag>
      </article>
      <article class="manual-route-card">
        <span class="manual-route-card__icon"><el-icon><Connection /></el-icon></span>
        <div>
          <strong>已对接系统的单据</strong>
          <p>先到“生命周期工作台”收集提交单，再按来源单据建卷。</p>
        </div>
        <el-button text type="primary" @click="$router.push('/lifecycle')">查看收集托盘</el-button>
      </article>
    </div>

    <template v-if="created.archive.id">
      <el-card shadow="never" class="manual-card manual-result" ref="resultRef">
        <template #header>
          <div class="manual-card__head">
            <div>
              <span class="manual-section-kicker">登记完成</span>
              <h2>{{ created.archive.archiveTitle || created.archive.title }}</h2>
            </div>
            <el-tag type="warning" effect="plain">待归档</el-tag>
          </div>
        </template>

        <el-descriptions :column="3" border>
          <el-descriptions-item label="档案号">{{ created.archive.archiveNo }}</el-descriptions-item>
          <el-descriptions-item label="档案类型">{{ archiveTypeLabel(created.archive.archiveType) }}</el-descriptions-item>
          <el-descriptions-item label="载体">{{ created.archive.carrierType === 'ELECTRONIC' ? '电子' : '纸质' }}</el-descriptions-item>
          <el-descriptions-item label="年度">{{ created.archive.archiveYear }}</el-descriptions-item>
          <el-descriptions-item label="期间">{{ created.archive.archivePeriod }}</el-descriptions-item>
          <el-descriptions-item label="卷内件数">{{ created.items.length }} 件</el-descriptions-item>
          <el-descriptions-item v-if="created.archive.carrierType === 'PAPER'" label="原件存放地点" :span="3">
            {{ created.archive.paperLocation || '未分配库位，可在入柜时补充' }}
          </el-descriptions-item>
        </el-descriptions>

        <el-alert
          title="案卷目录已建立，尚未执行归档。请到“归档整理”核对卷内目录，再按正常流程发起归档。"
          type="info"
          :closable="false"
          show-icon
          class="manual-result__notice"
        />

        <section class="manual-upload-section">
          <div class="manual-section-head">
            <div>
              <h3>上传案卷文件</h3>
              <p>
                {{ created.archive.carrierType === 'ELECTRONIC'
                  ? '按卷内件分别上传电子文件；文件保存在本系统，不依赖外部文件服务。'
                  : '可将扫描件或补充材料按卷内件上传；纸质原件仍按库位归档。' }}
                单次上传不超过 64 MB。
              </p>
            </div>
            <el-button
              v-if="canViewArchives && uploadedRows.length"
              icon="View"
              @click="viewUploadedFiles"
            >查看已上传文件</el-button>
          </div>

          <div class="manual-upload-list">
            <article v-for="item in created.items" :key="item.id" class="manual-upload-row">
              <div class="manual-upload-row__title">
                <span>第 {{ item.seqNo }} 件</span>
                <strong>{{ item.title }}</strong>
                <small>{{ uploadedFiles[item.id]?.length || 0 }} 个文件</small>
              </div>
              <el-upload
                drag
                :show-file-list="false"
                :disabled="uploadingIds.includes(item.id)"
                :http-request="(options) => uploadFile(item, options)"
              >
                <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
                <div class="el-upload__text">选择文件上传到此件</div>
                <template #tip>
                  <div class="el-upload__tip">可多次上传，文件名按卷内件分别保存</div>
                </template>
              </el-upload>
              <el-progress
                v-if="uploadingIds.includes(item.id)"
                :percentage="uploadPercents[item.id] || 0"
                :stroke-width="6"
                class="manual-upload-row__progress"
              />
              <div v-if="uploadedFiles[item.id]?.length" class="manual-upload-row__files">
                <div v-for="file in uploadedFiles[item.id]" :key="file.fileId" class="manual-file-chip">
                  <span class="manual-file-chip__name" :title="file.fileName">{{ file.fileName }}</span>
                  <span class="manual-file-chip__size">{{ formatBytes(file.fileSize) }}</span>
                  <el-button link type="primary" icon="View" @click="previewFile(file)">预览</el-button>
                  <el-button
                    link
                    type="danger"
                    icon="Delete"
                    :loading="deletingFileId === file.fileId"
                    @click="removeFile(item, file)"
                  >删除</el-button>
                </div>
              </div>
            </article>
          </div>
        </section>

        <section v-if="created.archive.carrierType === 'PAPER'" class="manual-paper-done">
          <el-icon><Files /></el-icon>
          <div>
            <strong>纸质案卷已登记连续页码</strong>
            <p>请按卷内目录整理实物；扫描件可在此上传，归档前完成核对。</p>
          </div>
        </section>

        <div class="manual-result__actions">
          <el-button type="primary" @click="$router.push('/archive/filing')">前往归档整理</el-button>
          <el-button @click="resetForm">继续手动录入</el-button>
        </div>
      </el-card>
      <FileViewer ref="fileViewer" />
    </template>

    <el-card v-else-if="canCreate" shadow="never" class="manual-card">
      <template #header>
        <div class="manual-card__head">
          <div>
            <span class="manual-section-kicker">第一步</span>
            <h2>登记案卷与卷内目录</h2>
          </div>
          <span class="manual-card__hint">带 * 的项目为必填</span>
        </div>
      </template>

      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" class="manual-form">
        <section class="manual-form__section">
          <div class="manual-section-head">
            <div><h3>案卷信息</h3><p>档案号和立卷人由系统按规则生成，不需要填写内部编号。</p></div>
          </div>
          <el-row :gutter="20">
            <el-col :xs="24" :md="16">
              <el-form-item label="档案题名" prop="title">
                <el-input v-model="form.title" maxlength="200" show-word-limit placeholder="例如：2026年度合同档案" />
              </el-form-item>
            </el-col>
            <el-col :xs="24" :md="8">
              <el-form-item label="档案类型" prop="archiveType">
                <el-select v-model="form.archiveType" class="manual-full-control">
                  <el-option v-for="type in archiveTypeList" :key="type.typeCode" :label="type.label" :value="type.typeCode" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :xs="24">
              <el-form-item label="载体类型" prop="carrierType">
                <el-radio-group v-model="form.carrierType" class="manual-carrier-group">
                  <el-radio-button value="PAPER">纸质</el-radio-button>
                  <el-radio-button value="ELECTRONIC">电子</el-radio-button>
                </el-radio-group>
                <span class="manual-field-help">
                  {{ form.carrierType === 'PAPER' ? '纸质案卷在下方逐件填写页数，起页由系统连续计算。' : '电子案卷不编页码，创建后再按件上传文件。' }}
                </span>
              </el-form-item>
            </el-col>
            <el-col :xs="12" :md="6">
              <el-form-item label="年度" prop="archiveYear">
                <el-input-number v-model="form.archiveYear" :min="2000" :max="2100" :controls="false" class="manual-full-control" placeholder="2026" />
              </el-form-item>
            </el-col>
            <el-col :xs="12" :md="6">
              <el-form-item label="期间" prop="archivePeriod">
                <el-date-picker
                  v-model="form.archivePeriod"
                  type="month"
                  format="YYYY年MM月"
                  value-format="YYYY-MM"
                  class="manual-full-control"
                  placeholder="选择月份"
                />
              </el-form-item>
            </el-col>
            <el-col :xs="24" :md="6">
              <el-form-item label="保管期限" prop="retentionPeriod">
                <el-select v-model="form.retentionPeriod" class="manual-full-control">
                  <el-option v-for="years in [3, 10, 30]" :key="years" :label="`${years} 年`" :value="years" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col v-if="form.carrierType === 'PAPER'" :xs="24">
              <el-form-item label="原件存放地点">
                <div class="manual-location">
                  <el-select
                    v-model="form.paperArea"
                    placeholder="选择库房"
                    class="manual-location__area"
                    clearable
                    @change="onAreaChange"
                  >
                    <el-option v-for="area in areaOptions" :key="area" :label="area" :value="area" />
                  </el-select>
                  <el-select
                    v-model="form.paperShelfId"
                    placeholder="选择货架"
                    class="manual-location__shelf"
                    :disabled="!form.paperArea"
                    clearable
                    @change="onShelfChange"
                  >
                    <el-option v-for="shelf in shelfOptions" :key="shelf.id" :label="shelfLabel(shelf)" :value="shelf.id" />
                  </el-select>
                  <el-select
                    v-model="form.paperBoxId"
                    placeholder="选择档案盒"
                    class="manual-location__box"
                    :disabled="!form.paperShelfId"
                    clearable
                  >
                    <el-option v-for="box in boxOptions" :key="box.id" :label="boxLabel(box)" :value="box.id" />
                  </el-select>
                </div>
                <span v-if="currentShelf" class="manual-field-help">{{ shelfPath(currentShelf) }}</span>
                <span v-else-if="!locationsLoading && !areaOptions.length" class="manual-field-help is-warning">
                  尚未配置库位与档案盒，请先到“库位与档案盒”创建后再选择。
                  <el-button link type="primary" @click="$router.push('/shelf')">前往配置</el-button>
                </span>
                <span v-else class="manual-field-help">按库房 → 货架 → 排/列/层 → 档案盒逐级选择；暂不入柜的档案可稍后分配。</span>
              </el-form-item>
            </el-col>
            <el-col :xs="24">
              <el-form-item label="备注" prop="remark">
                <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit placeholder="选填，记录来源、整理说明等" />
              </el-form-item>
            </el-col>
          </el-row>
        </section>

        <section class="manual-form__section">
          <div class="manual-section-head">
            <div><h3>卷内件目录</h3><p>件号按登记顺序生成；业务编号和凭证号均为选填，不填写内部数字 ID。</p></div>
            <el-button type="primary" plain icon="Plus" :disabled="form.items.length >= 100" @click="addItem">添加一件</el-button>
          </div>

          <article v-for="(item, index) in form.items" :key="item.key" class="manual-item-card">
            <header class="manual-item-card__head">
              <div><span>第 {{ index + 1 }} 件</span><strong>{{ item.title || '待填写件题名' }}</strong></div>
              <el-button text type="danger" icon="Delete" :disabled="form.items.length === 1" @click="removeItem(index)">移除</el-button>
            </header>
            <el-row :gutter="18">
              <el-col :xs="24" :md="12">
                <el-form-item label="件题名" :prop="`items.${index}.title`">
                  <el-input v-model="item.title" maxlength="200" placeholder="例如：采购合同" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :md="6">
                <el-form-item label="业务编号" :prop="`items.${index}.billNo`">
                  <el-input v-model="item.billNo" maxlength="100" placeholder="选填" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :md="6">
                <el-form-item label="凭证号" :prop="`items.${index}.voucherNo`">
                  <el-input v-model="item.voucherNo" maxlength="100" placeholder="选填" />
                </el-form-item>
              </el-col>
              <el-col :xs="24" :md="8" :offset="form.carrierType === 'PAPER' ? 0 : 12">
                <el-form-item label="件日期" :prop="`items.${index}.itemDate`">
                  <el-date-picker v-model="item.itemDate" type="date" value-format="YYYY-MM-DD" class="manual-full-control" placeholder="选择日期" />
                </el-form-item>
              </el-col>
              <template v-if="form.carrierType === 'PAPER'">
                <el-col :xs="12" :md="6">
                  <el-form-item label="起页">
                    <el-input :model-value="startingPage(index) || ''" disabled placeholder="自动计算" />
                  </el-form-item>
                </el-col>
                <el-col :xs="12" :md="6">
                  <el-form-item label="页数" :prop="`items.${index}.pageCount`">
                    <el-input-number
                      v-model="item.pageCount"
                      :min="1"
                      :precision="0"
                      :controls="false"
                      class="manual-full-control"
                      placeholder="正整数"
                      @input="(value) => onPageCountInput(index, value)"
                    />
                  </el-form-item>
                </el-col>
              </template>
              <el-col :xs="24">
                <el-form-item label="件备注" :prop="`items.${index}.remark`">
                  <el-input v-model="item.remark" maxlength="500" placeholder="选填" />
                </el-form-item>
              </el-col>
            </el-row>
          </article>
        </section>

        <div class="manual-submit-bar">
          <div><strong>{{ form.items.length }} 件卷内目录</strong><span>提交后案卷为“待归档”，不会跳过归档审批。</span></div>
          <el-button type="primary" size="large" icon="Check" :loading="submitting" @click="submit">创建案卷目录</el-button>
        </div>
      </el-form>
    </el-card>

    <el-card v-else shadow="never" class="manual-card manual-denied">
      <el-result icon="warning" title="没有手动录入权限" sub-title="请联系管理员开通“新增档案”权限后再使用此页面。" />
    </el-card>
  </section>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Check, Connection, Delete, EditPen, Files, FolderOpened, Plus, UploadFilled, View,
} from '@element-plus/icons-vue'
import { archiveApi, shelfApi } from '@/api/archive'
import { store } from '@/api/http'
import FileViewer from '@/components/FileViewer.vue'
import { useArchiveTypes } from '@/composables/useArchiveTypes'

const { types: archiveTypeList, label: archiveTypeLabelFn, load: loadArchiveTypes } = useArchiveTypes()

const formRef = ref()
const resultRef = ref()
const fileViewer = ref()
const submitting = ref(false)
const uploadingIds = ref([])
const uploadPercents = ref({})
const uploadedFiles = ref({})
const deletingFileId = ref(null)
const created = ref({ archive: {}, items: [] })
const shelves = ref([])
const boxes = ref([])
const locationsLoading = ref(false)
let itemKey = 0

const permissions = computed(() => {
  const value = store.user?.perms || []
  return new Set(Array.isArray(value) ? value : String(value).split(','))
})
const canCreate = computed(() => permissions.value.has('*:*:*') || permissions.value.has('compliance:archive:create'))
const canViewArchives = computed(() => permissions.value.has('*:*:*') || permissions.value.has('compliance:archive:list'))

function emptyItem() {
  itemKey += 1
  return { key: itemKey, title: '', billNo: '', voucherNo: '', itemDate: '', pageCount: null, remark: '' }
}

function initialForm() {
  return {
    title: '',
    archiveType: 'OTHER',
    carrierType: 'PAPER',
    archiveYear: new Date().getFullYear(),
    archivePeriod: '',
    retentionPeriod: 10,
    paperArea: '',
    paperShelfId: null,
    paperBoxId: null,
    remark: '',
    items: [emptyItem()],
  }
}

const form = reactive(initialForm())

const formRules = computed(() => ({
  title: [{ required: true, message: '请填写档案题名', trigger: 'blur' }, { max: 200, message: '题名不能超过 200 字', trigger: 'blur' }],
  archiveType: [{ required: true, message: '请选择档案类型', trigger: 'change' }],
  carrierType: [{ required: true, message: '请选择载体类型', trigger: 'change' }],
  archiveYear: [{ required: true, type: 'number', min: 2000, max: 2100, message: '年度应在 2000 至 2100 之间', trigger: 'blur' }],
  archivePeriod: [{ required: true, message: '请选择期间', trigger: 'change' }],
  retentionPeriod: [{ required: true, type: 'number', min: 1, message: '请选择保管期限', trigger: 'change' }],
  items: [{
    validator: (rule, value, callback) => {
      if (!Array.isArray(value) || !value.length) return callback(new Error('请至少登记一件卷内文件'))
      const invalid = value.findIndex(item => !String(item.title || '').trim())
      if (invalid >= 0) return callback(new Error(`请填写第 ${invalid + 1} 件的题名`))
      if (form.carrierType === 'PAPER') {
        const invalidPages = value.findIndex(item => !Number.isInteger(Number(item.pageCount)) || Number(item.pageCount) <= 0)
        if (invalidPages >= 0) return callback(new Error(`请填写第 ${invalidPages + 1} 件的正整数页数`))
      }
      callback()
    },
    trigger: 'change',
  }],
}))

const uploadedRows = computed(() => Object.values(uploadedFiles.value).flat())

const areaOptions = computed(() => {
  const names = new Set()
  shelves.value
    .filter(shelf => shelf.status !== 'DISABLED')
    .forEach(shelf => names.add(shelf.areaName || '未命名库房'))
  return [...names]
})
const shelfOptions = computed(() => shelves.value.filter(shelf =>
  shelf.status !== 'DISABLED' && (shelf.areaName || '未命名库房') === form.paperArea))
const boxOptions = computed(() => boxes.value.filter(box =>
  String(box.shelfId) === String(form.paperShelfId) && !['SEALED', 'DESTROYED'].includes(box.status)))
const currentShelf = computed(() => shelves.value.find(shelf => shelf.id === form.paperShelfId) || null)

function shelfLabel(shelf) {
  return `${shelf.shelfCode}（第 ${shelf.rowNo ?? '—'} 排 · 第 ${shelf.colNo ?? '—'} 列 · 第 ${shelf.layerNo ?? '—'} 层）`
}

function boxLabel(box) {
  return `${box.boxNo} · 已装 ${box.volumeCount || 0} 卷`
}

function shelfPath(shelf) {
  return `当前库位：${shelf.areaName || '未命名库房'} / ${shelf.shelfCode} / 第 ${shelf.rowNo ?? '—'} 排 / 第 ${shelf.colNo ?? '—'} 列 / 第 ${shelf.layerNo ?? '—'} 层`
}

function onAreaChange() {
  form.paperShelfId = null
  form.paperBoxId = null
}

function onShelfChange() {
  form.paperBoxId = null
}

watch(() => form.carrierType, carrier => {
  if (carrier !== 'PAPER') {
    form.paperArea = ''
    form.paperShelfId = null
    form.paperBoxId = null
  }
})

async function loadLocations() {
  locationsLoading.value = true
  try {
    const [shelfRows, boxRows] = await Promise.all([shelfApi.list(), shelfApi.boxes()])
    shelves.value = Array.isArray(shelfRows) ? shelfRows : []
    boxes.value = Array.isArray(boxRows) ? boxRows : []
  } catch {
    shelves.value = []
    boxes.value = []
  } finally {
    locationsLoading.value = false
  }
}

onMounted(() => {
  loadArchiveTypes()
  if (canCreate.value) loadLocations()
})

function startingPage(index) {
  let page = 1
  for (let cursor = 0; cursor < index; cursor += 1) {
    const count = Number(form.items[cursor]?.pageCount)
    if (!Number.isInteger(count) || count <= 0) return null
    page += count
  }
  return page
}

/** 页数只收 ≥1 的整数：键入 0/小数时即时提示，别让后件起页按 0 累计 */
function onPageCountInput(index, value) {
  if (value == null) return
  const count = Number(value)
  if (Number.isInteger(count) && count >= 1) return
  ElMessage.warning(`第 ${index + 1} 件页数须为 ≥1 的整数，0 页不计页数，请核对`)
}

function addItem() {
  if (form.items.length >= 100) return
  form.items.push(emptyItem())
}

function removeItem(index) {
  if (form.items.length <= 1) return
  form.items.splice(index, 1)
}

function archiveTypeLabel(value) {
  return archiveTypeLabelFn(value)
}

function formatBytes(value) {
  const size = Number(value)
  if (!Number.isFinite(size) || size <= 0) return '未知大小'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(1)} MB`
}

async function submit() {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  if (!form.archiveYear || String(form.archivePeriod || '').slice(0, 4) !== String(form.archiveYear)) {
    ElMessage.warning('期间的年份应与档案年度一致')
    return
  }
  const paper = form.carrierType === 'PAPER'
  // 纸质卷逐件编页：页数必须 ≥1 的整数，否则后件起页会按错误页码累计，提交前拦下
  if (paper) {
    const invalidPages = form.items.findIndex(item => !Number.isInteger(Number(item.pageCount)) || Number(item.pageCount) < 1)
    if (invalidPages >= 0) {
      ElMessage.warning(`第 ${invalidPages + 1} 件页数须为 ≥1 的整数，请补全后再提交`)
      return
    }
  }
  submitting.value = true
  try {
    const data = await archiveApi.createManualVolume({
      title: form.title.trim(),
      archiveType: form.archiveType,
      carrierType: form.carrierType,
      archiveYear: Number(form.archiveYear),
      archivePeriod: form.archivePeriod,
      retentionPeriod: Number(form.retentionPeriod),
      paperBoxId: paper ? form.paperBoxId : null,
      remark: form.remark.trim(),
      items: form.items.map((item, index) => ({
        title: item.title.trim(),
        billNo: item.billNo.trim(),
        voucherNo: item.voucherNo.trim(),
        itemDate: item.itemDate || null,
        pageFrom: paper ? startingPage(index) : null,
        pageCount: paper ? Number(item.pageCount) : null,
        remark: item.remark.trim(),
      })),
    })
    created.value = { archive: data.archive, items: data.items || [] }
    uploadedFiles.value = Object.fromEntries((data.items || []).map(item => [item.id, []]))
    ElMessage.success(`案卷 ${data.archive.archiveNo} 已登记`)
    await resultRef.value?.$el?.scrollIntoView?.({ behavior: 'smooth', block: 'start' })
  } catch {
    // 请求拦截器已展示业务错误；提交锁在 finally 中释放。
  } finally {
    submitting.value = false
  }
}

async function uploadFile(item, options) {
  if (options.file.size > 64 * 1024 * 1024) {
    ElMessage.warning('单次上传不能超过 64 MB')
    throw new Error('文件超过大小限制')
  }
  uploadingIds.value = [...uploadingIds.value, item.id]
  uploadPercents.value = { ...uploadPercents.value, [item.id]: 0 }
  try {
    const row = await archiveApi.uploadManualFile(created.value.archive.id, item.id, options.file, {
      timeout: 120000,
      onUploadProgress: event => {
        const percent = event.total ? Math.min(99, Math.round((event.loaded / event.total) * 100)) : 0
        uploadPercents.value = { ...uploadPercents.value, [item.id]: percent }
      },
    })
    uploadedFiles.value = {
      ...uploadedFiles.value,
      [item.id]: [...(uploadedFiles.value[item.id] || []), row],
    }
    ElMessage.success('文件已上传')
  } finally {
    uploadingIds.value = uploadingIds.value.filter(id => id !== item.id)
  }
}

function fileOptions(file) {
  const attachmentId = String(file.fileId).startsWith('local:') ? String(file.fileId).slice(6) : file.fileId
  return {
    ...file,
    name: file.fileName,
    source: '本系统上传',
    url: `/api/tenant/compliance/archive/${created.value.archive.id}/local-files/${attachmentId}/download`,
    access: { recorded: true, source: '本系统上传', note: '本次取流操作记入服务端操作日志。' },
  }
}

function viewUploadedFiles() {
  const rows = uploadedRows.value
  if (!rows.length) {
    ElMessage.info('请先上传文件')
    return
  }
  const options = {}
  rows.forEach(file => { options[file.fileId] = fileOptions(file) })
  fileViewer.value?.open(rows.map(file => file.fileId), `手动档案 - ${created.value.archive.archiveNo}`, options)
}

function previewFile(file) {
  fileViewer.value?.open(file.fileId, `手动档案 - ${created.value.archive.archiveNo}`, {
    [file.fileId]: fileOptions(file),
  })
}

async function removeFile(item, file) {
  try {
    await ElMessageBox.confirm(`删除“${file.fileName}”？删除后文件不再随案卷保留。`, '删除附件', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  const attachmentId = String(file.fileId).startsWith('local:') ? String(file.fileId).slice(6) : file.fileId
  deletingFileId.value = file.fileId
  try {
    await archiveApi.deleteManualFile(created.value.archive.id, attachmentId)
    uploadedFiles.value = {
      ...uploadedFiles.value,
      [item.id]: (uploadedFiles.value[item.id] || []).filter(row => row.fileId !== file.fileId),
    }
    ElMessage.success('文件已删除')
  } finally {
    deletingFileId.value = null
  }
}

function resetForm() {
  Object.assign(form, initialForm())
  created.value = { archive: {}, items: [] }
  uploadedFiles.value = {}
  formRef.value?.clearValidate()
}
</script>

<style scoped>
.manual-entry { display: flex; flex-direction: column; gap: 18px; }
.manual-hero { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; padding: 6px 2px 2px; }
.manual-hero__eyebrow, .manual-section-kicker { color: var(--el-color-primary); font-size: 11px; font-weight: 700; letter-spacing: .16em; }
.manual-hero h1 { margin: 5px 0 7px; color: var(--el-text-color-primary); font-size: clamp(28px, 3vw, 38px); line-height: 1.2; }
.manual-hero p { margin: 0; color: var(--el-text-color-secondary); font-size: 14px; line-height: 1.7; }
.manual-notice { border-radius: 10px; }
.manual-route-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.manual-route-card { display: flex; align-items: center; gap: 13px; min-height: 92px; padding: 16px 18px; background: var(--el-bg-color-overlay); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; }
.manual-route-card.is-current { border-color: var(--el-color-primary-light-7); box-shadow: inset 3px 0 0 var(--el-color-primary); }
.manual-route-card__icon { display: grid; place-items: center; flex: 0 0 42px; height: 42px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border-radius: 10px; font-size: 21px; }
.manual-route-card > div { flex: 1; min-width: 0; }
.manual-route-card strong { font-size: 14px; }
.manual-route-card p { margin: 5px 0 0; color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.6; }
.manual-route-card .el-button { margin-left: 0; }
.manual-card { border-radius: 14px; }
.manual-card :deep(.el-card__header) { padding: 20px 24px; background: var(--el-fill-color-light); border-bottom: 1px solid var(--el-border-color-lighter); }
.manual-card :deep(.el-card__body) { padding: 24px; }
.manual-card__head, .manual-section-head { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.manual-card__head h2, .manual-section-head h3 { margin: 4px 0 0; font-size: 19px; }
.manual-card__head p, .manual-section-head p { margin: 5px 0 0; color: var(--el-text-color-secondary); font-size: 12px; line-height: 1.6; }
.manual-card__hint { color: var(--el-text-color-secondary); font-size: 12px; }
.manual-form__section + .manual-form__section { margin-top: 30px; padding-top: 26px; border-top: 1px solid var(--el-border-color-lighter); }
.manual-form :deep(.el-form-item) { margin-bottom: 18px; }
.manual-form :deep(.el-form-item__label) { font-weight: 600; }
.manual-full-control { width: 100%; }
.manual-field-help { margin-left: 12px; color: var(--el-text-color-secondary); font-size: 12px; }
.manual-field-help.is-warning { color: var(--el-color-warning); }
.manual-location { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; width: 100%; }
.manual-location .el-select { width: 100%; }
.manual-file-chip { display: inline-flex; align-items: center; gap: 8px; padding: 6px 10px; border: 1px solid var(--el-border-color-lighter); border-radius: 8px; background: var(--el-fill-color-blank); }
.manual-file-chip__name { max-width: 240px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 12px; }
.manual-file-chip__size { color: var(--el-text-color-secondary); font-size: 11px; }
.manual-file-chip .el-button { margin-left: 0; }
.manual-item-card { margin-top: 14px; padding: 18px; background: var(--el-bg-color); border: 1px solid var(--el-border-color-lighter); border-radius: 12px; }
.manual-item-card__head { display: flex; align-items: center; justify-content: space-between; gap: 14px; margin-bottom: 15px; }
.manual-item-card__head > div { display: flex; align-items: center; gap: 10px; min-width: 0; }
.manual-item-card__head span { flex: 0 0 auto; padding: 3px 8px; color: var(--el-color-primary); background: var(--el-color-primary-light-9); border-radius: 5px; font-size: 11px; font-weight: 700; }
.manual-item-card__head strong { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 14px; }
.manual-submit-bar { display: flex; align-items: center; justify-content: space-between; gap: 20px; margin-top: 28px; padding: 18px 20px; background: var(--el-color-primary-light-9); border: 1px solid var(--el-color-primary-light-8); border-radius: 12px; }
.manual-submit-bar strong, .manual-submit-bar span { display: block; }
.manual-submit-bar span { margin-top: 4px; color: var(--el-text-color-secondary); font-size: 12px; }
.manual-submit-bar .el-button { margin-left: 0; }
.manual-result__notice { margin-top: 20px; }
.manual-upload-section, .manual-paper-done { margin-top: 24px; }
.manual-upload-list { display: grid; gap: 12px; margin-top: 16px; }
.manual-upload-row { display: grid; grid-template-columns: minmax(220px, .8fr) minmax(280px, 1.2fr); gap: 16px; align-items: center; padding: 16px; border: 1px solid var(--el-border-color-lighter); border-radius: 10px; }
.manual-upload-row__title span, .manual-upload-row__title strong, .manual-upload-row__title small { display: block; }
.manual-upload-row__title span { color: var(--el-color-primary); font-size: 11px; font-weight: 700; }
.manual-upload-row__title strong { margin-top: 5px; font-size: 14px; }
.manual-upload-row__title small { margin-top: 5px; color: var(--el-text-color-secondary); font-size: 12px; }
.manual-upload-row :deep(.el-upload), .manual-upload-row :deep(.el-upload-dragger) { width: 100%; }
.manual-upload-row__progress { grid-column: 1 / -1; }
.manual-upload-row__files { grid-column: 1 / -1; display: flex; flex-wrap: wrap; gap: 7px; }
.manual-paper-done { display: flex; align-items: center; gap: 14px; padding: 18px; background: var(--el-fill-color-light); border-radius: 10px; }
.manual-paper-done > .el-icon { color: var(--el-color-primary); font-size: 28px; }
.manual-paper-done p { margin: 4px 0 0; color: var(--el-text-color-secondary); font-size: 12px; }
.manual-result__actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 24px; }
.manual-result__actions .el-button { margin-left: 0; }
.manual-denied :deep(.el-card__body) { padding: 40px 24px; }
@media (max-width: 900px) {
  .manual-route-grid { grid-template-columns: 1fr; }
  .manual-upload-row { grid-template-columns: 1fr; }
}
@media (max-width: 640px) {
  .manual-hero { align-items: flex-start; flex-direction: column; }
  .manual-route-card { align-items: flex-start; flex-wrap: wrap; }
  .manual-card :deep(.el-card__body) { padding: 16px; }
  .manual-card__head, .manual-section-head, .manual-submit-bar { align-items: flex-start; flex-direction: column; }
  .manual-submit-bar .el-button { width: 100%; }
  .manual-item-card { padding: 14px; }
  .manual-field-help { display: block; margin: 8px 0 0; }
  .manual-location { grid-template-columns: 1fr; }
  .manual-result__actions { flex-direction: column; }
  .manual-result__actions .el-button { width: 100%; }
}
</style>
