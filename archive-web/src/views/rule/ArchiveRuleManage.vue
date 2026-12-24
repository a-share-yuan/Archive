<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="rule-manage">
    <header class="rule-head">
      <div>
        <span class="rule-eyebrow">归档标准工作台</span>
        <h1>让每一条归档规则都能看见、试算、生效</h1>
        <p>从业务类型到组卷方式、编号模板与保管年限，配置变化实时映射为可执行的实体档案。</p>
      </div>
      <div class="rule-head__stamp" aria-hidden="true"><span>规则</span><strong>{{ enabledCount }}</strong><small>已启用</small></div>
    </header>

    <section class="rule-metrics" aria-label="归档规则概览">
      <article><span>规则总数</span><strong>{{ rules.length }}</strong><small>覆盖 {{ businessTypeCount }} 类业务</small></article>
      <article class="is-active"><span>当前生效</span><strong>{{ activeCount }}</strong><small>按今天与启用状态计算</small></article>
      <article><span>待生效</span><strong>{{ scheduledCount }}</strong><small>已配置未来生效日期</small></article>
      <article><span>组卷方式</span><strong>{{ groupRuleCount }}</strong><small>当前已用口径 / 共 3 种可选</small></article>
    </section>

    <section class="rule-resolve" aria-label="元数据与档号规则">
      <header class="rule-section-head">
        <div><span>元数据与档号</span><small>模板决定著录字段，档号规则决定新立卷编号</small></div>
        <span class="rule-date-chip">配置生效后用于新立卷</span>
      </header>
      <el-tabs v-model="metadataTab" class="metadata-tabs">
        <el-tab-pane label="元数据模板" name="templates">
          <div class="metadata-toolbar">
            <span>按档案类型维护字段，字段编码保存后作为卷内元数据键。</span>
            <el-button v-if="canCreate" type="primary" plain icon="Plus" @click="openTemplate()">新增模板</el-button>
          </div>
          <el-table :data="templates" v-loading="metadataLoading" size="small" empty-text="暂无元数据模板">
            <el-table-column prop="templateCode" label="模板编码" min-width="150" />
            <el-table-column prop="templateName" label="模板名称" min-width="180" />
            <el-table-column label="业务类型" width="130"><template #default="{ row }">{{ bizTypeLabel(row.bizType) }}</template></el-table-column>
            <el-table-column label="字段数" width="90"><template #default="{ row }">{{ templateFields(row).length }}</template></el-table-column>
            <el-table-column label="状态" width="90"><template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '启用' : '停用' }}</el-tag></template></el-table-column>
            <el-table-column label="操作" width="150" fixed="right"><template #default="{ row }"><el-button link type="primary" :disabled="!canCreate" @click="openTemplate(row)">编辑</el-button><el-button link type="danger" :disabled="!canCreate" @click="removeTemplate(row)">删除</el-button></template></el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane label="档号规则" name="archiveNo">
          <div class="metadata-toolbar">
            <span>支持 {'{FOND}{CATALOG}{YEAR}{RETENTION}{VOLUME}{ITEM}'}，必须包含 {'{VOLUME}'}；件号仅用于件级档号。</span>
            <el-button v-if="canCreate" type="primary" plain icon="Plus" @click="openArchiveNoRule()">新增规则</el-button>
          </div>
          <el-table :data="archiveNoRules" v-loading="metadataLoading" size="small" empty-text="暂无档号规则">
            <el-table-column prop="ruleCode" label="规则编码" min-width="130" />
            <el-table-column prop="ruleName" label="规则名称" min-width="150" />
            <el-table-column label="业务类型" width="120"><template #default="{ row }">{{ bizTypeLabel(row.bizType) }}</template></el-table-column>
            <el-table-column prop="template" label="档号模板" min-width="280" show-overflow-tooltip />
            <el-table-column prop="priority" label="优先级" width="90" />
            <el-table-column label="状态" width="90"><template #default="{ row }"><el-tag :type="row.enabled ? 'success' : 'info'" size="small">{{ row.enabled ? '启用' : '停用' }}</el-tag></template></el-table-column>
            <el-table-column label="操作" width="150" fixed="right"><template #default="{ row }"><el-button link type="primary" :disabled="!canCreate" @click="openArchiveNoRule(row)">编辑</el-button><el-button link type="danger" :disabled="!canCreate" @click="removeArchiveNoRule(row)">删除</el-button></template></el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </section>

    <section class="rule-resolve">
      <header class="rule-section-head">
        <div><span>当前规则试算</span><small>选择业务类型，查看今天真正命中的归档规则</small></div>
        <span class="rule-date-chip"><el-icon><Calendar /></el-icon>{{ today }}</span>
      </header>
      <div class="rule-resolve__body">
        <div class="rule-resolve__controls">
          <label for="resolve-biz-type">业务类型</label>
          <el-select id="resolve-biz-type" v-model="resolveBizType" placeholder="选择要试算的业务" clearable>
            <el-option v-for="(label, code) in BIZ_TYPES" :key="code" :label="label" :value="code" />
          </el-select>
          <el-button type="primary" :loading="resolving" @click="doResolve"><el-icon><Aim /></el-icon>试算生效规则</el-button>
          <p><el-icon><InfoFilled /></el-icon>精确业务规则优先；未命中时回退到通用规则。</p>
        </div>

        <div v-if="resolveResult" class="rule-resolve__result" aria-live="polite">
          <div class="rule-resolve__visual" aria-hidden="true">
            <div class="rule-paper-stack"><i /><i /><div><span>{{ bizTypeLabel(resolveResult.bizType) }}</span><strong>{{ resolveResult.retentionYears }}<small>年</small></strong><em>{{ groupRuleLabel(resolveResult.groupRule) }}</em></div></div>
          </div>
          <div class="rule-resolve__detail">
            <div class="rule-hit-title"><span><el-icon><CircleCheck /></el-icon>命中生效规则</span><strong>{{ resolveResult.ruleName || bizTypeLabel(resolveResult.bizType) }}</strong></div>
            <dl class="rule-result-facts">
              <div><dt>保管年限</dt><dd>{{ resolveResult.retentionYears ?? '—' }} 年</dd></div>
              <div><dt>组卷方式</dt><dd>{{ groupRuleLabel(resolveResult.groupRule) }}</dd></div>
              <div><dt>编号模板</dt><dd>{{ resolveResult.numberingRule || '使用默认方案编号' }}</dd></div>
              <div><dt>生效期间</dt><dd>{{ resolveResult.effectiveFrom || '不限起始' }} ~ {{ resolveResult.effectiveTo || '长期' }}</dd></div>
            </dl>
            <div class="rule-result-path">
              <span>{{ bizTypeLabel(resolveResult.bizType) }}</span><el-icon><ArrowRight /></el-icon>
              <span>{{ groupRuleLabel(resolveResult.groupRule) }}</span><el-icon><ArrowRight /></el-icon>
              <span>保管 {{ resolveResult.retentionYears ?? '—' }} 年</span>
            </div>
          </div>
        </div>
        <div v-else-if="resolveMiss" class="rule-resolve__empty" aria-live="polite">
          <div class="rule-empty-document"><el-icon><Document /></el-icon><i>?</i></div>
          <strong>今天没有命中的生效规则</strong>
          <p>请检查规则是否启用、生效期是否覆盖今天，或先配置通用兜底规则。</p>
          <el-button v-if="canCreate" text type="primary" @click="openPanel()">配置新规则</el-button>
        </div>
        <div v-else-if="resolveError" class="rule-resolve__empty is-error" aria-live="polite">
          <el-icon><Warning /></el-icon><strong>试算暂时失败</strong><p>{{ resolveError }}</p>
          <el-button text type="primary" @click="doResolve">重新试算</el-button>
        </div>
        <div v-else class="rule-resolve__idle">
          <div class="rule-idle-flow"><span>业务类型</span><el-icon><ArrowRight /></el-icon><span>生效期</span><el-icon><ArrowRight /></el-icon><span>组卷与编号</span></div>
          <p>选择左侧业务类型开始试算，结果会在这里形成一张实体规则卡。</p>
        </div>
      </div>
    </section>

    <section class="rule-catalog">
      <header class="rule-section-head">
        <div><span>归档规则目录</span><small>点击任一行打开右侧配置面板</small></div>
        <div class="rule-catalog__actions">
          <el-select v-model="bizTypeFilter" placeholder="全部业务类型" clearable style="width: 180px" @change="loadRules">
            <el-option v-for="(label, code) in BIZ_TYPES" :key="code" :label="label" :value="code" />
          </el-select>
          <el-button v-if="canCreate" type="primary" @click="openPanel()"><el-icon><Plus /></el-icon>新增规则</el-button>
        </div>
      </header>
      <el-table :data="rules" v-loading="loading" row-key="id" size="small" empty-text="暂无归档规则，先新增一条规则" @row-click="openPanel">
        <el-table-column label="规则 / 业务" min-width="230">
          <template #default="{ row }">
            <div class="rule-name-cell"><span class="rule-type-mark">{{ bizTypeShort(row.bizType) }}</span><div><strong>{{ row.ruleName || '未命名规则' }}</strong><small>{{ bizTypeLabel(row.bizType) }}</small></div></div>
          </template>
        </el-table-column>
        <el-table-column label="保管" width="90" align="center"><template #default="{ row }"><strong class="rule-year">{{ row.retentionYears ?? '—' }}</strong> 年</template></el-table-column>
        <el-table-column label="组卷方式" width="120" align="center"><template #default="{ row }"><el-tag effect="plain" size="small">{{ groupRuleLabel(row.groupRule) }}</el-tag></template></el-table-column>
        <el-table-column prop="numberingRule" label="编号模板" min-width="170" show-overflow-tooltip><template #default="{ row }">{{ row.numberingRule || '默认方案编号' }}</template></el-table-column>
        <el-table-column label="生效期" min-width="190"><template #default="{ row }"><span class="rule-period">{{ row.effectiveFrom || '不限起始' }}<i />{{ row.effectiveTo || '长期' }}</span></template></el-table-column>
        <el-table-column label="状态" width="130" align="center">
          <template #default="{ row }">
            <div class="rule-status-cell"><el-tag :type="rulePhaseTag(row)" size="small">{{ rulePhaseLabel(row) }}</el-tag><el-switch v-if="canCreate" :model-value="row.enabled !== false" size="small" :disabled="togglingId === row.id" @click.stop @change="value => toggleRule(row, value)" /></div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <div class="rule-row-actions">
              <el-button link type="primary" @click.stop="openPanel(row)">配置</el-button>
              <el-button v-if="canCreate" link type="danger" @click.stop="removeRule(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <WorkPanel v-model="panel" :title="editingId ? '配置归档规则' : '新增归档规则'" size="min(920px, 100vw)">
      <div class="rule-editor">
        <aside class="rule-live-preview" aria-label="规则实时预览">
          <div class="rule-live-preview__head"><span><i />实时规则预览</span><small>{{ form.enabled ? '保存后参与匹配' : '当前不会参与匹配' }}</small></div>
          <div class="rule-preview-stack" :class="{ 'is-off': !form.enabled }">
            <i /><i /><article>
              <span>{{ bizTypeLabel(form.bizType) }}</span>
              <strong>{{ form.retentionYears || '—' }}<small>年保管</small></strong>
              <em>{{ groupRuleLabel(form.groupRule) }}</em>
              <b>{{ form.ruleName || '待命名归档规则' }}</b>
            </article>
          </div>
          <dl class="rule-preview-facts">
            <div><dt>业务类型</dt><dd>{{ bizTypeLabel(form.bizType) }}</dd></div>
            <div><dt>组卷口径</dt><dd>{{ groupRuleLabel(form.groupRule) }}</dd></div>
            <div><dt>生效状态</dt><dd :class="`is-${previewPhase.type}`">{{ previewPhase.label }}</dd></div>
          </dl>

          <section class="rule-preview-block">
            <header><span>组卷试算</span><small>3 件样本</small></header>
            <div class="rule-group-results">
              <article v-for="group in previewGroups" :key="group.key">
                <div class="rule-group-icon"><el-icon><Files /></el-icon></div>
                <div><strong>{{ group.label }}</strong><small>{{ group.count }} 卷 · {{ groupRuleLabel(form.groupRule) }}</small></div>
              </article>
            </div>
          </section>

          <section class="rule-preview-block">
            <header><span>编号试算</span><small>序号示例 001</small></header>
            <div class="rule-number-output">{{ numberingPreview || '未设置编号模板' }}</div>
            <p v-if="unknownTokens.length" class="rule-preview-warning"><el-icon><Warning /></el-icon>未识别占位符：{{ unknownTokens.join('、') }}</p>
            <p v-else class="rule-preview-hint">支持 {YEAR}、{MONTH}、{SEQ} 占位符</p>
          </section>

          <div class="rule-effective-line"><span>生效</span><i /><strong>{{ form.effectiveFrom || '起始不限' }}</strong><i /><strong>{{ form.effectiveTo || '长期' }}</strong></div>
        </aside>

        <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" :disabled="!canCreate" class="rule-form">
          <div class="rule-form__intro"><span>{{ editingId ? '编辑实体规则' : '登记实体规则' }}</span><p>字段保存后立即参与规则匹配，试算预览不会写入任何业务数据。</p></div>
          <div class="rule-form-grid is-two">
            <el-form-item label="业务类型" prop="bizType">
              <el-select v-model="form.bizType" :disabled="!!editingId || !canCreate" placeholder="选择业务类型">
                <el-option v-for="(label, code) in BIZ_TYPES" :key="code" :label="label" :value="code" />
              </el-select>
            </el-form-item>
            <el-form-item label="保管年限" prop="retentionYears"><el-input-number v-model="form.retentionYears" :min="1" :max="100" controls-position="right" /><span class="rule-unit">年</span></el-form-item>
          </div>
          <el-form-item label="规则名称" prop="ruleName"><el-input v-model="form.ruleName" maxlength="100" show-word-limit placeholder="如 费用报销凭证按月组卷规则" /></el-form-item>
          <el-form-item label="组卷方式" prop="groupRule">
            <el-radio-group v-model="form.groupRule" class="rule-group-options">
              <el-radio-button value="PER_YEAR"><el-icon><Calendar /></el-icon>按年组卷</el-radio-button>
              <el-radio-button value="PER_MONTH"><el-icon><Calendar /></el-icon>按月组卷</el-radio-button>
              <el-radio-button value="PER_COMPANY"><el-icon><OfficeBuilding /></el-icon>按公司组卷</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="编号规则" prop="numberingRule">
            <el-input v-model="form.numberingRule" maxlength="100" placeholder="如 DA-{YEAR}-{MONTH}-{SEQ}" />
            <small class="rule-form-hint">可用占位符：{YEAR} 年份、{MONTH} 月份、{SEQ} 三位序号。</small>
          </el-form-item>
          <div class="rule-form-grid is-two">
            <el-form-item label="生效起"><el-date-picker v-model="form.effectiveFrom" type="date" value-format="YYYY-MM-DD" placeholder="不限起始" clearable /></el-form-item>
            <el-form-item label="生效止" prop="effectiveTo"><el-date-picker v-model="form.effectiveTo" type="date" value-format="YYYY-MM-DD" placeholder="长期有效" clearable /></el-form-item>
          </div>
          <el-form-item label="启用状态"><div class="rule-enable-row"><el-switch v-model="form.enabled" /><span>{{ form.enabled ? '启用后参与当前规则试算' : '停用后保留配置但不参与匹配' }}</span></div></el-form-item>
          <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="记录规则依据或适用范围" /></el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="panel = false">{{ canCreate ? '取消' : '关闭' }}</el-button>
        <el-button v-if="canCreate" type="primary" :loading="saving" @click="save"><el-icon><Check /></el-icon>保存规则</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="templatePanel" title="元数据模板" :size="720">
      <el-form label-width="92px" size="small">
        <el-form-item label="模板编码"><el-input v-model="templateForm.templateCode" :disabled="!!templateForm.id" placeholder="如 VOUCHER_BASIC" /></el-form-item>
        <el-form-item label="模板名称"><el-input v-model="templateForm.templateName" placeholder="请输入模板名称" /></el-form-item>
        <el-form-item label="业务类型"><el-select v-model="templateForm.bizType" clearable placeholder="通用模板可留空"><el-option v-for="(label, code) in BIZ_TYPES" :key="code" :label="label" :value="code" /></el-select></el-form-item>
        <el-form-item label="启用"><el-switch v-model="templateForm.enabled" /></el-form-item>
        <el-form-item label="字段配置">
          <div class="metadata-field-editor">
            <div v-for="(field, index) in templateForm.fields" :key="index" class="metadata-field-row">
              <el-input v-model="field.code" placeholder="字段编码" />
              <el-input v-model="field.label" placeholder="字段名称" />
              <el-select v-model="field.type" style="width:110px"><el-option label="文本" value="text" /><el-option label="数字" value="number" /><el-option label="日期" value="date" /></el-select>
              <el-checkbox v-model="field.required">必填</el-checkbox>
              <el-button link type="danger" @click="templateForm.fields.splice(index, 1)">移除</el-button>
            </div>
            <el-button plain icon="Plus" @click="templateForm.fields.push({ code: '', label: '', type: 'text', required: false })">添加字段</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="templatePanel = false">取消</el-button>
        <el-button type="primary" :loading="metadataSaving" @click="saveTemplate">保存模板</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="archiveNoPanel" title="档号规则" :size="680">
      <el-form label-width="92px" size="small">
        <el-form-item label="规则编码"><el-input v-model="archiveNoForm.ruleCode" :disabled="!!archiveNoForm.id" placeholder="如 DEFAULT" /></el-form-item>
        <el-form-item label="规则名称"><el-input v-model="archiveNoForm.ruleName" placeholder="请输入规则名称" /></el-form-item>
        <el-form-item label="业务类型"><el-select v-model="archiveNoForm.bizType" clearable placeholder="通用规则可留空"><el-option v-for="(label, code) in BIZ_TYPES" :key="code" :label="label" :value="code" /></el-select></el-form-item>
        <el-form-item label="档号模板"><el-input v-model="archiveNoForm.template" placeholder="{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}" /></el-form-item>
        <el-form-item label="全宗号"><el-input v-model="archiveNoForm.fondNo" /></el-form-item>
        <el-form-item label="目录号"><el-input v-model="archiveNoForm.catalogNo" /></el-form-item>
        <el-form-item label="优先级"><el-input-number v-model="archiveNoForm.priority" :min="0" :max="999" controls-position="right" /></el-form-item>
        <el-form-item label="启用"><el-switch v-model="archiveNoForm.enabled" /></el-form-item>
        <el-form-item label="试算"><el-button :loading="archiveNoPreviewLoading" @click="previewArchiveNo">生成预览</el-button><span class="archive-no-preview">{{ archiveNoPreview || '尚未试算' }}</span></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="archiveNoPanel = false">取消</el-button>
        <el-button type="primary" :loading="metadataSaving" @click="saveArchiveNoRule">保存规则</el-button>
      </template>
    </WorkPanel>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Aim, ArrowRight, Calendar, Check, CircleCheck, Document, Files, InfoFilled, OfficeBuilding, Plus, Warning } from '@element-plus/icons-vue'
import { archiveRuleApi, archiveMetadataApi } from '@/api/archive'
import { hasPerm } from '@/utils/perm'
import WorkPanel from '@/components/common/WorkPanel.vue'
import { useArchiveTypes } from '@/composables/useArchiveTypes'

const { typeMap: BIZ_TYPES_MAP, load: loadArchiveTypes } = useArchiveTypes()
const BIZ_TYPES = BIZ_TYPES_MAP
const rules = ref([])
const loading = ref(false)
const saving = ref(false)
const togglingId = ref(null)
const bizTypeFilter = ref('')
const resolving = ref(false)
const resolveBizType = ref('VOUCHER')
const resolveResult = ref(null)
const resolveMiss = ref(false)
const resolveError = ref('')
const panel = ref(false)
const editingId = ref(null)
const formRef = ref()
const form = ref(defaultForm())
const canCreate = computed(() => hasPerm('compliance:archive:create'))
const metadataTab = ref('templates')
const templates = ref([])
const archiveNoRules = ref([])
const metadataLoading = ref(false)
const metadataSaving = ref(false)
const templatePanel = ref(false)
const templateForm = ref(defaultTemplateForm())
const archiveNoPanel = ref(false)
const archiveNoForm = ref(defaultArchiveNoForm())
const archiveNoPreview = ref('')
const archiveNoPreviewLoading = ref(false)
const today = formatDate(new Date())

const enabledCount = computed(() => rules.value.filter(row => row.enabled !== false).length)
const activeCount = computed(() => rules.value.filter(row => rulePhase(row).type === 'active').length)
const scheduledCount = computed(() => rules.value.filter(row => rulePhase(row).type === 'scheduled').length)
const businessTypeCount = computed(() => new Set(rules.value.map(row => row.bizType).filter(Boolean)).size)
const groupRuleCount = computed(() => new Set(rules.value.map(row => row.groupRule).filter(Boolean)).size)
const sampleDocuments = computed(() => {
  const now = new Date()
  const previous = new Date(now.getFullYear(), now.getMonth() - 1, 28)
  return [
    { name: '费用申请单', date: formatDate(new Date(now.getFullYear(), now.getMonth(), 3)), company: '总部' },
    { name: '差旅报销单', date: formatDate(new Date(now.getFullYear(), now.getMonth(), 18)), company: '华北分公司' },
    { name: '采购申请单', date: formatDate(previous), company: '总部' },
  ]
})
const previewGroups = computed(() => {
  const docs = sampleDocuments.value
  if (form.value.groupRule === 'PER_MONTH') return groupSamples(docs, doc => doc.date.slice(0, 7), value => `${value} 月份`)
  if (form.value.groupRule === 'PER_COMPANY') return groupSamples(docs, doc => doc.company, value => value)
  return groupSamples(docs, doc => doc.date.slice(0, 4), value => `${value} 年度`)
})
const numberingPreview = computed(() => {
  const now = new Date()
  return String(form.value.numberingRule || '').trim()
    .replaceAll('{YEAR}', now.getFullYear())
    .replaceAll('{MONTH}', String(now.getMonth() + 1).padStart(2, '0'))
    .replaceAll('{SEQ}', '001')
})
const unknownTokens = computed(() => [...new Set(numberingPreview.value.match(/\{[A-Z_]+\}/g) || [])])
const previewPhase = computed(() => {
  if (form.value.effectiveFrom && form.value.effectiveTo && form.value.effectiveFrom > form.value.effectiveTo) return { type: 'invalid', label: '生效期颠倒' }
  if (!form.value.enabled) return { type: 'disabled', label: '已停用' }
  return rulePhase({ enabled: true, effectiveFrom: form.value.effectiveFrom, effectiveTo: form.value.effectiveTo })
})
const formRules = {
  bizType: [{ required: true, message: '请选择业务类型', trigger: 'change' }],
  ruleName: [{ required: true, whitespace: true, message: '请填写规则名称', trigger: 'blur' }],
  retentionYears: [{ required: true, message: '请填写保管年限', trigger: 'blur' }],
  groupRule: [{ required: true, message: '请选择组卷方式', trigger: 'change' }],
  numberingRule: [{ max: 100, message: '编号规则不能超过 100 个字符', trigger: 'blur' }],
  effectiveTo: [{
    validator: (_, value, callback) => {
      if (value && form.value.effectiveFrom && value < form.value.effectiveFrom) callback(new Error('生效止不能早于生效起'))
      else callback()
    },
    trigger: 'change',
  }],
}

function defaultForm() {
  return { bizType: 'VOUCHER', ruleName: '', retentionYears: 30, groupRule: 'PER_MONTH', numberingRule: 'PZ-{YEAR}-{MONTH}-{SEQ}', enabled: true, effectiveFrom: null, effectiveTo: null, remark: '' }
}
function formatDate(date) {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}
function groupSamples(docs, keyOf, labelOf) {
  const groups = new Map()
  docs.forEach((doc, index) => {
    const key = keyOf(doc)
    if (!groups.has(key)) groups.set(key, { key, label: labelOf(key), count: 0, index })
    groups.get(key).count += 1
  })
  return [...groups.values()].sort((a, b) => a.index - b.index)
}
function bizTypeLabel(value) { return BIZ_TYPES.value[value] || (value === 'ALL' ? '通用兜底' : value || '—') }
function bizTypeShort(value) { return value === 'ALL' ? '通' : String(value || '?').slice(0, 1) }
function groupRuleLabel(value) { return ({ PER_YEAR: '按年组卷', PER_MONTH: '按月组卷', PER_COMPANY: '按公司组卷' })[value] || value || '—' }
function rulePhase(row) {
  if (row.enabled === false) return { type: 'disabled', label: '已停用' }
  if (row.effectiveFrom && row.effectiveFrom > today) return { type: 'scheduled', label: '待生效' }
  if (row.effectiveTo && row.effectiveTo < today) return { type: 'expired', label: '已过期' }
  return { type: 'active', label: '生效中' }
}
function rulePhaseLabel(row) { return rulePhase(row).label }
function rulePhaseTag(row) { return ({ active: 'success', scheduled: 'warning', expired: 'info', disabled: 'info' })[rulePhase(row).type] }

async function loadRules() {
  loading.value = true
  try {
    rules.value = await archiveRuleApi.list(bizTypeFilter.value || undefined) || []
  } catch (e) {
    ElMessage.error(e?.message || '规则列表加载失败')
  } finally {
    loading.value = false
  }
}
async function doResolve() {
  if (!resolveBizType.value) { ElMessage.warning('请选择业务类型'); return }
  resolving.value = true
  resolveResult.value = null
  resolveMiss.value = false
  resolveError.value = ''
  try {
    const result = await archiveRuleApi.resolve(resolveBizType.value)
    if (result) resolveResult.value = result
    else resolveMiss.value = true
  } catch (e) {
    resolveError.value = e?.message || '请稍后重试'
  } finally {
    resolving.value = false
  }
}
function openPanel(row) {
  editingId.value = row?.id || null
  form.value = row ? {
    bizType: row.bizType || 'VOUCHER', ruleName: row.ruleName || '', retentionYears: row.retentionYears ?? 30,
    groupRule: row.groupRule || 'PER_YEAR', numberingRule: row.numberingRule || '', enabled: row.enabled !== false,
    effectiveFrom: row.effectiveFrom || null, effectiveTo: row.effectiveTo || null, remark: row.remark || '',
  } : defaultForm()
  panel.value = true
  formRef.value?.clearValidate()
}
async function save() {
  if (!canCreate.value || saving.value) return
  if (!await formRef.value?.validate().catch(() => false)) return
  saving.value = true
  try {
    const payload = {
      ...form.value,
      ruleName: form.value.ruleName.trim(), numberingRule: form.value.numberingRule.trim(), remark: form.value.remark.trim(),
      effectiveFrom: form.value.effectiveFrom || null, effectiveTo: form.value.effectiveTo || null,
    }
    if (editingId.value) {
      await archiveRuleApi.update({ ...payload, id: editingId.value })
      ElMessage.success('规则已更新，实体预览已同步')
    } else {
      await archiveRuleApi.create(payload)
      ElMessage.success('规则已新增')
    }
    panel.value = false
    await loadRules()
    if (resolveBizType.value === payload.bizType) await doResolve()
  } catch (e) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    saving.value = false
  }
}
async function toggleRule(row, value) {
  if (!canCreate.value || togglingId.value) return
  togglingId.value = row.id
  try {
    await archiveRuleApi.update({ ...row, enabled: value })
    ElMessage.success(value ? '规则已启用' : '规则已停用')
    await loadRules()
    if (resolveBizType.value === row.bizType) await doResolve()
  } catch (e) {
    ElMessage.error(e?.message || '状态更新失败')
    await loadRules()
  } finally {
    togglingId.value = null
  }
}
async function removeRule(row) {
  if (!canCreate.value) return
  try {
    await ElMessageBox.confirm(`确认删除规则「${row.ruleName || row.bizType}」？`, '删除归档规则', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await archiveRuleApi.delete(row.id)
    ElMessage.success('规则已删除')
    await loadRules()
    if (resolveBizType.value === row.bizType) await doResolve()
  } catch (e) {
    ElMessage.error(e?.message || '删除失败')
  }
}

function defaultTemplateForm() {
  return { id: null, templateCode: '', templateName: '', bizType: 'VOUCHER', enabled: true, fields: [{ code: 'voucherNo', label: '凭证号', type: 'text', required: true }] }
}
function defaultArchiveNoForm() {
  return { id: null, ruleCode: '', ruleName: '', bizType: null, template: '{FOND}-{CATALOG}-{YEAR}-{RETENTION}-{VOLUME}-{ITEM}', fondNo: '00', catalogNo: '01', priority: 0, enabled: true }
}
function templateFields(row) {
  try { return JSON.parse(row.fieldsJson || '[]') } catch { return [] }
}
async function loadMetadata() {
  metadataLoading.value = true
  try {
    const [templateRows, ruleRows] = await Promise.all([archiveMetadataApi.templates(), archiveMetadataApi.archiveNoRules()])
    templates.value = templateRows || []
    archiveNoRules.value = ruleRows || []
  } catch (e) {
    ElMessage.error(e?.message || '元数据配置加载失败')
  } finally {
    metadataLoading.value = false
  }
}
function openTemplate(row) {
  templateForm.value = row ? {
    id: row.id, templateCode: row.templateCode, templateName: row.templateName,
    bizType: row.bizType || null, enabled: row.enabled !== false, fields: templateFields(row),
  } : defaultTemplateForm()
  templatePanel.value = true
}
async function saveTemplate() {
  if (!canCreate.value || metadataSaving.value) return
  const form = templateForm.value
  if (!form.templateCode || !form.templateName) { ElMessage.warning('请填写模板编码和名称'); return }
  if (!form.fields.length) { ElMessage.warning('请至少配置一个字段'); return }
  metadataSaving.value = true
  try {
    const payload = {
      id: form.id,
      templateCode: form.templateCode.trim(),
      templateName: form.templateName.trim(),
      bizType: form.bizType || null,
      enabled: form.enabled !== false,
      fieldsJson: JSON.stringify(form.fields),
    }
    await archiveMetadataApi.saveTemplate(payload)
    ElMessage.success('元数据模板已保存')
    templatePanel.value = false
    await loadMetadata()
  } catch (e) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    metadataSaving.value = false
  }
}
async function removeTemplate(row) {
  if (!canCreate.value) return
  try { await ElMessageBox.confirm(`确认删除模板「${row.templateName}」？`, '删除元数据模板', { type: 'warning' }) } catch { return }
  try {
    await archiveMetadataApi.deleteTemplate(row.id)
    ElMessage.success('模板已删除')
    await loadMetadata()
  } catch (e) { ElMessage.error(e?.message || '删除失败') }
}
function openArchiveNoRule(row) {
  archiveNoForm.value = row ? { ...row, bizType: row.bizType || null } : defaultArchiveNoForm()
  archiveNoPreview.value = ''
  archiveNoPanel.value = true
}
async function saveArchiveNoRule() {
  if (!canCreate.value || metadataSaving.value) return
  const form = archiveNoForm.value
  if (!form.ruleCode || !form.ruleName || !form.template) { ElMessage.warning('请填写规则编码、名称和档号模板'); return }
  metadataSaving.value = true
  try {
    const payload = {
      id: form.id,
      ruleCode: form.ruleCode.trim(),
      ruleName: form.ruleName.trim(),
      bizType: form.bizType || null,
      template: form.template.trim(),
      fondNo: form.fondNo.trim(),
      catalogNo: form.catalogNo.trim(),
      priority: Number(form.priority) || 0,
      enabled: form.enabled !== false,
    }
    await archiveMetadataApi.saveArchiveNoRule(payload)
    ElMessage.success('档号规则已保存')
    archiveNoPanel.value = false
    await loadMetadata()
  } catch (e) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    metadataSaving.value = false
  }
}
async function removeArchiveNoRule(row) {
  if (!canCreate.value) return
  try { await ElMessageBox.confirm(`确认删除档号规则「${row.ruleName}」？`, '删除档号规则', { type: 'warning' }) } catch { return }
  try {
    await archiveMetadataApi.deleteArchiveNoRule(row.id)
    ElMessage.success('档号规则已删除')
    await loadMetadata()
  } catch (e) { ElMessage.error(e?.message || '删除失败') }
}
async function previewArchiveNo() {
  if (!archiveNoForm.value.template) { ElMessage.warning('请先填写档号模板'); return }
  archiveNoPreviewLoading.value = true
  try {
    archiveNoPreview.value = await archiveMetadataApi.previewArchiveNo({
      template: archiveNoForm.value.template, bizType: archiveNoForm.value.bizType,
      year: new Date().getFullYear(), retentionYears: 30,
      fondNo: archiveNoForm.value.fondNo, catalogNo: archiveNoForm.value.catalogNo,
    })
  } catch (e) { ElMessage.error(e?.message || '试算失败') }
  finally { archiveNoPreviewLoading.value = false }
}

onMounted(() => { loadArchiveTypes(); loadRules(); loadMetadata() })
</script>

<style scoped>
.rule-manage { --rule-ink: #263f3a; --rule-muted: #74847e; --rule-line: rgba(40, 78, 68, .12); --rule-surface: rgba(255, 255, 252, .94); --rule-teal: #286f63; display: flex; flex-direction: column; gap: 16px; padding-bottom: 24px; color: var(--rule-ink); }
.rule-head { display: flex; gap: 24px; align-items: center; justify-content: space-between; padding: 8px 2px 2px; }
.rule-eyebrow { color: var(--rule-teal); font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.rule-head h1 { margin: 7px 0 8px; font-size: clamp(24px, 2.3vw, 34px); line-height: 1.2; letter-spacing: -.04em; }
.rule-head p { max-width: 780px; margin: 0; color: var(--rule-muted); font-size: 13px; line-height: 1.7; }
.rule-head__stamp { display: flex; flex-direction: column; flex-shrink: 0; align-items: center; justify-content: center; width: 100px; height: 100px; border: 3px double rgba(40, 111, 99, .38); border-radius: 50%; color: var(--rule-teal); transform: rotate(-7deg); }
.rule-head__stamp span { font-size: 11px; font-weight: 800; letter-spacing: .18em; }
.rule-head__stamp strong { font-family: Arial, sans-serif; font-size: 30px; line-height: 1.1; }
.rule-head__stamp small { font-size: 9px; }
.rule-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.rule-metrics article { display: flex; flex-direction: column; min-width: 0; padding: 16px 18px; border: 1px solid var(--rule-line); border-radius: 15px; background: var(--rule-surface); box-shadow: 0 8px 24px rgba(32, 61, 52, .04); }
.rule-metrics span { color: var(--rule-muted); font-size: 11px; font-weight: 700; }
.rule-metrics strong { margin: 8px 0 6px; font-family: Arial, sans-serif; font-size: 29px; line-height: 1; }
.rule-metrics small { overflow: hidden; color: var(--rule-muted); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.rule-metrics .is-active strong { color: var(--rule-teal); }
.rule-resolve, .rule-catalog { overflow: hidden; border: 1px solid var(--rule-line); border-radius: 18px; background: var(--rule-surface); box-shadow: 0 12px 32px rgba(32, 61, 52, .05); }
.metadata-tabs { padding: 0 18px 12px; }
.metadata-toolbar { display: flex; gap: 16px; align-items: center; justify-content: space-between; padding: 14px 0; color: var(--rule-muted); font-size: 11px; }
.metadata-field-editor { display: flex; flex-direction: column; gap: 8px; width: 100%; }
.metadata-field-row { display: grid; grid-template-columns: minmax(120px, 1fr) minmax(120px, 1fr) 110px 70px 50px; gap: 8px; align-items: center; }
.archive-no-preview { margin-left: 12px; color: var(--rule-teal); font-family: Arial, sans-serif; font-weight: 700; }
.rule-section-head { display: flex; gap: 14px; align-items: center; justify-content: space-between; min-height: 68px; padding: 14px 18px; border-bottom: 1px solid var(--rule-line); }
.rule-section-head > div:first-child { display: flex; flex-direction: column; gap: 5px; }
.rule-section-head span { font-size: 14px; font-weight: 800; }
.rule-section-head small { color: var(--rule-muted); font-size: 10px; }
.rule-date-chip { display: flex; gap: 6px; align-items: center; padding: 6px 10px; border-radius: 99px; background: rgba(40, 111, 99, .08); color: var(--rule-teal) !important; font-family: Arial, sans-serif; font-size: 11px !important; }
.rule-resolve__body { display: grid; grid-template-columns: 280px minmax(0, 1fr); min-height: 270px; }
.rule-resolve__controls { display: flex; flex-direction: column; gap: 11px; padding: 24px; border-right: 1px solid var(--rule-line); background: linear-gradient(160deg, rgba(40, 111, 99, .06), transparent); }
.rule-resolve__controls label { font-size: 11px; font-weight: 800; }
.rule-resolve__controls .el-select, .rule-resolve__controls .el-button { width: 100%; }
.rule-resolve__controls .el-button { margin-top: 3px; }
.rule-resolve__controls p { display: flex; gap: 6px; align-items: flex-start; margin: 2px 0 0; color: var(--rule-muted); font-size: 10px; line-height: 1.6; }
.rule-resolve__controls p .el-icon { flex-shrink: 0; margin-top: 2px; }
.rule-resolve__result { display: grid; grid-template-columns: 240px minmax(0, 1fr); gap: 24px; align-items: center; padding: 25px 30px; animation: rule-content-in .45s ease both; }
.rule-resolve__visual { display: flex; align-items: center; justify-content: center; min-height: 190px; border-radius: 16px; background: radial-gradient(circle, rgba(175, 143, 91, .14), transparent 68%); }
.rule-paper-stack { position: relative; width: 168px; height: 180px; }
.rule-paper-stack > i { position: absolute; inset: 12px 8px 8px; border: 1px solid #c8b48f; border-radius: 8px; background: #e6d6b7; transform: rotate(8deg) translate(10px, 2px); box-shadow: 0 12px 22px rgba(76, 57, 32, .12); }
.rule-paper-stack > i:nth-child(2) { background: #f0e4cb; transform: rotate(-5deg) translate(-5px, 3px); }
.rule-paper-stack > div { position: absolute; inset: 8px 0 0; display: flex; flex-direction: column; align-items: center; padding: 22px 15px; border: 1px solid #c8b48f; border-radius: 8px; background: linear-gradient(145deg, #fffdf6, #eadcc1); box-shadow: 0 16px 28px rgba(76, 57, 32, .16); color: #5f513a; }
.rule-paper-stack span { font-size: 11px; font-weight: 800; }
.rule-paper-stack strong { margin: 17px 0 10px; font-family: Arial, sans-serif; font-size: 49px; line-height: 1; }
.rule-paper-stack strong small { margin-left: 4px; font-family: inherit; font-size: 13px; }
.rule-paper-stack em { padding: 5px 10px; border-radius: 99px; background: rgba(104, 82, 47, .09); font-size: 10px; font-style: normal; }
.rule-hit-title { display: flex; flex-direction: column; gap: 10px; }
.rule-hit-title span { display: flex; gap: 6px; align-items: center; color: var(--rule-teal); font-size: 11px; font-weight: 800; }
.rule-hit-title strong { font-size: 22px; line-height: 1.3; }
.rule-result-facts { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 13px 18px; margin: 20px 0; }
.rule-result-facts div { min-width: 0; }
.rule-result-facts dt { color: var(--rule-muted); font-size: 10px; }
.rule-result-facts dd { margin: 5px 0 0; overflow-wrap: anywhere; font-size: 12px; font-weight: 700; }
.rule-result-path { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; color: var(--rule-muted); font-size: 10px; }
.rule-result-path span { padding: 5px 8px; border: 1px solid var(--rule-line); border-radius: 7px; background: rgba(40, 111, 99, .05); color: var(--rule-teal); }
.rule-resolve__empty, .rule-resolve__idle { display: flex; flex-direction: column; gap: 10px; align-items: center; justify-content: center; padding: 32px; text-align: center; }
.rule-resolve__empty strong { font-size: 15px; }
.rule-resolve__empty p, .rule-resolve__idle p { max-width: 470px; margin: 0; color: var(--rule-muted); font-size: 11px; line-height: 1.7; }
.rule-resolve__empty.is-error > .el-icon { color: #bc6652; font-size: 32px; }
.rule-empty-document { position: relative; display: grid; place-items: center; width: 70px; height: 82px; border: 1px dashed #b9ab8e; border-radius: 8px; background: rgba(206, 188, 153, .1); color: #a28c67; transform: rotate(-4deg); }
.rule-empty-document .el-icon { font-size: 31px; }
.rule-empty-document i { position: absolute; right: -8px; bottom: -8px; display: grid; place-items: center; width: 27px; height: 27px; border-radius: 50%; background: #f4e7c9; color: #98753c; font-size: 14px; font-style: normal; font-weight: 800; }
.rule-idle-flow { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; justify-content: center; color: var(--rule-muted); }
.rule-idle-flow span { padding: 9px 13px; border: 1px dashed var(--rule-line); border-radius: 10px; background: rgba(40, 111, 99, .035); font-size: 11px; }
.rule-catalog__actions { display: flex; gap: 9px; align-items: center; }
.rule-catalog :deep(.el-table__row) { cursor: pointer; }
.rule-catalog :deep(.el-table__row:hover) > td { background-color: rgba(40, 111, 99, .045) !important; }
.rule-name-cell { display: flex; gap: 10px; align-items: center; }
.rule-type-mark { display: grid; flex-shrink: 0; place-items: center; width: 32px; height: 36px; border: 1px solid rgba(161, 126, 75, .22); border-radius: 6px; background: linear-gradient(145deg, #f5ead4, #e4d1ad); color: #7e633a; font-family: Arial, sans-serif; font-size: 13px; font-weight: 800; }
.rule-name-cell > div { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.rule-name-cell strong { overflow: hidden; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.rule-name-cell small { color: var(--rule-muted); font-size: 10px; }
.rule-year { font-family: Arial, sans-serif; font-size: 16px; }
.rule-period { display: flex; gap: 7px; align-items: center; color: var(--rule-muted); font-family: Arial, sans-serif; font-size: 10px; }
.rule-period i { width: 10px; height: 1px; background: var(--rule-line); }
.rule-status-cell { display: flex; gap: 6px; align-items: center; justify-content: center; }
.rule-row-actions { display: flex; gap: 4px; align-items: center; justify-content: center; }
.rule-row-actions :deep(.el-button) { margin-left: 0; }
.rule-editor { display: grid; grid-template-columns: 300px minmax(0, 1fr); gap: 26px; align-items: start; }
.rule-live-preview { position: sticky; top: 0; min-width: 0; padding: 18px; border: 1px solid var(--rule-line); border-radius: 16px; background: linear-gradient(165deg, rgba(40, 111, 99, .07), rgba(173, 139, 85, .07)); }
.rule-live-preview__head { display: flex; flex-direction: column; gap: 5px; }
.rule-live-preview__head > span { display: flex; gap: 7px; align-items: center; font-size: 12px; font-weight: 800; }
.rule-live-preview__head i { width: 7px; height: 7px; border-radius: 50%; background: #4b9d83; box-shadow: 0 0 0 4px rgba(75, 157, 131, .12); animation: rule-live-pulse 1.8s ease-in-out infinite; }
.rule-live-preview__head small { color: var(--rule-muted); font-size: 9px; }
.rule-preview-stack { position: relative; width: 180px; height: 185px; margin: 24px auto 18px; transition: filter .25s, opacity .25s; }
.rule-preview-stack > i { position: absolute; inset: 13px 9px 8px; border: 1px solid #c8b48f; border-radius: 8px; background: #e6d6b7; transform: rotate(7deg) translate(8px, 2px); }
.rule-preview-stack > i:nth-child(2) { background: #f0e4cb; transform: rotate(-5deg) translate(-5px, 3px); }
.rule-preview-stack article { position: absolute; inset: 8px 0 0; display: flex; flex-direction: column; align-items: center; padding: 20px 13px; border: 1px solid #c8b48f; border-radius: 8px; background: linear-gradient(145deg, #fffdf6, #eadcc1); box-shadow: 0 16px 26px rgba(76, 57, 32, .14); color: #5f513a; }
.rule-preview-stack article > span { font-size: 10px; font-weight: 800; }
.rule-preview-stack article > strong { margin: 14px 0 8px; font-family: Arial, sans-serif; font-size: 42px; line-height: 1; }
.rule-preview-stack article > strong small { margin-left: 4px; font-family: inherit; font-size: 10px; }
.rule-preview-stack article > em { font-size: 10px; font-style: normal; }
.rule-preview-stack article > b { overflow: hidden; max-width: 100%; margin-top: 15px; font-size: 9px; text-overflow: ellipsis; white-space: nowrap; }
.rule-preview-stack.is-off { opacity: .48; filter: grayscale(.85); }
.rule-preview-facts { display: flex; flex-direction: column; gap: 8px; margin: 0 0 16px; }
.rule-preview-facts div { display: flex; gap: 8px; align-items: center; justify-content: space-between; font-size: 10px; }
.rule-preview-facts dt { color: var(--rule-muted); }
.rule-preview-facts dd { margin: 0; font-weight: 700; text-align: right; }
.rule-preview-facts .is-active { color: var(--rule-teal); }
.rule-preview-facts .is-scheduled, .rule-preview-facts .is-invalid { color: #b07832; }
.rule-preview-facts .is-expired, .rule-preview-facts .is-disabled { color: var(--rule-muted); }
.rule-preview-block { margin-top: 13px; padding-top: 13px; border-top: 1px solid var(--rule-line); }
.rule-preview-block > header { display: flex; gap: 8px; align-items: center; justify-content: space-between; margin-bottom: 9px; }
.rule-preview-block > header span { font-size: 10px; font-weight: 800; }
.rule-preview-block > header small { color: var(--rule-muted); font-size: 9px; }
.rule-group-results { display: flex; flex-direction: column; gap: 7px; }
.rule-group-results article { display: flex; gap: 9px; align-items: center; padding: 8px; border: 1px solid var(--rule-line); border-radius: 9px; background: var(--rule-surface); animation: rule-content-in .3s ease both; }
.rule-group-icon { display: grid; flex-shrink: 0; place-items: center; width: 29px; height: 31px; border-radius: 6px; background: rgba(40, 111, 99, .09); color: var(--rule-teal); }
.rule-group-results article > div:last-child { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
.rule-group-results strong { overflow: hidden; font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.rule-group-results small { color: var(--rule-muted); font-size: 9px; }
.rule-number-output { overflow-wrap: anywhere; padding: 10px; border: 1px dashed rgba(40, 111, 99, .28); border-radius: 8px; background: rgba(40, 111, 99, .06); color: var(--rule-teal); font-family: Arial, sans-serif; font-size: 12px; font-weight: 700; letter-spacing: .03em; }
.rule-preview-hint, .rule-preview-warning { display: flex; gap: 5px; align-items: flex-start; margin: 7px 0 0; color: var(--rule-muted); font-size: 9px; line-height: 1.5; }
.rule-preview-warning { color: #b07832; }
.rule-preview-warning .el-icon { flex-shrink: 0; }
.rule-effective-line { display: flex; gap: 6px; align-items: center; margin-top: 14px; color: var(--rule-muted); font-size: 9px; }
.rule-effective-line i { flex: 1; height: 1px; background: var(--rule-line); }
.rule-effective-line strong { color: var(--rule-ink); font-family: Arial, sans-serif; font-size: 9px; }
.rule-form { min-width: 0; }
.rule-form__intro { margin-bottom: 20px; padding-bottom: 15px; border-bottom: 1px solid var(--rule-line); }
.rule-form__intro span { font-size: 16px; font-weight: 800; }
.rule-form__intro p { margin: 6px 0 0; color: var(--rule-muted); font-size: 10px; line-height: 1.6; }
.rule-form-grid { display: grid; gap: 12px; }
.rule-form-grid.is-two { grid-template-columns: repeat(2, minmax(0, 1fr)); }
.rule-form-grid :deep(.el-input-number), .rule-form-grid :deep(.el-date-editor), .rule-form :deep(.el-select) { width: 100%; }
.rule-unit { margin-left: 8px; color: var(--rule-muted); font-size: 11px; }
.rule-group-options { display: flex; flex-wrap: wrap; gap: 8px; }
.rule-group-options :deep(.el-radio-button__inner) { display: flex; gap: 5px; align-items: center; }
.rule-form-hint { display: block; margin-top: 5px; color: var(--rule-muted); font-size: 10px; line-height: 1.5; }
.rule-enable-row { display: flex; gap: 10px; align-items: center; }
.rule-enable-row span { color: var(--rule-muted); font-size: 10px; }
@keyframes rule-content-in { from { opacity: 0; transform: translateY(8px); } to { opacity: 1; transform: translateY(0); } }
@keyframes rule-live-pulse { 50% { box-shadow: 0 0 0 7px rgba(75, 157, 131, .04); } }
:global(html.dark .rule-manage) { --rule-ink: #eee4dc; --rule-muted: #b6a79e; --rule-line: rgba(236, 217, 199, .12); --rule-surface: rgba(38, 33, 31, .95); --rule-teal: #8cc6bb; }
:global(html.dark .rule-type-mark) { border-color: rgba(224, 197, 151, .2); background: linear-gradient(145deg, #5c4c36, #403523); color: #e2c99f; }
@media (max-width: 1100px) {
  .rule-resolve__body { grid-template-columns: 240px minmax(0, 1fr); }
  .rule-resolve__result { grid-template-columns: 190px minmax(0, 1fr); gap: 18px; padding: 22px; }
  .rule-editor { grid-template-columns: 260px minmax(0, 1fr); gap: 20px; }
}
@media (max-width: 900px) {
  .rule-resolve__body { grid-template-columns: minmax(0, 1fr); }
  .rule-resolve__controls { display: grid; grid-template-columns: 1fr 180px; align-items: end; border-right: 0; border-bottom: 1px solid var(--rule-line); }
  .rule-resolve__controls label { grid-column: 1 / -1; }
  .rule-resolve__controls p { grid-column: 1 / -1; }
  .rule-resolve__controls .el-button { margin: 0; }
  .rule-editor { grid-template-columns: minmax(0, 1fr); }
  .rule-live-preview { position: static; display: grid; grid-template-columns: 220px minmax(0, 1fr); gap: 12px 20px; }
  .rule-live-preview__head, .rule-effective-line { grid-column: 1 / -1; }
  .rule-preview-stack { grid-row: 2 / 5; margin: 10px auto; }
  .rule-preview-facts { grid-column: 2; margin: 0; }
  .rule-preview-block { grid-column: 2; margin-top: 0; }
}
@media (max-width: 760px) {
  .rule-head { align-items: flex-start; flex-direction: column; }
  .rule-head__stamp { display: none; }
  .rule-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .rule-section-head { align-items: flex-start; flex-direction: column; }
  .rule-catalog__actions { width: 100%; }
  .rule-catalog__actions .el-select { flex: 1; }
  .rule-resolve__result { grid-template-columns: minmax(0, 1fr); }
  .rule-resolve__visual { min-height: 175px; }
  .rule-result-facts { grid-template-columns: minmax(0, 1fr); }
  .rule-live-preview { display: block; }
  .rule-preview-stack { margin: 22px auto 18px; }
  .rule-preview-facts { margin-bottom: 16px; }
  .rule-preview-block { margin-top: 13px; padding-top: 13px; }
}
@media (max-width: 440px) {
  .rule-manage { gap: 12px; }
  .rule-head h1 { font-size: 25px; }
  .rule-metrics { gap: 8px; }
  .rule-metrics article { padding: 13px; }
  .rule-metrics strong { font-size: 26px; }
  .rule-resolve__controls { grid-template-columns: minmax(0, 1fr); }
  .rule-resolve__controls p, .rule-resolve__controls label { grid-column: auto; }
  .rule-resolve__result, .rule-resolve__empty, .rule-resolve__idle { padding: 20px 16px; }
  .rule-catalog__actions { flex-direction: column; align-items: stretch; }
  .rule-form-grid.is-two { grid-template-columns: minmax(0, 1fr); }
  .rule-group-options { flex-direction: column; align-items: stretch; }
  .rule-group-options :deep(.el-radio-button) { display: flex; }
  .rule-group-options :deep(.el-radio-button__inner) { justify-content: center; width: 100%; }
}
@media (prefers-reduced-motion: reduce) {
  .rule-resolve__result, .rule-group-results article, .rule-live-preview__head i { animation: none; }
  .rule-preview-stack { transition: none; }
}
</style>
