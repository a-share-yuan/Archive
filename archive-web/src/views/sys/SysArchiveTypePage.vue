<template>
  <div class="archive-type-manage archive-page">
    <header class="at-head">
      <div>
        <span class="at-eyebrow">档案类型配置</span>
        <h1>管理档案分类与标签</h1>
        <p>定义系统支持的档案类型编码与显示名称。内置类型禁止删除，新增类型后前端下拉选项自动同步。</p>
      </div>
    </header>

    <section class="at-toolbar archive-panel">
      <el-button type="success" :loading="loading" @click="loadAll"><el-icon><RefreshRight /></el-icon>刷新</el-button>
      <el-button type="primary" @click="openCreate"><el-icon><Plus /></el-icon>新增类型</el-button>
    </section>

    <el-table :data="rows" v-loading="loading" stripe class="at-table">
      <el-table-column prop="typeCode" label="类型编码" width="160" />
      <el-table-column prop="label" label="显示名称" width="200" />
      <el-table-column prop="sortOrder" label="排序" width="80" align="center" />
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '启用' : '禁用' }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="内置" width="80" align="center">
        <template #default="{ row }">
          <el-icon v-if="row.builtin === 1" color="#e6a23c"><Lock /></el-icon>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" min-width="160">
        <template #default="{ row }">
          <el-button link type="primary" :disabled="row.builtin === 1" @click="openEdit(row)">
            {{ row.builtin === 1 ? '受保护' : '编辑' }}
          </el-button>
          <el-button link type="danger" :disabled="row.builtin === 1" @click="remove(row)">
            {{ row.builtin === 1 ? '不可删除' : '删除' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <WorkPanel v-model="editVisible" :title="editing.id ? '编辑档案类型' : '新增档案类型'" size="min(500px, 100vw)">
      <el-form :model="editing" label-position="top">
        <el-form-item label="类型编码" required>
          <el-input v-model="editing.typeCode" placeholder="如 BILL、VOUCHER（大写英文）" :disabled="!!editing.id && editing.builtin === 1" />
        </el-form-item>
        <el-form-item label="显示名称" required>
          <el-input v-model="editing.label" placeholder="如 业务单据、会计凭证" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="editing.sortOrder" :min="1" :max="9999" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="editing.enabled" :active-value="1" :inactive-value="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { RefreshRight, Plus, Lock } from '@element-plus/icons-vue'
import { getAllArchiveTypes, createArchiveType, updateArchiveType, deleteArchiveType } from '../../api/archiveType'
import WorkPanel from '../../components/common/WorkPanel.vue'

const rows = ref([])
const loading = ref(false)
const saving = ref(false)
const editVisible = ref(false)
const editing = reactive({ id: null, typeCode: '', label: '', sortOrder: 100, enabled: 1, builtin: 0 })

async function loadAll() {
  loading.value = true
  try {
    rows.value = await getAllArchiveTypes() || []
  } catch { /* interceptor handles */ }
  finally { loading.value = false }
}

function openCreate() {
  Object.assign(editing, { id: null, typeCode: '', label: '', sortOrder: 100, enabled: 1, builtin: 0 })
  editVisible.value = true
}

function openEdit(row) {
  Object.assign(editing, { ...row })
  editVisible.value = true
}

async function save() {
  if (!editing.typeCode || !editing.label) {
    ElMessage.warning('请填写类型编码和显示名称')
    return
  }
  saving.value = true
  try {
    if (editing.id) {
      await updateArchiveType(editing.id, { typeCode: editing.typeCode, label: editing.label, sortOrder: editing.sortOrder, enabled: editing.enabled })
      ElMessage.success('更新成功')
    } else {
      await createArchiveType({ typeCode: editing.typeCode.toUpperCase(), label: editing.label, sortOrder: editing.sortOrder, enabled: editing.enabled })
      ElMessage.success('新增成功')
    }
    editVisible.value = false
    await loadAll()
  } catch { /* interceptor handles */ }
  finally { saving.value = false }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确定删除档案类型「${row.label}」？`, '确认删除', { type: 'warning' })
  } catch { return }
  try {
    await deleteArchiveType(row.id)
    ElMessage.success('删除成功')
    await loadAll()
  } catch { /* interceptor handles */ }
}

onMounted(loadAll)
</script>

<style scoped>
.archive-type-manage { padding: 20px 24px 40px; }
.at-head { margin-bottom: 18px; }
.at-eyebrow { font-size: 12px; letter-spacing: .18em; color: #7a8b90; text-transform: uppercase; }
.at-head h1 { margin: 6px 0 8px; font-size: 26px; color: #17343b; }
.at-head p { margin: 0; color: #5c7076; font-size: 13px; max-width: 700px; }
.at-toolbar { display: flex; gap: 10px; padding: 12px 16px; margin-bottom: 14px; }
.at-table { border-radius: 10px; overflow: hidden; }
</style>