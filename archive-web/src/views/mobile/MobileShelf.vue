<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="m-page">
    <div class="m-page-head">
      <div>
        <h1>库位查询</h1>
        <p>按凭证号、档案号或题名检索，查看电子/纸质档案的库房位置。</p>
      </div>
    </div>

    <div v-if="!canRead" class="m-notice">当前账号没有档案查看权限，请联系档案管理员授权。</div>

    <template v-else>
      <div class="m-card">
        <div class="m-search">
          <el-input v-model="keyword" placeholder="凭证号 / 档案号 / 题名" clearable @keyup.enter="search" @clear="search">
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :loading="loading" @click="search">查询</el-button>
        </div>
        <p class="m-muted" style="margin: 8px 0 0">共 {{ total }} 卷{{ keyword ? `，关键词「${keyword}」` : '，展示最近登记的档案' }}</p>
      </div>

      <div v-if="loading && !rows.length" class="m-empty">正在读取档案…</div>
      <div v-else-if="!rows.length" class="m-empty">未找到匹配档案</div>

      <div class="m-list">
        <article v-for="row in rows" :key="row.id" class="m-row">
          <div class="m-row__top">
            <strong>{{ row.title || row.archiveNo || `档案 #${row.id}` }}</strong>
            <el-tag size="small" :type="statusType(row.archiveStatus)" effect="plain">{{ statusLabel(row.archiveStatus) }}</el-tag>
          </div>
          <div class="m-row__meta">
            <span>档号：<b>{{ row.archiveNo || '待同步' }}</b></span>
            <span>{{ carrierLabel(row.carrierType) }}</span>
            <span v-if="row.archiveYear">{{ row.archiveYear }} 年</span>
          </div>
          <div class="m-row__meta">
            <template v-if="locationTags(row).length">
              <span class="m-location"><el-icon><Location /></el-icon><em v-for="tag in locationTags(row)" :key="tag">{{ tag }}</em></span>
            </template>
            <span v-else class="m-muted">{{ row.carrierType === 'ELECTRONIC' ? '电子卷，无实体库位' : '尚未分配实体库位' }}</span>
          </div>
          <div class="m-row__actions">
            <el-button v-if="canRequest && row.archiveStatus !== 'DISPOSED'" type="primary" plain size="small"
                       @click="openRequest(row)">申请调阅</el-button>
          </div>
        </article>
      </div>
    </template>

    <el-dialog v-model="dialogVisible" title="发起调阅申请" width="92%" append-to-body align-center>
      <div class="m-dialog-archive">
        <strong>{{ selected?.title || selected?.archiveNo }}</strong>
        <small>{{ selected?.archiveNo }}</small>
      </div>
      <el-form label-position="top">
        <el-form-item label="调阅方式">
          <el-radio-group v-model="form.accessType">
            <el-radio-button value="READ">查阅</el-radio-button>
            <el-radio-button value="COPY">复制副本</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="调阅介质">
          <el-radio-group v-model="form.accessMedium">
            <el-radio-button value="ELECTRONIC">电子调阅</el-radio-button>
            <el-radio-button value="PHYSICAL">实物调阅</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="申请理由">
          <el-input v-model="form.reason" type="textarea" :rows="3" maxlength="200" show-word-limit
                    placeholder="请说明调阅用途，如：外部审计抽查" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitRequest">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Location, Search } from '@element-plus/icons-vue'
import { archiveApi, archiveAccessApi } from '@/api/archive'
import { store } from '@/api/http'
import { hasPerm } from '@/utils/perm'

const router = useRouter()
const canRead = hasPerm('compliance:archive:list')
const canRequest = hasPerm('compliance:archiveaccess:request')
const currentUserId = store.user?.userId ?? store.user?.id ?? 0
const keyword = ref('')
const loading = ref(false)
const rows = ref([])
const total = ref(0)
const dialogVisible = ref(false)
const submitting = ref(false)
const selected = ref(null)
const form = reactive({ accessType: 'READ', accessMedium: 'ELECTRONIC', reason: '' })

async function load() {
  if (!canRead) return
  loading.value = true
  try {
    const kw = keyword.value.trim()
    const result = await archiveApi.page({
      pageNum: 1,
      pageSize: 30,
      keyword: kw || undefined,
      fullText: kw ? true : undefined,
    })
    rows.value = result.list || []
    total.value = Number(result.total || rows.value.length)
  } catch (e) {
    ElMessage.error(e?.message || '档案读取失败')
  } finally {
    loading.value = false
  }
}

function search() {
  load()
}

function openRequest(row) {
  selected.value = row
  form.accessType = 'READ'
  form.accessMedium = row.carrierType === 'PAPER' ? 'PHYSICAL' : 'ELECTRONIC'
  form.reason = ''
  dialogVisible.value = true
}

async function submitRequest() {
  if (!selected.value) return
  const reason = form.reason.trim()
  if (reason.length < 2) {
    ElMessage.warning('请填写调阅理由（至少 2 个字）')
    return
  }
  submitting.value = true
  try {
    await archiveAccessApi.request({
      archiveId: selected.value.id,
      accessType: form.accessType,
      accessMedium: form.accessMedium,
      reason,
      requesterId: currentUserId,
    })
    ElMessage.success('调阅申请已提交')
    dialogVisible.value = false
    router.push('/m/access')
  } catch (e) {
    ElMessage.error(e?.message || '调阅申请提交失败')
  } finally {
    submitting.value = false
  }
}

function locationTags(row) {
  if (row.carrierType === 'ELECTRONIC' || !row.shelfCode) return []
  const tags = []
  if (row.areaName) tags.push(row.areaName)
  tags.push(row.shelfCode)
  if (row.rowNo) tags.push(`${row.rowNo} 排`)
  if (row.colNo) tags.push(`${row.colNo} 列`)
  if (row.layerNo) tags.push(`${row.layerNo} 层`)
  if (row.boxNo) tags.push(`盒 ${row.boxNo}`)
  return tags
}

function statusLabel(status) {
  return ({ ARCHIVED: '已归档', ARCHIVING: '归档中', PENDING: '待归档', DISPOSED: '已销毁' })[status] || status || '—'
}

function statusType(status) {
  return ({ ARCHIVED: 'success', ARCHIVING: 'warning', PENDING: 'info', DISPOSED: 'danger' })[status] || 'info'
}

function carrierLabel(carrier) {
  return carrier === 'PAPER' ? '纸质（实体件）' : carrier === 'ELECTRONIC' ? '电子' : '载体待确认'
}

onMounted(load)
</script>

<style scoped>
.m-dialog-archive {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-bottom: 12px;
}

.m-dialog-archive strong {
  color: var(--archive-ink, #17343b);
  font-size: 14px;
}

.m-dialog-archive small {
  color: var(--archive-muted, #738488);
  font-size: 12px;
}
</style>
