<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="voucher-trace archive-page">
    <header class="archive-page-head">
      <div>
        <h1 class="archive-page-title">凭证穿透</h1>
        <p class="archive-page-subtitle">从会计凭证出发，连续追溯到原始凭证、电子案卷与实物位置；电子附件免扫描，原件按库房、货架、排、列、层和盒号调阅。</p>
      </div>
      <span v-if="readOnly" class="archive-status archive-status--info"><el-icon><Lock /></el-icon>只读查阅</span>
    </header>

    <section class="trace-search archive-panel">
      <div class="archive-panel__body">
        <div class="archive-toolbar">
          <span class="trace-search__hint">
            <el-icon><Connection /></el-icon>
            {{ searchMode === 'batch' ? '一次核对一批凭证的归档状态与案卷归属' : '按凭证号一次贯通四层档案链路' }}
          </span>
          <el-radio-group v-model="searchMode" size="small" class="trace-search__mode">
            <el-radio-button value="single">单个追溯</el-radio-button>
            <el-radio-button value="batch">批量追溯</el-radio-button>
          </el-radio-group>
        </div>
        <div v-if="searchMode === 'single'" class="trace-search__row">
          <el-input
            v-model="keyword"
            placeholder="请输入凭证号"
            class="trace-search__input"
            clearable
            @keyup.enter="query"
          >
            <template #prefix><el-icon><Search /></el-icon></template>
          </el-input>
          <el-button type="primary" :loading="loading" @click="query">开始追溯</el-button>
          <el-button @click="reset">重置</el-button>
        </div>
        <div v-else class="trace-search__batch">
          <el-input
            v-model="batchInput"
            type="textarea"
            :rows="4"
            resize="vertical"
            placeholder="每行一个凭证号，也可用逗号、空格分隔；已知凭证 ID 时可直接填数字。单次最多 50 个。"
          />
          <div class="trace-search__batch-actions">
            <span class="trace-search__hint">批量追溯只读核对，不改变任何档案数据。</span>
            <el-button type="primary" :loading="batchLoading" @click="batchQuery">批量追溯</el-button>
            <el-button @click="resetBatch">清空</el-button>
          </div>
        </div>
        <el-alert
          v-if="queryError"
          class="trace-search__error"
          :title="queryError"
          type="warning"
          show-icon
          :closable="false"
        />
      </div>
    </section>

    <section v-if="!trace && !loading && !batchHasResult" class="trace-empty archive-panel">
      <div class="trace-empty__route" aria-hidden="true">
        <span><el-icon><Tickets /></el-icon><b>会计凭证</b></span>
        <el-icon><ArrowRight /></el-icon>
        <span><el-icon><Paperclip /></el-icon><b>原始凭证</b></span>
        <el-icon><ArrowRight /></el-icon>
        <span><el-icon><FolderOpened /></el-icon><b>电子案卷</b></span>
        <el-icon><ArrowRight /></el-icon>
        <span><el-icon><Box /></el-icon><b>实物位置</b></span>
      </div>
      <h2>输入凭证号，打开完整证据链</h2>
      <p>查询后可预览电子附件、核对案卷信息，并生成取证包下载。</p>
    </section>

    <section v-if="batchHasResult" class="trace-batch archive-panel">
      <div class="archive-panel__head">
        <div class="archive-panel__title"><el-icon><Tickets /></el-icon>批量追溯结果 <span class="trace-count">{{ batchResults.length }}</span></div>
        <span class="archive-status archive-status--info">{{ batchSummary || '—' }}</span>
      </div>
      <div class="archive-panel__body">
        <el-table
          :data="batchResults"
          size="small"
          empty-text="没有查询到凭证"
          class="trace-batch__table"
          @row-click="openBatchRow"
        >
          <el-table-column prop="voucherNo" label="凭证号" min-width="150" show-overflow-tooltip />
          <el-table-column label="凭证日期" width="120">
            <template #default="{ row }">{{ formatDate(row.voucherDate) || '—' }}</template>
          </el-table-column>
          <el-table-column label="金额" width="140" align="right">
            <template #default="{ row }">{{ formatMoney(row.amount) }}</template>
          </el-table-column>
          <el-table-column label="归档状态" width="110" align="center">
            <template #default="{ row }">
              <el-tag :type="row.archived ? 'success' : 'warning'" effect="plain" size="small">
                {{ row.archived ? '已归档' : '未归档' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="档案号" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">{{ row.archive?.archiveNo || '—' }}</template>
          </el-table-column>
          <el-table-column label="附件" width="80" align="center">
            <template #default="{ row }">{{ (row.attachments || []).length }}</template>
          </el-table-column>
          <el-table-column label="操作" width="100" align="center">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click.stop="openBatchRow(row)">查看链路</el-button>
            </template>
          </el-table-column>
        </el-table>
        <p class="trace-batch__hint">点击任一行查看该凭证的完整四层链路；未归档凭证仍可核对电子附件。</p>
      </div>
    </section>

    <Transition name="archive-fade">
      <div v-if="trace" class="trace-workspace">
        <nav class="trace-route" aria-label="凭证追溯进度">
          <button
            v-for="(stage, index) in traceStages"
            :key="stage.id"
            type="button"
            class="trace-route__item"
            :class="{ 'is-current': activeStage === stage.id, 'is-done': index < currentStageIndex }"
            :aria-current="activeStage === stage.id ? 'step' : undefined"
            :disabled="stage.id === 'shelf' && !archive?.shelfCode"
            @click="scrollToStage(stage.id)"
          >
            <span class="trace-route__index">{{ String(index + 1).padStart(2, '0') }}</span>
            <span><b>{{ stage.label }}</b><small>{{ stage.desc }}</small></span>
            <el-icon v-if="index < traceStages.length - 1"><ArrowRight /></el-icon>
          </button>
        </nav>

        <section id="trace-voucher" class="trace-stage archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Tickets /></el-icon>会计凭证摘要</div>
            <span class="archive-status" :class="trace.archived ? 'archive-status--success' : 'archive-status--warning'">
              {{ trace.archived ? '已贯通至档案' : '尚未归档' }}
            </span>
          </div>
          <div class="archive-panel__body voucher-layout">
            <article class="voucher-paper">
              <span class="voucher-paper__pin" aria-hidden="true"></span>
              <header class="voucher-paper__head">
                <div><small>ACCOUNTING VOUCHER</small><h2>记账凭证</h2></div>
                <span class="voucher-paper__seal">电子凭证</span>
              </header>
              <strong class="voucher-paper__no">{{ trace.voucherNo || '—' }}</strong>
              <div class="voucher-paper__amount">
                <span>凭证金额</span>
                <b>{{ formatMoney(trace.amount) }}</b>
              </div>
              <dl class="voucher-paper__meta">
                <div><dt>凭证日期</dt><dd>{{ formatDate(trace.voucherDate) || '—' }}</dd></div>
                <div><dt>会计期间</dt><dd>{{ trace.period || '—' }}</dd></div>
                <div><dt>来源单据</dt><dd>{{ trace.billNo || '—' }}</dd></div>
              </dl>
              <footer>凭证号 {{ trace.voucherNo || '—' }} · 电子件全程可溯</footer>
            </article>

            <div class="voucher-summary">
              <div class="voucher-summary__lead">
                <span class="voucher-summary__icon"><el-icon><Document /></el-icon></span>
                <div><h3>一张凭证，关联全部业务证据</h3><p>附件按“归档卷内件优先、源单据附件补充”排列，避免把定稿件与过程件混为一谈。</p></div>
              </div>
              <dl class="archive-detail-list">
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">来源单据</dt><dd class="archive-detail-list__value">{{ trace.billNo || '未关联业务单据' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">电子附件</dt><dd class="archive-detail-list__value">{{ attachments.length }} 件</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">归档卷内件</dt><dd class="archive-detail-list__value">{{ archivedAttachmentCount }} 件</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">标准电子凭证</dt><dd class="archive-detail-list__value">{{ standardVouchers.length }} 件</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">数电票</dt><dd class="archive-detail-list__value">{{ digitalInvoices.length }} 件</dd></div>
              </dl>
            </div>
          </div>
        </section>

        <section id="trace-attachments" class="trace-stage archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Paperclip /></el-icon>原始凭证电子附件 <span class="trace-count">{{ attachments.length }}</span></div>
            <el-button
              v-if="selectedCount"
              type="primary"
              :loading="generating"
              @click="openEvidencePanel"
            >生成取证包（{{ selectedCount }}）</el-button>
          </div>
          <div class="archive-panel__body">
            <div v-if="attachments.length" class="archive-toolbar attachment-toolbar">
              <el-checkbox
                :model-value="allSelected"
                :indeterminate="someSelected"
                @change="toggleAll"
              >全选附件</el-checkbox>
              <span>已勾选 {{ selectedCount }} 件；取证包按当前凭证完整生成。</span>
              <span class="archive-toolbar__spacer"></span>
              <span class="attachment-toolbar__tip"><el-icon><View /></el-icon>点击纸张预览原件</span>
            </div>
            <div v-if="attachments.length" class="attachment-grid">
              <article
                v-for="row in attachments"
                :key="attachmentKey(row)"
                class="attachment-paper"
                :class="{ 'is-selected': isSelected(row), 'is-loading': previewingKey === attachmentKey(row) }"
              >
                <div class="attachment-paper__top">
                  <el-checkbox :model-value="isSelected(row)" @change="toggleAttachment(row, $event)">
                    {{ row.fromArchive ? '卷内件' : '源单据' }}
                  </el-checkbox>
                  <span class="attachment-paper__type">{{ row.fileType || 'FILE' }}</span>
                </div>
                <button type="button" class="attachment-paper__preview" @click="preview(row)">
                  <span class="attachment-paper__fold" aria-hidden="true"></span>
                  <span class="attachment-paper__icon"><el-icon><Files /></el-icon></span>
                  <strong>{{ row.fileName || '未命名附件' }}</strong>
                  <span class="attachment-paper__line"></span>
                  <span class="attachment-paper__line is-short"></span>
                  <span class="attachment-paper__open"><el-icon><View /></el-icon>预览附件</span>
                </button>
                <dl class="attachment-paper__meta">
                  <div><dt>大小</dt><dd>{{ formatSize(row.fileSize) }}</dd></div>
                  <div><dt>发票号</dt><dd>{{ row.invoiceNo || '—' }}</dd></div>
                  <div v-if="row.contentHash" :title="row.contentHash"><dt>内容摘要</dt><dd>{{ shortHash(row.contentHash) }}</dd></div>
                </dl>
                <span v-if="row.fromArchive" class="attachment-paper__badge">归档定稿件</span>
              </article>
            </div>
            <div v-else class="archive-empty">
              <el-icon :size="38"><Paperclip /></el-icon>
              <div class="archive-empty__title">该凭证暂无电子附件</div>
              <p class="archive-empty__desc">可继续查看下方档案信息；存在实物原件时，以完整库位和盒号为准。</p>
            </div>
          </div>
        </section>

        <!-- 电子凭证会计数据标准结构化要素（XML 机读归档，区别于影像附件） -->
        <section v-if="standardVouchers.length" id="trace-einvoice" class="trace-stage archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Document /></el-icon>电子凭证结构化要素 <span class="trace-count">{{ standardVouchers.length }}</span></div>
            <span class="archive-status archive-status--info">XML 机读归档 · 电子凭证会计数据标准</span>
          </div>
          <div class="archive-panel__body">
            <article v-for="item in standardVouchers" :key="item.id" class="einvoice-card">
              <div class="einvoice-card__head">
                <strong>{{ item.voucherUniqueNo || '—' }}</strong>
                <span>{{ item.kindLabel || item.kind }}</span>
                <span>{{ item.issueDate || '凭证日期未识别' }}</span>
                <el-tag v-if="item.parseStatus === 'PARSED'" type="success" effect="plain" size="small">解析成功</el-tag>
                <el-tag v-else type="danger" effect="plain" size="small">解析失败</el-tag>
              </div>
              <dl class="einvoice-card__grid">
                <div><dt>销方 / 收款方</dt><dd>{{ item.sellerName || '—' }}</dd></div>
                <div><dt>销方税号</dt><dd>{{ item.sellerTin || '—' }}</dd></div>
                <div><dt>购方 / 付款方</dt><dd>{{ item.buyerName || '—' }}</dd></div>
                <div><dt>购方税号</dt><dd>{{ item.buyerTin || '—' }}</dd></div>
                <div><dt>金额</dt><dd>{{ formatMoney(item.amount) }}</dd></div>
                <div><dt>税额</dt><dd>{{ item.taxAmount == null ? '—' : formatMoney(item.taxAmount) }}</dd></div>
                <div><dt>通道验签</dt><dd>{{ item.verifyStatus || '—' }}</dd></div>
                <div><dt>内容摘要</dt><dd>{{ shortHash(item.contentHash) || '—' }}</dd></div>
              </dl>
              <p v-if="item.parseMessage" class="einvoice-card__message">{{ item.parseMessage }}</p>
            </article>
          </div>
        </section>

        <section v-if="digitalInvoices.length" id="trace-invoices" class="trace-stage archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Document /></el-icon>数电票要素 <span class="trace-count">{{ digitalInvoices.length }}</span></div>
            <span class="archive-status archive-status--info">按凭证号关联</span>
          </div>
          <div class="archive-panel__body">
            <article v-for="item in digitalInvoices" :key="item.id" class="einvoice-card">
              <div class="einvoice-card__head">
                <strong>{{ item.invoiceNo || '—' }}</strong>
                <span>{{ item.invoiceDate || '开票日期未识别' }}</span>
                <span>{{ item.sellerName || '销方未识别' }}</span>
                <el-tag v-if="item.parseStatus === 'PARSED'" type="success" effect="plain" size="small">解析成功</el-tag>
                <el-tag v-else type="danger" effect="plain" size="small">解析失败</el-tag>
              </div>
              <dl class="einvoice-card__grid">
                <div><dt>购方 / 付款方</dt><dd>{{ item.buyerName || '—' }}</dd></div>
                <div><dt>金额（含税）</dt><dd>{{ formatMoney(item.amountInclTax) }}</dd></div>
                <div><dt>税额</dt><dd>{{ item.taxAmount == null ? '—' : formatMoney(item.taxAmount) }}</dd></div>
                <div><dt>内容摘要</dt><dd>{{ shortHash(item.contentHash) || '—' }}</dd></div>
              </dl>
            </article>
          </div>
        </section>

        <section id="trace-archive" class="trace-stage archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><FolderOpened /></el-icon>电子档案与实体案卷</div>
            <span v-if="archive" class="archive-status" :class="integrityClass">{{ integrityLabel(archive.integrityStatus) }}</span>
          </div>
          <div class="archive-panel__body">
            <el-alert
              v-if="!trace.archived || !archive"
              title="该凭证尚未归档"
              description="附件仍可用于查阅与取证；归档形成案卷后，这里会继续显示档案号、保管年限和完整实物位置。"
              type="warning"
              show-icon
              :closable="false"
            />
            <div v-else class="archive-layout">
              <div class="archive-volume-wrap">
                <ArchiveVolume
                  :title="`${archiveTypeLabel(archive.archiveType)} · ${trace.voucherNo || '凭证档案'}`"
                  :archive-no="archive.archiveNo"
                  :archive-type="archiveTypeLabel(archive.archiveType)"
                  :archive-year="archiveYear"
                  :status="archive.archiveStatus"
                  @click="archivePanelVisible = true"
                />
                <span>点击案卷查看档案详细信息，可一键打开档案库该卷</span>
              </div>
              <dl class="archive-detail-list archive-facts">
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">档案号</dt><dd class="archive-detail-list__value">{{ archive.archiveNo || '—' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">档案类型</dt><dd class="archive-detail-list__value">{{ archiveTypeLabel(archive.archiveType) }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">归档状态</dt><dd class="archive-detail-list__value">{{ archiveStatusLabel(archive.archiveStatus) }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">载体类型</dt><dd class="archive-detail-list__value">{{ carrierLabel(archive.carrierType) }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">归档时间</dt><dd class="archive-detail-list__value">{{ formatDateTime(archive.archivedAt) || '—' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">保管年限</dt><dd class="archive-detail-list__value">{{ archive.retentionYears ?? '—' }} 年</dd></div>
              </dl>
              <div v-if="hasPhysical" class="physical-box-wrap">
                <button type="button" class="physical-box" @click="scrollToStage('shelf')">
                  <span class="physical-box__lid"></span>
                  <span class="physical-box__label"><small>实体档案盒</small><b>{{ archive.boxNo || archive.archiveNo || '盒号待登记' }}</b><em>{{ archiveLocationText(archiveLocation) }}</em></span>
                  <span class="physical-box__handle"></span>
                </button>
                <el-button type="primary" plain :disabled="!archive.shelfCode" @click="scrollToStage('shelf')">
                  <el-icon><Aim /></el-icon>查看完整位置
                </el-button>
              </div>
              <div v-else class="electronic-archive">
                <el-icon :size="34"><Document /></el-icon>
                <h3>{{ archive.carrierType === 'ELECTRONIC' ? '纯电子档案' : '纸质原件位置待登记' }}</h3>
                <p>{{ archive.carrierType === 'ELECTRONIC' ? '无需实体货架，直接通过上方电子附件查阅。' : (archive.paperLocation ? `原件存放：${archive.paperLocation}` : '请联系档案管理员补录库房、货架、排、列、层和盒号后再行取件。') }}</p>
              </div>
            </div>
          </div>
        </section>

        <section v-if="archive" id="trace-shelf" class="trace-stage archive-panel">
          <div class="archive-panel__head">
            <div class="archive-panel__title"><el-icon><Box /></el-icon>实物位置</div>
            <span v-if="archive.shelfCode" class="shelf-code">{{ archive.shelfCode }}</span>
            <span v-else class="archive-status archive-status--neutral">{{ archive.carrierType === 'ELECTRONIC' ? '电子件无实体货位' : '实物位置待登记' }}</span>
          </div>
          <div class="archive-panel__body shelf-layout">
            <div v-if="archive.shelfCode" class="rack-visual" aria-label="档案实物位置示意">
              <div class="rack-visual__top"><span>{{ archive.areaName || '档案库房' }}</span><b>{{ archive.shelfCode }}</b></div>
              <div class="rack-visual__frame">
                <span class="rack-visual__post is-left"></span>
                <span class="rack-visual__post is-right"></span>
                <div v-for="layer in 3" :key="layer" class="rack-visual__layer" :class="{ 'is-hit': highlightedLayer === layer }">
                  <i v-for="slot in 5" :key="slot" :class="{ 'is-hit': highlightedLayer === layer && slot === highlightedSlot }"></i>
                </div>
              </div>
              <p>目标：第 {{ archive.rowNo ?? '—' }} 排 · 第 {{ archive.colNo ?? '—' }} 列 · 第 {{ archive.layerNo ?? '—' }} 层 · {{ archive.boxNo || '盒号待登记' }}</p>
            </div>
            <div v-else class="shelf-empty">
              <el-icon :size="42"><Box /></el-icon>
              <h3>{{ archive.carrierType === 'ELECTRONIC' ? '电子档案无需调阅原件' : '实物位置尚未登记' }}</h3>
              <p>{{ archive.carrierType === 'ELECTRONIC' ? '电子附件可直接预览和生成取证包。' : '请联系档案管理员补录库房、货架、排、列、层和盒号后再行取件。' }}</p>
            </div>
            <div v-if="archive.shelfCode" class="shelf-result">
              <div class="shelf-result__title"><el-icon><Aim /></el-icon><h3>取件定位信息</h3></div>
              <dl class="archive-detail-list">
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">库房 / 区域</dt><dd class="archive-detail-list__value">{{ archive.areaName || '未分区' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">货架号</dt><dd class="archive-detail-list__value">{{ archive.shelfCode }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">第几排</dt><dd class="archive-detail-list__value">{{ archive.rowNo ?? '—' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">第几列</dt><dd class="archive-detail-list__value">{{ archive.colNo ?? '—' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">第几层</dt><dd class="archive-detail-list__value">{{ archive.layerNo ?? '—' }}</dd></div>
                <div class="archive-detail-list__row"><dt class="archive-detail-list__key">档案盒号</dt><dd class="archive-detail-list__value">{{ archive.boxNo || '待登记' }}</dd></div>
                <div v-if="shelfResult" class="archive-detail-list__row"><dt class="archive-detail-list__key">库位容量</dt><dd class="archive-detail-list__value">{{ shelfResult.capacity ?? '—' }}（已用 {{ shelfResult.usedCount ?? 0 }}）</dd></div>
              </dl>
              <el-alert v-if="shelfError" :title="shelfError" type="warning" show-icon :closable="false" />
            </div>
          </div>
        </section>
      </div>
    </Transition>

    <WorkPanel v-model="evidenceVisible" title="取证包工作台" size="520px">
      <form v-if="panelView === 'form'" id="evidence-form" class="evidence-form" @submit.prevent="generate">
        <div class="evidence-form__voucher">
          <el-icon><Tickets /></el-icon>
          <div><small>当前凭证</small><b>{{ trace?.voucherNo || '—' }}</b></div>
          <span>{{ selectedCount }} 件已选</span>
        </div>
        <el-form-item label="取证包名称">
          <el-input v-model="packageName" placeholder="请输入取证包名称" maxlength="120" />
        </el-form-item>
        <el-form-item label="凭证号">
          <el-input :model-value="trace?.voucherNo || ''" disabled />
        </el-form-item>
        <div class="evidence-selected">
          <h3>本次勾选的附件</h3>
          <p v-for="file in selectedFiles" :key="attachmentKey(file)"><el-icon><Document /></el-icon>{{ file.fileName || '未命名附件' }}</p>
        </div>
        <el-alert title="取证包按凭证完整生成" description="勾选用于确认本次查阅范围；系统会将当前凭证的完整证据链打入取证包。" type="info" show-icon :closable="false" />
      </form>

      <div v-else class="evidence-result">
        <div class="evidence-result__success"><el-icon><CircleCheck /></el-icon></div>
        <h2>取证包已生成</h2>
        <p>证据链已打包，可下载 ZIP 后送打印机，全程零扫描。</p>
        <dl class="archive-detail-list">
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">取证包编号</dt><dd class="archive-detail-list__value">{{ pkg?.packageNo || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">名称</dt><dd class="archive-detail-list__value">{{ pkg?.packageName || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">凭证数</dt><dd class="archive-detail-list__value">{{ pkg?.itemCount ?? '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">入包文件数</dt><dd class="archive-detail-list__value">{{ pkg?.fileCount ?? '—' }}</dd></div>
          <div v-if="pkg?.remark" class="archive-detail-list__row"><dt class="archive-detail-list__key">打包说明</dt><dd class="archive-detail-list__value">{{ pkg.remark }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">生成状态</dt><dd class="archive-detail-list__value">{{ pkg?.buildStatus || '—' }}</dd></div>
        </dl>
        <el-alert v-if="downloadState === 'success'" title="取证包已下载" type="success" show-icon :closable="false" />
        <el-alert v-if="downloadState === 'error'" title="下载未完成，请稍后重试" type="error" show-icon :closable="false" />
        <div class="evidence-download-trail">
          <el-button size="small" link type="primary" @click="openDownloads">查看下载记录</el-button>
          <span>受控导出物，每次下载均留痕可追溯</span>
        </div>
      </div>
      <template #footer>
        <el-button @click="evidenceVisible = false">{{ panelView === 'form' ? '取消' : '关闭' }}</el-button>
        <el-button v-if="panelView === 'form'" type="primary" native-type="submit" form="evidence-form" :loading="generating">生成取证包</el-button>
        <el-button v-else type="primary" :loading="printing" @click="printPackage"><el-icon><Download /></el-icon>下载打印包</el-button>
      </template>
    </WorkPanel>

    <el-dialog v-model="downloadsVisible" title="取证包下载留痕" width="660px" align-center>
      <p class="evidence-download-hint">每次下载取证包都会记录下载人、时间、用途与来源 IP，用于受控导出追溯。</p>
      <el-table :data="downloadRows" size="small" empty-text="暂无下载记录">
        <el-table-column prop="downloadTime" label="下载时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.downloadTime) }}</template>
        </el-table-column>
        <el-table-column prop="operatorName" label="下载人" width="110">
          <template #default="{ row }">{{ row.operatorName || row.operator || '—' }}</template>
        </el-table-column>
        <el-table-column prop="purpose" label="调阅用途" min-width="150" show-overflow-tooltip />
        <el-table-column prop="clientIp" label="来源 IP" width="125" />
        <el-table-column prop="fileCount" label="电子件数" width="90" align="center" />
      </el-table>
    </el-dialog>

    <WorkPanel v-model="archivePanelVisible" title="档案详细信息" size="500px">
      <template v-if="archive">
        <div class="archive-panel-summary">
          <ArchiveVolume
            :title="archiveTypeLabel(archive.archiveType)"
            :archive-no="archive.archiveNo"
            :archive-type="archiveTypeLabel(archive.archiveType)"
            :archive-year="archiveYear"
            :status="archive.archiveStatus"
            :carrier-type="archive.carrierType"
            :interactive="false"
          />
          <div><h2>{{ archive.archiveNo || '待生成档案号' }}</h2><span class="archive-status" :class="integrityClass">{{ integrityLabel(archive.integrityStatus) }}</span></div>
        </div>
        <dl class="archive-detail-list">
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">档案号</dt><dd class="archive-detail-list__value">{{ archive.archiveNo || '待生成档案号' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">档案类型</dt><dd class="archive-detail-list__value">{{ archiveTypeLabel(archive.archiveType) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">归档状态</dt><dd class="archive-detail-list__value">{{ archiveStatusLabel(archive.archiveStatus) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">载体类型</dt><dd class="archive-detail-list__value">{{ carrierLabel(archive.carrierType) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">归档期间</dt><dd class="archive-detail-list__value">{{ archive.archivePeriod || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">归档时间</dt><dd class="archive-detail-list__value">{{ formatDateTime(archive.archivedAt) || '—' }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">完整性状态</dt><dd class="archive-detail-list__value">{{ integrityLabel(archive.integrityStatus) }}</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">保管年限</dt><dd class="archive-detail-list__value">{{ archive.retentionYears ?? '—' }} 年</dd></div>
          <div class="archive-detail-list__row"><dt class="archive-detail-list__key">实物位置</dt><dd class="archive-detail-list__value">{{ archiveLocationText(archiveLocation) }}</dd></div>
        </dl>
      </template>
      <template #footer>
        <el-button @click="archivePanelVisible = false">关闭</el-button>
        <el-button v-if="archive?.archiveId" type="primary" @click="openArchiveInLibrary">在档案库打开该卷</el-button>
      </template>
    </WorkPanel>

    <FileViewer ref="fileViewer" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Aim, ArrowRight, Box, CircleCheck, Connection, Document, Download, Files,
  FolderOpened, Lock, Paperclip, Search, Tickets, View,
} from '@element-plus/icons-vue'
import { voucherApi, einvoiceApi, evidenceApi, shelfApi } from '@/api/archive'
import { store } from '@/api/http'
import { hasPerm } from '@/utils/perm'
import { formatDate, formatDateTime, formatMoney } from '@/utils/format'
import { archiveLocationText, resolveArchiveLocation } from '@/utils/archiveLocation'
import ArchiveVolume from '@/components/archive/ArchiveVolume.vue'
import WorkPanel from '@/components/common/WorkPanel.vue'
import FileViewer from '@/components/FileViewer.vue'

const keyword = ref('')
const searchMode = ref('single')
const batchInput = ref('')
const batchLoading = ref(false)
const batchResults = ref([])
const batchSummary = ref('')
const loading = ref(false)
const queryError = ref('')
const trace = ref(null)
const digitalInvoices = ref([])
const selectedKeys = ref([])
const activeStage = ref('voucher')
const previewingKey = ref('')
const fileViewer = ref(null)

const readOnly = computed(() => !hasPerm('compliance:archive:create')
  && !hasPerm('compliance:archive:archive')
  && !hasPerm('compliance:archivedestroy:create'))

const attachments = computed(() => trace.value?.attachments || [])
const standardVouchers = computed(() => trace.value?.standardVouchers || [])
const archive = computed(() => trace.value?.archive || null)
const archiveLocation = computed(() => resolveArchiveLocation(archive.value))
const archivedAttachmentCount = computed(() => attachments.value.filter((row) => row.fromArchive).length)
const hasPhysical = computed(() => Boolean(archive.value?.shelfCode))
const highlightedLayer = computed(() => {
  const layer = Number(archive.value?.layerNo)
  return Number.isInteger(layer) && layer > 0 ? (layer - 1) % 3 + 1 : null
})
const highlightedSlot = computed(() => {
  const column = Number(archive.value?.colNo)
  return Number.isInteger(column) && column > 0 ? (column - 1) % 5 + 1 : 3
})
const archiveYear = computed(() => String(archive.value?.archivePeriod || archive.value?.archivedAt || '').slice(0, 4))
const selectedCount = computed(() => selectedKeys.value.length)
const selectedFiles = computed(() => selectedKeys.value
  .map((key) => attachments.value.find((row) => attachmentKey(row) === key))
  .filter(Boolean))
const allSelected = computed(() => attachments.value.length > 0 && attachments.value.every((row) => isSelected(row)))
const someSelected = computed(() => selectedCount.value > 0 && !allSelected.value)
const batchHasResult = computed(() => searchMode.value === 'batch' && (batchLoading.value || batchResults.value.length > 0 || Boolean(batchSummary.value)))

const traceStages = [
  { id: 'voucher', label: '会计凭证', desc: '凭证摘要' },
  { id: 'attachments', label: '原始凭证', desc: '电子附件' },
  { id: 'archive', label: '电子档案', desc: '案卷信息' },
  { id: 'shelf', label: '实物位置', desc: '库房到盒号' },
]
const currentStageIndex = computed(() => {
  if (!archive.value?.shelfCode) return 2
  return traceStages.findIndex((stage) => stage.id === activeStage.value)
})

const evidenceVisible = ref(false)
const archivePanelVisible = ref(false)
const router = useRouter()
const panelView = ref('form')
const generating = ref(false)
const printing = ref(false)
const downloadState = ref('idle')
const packageName = ref('')
const pkg = ref(null)
const shelfLoading = ref(false)
const shelfResult = ref(null)
const shelfError = ref('')

/** 从穿透结果进档案库：带 archiveId 深链，档案库会定位并选中该卷（A4.13 要的「进入对应档案」） */
function openArchiveInLibrary() {
  if (!archive.value?.archiveId) return
  archivePanelVisible.value = false
  router.push({ path: '/archive/library', query: { archiveId: archive.value.archiveId } })
}

const integrityClass = computed(() => ({
  'archive-status--success': archive.value?.integrityStatus === 'VERIFIED',
  'archive-status--danger': archive.value?.integrityStatus === 'MISMATCH',
  'archive-status--warning': archive.value?.integrityStatus === 'UNVERIFIABLE',
  'archive-status--neutral': !archive.value?.integrityStatus || archive.value?.integrityStatus === 'UNKNOWN',
}))

function attachmentKey(row) {
  if (row?.fileId != null) return `file:${row.fileId}`
  return `fallback:${row?.previewUrl || row?.fileName || ''}`
}

function isSelected(row) {
  return selectedKeys.value.includes(attachmentKey(row))
}

function toggleAttachment(row, checked) {
  const key = attachmentKey(row)
  selectedKeys.value = checked
    ? Array.from(new Set([...selectedKeys.value, key]))
    : selectedKeys.value.filter((item) => item !== key)
}

function toggleAll(checked) {
  selectedKeys.value = checked ? Array.from(new Set(attachments.value.map(attachmentKey))) : []
}

function shortHash(value) {
  const text = String(value || '')
  return text.length > 16 ? `${text.slice(0, 16)}…` : text
}

async function query() {
  const value = String(keyword.value || '').trim()
  if (!value) { ElMessage.warning('请输入凭证号'); return }
  loading.value = true
  queryError.value = ''
  try {
    const [traceResult, invoiceResult] = await Promise.all([
      voucherApi.traceByNo(value),
      einvoiceApi.byVoucher(value),
    ])
    trace.value = traceResult
    digitalInvoices.value = invoiceResult || []
    selectedKeys.value = []
    activeStage.value = 'voucher'
    shelfResult.value = null
    shelfError.value = ''
    pkg.value = null
    if (!trace.value) {
      ElMessage.warning('未查到该凭证')
    } else if (trace.value.archive?.shelfCode) {
      await loadShelfDetail()
    }
  } catch (error) {
    trace.value = null
    digitalInvoices.value = []
    queryError.value = error?.message || '查询失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function reset() {
  keyword.value = ''
  trace.value = null
  digitalInvoices.value = []
  queryError.value = ''
  selectedKeys.value = []
  activeStage.value = 'voucher'
  shelfResult.value = null
  shelfError.value = ''
  pkg.value = null
  evidenceVisible.value = false
  archivePanelVisible.value = false
}

function parseBatchTokens(text) {
  const seen = new Set()
  String(text || '')
    .split(/[\s,，;；、]+/)
    .map((token) => token.trim())
    .filter(Boolean)
    .forEach((token) => seen.add(token))
  return Array.from(seen)
}

function resetBatch() {
  batchInput.value = ''
  batchResults.value = []
  batchSummary.value = ''
  queryError.value = ''
}

async function batchQuery() {
  const tokens = parseBatchTokens(batchInput.value)
  if (!tokens.length) { ElMessage.warning('请至少输入一个凭证号'); return }
  if (tokens.length > 50) { ElMessage.warning(`单次最多 50 个，当前 ${tokens.length} 个`); return }
  batchLoading.value = true
  queryError.value = ''
  batchResults.value = []
  batchSummary.value = ''
  try {
    const resolved = await Promise.all(tokens.map(async (token) => {
      if (/^\d+$/.test(token)) return { id: Number(token) }
      try {
        const result = await voucherApi.traceByNo(token)
        return result?.voucherId != null ? { id: result.voucherId } : { missing: token }
      } catch (error) {
        return { missing: token }
      }
    }))
    const ids = Array.from(new Set(resolved.filter((row) => row.id != null).map((row) => row.id)))
    const missing = resolved.filter((row) => row.missing).map((row) => row.missing)
    if (!ids.length) {
      batchSummary.value = `提交 ${tokens.length} 个，均未找到`
      ElMessage.warning('未找到任何凭证')
      return
    }
    const rows = await voucherApi.traceBatch(ids)
    batchResults.value = Array.isArray(rows) ? rows : []
    const found = batchResults.value.length
    const parts = [`提交 ${tokens.length} 个`, `找到 ${found} 个`]
    if (missing.length) parts.push(`凭证号未找到 ${missing.length} 个`)
    if (found < ids.length) parts.push(`ID 无效 ${ids.length - found} 个`)
    batchSummary.value = parts.join('，')
    if (!found) ElMessage.warning('未找到任何凭证')
  } catch (error) {
    queryError.value = error?.message || '批量查询失败，请稍后重试'
  } finally {
    batchLoading.value = false
  }
}

async function openBatchRow(row) {
  keyword.value = row?.voucherNo || ''
  trace.value = row
  digitalInvoices.value = []
  selectedKeys.value = []
  activeStage.value = 'voucher'
  shelfResult.value = null
  shelfError.value = ''
  pkg.value = null
  if (row?.archive?.shelfCode) await loadShelfDetail()
  try {
    digitalInvoices.value = (await einvoiceApi.byVoucher(row?.voucherNo)) || []
  } catch (error) {
    digitalInvoices.value = []
  }
  window.setTimeout(() => {
    document.getElementById('trace-voucher')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  }, 80)
}

function scrollToStage(id) {
  activeStage.value = id
  const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  document.getElementById(`trace-${id}`)?.scrollIntoView({ behavior: reduced ? 'auto' : 'smooth', block: 'start' })
}

async function preview(row) {
  const url = String(row.previewUrl || '')
  if (!url) { ElMessage.warning('该附件没有可用的预览地址'); return }
  const key = attachmentKey(row)
  previewingKey.value = key
  try {
    const headers = { Accept: '*/*' }
    // 取流端点在登录态内（本地件 + 录入侧件统一由档案系统回吐），需带 Bearer 令牌
    if (store.token) headers.Authorization = `Bearer ${store.token}`
    const response = await fetch(url, { credentials: 'include', headers })
    if (!response.ok) throw new Error(`HTTP ${response.status}`)
    const blob = await response.blob()
    if (!blob.size) throw new Error('文件内容为空')
    const mime = (response.headers.get('content-type') || '').split(';')[0].trim() || blob.type || ''
    const baseName = row.fileName || '未命名附件'
    const extension = String(row.fileType || '').toLowerCase()
    const name = !baseName.includes('.') && extension ? `${baseName}.${extension}` : baseName
    const file = new File([blob], name, { type: mime || undefined })
    await fileViewer.value?.open([file], `${baseName} · 原始凭证`, {
      name,
      fileId: row.fileId,
      fileType: row.fileType,
      fileSize: row.fileSize,
      contentHash: row.contentHash,
      source: row.fromArchive ? '归档定稿件' : '源单据附件',
      access: { recorded: false, source: '凭证附件', note: '本次为凭证附件只读预览，不写入业务数据。' },
    })
  } catch (error) {
    ElMessage.error(`附件预览失败：${error?.message || '取流失败'}`)
  } finally {
    previewingKey.value = ''
  }
}

function openEvidencePanel() {
  if (!selectedCount.value) { ElMessage.warning('请先勾选需要查阅的附件'); return }
  if (!trace.value?.voucherId) { ElMessage.warning('当前凭证信息不完整，无法生成取证包'); return }
  packageName.value = `凭证 ${trace.value.voucherNo || '未命名'} 取证包`
  panelView.value = 'form'
  downloadState.value = 'idle'
  evidenceVisible.value = true
}

async function generate() {
  const voucherId = trace.value?.voucherId
  if (!voucherId) { ElMessage.warning('当前凭证信息不完整，无法生成取证包'); return }
  if (!packageName.value.trim()) { ElMessage.warning('请填写取证包名称'); return }
  generating.value = true
  try {
    // 带上原始查询串：后端按同一入口重放穿透，才能取到卷内件附件
    // （归档卷的 voucherId 是合成负值，只按它重放会丢件，表现为「勾选 5 件、入包 2 件」）
    pkg.value = await evidenceApi.generate([voucherId], packageName.value.trim(), keyword.value.trim())
    panelView.value = 'result'
    ElMessage.success('取证包已生成')
  } catch (error) {
    ElMessage.error(error?.message || '取证包生成失败')
  } finally {
    generating.value = false
  }
}

const downloadsVisible = ref(false)
const downloadRows = ref([])
async function openDownloads() {
  downloadsVisible.value = true
  downloadRows.value = []
  try {
    const rows = await evidenceApi.downloads(pkg.value?.packageNo)
    downloadRows.value = Array.isArray(rows) ? rows : []
  } catch (e) {
    ElMessage.error(e.message)
  }
}

async function printPackage() {
  const packageNo = pkg.value?.packageNo
  if (!packageNo) return
  // 取证包是受控导出物：下载前必须登记调阅用途，会写入包内受控水印说明与下载留痕
  let purpose
  try {
    const { value } = await ElMessageBox.prompt('取证包将写入受控水印与下载留痕，请填写本次调阅用途', '导出取证包', {
      confirmButtonText: '确认下载',
      cancelButtonText: '取消',
      inputPlaceholder: '如：2026 年度外部审计 / 税务稽查 / 内控检查',
      inputValue: '外部审计调阅',
      inputValidator: (v) => (!!v && v.trim().length >= 2) || '请填写用途（至少 2 个字）',
    })
    purpose = value.trim()
  } catch (e) {
    return   // 用户取消
  }
  printing.value = true
  downloadState.value = 'idle'
  try {
    const blob = await evidenceApi.print(packageNo, purpose)
    if (!blob?.size) throw new Error('取证包内容为空')
    const url = URL.createObjectURL(blob)
    const anchor = document.createElement('a')
    anchor.href = url
    anchor.download = `${packageNo}.zip`
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    downloadState.value = 'success'
    ElMessage.success('取证包已下载')
  } catch (error) {
    downloadState.value = 'error'
    ElMessage.error(error?.message || '打印包下载失败')
  } finally {
    printing.value = false
  }
}

async function loadShelfDetail() {
  const code = archive.value?.shelfCode
  if (!code) return
  shelfLoading.value = true
  shelfError.value = ''
  try {
    shelfResult.value = await shelfApi.byCode(code)
    if (!shelfResult.value) shelfError.value = '档案位置已返回，库位容量信息暂未读取到'
  } catch (error) {
    shelfResult.value = null
    shelfError.value = error?.message || '库位容量信息读取失败'
  } finally {
    shelfLoading.value = false
  }
}

function archiveTypeLabel(value) {
  return ({
    BILL: '单据档案', VOUCHER: '凭证档案', EXPENSE: '报销凭证', PAYMENT: '付款凭证',
    CONTRACT: '合同', INVOICE: '发票', REPORT: '报表', LEDGER: '会计账簿', OTHER: '其他',
  })[value] || value || '—'
}

function archiveStatusLabel(value) {
  return ({ ARCHIVED: '已归档', ARCHIVING: '归档中', DISPOSED: '已销毁', PENDING: '待归档' })[value] || value || '—'
}

function carrierLabel(value) {
  return ({ PAPER: '纸质（实体件）', ELECTRONIC: '电子' })[value] || value || '—'
}

function integrityLabel(value) {
  if (value === 'NOT_APPLICABLE') return '不适用（已销毁）'
  if (value === 'UNVERIFIABLE') return '无法校验（未固化哈希）'
  if (value === 'VERIFIED') return '完整性已校验'
  if (value === 'MISMATCH') return '完整性不一致'
  return '未校验'
}

function formatSize(value) {
  const size = Number(value)
  if (!Number.isFinite(size) || size <= 0) return '—'
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

onMounted(() => {
  const url = new URL(window.location.href)
  let voucherNo = url.searchParams.get('voucherNo')
  if (!voucherNo) {
    const hash = url.hash || ''
    const index = hash.indexOf('?')
    if (index >= 0) voucherNo = new URLSearchParams(hash.substring(index + 1)).get('voucherNo')
  }
  if (voucherNo) {
    keyword.value = voucherNo
    query()
  }
})
</script>

<style scoped>
.voucher-trace { padding-bottom: 24px; }
.trace-search__hint,
.attachment-toolbar,
.attachment-toolbar__tip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--archive-muted);
  font-size: 12px;
}
.trace-search__row { display: flex; flex-wrap: wrap; gap: 8px; }
.trace-search__input { width: min(420px, 100%); }
.trace-search__error { margin-top: 12px; }
.trace-search__mode { margin-left: auto; }
.trace-search__batch { display: grid; gap: 10px; }
.trace-search__batch-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.trace-search__batch-actions .trace-search__hint { margin-right: auto; }
.trace-batch { margin-top: 14px; }
.trace-batch__table :deep(.el-table__row) { cursor: pointer; }
.trace-batch__hint { margin: 10px 0 0; color: var(--archive-muted); font-size: 11.5px; }
.trace-count {
  display: inline-grid;
  min-width: 24px;
  height: 24px;
  place-items: center;
  border-radius: 999px;
  background: rgba(15, 107, 102, .09);
  color: var(--archive-teal);
  font-size: 12px;
}

.trace-empty { padding: 42px 20px; text-align: center; }
.trace-empty__route {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: rgba(15, 107, 102, .45);
}
.trace-empty__route span {
  display: grid;
  min-width: 112px;
  min-height: 82px;
  place-items: center;
  gap: 7px;
  padding: 12px;
  border: 1px solid rgba(15, 107, 102, .12);
  border-radius: 12px;
  background: rgba(15, 107, 102, .04);
  color: var(--archive-teal);
}
.trace-empty__route .el-icon { font-size: 24px; }
.trace-empty__route b { font-size: 12px; }
.trace-empty h2 { margin: 24px 0 7px; color: var(--archive-ink); font-size: 18px; }
.trace-empty p { margin: 0; color: var(--archive-muted); font-size: 13px; }

.trace-workspace { display: grid; gap: 14px; margin-top: 14px; }
.trace-route {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  padding: 8px;
  border: 1px solid rgba(23, 52, 59, .08);
  border-radius: 14px;
  background: var(--app-card-bg, #fff);
  box-shadow: 0 8px 24px rgba(29, 55, 58, .05);
}
.trace-route__item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  padding: 10px 12px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  color: var(--archive-muted);
  text-align: left;
  cursor: pointer;
  transition: background .2s ease, color .2s ease, transform .2s ease;
}
.trace-route__item:hover:not(:disabled) { background: var(--app-hover, #edf5f1); color: var(--archive-teal); }
.trace-route__item:disabled { opacity: .45; cursor: not-allowed; }
.trace-route__item.is-current { background: rgba(15, 107, 102, .09); color: var(--archive-teal); border-color: rgba(15, 107, 102, .16); }
.trace-route__index {
  display: grid;
  flex: none;
  width: 30px;
  height: 30px;
  place-items: center;
  border-radius: 9px;
  background: rgba(115, 132, 136, .1);
  font-size: 11px;
  font-weight: 700;
}
.trace-route__item.is-current .trace-route__index { background: var(--archive-teal); color: #fff; }
.trace-route__item.is-done .trace-route__index { background: rgba(47, 125, 102, .12); color: var(--archive-success); }
.trace-route__item b,
.trace-route__item small { display: block; }
.trace-route__item b { color: var(--archive-ink); font-size: 13px; }
.trace-route__item small { margin-top: 2px; font-size: 10px; }
.trace-route__item > .el-icon { position: absolute; right: -9px; z-index: 1; padding: 2px; border-radius: 50%; background: var(--app-card-bg, #fff); font-size: 12px; }
.trace-stage { scroll-margin-top: 82px; }

.voucher-layout { display: grid; grid-template-columns: minmax(300px, 390px) minmax(0, 1fr); gap: 26px; align-items: center; }
.voucher-paper {
  position: relative;
  min-height: 330px;
  padding: 28px 28px 20px 38px;
  border: 1px solid #d8cbb4;
  border-radius: 4px 10px 10px 4px;
  background: linear-gradient(135deg, #fffef9, #f4efe4);
  color: #17343b;
  box-shadow: 5px 5px 0 #e4dac8, 0 18px 32px rgba(29, 55, 58, .13);
  transform: rotate(-.6deg);
}
.voucher-paper::before { position: absolute; top: 0; bottom: 0; left: 15px; width: 9px; background: rgba(15, 107, 102, .85); content: ''; }
.voucher-paper__pin { position: absolute; top: -8px; left: 50%; width: 34px; height: 14px; border-radius: 2px; background: rgba(181, 139, 67, .35); transform: rotate(2deg); }
.voucher-paper__head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.voucher-paper__head small { color: #85918c; font-size: 8px; letter-spacing: .15em; }
.voucher-paper__head h2 { margin: 4px 0 0; font-family: 'SimSun', serif; font-size: 24px; letter-spacing: .18em; }
.voucher-paper__seal { padding: 4px 7px; border: 1px solid rgba(47, 125, 102, .4); border-radius: 3px; color: #2f7d66; font-size: 10px; transform: rotate(-5deg); }
.voucher-paper__no { display: block; margin-top: 18px; color: #546661; font-size: 12px; letter-spacing: .08em; }
.voucher-paper__amount { display: flex; align-items: baseline; justify-content: space-between; gap: 12px; margin-top: 18px; padding: 14px 0; border-top: 1px solid #d8cbb4; border-bottom: 1px solid #d8cbb4; }
.voucher-paper__amount span { color: #738488; font-size: 11px; }
.voucher-paper__amount b { font-size: 24px; font-variant-numeric: tabular-nums; }
.voucher-paper__meta { display: grid; gap: 10px; margin: 16px 0 0; }
.voucher-paper__meta div { display: flex; justify-content: space-between; gap: 16px; font-size: 12px; }
.voucher-paper__meta dt { color: #7a8984; }
.voucher-paper__meta dd { margin: 0; font-weight: 600; text-align: right; }
.voucher-paper footer { margin-top: 22px; padding-top: 12px; border-top: 1px dashed #d8cbb4; color: #8a948f; font-size: 9px; letter-spacing: .06em; }
.voucher-summary__lead { display: flex; gap: 14px; padding-bottom: 18px; border-bottom: 1px solid rgba(23, 52, 59, .08); }
.voucher-summary__icon { display: grid; flex: none; width: 46px; height: 46px; place-items: center; border-radius: 13px; background: rgba(15, 107, 102, .09); color: var(--archive-teal); font-size: 23px; }
.voucher-summary h3 { margin: 0; color: var(--archive-ink); font-size: 17px; }
.voucher-summary p { margin: 7px 0 0; color: var(--archive-muted); font-size: 12px; line-height: 1.7; }
.voucher-summary .archive-detail-list { margin-top: 8px; }

.attachment-toolbar { margin-bottom: 14px; }
.attachment-toolbar__spacer { flex: 1; }
.attachment-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 14px; }
.attachment-paper {
  position: relative;
  overflow: hidden;
  border: 1px solid #d8cbb4;
  border-radius: 5px 12px 8px 5px;
  background: linear-gradient(135deg, #fffef9, #f4efe4);
  color: #17343b;
  box-shadow: 3px 4px 0 #e5dccb, 0 12px 24px rgba(29, 55, 58, .09);
  transition: transform .22s ease, box-shadow .22s ease, border-color .22s ease;
}
.attachment-paper:hover { transform: translateY(-5px) rotate(-.4deg); box-shadow: 5px 8px 0 #e5dccb, 0 18px 28px rgba(29, 55, 58, .14); }
.attachment-paper.is-selected { border-color: #0f6b66; box-shadow: 0 0 0 2px rgba(15, 107, 102, .18), 3px 4px 0 #d7e6df, 0 14px 26px rgba(29, 55, 58, .11); }
.attachment-paper.is-loading { opacity: .68; pointer-events: none; }
.attachment-paper__top { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 12px 13px 0; }
.attachment-paper__top :deep(.el-checkbox__label) { color: #60716c; font-size: 10px; }
.attachment-paper__type { padding: 3px 6px; border-radius: 4px; background: rgba(15, 107, 102, .08); color: #0f6b66; font-size: 9px; font-weight: 700; }
.attachment-paper__preview { position: relative; display: flex; flex-direction: column; align-items: flex-start; width: 100%; min-height: 174px; padding: 16px 18px 12px; border: 0; background: transparent; color: inherit; text-align: left; cursor: pointer; }
.attachment-paper__fold { position: absolute; top: 0; right: 0; width: 24px; height: 24px; background: linear-gradient(45deg, #e4dac8 50%, #f8f4eb 51%); clip-path: polygon(0 0, 100% 100%, 0 100%); }
.attachment-paper__icon { display: grid; width: 38px; height: 44px; place-items: center; border: 1px solid #d8cbb4; border-radius: 3px; background: #fffdf7; color: #0f6b66; font-size: 20px; box-shadow: 3px 3px 0 #e6ddce; }
.attachment-paper__preview strong { display: -webkit-box; overflow: hidden; margin-top: 14px; font-size: 12px; line-height: 1.5; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.attachment-paper__line { width: 82%; height: 5px; margin-top: 12px; border-radius: 999px; background: rgba(115, 132, 136, .15); }
.attachment-paper__line.is-short { width: 56%; margin-top: 6px; }
.attachment-paper__open { display: inline-flex; align-items: center; gap: 4px; margin-top: auto; padding-top: 14px; color: #0f6b66; font-size: 11px; font-weight: 650; }
.attachment-paper__meta { display: grid; gap: 6px; margin: 0; padding: 10px 14px 13px; border-top: 1px dashed #d8cbb4; font-size: 10px; }
.attachment-paper__meta div { display: flex; justify-content: space-between; gap: 10px; }
.attachment-paper__meta dt { color: #84918c; }
.attachment-paper__meta dd { overflow: hidden; margin: 0; font-weight: 550; text-overflow: ellipsis; white-space: nowrap; }
.attachment-paper__badge { position: absolute; right: 10px; bottom: 9px; padding: 2px 5px; border: 1px solid rgba(47, 125, 102, .25); border-radius: 3px; color: #2f7d66; background: rgba(255, 255, 255, .75); font-size: 8px; transform: rotate(-3deg); }

/* 电子凭证结构化要素（XML 机读归档） */
.einvoice-card { margin-bottom: 12px; border: 1px solid var(--archive-line, #d8e2dc); border-radius: 10px; background: var(--archive-surface, #fff); overflow: hidden; }
.einvoice-card__head { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; padding: 10px 14px; border-bottom: 1px solid var(--archive-line, #e6ece8); background: rgba(47, 125, 102, .05); }
.einvoice-card__head strong { max-width: 100%; font-size: 14px; letter-spacing: .3px; overflow-wrap: anywhere; }
.einvoice-card__head span { color: var(--archive-muted, #75857e); font-size: 11px; }
.einvoice-card__message { margin: 0; padding: 8px 14px; color: #a34a3d; background: #fff7f4; font-size: 11px; overflow-wrap: anywhere; }
.einvoice-card__grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 8px 18px; margin: 0; padding: 12px 14px; font-size: 11px; }
.einvoice-card__grid div { display: flex; justify-content: space-between; gap: 8px; }
.einvoice-card__grid dt { color: var(--archive-muted, #84918c); }
.einvoice-card__grid dd { margin: 0; font-weight: 550; text-align: right; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }

.archive-layout { display: grid; grid-template-columns: 210px minmax(260px, 1fr) minmax(210px, .8fr); gap: 24px; align-items: center; }
.archive-volume-wrap { display: grid; justify-items: center; gap: 8px; }
.archive-volume-wrap > span { color: var(--archive-muted); font-size: 10px; }
.archive-facts { margin: 0; }
.physical-box-wrap { display: grid; justify-items: center; gap: 18px; }
.physical-box {
  position: relative;
  width: 184px;
  height: 126px;
  padding: 0;
  border: 1px solid #9c815e;
  border-radius: 3px 3px 7px 7px;
  background: linear-gradient(135deg, #dbc6a3, #c8b28b);
  color: #17343b;
  box-shadow: 7px 8px 0 #a98f6b, 0 17px 26px rgba(29, 55, 58, .16);
  cursor: pointer;
  transform: rotate(1.5deg);
  transition: transform .22s ease, box-shadow .22s ease;
}
.physical-box:hover { transform: translateY(-6px) rotate(0); box-shadow: 7px 14px 0 #a98f6b, 0 23px 30px rgba(29, 55, 58, .2); }
.physical-box__lid { position: absolute; top: -8px; right: -4px; left: -4px; height: 18px; border: 1px solid #a98f6b; border-radius: 3px; background: #e2d0af; }
.physical-box__label { position: absolute; top: 28px; right: 20px; left: 20px; display: grid; gap: 5px; padding: 10px; border: 1px solid rgba(156, 129, 94, .4); border-radius: 2px; background: #f7f0df; text-align: left; }
.physical-box__label small { color: #7a6a50; font-size: 9px; }
.physical-box__label b { overflow: hidden; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.physical-box__label em { color: #0f6b66; font-size: 10px; font-style: normal; font-weight: 700; }
.physical-box__handle { position: absolute; top: 45px; left: -13px; width: 17px; height: 34px; border: 1px solid #8e7454; border-radius: 4px; background: #b99d75; }
.electronic-archive { display: grid; min-height: 190px; place-items: center; align-content: center; padding: 20px; border: 1px dashed rgba(15, 107, 102, .25); border-radius: 12px; background: rgba(15, 107, 102, .04); color: var(--archive-teal); text-align: center; }
.electronic-archive h3 { margin: 10px 0 5px; color: var(--archive-ink); font-size: 14px; }
.electronic-archive p { margin: 0; color: var(--archive-muted); font-size: 11px; line-height: 1.6; }

.shelf-code { padding: 6px 12px; border-radius: 7px; background: #17343b; color: #f1d28d; font-family: ui-monospace, monospace; font-size: 16px; font-weight: 700; letter-spacing: .08em; }
.shelf-layout { display: grid; grid-template-columns: minmax(260px, .9fr) minmax(280px, 1fr); gap: 24px; align-items: center; }
.rack-visual { padding: 16px; border: 1px solid rgba(23, 52, 59, .1); border-radius: 12px; background: linear-gradient(135deg, #e8eeeb, #dbe4df); }
.rack-visual__top { display: flex; justify-content: space-between; gap: 12px; margin-bottom: 12px; color: #526662; font-size: 11px; }
.rack-visual__top b { color: #17343b; font-family: ui-monospace, monospace; }
.rack-visual__frame { position: relative; display: grid; gap: 12px; min-height: 176px; padding: 12px 18px; border: 7px solid #426765; border-bottom-width: 10px; background: #243f42; box-shadow: inset 0 0 20px rgba(0, 0, 0, .28), 0 12px 20px rgba(29, 55, 58, .15); }
.rack-visual__post { position: absolute; top: 0; bottom: 0; width: 7px; background: #557a76; }
.rack-visual__post.is-left { left: 4px; }
.rack-visual__post.is-right { right: 4px; }
.rack-visual__layer { display: flex; align-items: flex-end; justify-content: space-around; gap: 7px; height: 40px; padding: 0 6px 5px; border-bottom: 5px solid #6c8b85; }
.rack-visual__layer i { width: 28px; height: 29px; border: 1px solid #9c815e; border-radius: 2px; background: linear-gradient(135deg, #dbc6a3, #b99d75); box-shadow: 2px 2px 0 #8e7454; transition: transform .2s ease, background .2s ease; }
.rack-visual__layer.is-hit i.is-hit { background: #f1d28d; transform: translateY(-8px); box-shadow: 0 0 0 2px #fff7d6, 0 9px 12px rgba(0, 0, 0, .25); }
.rack-visual p { margin: 10px 0 0; color: #738488; font-size: 10px; }
.shelf-result__title { display: flex; align-items: center; gap: 8px; color: var(--archive-teal); }
.shelf-result__title h3 { margin: 0; color: var(--archive-ink); font-size: 15px; }
.shelf-result .archive-detail-list { margin: 8px 0 14px; }
.shelf-result__hint { margin: 18px 0; color: var(--archive-muted); font-size: 12px; }
.shelf-result .el-alert { margin-bottom: 12px; }
.shelf-empty { display: grid; min-height: 220px; place-items: center; align-content: center; padding: 24px; border: 1px dashed rgba(23, 52, 59, .16); border-radius: 12px; color: var(--archive-muted); text-align: center; }
.shelf-empty h3 { margin: 12px 0 7px; color: var(--archive-ink); font-size: 15px; }
.shelf-empty p { max-width: 420px; margin: 0; font-size: 12px; line-height: 1.7; }

.evidence-form__voucher { display: flex; align-items: center; gap: 12px; margin-bottom: 20px; padding: 14px; border: 1px solid rgba(15, 107, 102, .14); border-radius: 12px; background: rgba(15, 107, 102, .05); color: var(--archive-teal); }
.evidence-form__voucher > .el-icon { font-size: 26px; }
.evidence-form__voucher div { flex: 1; }
.evidence-form__voucher small,
.evidence-form__voucher b { display: block; }
.evidence-form__voucher small { color: var(--archive-muted); font-size: 10px; }
.evidence-form__voucher b { margin-top: 3px; color: var(--archive-ink); font-size: 14px; }
.evidence-form__voucher > span { color: var(--archive-teal); font-size: 11px; }
.evidence-selected { margin: 18px 0; padding: 12px 14px; border: 1px solid rgba(23, 52, 59, .08); border-radius: 10px; background: var(--app-bg, #f5f7fa); }
.evidence-selected h3 { margin: 0 0 9px; color: var(--archive-ink); font-size: 12px; }
.evidence-selected p { display: flex; align-items: center; gap: 7px; overflow: hidden; margin: 7px 0; color: var(--archive-muted); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.evidence-result { text-align: center; }
.evidence-result__success { display: grid; width: 58px; height: 58px; margin: 4px auto 12px; place-items: center; border-radius: 50%; background: rgba(47, 125, 102, .12); color: var(--archive-success); font-size: 30px; animation: evidence-pop .35s ease both; }
.evidence-result h2 { margin: 0; color: var(--archive-ink); font-size: 20px; }
.evidence-result > p { margin: 8px 0 20px; color: var(--archive-muted); font-size: 12px; line-height: 1.6; }
.evidence-result .archive-detail-list { text-align: left; }
.evidence-result .el-alert { margin-top: 14px; text-align: left; }
.archive-panel-summary { display: flex; align-items: center; gap: 20px; margin-bottom: 16px; }
.archive-panel-summary .archive-volume { width: 132px; height: 168px; flex: none; }
.archive-panel-summary .archive-volume__content { padding: 18px 12px 14px 25px; }
.archive-panel-summary .archive-volume__content strong { margin-top: 8px; font-size: 13px; }
.archive-panel-summary .archive-volume__no { font-size: 10px; }
.archive-panel-summary h2 { margin: 0 0 10px; color: var(--archive-ink); font-size: 16px; overflow-wrap: anywhere; }

@keyframes evidence-pop { from { opacity: 0; transform: scale(.75); } to { opacity: 1; transform: scale(1); } }
.archive-fade-enter-active,
.archive-fade-leave-active { transition: opacity .25s ease, transform .25s ease; }
.archive-fade-enter-from,
.archive-fade-leave-to { opacity: 0; transform: translateY(10px); }

html.dark .trace-empty__route span,
html.dark .voucher-summary__icon,
html.dark .evidence-form__voucher { background: rgba(78, 169, 152, .08); }
html.dark .rack-visual { filter: brightness(.82); }

@media (max-width: 1100px) {
  .archive-layout { grid-template-columns: 210px minmax(0, 1fr); }
  .physical-box-wrap,
  .electronic-archive { grid-column: 1 / -1; }
}
@media (max-width: 767px) {
  .trace-search__input { width: 100%; }
  .trace-route { grid-template-columns: repeat(4, 150px); overflow-x: auto; }
  .trace-route__item > .el-icon { display: none; }
  .voucher-layout,
  .shelf-layout { grid-template-columns: 1fr; }
  .voucher-paper { width: min(100%, 390px); margin: 0 auto; }
  .archive-layout { grid-template-columns: 1fr; }
  .archive-volume-wrap,
  .physical-box-wrap,
  .electronic-archive { grid-column: auto; }
  .attachment-grid { grid-template-columns: 1fr; }
  .attachment-toolbar__tip { display: none; }
  .archive-panel__head { align-items: flex-start; }
  .archive-panel-summary { align-items: flex-start; flex-direction: column; }
}

.evidence-download-trail { display: flex; align-items: center; gap: 10px; margin-top: 10px; }
.evidence-download-trail span { color: var(--archive-muted, #738488); font-size: 11.5px; }
.evidence-download-hint { margin: 0 0 10px; color: #6b7c80; font-size: 12px; line-height: 1.6; }
</style>
