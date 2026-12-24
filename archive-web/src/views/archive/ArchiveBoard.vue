<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div :class="{ tabless: isSingle }">
    <el-card>
      <!-- 单页模式（菜单/工作区传入 tab）由宿主给标题，卡头不再重复一遍「档案管理」 -->
      <template v-if="!isSingle" #header>
        <div style="display:flex; gap:16px; align-items:center; flex-wrap:wrap">
          <b>{{ $t('archive.main.Archive') }}</b>
          <span style="color:#909399; font-size:12px">{{ $t('archive.main.Archiving') }}</span>
          <el-button type="info" size="small" style="margin-left:auto" @click="reload">{{ $t('common.refresh') }}</el-button>
        </div>
      </template>

    <el-tabs v-model="tab">
      <!-- 借阅利用 -->
      <el-tab-pane label="借阅利用" name="access">
        <div v-if="isAccess" class="access-workspace">
          <header class="access-workspace__head">
            <div>
              <span class="access-eyebrow">借阅利用</span>
              <h2>让每一次调阅都有凭据、有边界</h2>
              <p>从申请单到批准、授予与取阅，档案内容只在授权范围内开放。</p>
            </div>
            <el-button v-if="canRequestAccess" type="primary" icon="Plus" @click="openAccess">发起调阅申请</el-button>
          </header>

          <section class="access-metrics" aria-label="本页调阅概况">
            <article><span>检索结果</span><strong>{{ pagerAccess.total }}</strong><small>全部调阅申请</small></article>
            <article :class="{ 'is-pending': accessSummary.pending }"><span>本页待审批</span><strong>{{ accessSummary.pending }}</strong><small>等待批准或驳回</small></article>
            <article :class="{ 'is-approved': accessSummary.approved }"><span>本页已批准</span><strong>{{ accessSummary.approved }}</strong><small>进入授予与取阅环节</small></article>
            <article :class="{ 'is-accessed': accessSummary.accessed }"><span>本页已取阅</span><strong>{{ accessSummary.accessed }}</strong><small>已留下访问时间</small></article>
          </section>

          <section class="access-filterbar" aria-label="调阅状态筛选">
            <div class="access-status-tabs">
              <button v-for="option in accessStatusOptions" :key="option.value"
                      :class="{ 'is-active': accessStatusFilter === option.value }"
                      @click="setAccessStatus(option.value)">{{ option.label }}</button>
            </div>
            <div class="access-filterbar__search">
              <el-input v-model="accessKeywords" placeholder="申请单号 / 调阅事由 / IP / 方式" clearable
                        @keyup.enter="accessSearch" @clear="accessSearch">
                <template #prefix><el-icon><Search /></el-icon></template>
              </el-input>
              <el-button type="primary" plain @click="accessSearch">查询</el-button>
              <el-button icon="Refresh" :loading="loading" @click="loadAccess()">刷新</el-button>
            </div>
          </section>

          <div class="access-layout">
            <aside class="access-tray">
              <header class="access-tray__head">
                <div><span>调阅申请单</span><small>第 {{ pagerAccess.pageNum }} 页 · {{ pagerAccess.total }} 张</small></div>
                <span class="access-tray__clip" aria-hidden="true" />
              </header>
              <div v-loading="loading" class="access-tray__list">
                <button v-for="row in pagedAccess" :key="row.id"
                        class="access-slip" :class="[{ 'is-selected': selectedAccessId === row.id }, 'is-' + String(row.approvalStatus || '').toLowerCase()]"
                        @click="selectAccess(row)">
                  <span class="access-slip__top">
                    <strong>{{ row.accessNo || '申请编号待同步' }}</strong>
                    <el-tag :type="accessTag(row.approvalStatus)" size="small" effect="plain">{{ accessStatusLabel(row.approvalStatus) }}</el-tag>
                  </span>
                  <span class="access-slip__body">
                    <span class="access-slip__volume"><ArchiveVolume :title="accessArchiveTitle(row)" :archive-no="archiveLabel(row.archiveId, row)" :archive-year="accessArchiveYear(row)" :interactive="false" /></span>
                    <span class="access-slip__copy">
                      <strong>{{ accessArchiveTitle(row) }}</strong>
                      <small>{{ archiveLabel(row.archiveId, row) }}</small>
                      <span>{{ row.accessReason }}</span>
                    </span>
                  </span>
                  <span class="access-slip__foot">
                    <span>{{ personLabel(row.requesterName, row.requesterId) }}</span>
                    <span>{{ row.accessMedium === 'PHYSICAL' ? '实物调阅' : accessTypeLabel(row.accessType) }}</span>
                  </span>
                </button>
                <el-empty v-if="!loading && !pagedAccess.length" description="当前筛选下暂无调阅申请" :image-size="64" />
              </div>
              <TablePager :pager="pagerAccess" @change="loadAccess" />
            </aside>

            <main v-if="selectedAccess" class="access-stage" :class="'is-' + String(selectedAccess.approvalStatus || '').toLowerCase()">
              <header class="access-stage__head">
                <div><span>当前调阅申请</span><h3>{{ selectedAccess.accessNo || '申请编号待同步' }}</h3></div>
                <el-tag :type="accessTag(selectedAccess.approvalStatus)" effect="dark">{{ accessStatusLabel(selectedAccess.approvalStatus) }}</el-tag>
              </header>

              <section class="access-volume-card">
                <div class="access-volume-card__object"><ArchiveVolume :title="accessArchiveTitle(selectedAccess)" :archive-no="archiveLabel(selectedAccess.archiveId, selectedAccess)" :archive-year="accessArchiveYear(selectedAccess)" :interactive="false" /></div>
                <dl class="access-volume-card__summary">
                  <div><dt>调阅档案</dt><dd>{{ accessArchiveTitle(selectedAccess) }}</dd></div>
                  <div><dt>档案编号</dt><dd>{{ archiveLabel(selectedAccess.archiveId, selectedAccess) }}</dd></div>
                  <div><dt>调阅方式</dt><dd>{{ accessTypeLabel(selectedAccess.accessType) }} · {{ selectedAccess.accessMedium === 'PHYSICAL' ? '实物调阅' : '电子调阅' }}</dd></div>
                  <div><dt>申请人</dt><dd>{{ personLabel(selectedAccess.requesterName, selectedAccess.requesterId) }}</dd></div>
                </dl>
              </section>

              <section class="access-reason-card">
                <span>申请理由</span>
                <p>{{ selectedAccess.accessReason }}</p>
              </section>

              <section class="access-timeline" aria-label="调阅流转进度">
                <article class="is-done">
                  <span>01</span><div><strong>提交申请</strong><small>{{ formatDateTime(selectedAccess.createTime) || '申请已登记' }}</small></div>
                </article>
                <article :class="{ 'is-done': selectedAccess.approvalStatus !== 'PENDING', 'is-rejected': selectedAccess.approvalStatus === 'REJECTED' }">
                  <span>02</span><div><strong>{{ selectedAccess.approvalStatus === 'REJECTED' ? '申请驳回' : '审批确认' }}</strong><small>{{ selectedAccess.approvalStatus === 'PENDING' ? '等待审批人处理' : (selectedAccess.approvalStatus === 'REJECTED' && selectedAccess.approvalRemark ? `驳回原因：${selectedAccess.approvalRemark}` : formatDateTime(selectedAccess.approvedAt) || '审批已留痕') }}</small></div>
                </article>
                <article :class="{ 'is-done': !!selectedAccess.grantedAt }">
                  <span>03</span><div><strong>授予与取阅</strong><small>{{ selectedAccess.grantedAt ? `已授予 ${formatDateTime(selectedAccess.grantedAt)}` : '尚未授予访问' }}{{ selectedAccess.accessedAt ? ` · 已取阅 ${formatDateTime(selectedAccess.accessedAt)}` : '' }}</small></div>
                </article>
              </section>

              <section class="access-permission" :class="'is-' + String(selectedAccess.approvalStatus || '').toLowerCase()" role="status">
                <span class="access-permission__icon"><Lock /></span>
                <div>
                  <strong>{{ accessPermissionTitle(selectedAccess) }}</strong>
                  <p>{{ accessPermissionText(selectedAccess) }}</p>
                </div>
              </section>

              <footer class="access-actions">
                <span>申请内容只读；审批、授予与档案编辑权限相互独立。</span>
                <div>
                  <template v-if="canApproveAccess && selectedAccess.approvalStatus === 'PENDING'">
                    <el-button type="danger" plain :loading="busy('access-approve-' + selectedAccess.id)" @click="approveAccess(selectedAccess, false)">驳回申请</el-button>
                    <el-button type="success" :loading="busy('access-approve-' + selectedAccess.id)" @click="approveAccess(selectedAccess, true)">批准申请</el-button>
                  </template>
                  <el-button v-else-if="canApproveAccess && selectedAccess.approvalStatus === 'APPROVED' && !selectedAccess.grantedAt"
                            type="warning" plain :loading="busy('access-grant-' + selectedAccess.id)" @click="grantAccess(selectedAccess)">授予访问</el-button>
                  <el-button v-if="selectedAccessReadable" type="primary" :loading="busy('access-files-' + selectedAccess.id)" @click="viewAccessFiles(selectedAccess)">查看授权档案</el-button>
                  <el-button v-else-if="selectedAccess.approvalStatus === 'APPROVED' && selectedAccess.accessMedium === 'PHYSICAL'" disabled>实物调阅请到库位台办理</el-button>
                </div>
              </footer>
            </main>

            <main v-else class="access-stage access-stage--empty">
              <el-empty description="选择一张调阅申请单查看详情与授权边界" :image-size="92" />
            </main>
          </div>
        </div>
        <template v-else>
        <div style="display:flex; gap:8px; margin-bottom:10px; flex-wrap:wrap">
          <el-button v-if="canRequestAccess" type="success" @click="openAccess">发起调阅申请</el-button>
          <el-button type="info" plain @click="loadAccess()">刷新列表</el-button>
          <!-- 调阅记录原本只出 PENDING，已批准/已驳回的历史行界面永不可见（库里 3 行只见 1 行）。
               端点已加 status 入参，这里默认「全部状态」把记录摊开；审批动作仍只对 PENDING 行给入口。 -->
          <el-select v-model="accessStatusFilter" size="small" style="width:130px" @change="loadAccess">
            <el-option label="全部状态" value="ALL" />
            <el-option label="仅待审批" value="PENDING" />
            <el-option label="仅已批准" value="APPROVED" />
            <el-option label="仅已驳回" value="REJECTED" />
          </el-select>
          <!-- 申请人一律以姓名为准，工号列默认隐藏、可勾出（对齐外部系统"内码列默认隐藏"的列语义） -->
          <el-checkbox v-model="showUserNameCols" size="small" label="显示工号列" />
        </div>
        <SkeletonList v-if="loading" :rows="8" :cols="5" />
        <el-table class="cm-target-board" :data="pagedAccess" size="small" border stripe v-else empty-text="暂无数据" v-loading="loading">
          <!-- 历史申请没有业务编号时显示同步状态，不暴露内部主键 -->
          <el-table-column label="申请编号" width="160" show-overflow-tooltip>
            <template #default="{ row }">{{ row.accessNo || '申请编号待同步' }}</template>
          </el-table-column>
          <el-table-column label="档案号" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ archiveLabel(row.archiveId, row) }}</template>
          </el-table-column>
          <el-table-column label="调阅类型" width="100" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="accessTypeTag(row.accessType)">{{ accessTypeLabel(row.accessType) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="介质" width="90" align="center">
            <template #default="{ row }">{{ row.accessMedium === 'PHYSICAL' ? '实物' : '电子' }}</template>
          </el-table-column>
          <el-table-column prop="accessReason" label="申请理由" min-width="200" show-overflow-tooltip  sortable />
          <el-table-column label="申请人" width="110">
            <template #default="{ row }">{{ personLabel(row.requesterName, row.requesterId) }}</template>
          </el-table-column>
          <el-table-column v-if="showUserNameCols" label="工号" width="100">
            <template #default="{ row }">{{ row.requesterUserName || '—' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="110" align="center">
            <template #default="{ row }">
              <el-tag :type="accessTag(row.approvalStatus)" size="small">{{ accessStatusLabel(row.approvalStatus) }}</el-tag>
            </template>
          </el-table-column>
          <!-- 授权时间：批准写 approved_at、实际取阅写 accessed_at，取先发生的那个（后端无 grantTime 字段） -->
          <el-table-column label="授权时间" width="160" sortable>
            <template #default="{ row }">{{ formatDateTime(row.approvedAt || row.accessedAt) || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="230" fixed="right">
            <!-- 审批动作统一走下方「批准 / 驳回」（显式传 decision、按 PENDING 判定）。
                 InlineActions 上不能再挂一份 approve/reject：不传 decision 会让点通过=驳回。
                 该组件的 showApprove/showReject 默认为 true，故必须显式关掉，
                 否则图标仍在＝点了没有处理器的死按钮，且对无 compliance:archiveaccess:approve 的人构成假入口。 -->
            <template #default="{ row }">
              <InlineActions :visible="true" :show-approve="false" :show-reject="false" :show-trace="false" @view="viewAccess(row)" />
              <el-button v-if="canApproveAccess && row.approvalStatus === 'PENDING'" link size="small" type="primary" @click="approveAccess(row, true)">批准</el-button>
              <el-button v-if="canApproveAccess && row.approvalStatus === 'PENDING'" link size="small" type="danger" @click="approveAccess(row, false)">驳回</el-button>
              <!-- 批准过后才谈得上授予访问；已授予（granted_at 落值）则不再给入口 -->
              <el-button v-if="canApproveAccess && row.approvalStatus === BillStatus.APPROVED && !row.grantedAt" link size="small" type="warning" @click="grantAccess(row)">授予</el-button>
              <!-- 借阅取阅入口：只在已批准时出现，未批先看＝绕过审批。
                   走 archive-access 自己的端点（授权凭证是调阅申请），不要求 compliance:archive:list，
                   否则为了这个按钮给申请人补档案岗权限＝全库可读，借阅审批就白批了。 -->
              <el-button v-if="canReadAccessRow(row)" link size="small" type="primary"
                         :loading="busy('access-files-' + row.id)" @click="viewAccessFiles(row)">查看档案</el-button>
            </template>
          </el-table-column>
        </el-table>
        <TablePager :pager="pagerAccess" @change="loadAccess" />
        </template>
      </el-tab-pane>

      <!-- 鉴定销毁 -->
      <el-tab-pane label="鉴定销毁" name="destroy">
        <div v-if="isDestroy" class="destroy-workspace">
          <header class="destroy-workspace__head">
            <div>
              <span class="destroy-eyebrow">实体鉴定工作台</span>
              <h2>让每一次销毁都经得起复核</h2>
              <p>从保管期限、双人复核到监销回执，条件齐备后才能执行不可逆销毁。</p>
            </div>
            <div>
              <el-button v-if="canCreateDestroy" type="warning" plain icon="EditPen" @click="openAppraisal()">到期价值研判</el-button>
              <el-button v-if="canCreateDestroy" type="danger" icon="Delete" @click="openDestroy">发起销毁申请</el-button>
            </div>
          </header>

          <section class="destroy-metrics" aria-label="销毁申请概览">
            <article><span>检索结果</span><strong>{{ pagerDestroy.total }}</strong><small>当前筛选结果</small></article>
            <article class="is-pending"><span>本页待复核</span><strong>{{ destroySummary.pending }}</strong><small>等待签署或第二人复核</small></article>
            <article class="is-approved"><span>本页已双签</span><strong>{{ destroySummary.approved }}</strong><small>进入监销与回执环节</small></article>
            <article class="is-destroyed"><span>本页已执行</span><strong>{{ destroySummary.destroyed }}</strong><small>销毁时间与记录已保留</small></article>
          </section>

          <section class="destroy-filterbar" aria-label="销毁申请状态筛选">
            <div class="destroy-status-tabs">
              <button v-for="option in destroyStatusOptions" :key="option.value"
                      :class="{ 'is-active': destroyStatusFilter === option.value }"
                      @click="setDestroyStatus(option.value)">{{ option.label }}</button>
            </div>
            <div class="destroy-filterbar__search">
              <el-input v-model="destroyKeywords" placeholder="销毁单号 / 档案ID / 销毁事由" clearable
                        @keyup.enter="destroySearch" @clear="destroySearch">
                <template #prefix><el-icon><Search /></el-icon></template>
              </el-input>
              <el-button type="primary" plain @click="destroySearch">查询</el-button>
              <el-button icon="Refresh" :loading="loading" @click="loadDestroy()">刷新列表</el-button>
            </div>
          </section>

          <div class="destroy-layout">
            <aside class="destroy-tray" aria-label="销毁鉴定单">
              <header class="destroy-tray__head">
                <div><span>销毁鉴定单</span><small>第 {{ pagerDestroy.pageNum }} 页 · {{ pagerDestroy.total }} 张</small></div>
                <span class="destroy-tray__clip" aria-hidden="true" />
              </header>
              <div v-loading="loading" class="destroy-tray__list">
                <button v-for="row in pagedDestroy" :key="row.id" class="destroy-dossier"
                        :class="[{ 'is-selected': String(selectedDestroyId) === String(row.id) }, 'is-' + String(row.approvalStatus || '').toLowerCase(), { 'is-destroyed': row.destroyedAt }]"
                        @click="selectDestroy(row)">
                  <span class="destroy-dossier__top">
                    <strong>{{ row.destroyCode || '销毁编号待同步' }}</strong>
                    <el-tag :type="destroyTag(row)" size="small" effect="plain">{{ destroyStatusLabel(row) }}</el-tag>
                  </span>
                  <span class="destroy-dossier__body">
                    <span class="destroy-dossier__icon"><el-icon><DocumentChecked /></el-icon></span>
                    <span><strong>{{ destroyVolumeLabel(row) }}</strong><small>{{ row.destroyReason }}</small></span>
                  </span>
                  <span class="destroy-dossier__foot">
                    <span>{{ personLabel(row.applicantName, row.applicantId) }}</span>
                    <span>{{ formatDateTime(row.createTime) || '时间待同步' }}</span>
                  </span>
                </button>
                <el-empty v-if="!loading && !pagedDestroy.length" description="当前筛选下暂无销毁申请" :image-size="64" />
              </div>
              <TablePager :pager="pagerDestroy" @change="loadDestroy" />
            </aside>

            <main v-if="selectedDestroy" class="destroy-stage" :class="'is-' + String(selectedDestroy.approvalStatus || '').toLowerCase()">
              <header class="destroy-stage__head">
                <div><span>当前销毁申请</span><h3>{{ selectedDestroy.destroyCode || '销毁编号待同步' }}</h3></div>
                <el-tag :type="destroyTag(selectedDestroy)" effect="dark">{{ destroyStatusLabel(selectedDestroy) }}</el-tag>
              </header>

              <section class="destroy-volume-card">
                <div class="destroy-volume-stack" aria-label="待销毁案卷">
                  <ArchiveVolume v-for="archive in selectedDestroyArchiveRows.slice(0, 3)" :key="archive.id"
                    :title="archive.title || archive.archiveName" :archive-no="archiveRealNo(archive)"
                    :archive-year="archive.archiveYear" :status="archive.archiveStatus"
                    :carrier-type="archive.carrierType" :interactive="false" />
                  <span v-if="selectedDestroyArchiveRows.length > 3" class="destroy-volume-stack__more">+{{ selectedDestroyArchiveRows.length - 3 }}</span>
                </div>
                <dl class="destroy-volume-card__summary">
                  <div><dt>鉴定范围</dt><dd>{{ destroyArchiveIds(selectedDestroy).length }} 卷档案</dd></div>
                  <div><dt>申请人</dt><dd>{{ personLabel(selectedDestroy.applicantName, selectedDestroy.applicantId) }}</dd></div>
                  <div><dt>申请时间</dt><dd>{{ formatDateTime(selectedDestroy.createTime) || '时间待同步' }}</dd></div>
                  <div><dt>保管期限</dt><dd>{{ selectedDestroyExpiry.label }}</dd></div>
                </dl>
              </section>

              <section class="destroy-archive-list" aria-label="待销毁档案清单">
                <div class="destroy-section-title"><span>案卷清单</span><small>按申请登记范围核对，不在清单内的案卷不会执行</small></div>
                <article v-for="id in destroyArchiveIds(selectedDestroy)" :key="id">
                  <span class="destroy-archive-list__mark"><el-icon><Files /></el-icon></span>
                  <div><strong>{{ destroyArchiveTitle(id) }}</strong><small>{{ archiveLabel(id) }}</small></div>
                  <span class="destroy-archive-list__date">{{ destroyDateLabel(id) }}</span>
                  <el-button v-if="canCreateDestroy" link type="warning" size="small" @click="openAppraisal(findArchiveRow(id))">价值研判</el-button>
                </article>
              </section>

              <section class="destroy-reason-card"><span>销毁理由</span><p>{{ selectedDestroy.destroyReason }}</p></section>

              <section class="destroy-timeline" aria-label="销毁复核进度">
                <article :class="{ 'is-done': !!selectedDestroy.createTime }"><span>01</span><div><strong>申请登记</strong><small>{{ formatDateTime(selectedDestroy.createTime) || '申请已登记' }}</small></div></article>
                <article :class="{ 'is-done': !!selectedDestroy.approverId, 'is-rejected': selectedDestroy.approvalStatus === 'REJECTED' }"><span>02</span><div><strong>第一复核</strong><small>{{ selectedDestroy.approverId ? personLabel(selectedDestroy.approverName, selectedDestroy.approverId) : '等待第一人签署' }}</small></div></article>
                <article :class="{ 'is-done': !!selectedDestroy.secondApproverId, 'is-rejected': selectedDestroy.approvalStatus === 'REJECTED' }"><span>03</span><div><strong>第二复核</strong><small>{{ selectedDestroy.secondApproverId ? personLabel(selectedDestroy.secondApproverName, selectedDestroy.secondApproverId) : selectedDestroy.approvalStatus === 'REJECTED' ? '申请已驳回' : '须由不同人员签署' }}</small></div></article>
                <article :class="{ 'is-done': !!selectedDestroy.destroyedAt }"><span>04</span><div><strong>执行销毁</strong><small>{{ selectedDestroy.destroyedAt ? formatDateTime(selectedDestroy.destroyedAt) : '尚未执行' }}</small></div></article>
              </section>

              <section class="destroy-conditions" aria-label="销毁执行条件">
                <div class="destroy-section-title"><span>执行条件</span><small>前端提示用于核对，最终由服务端再次校验</small></div>
                <article v-for="condition in selectedDestroyConditions" :key="condition.label" :class="'is-' + condition.state">
                  <el-icon><CircleCheck v-if="condition.state === 'done'" /><WarningFilled v-else /></el-icon>
                  <div><strong>{{ condition.label }}</strong><small>{{ condition.value }}</small></div>
                </article>
              </section>

              <footer class="destroy-actions">
                <span>销毁不可逆；审批、监销、回执与执行时间全程留痕。</span>
                <div>
                  <el-button v-if="canApproveDestroy && isDestroyPending(selectedDestroy)" type="danger" plain
                    :loading="busy('destroy-approve-' + selectedDestroy.id)" @click="approveDestroy(selectedDestroy, false)">驳回申请</el-button>
                  <el-button v-if="canApproveDestroy && isDestroyPending(selectedDestroy)" type="success"
                    :loading="busy('destroy-approve-' + selectedDestroy.id)" @click="approveDestroy(selectedDestroy, true)">签署通过</el-button>
                  <el-button v-if="selectedDestroy.approvalStatus === 'APPROVED' && !selectedDestroy.destroyedAt" type="primary" plain @click="openSupervision(selectedDestroy)">监销与回执</el-button>
                  <el-button v-if="canExecuteDestroy && selectedDestroy.approvalStatus === 'APPROVED' && selectedDestroy.secondApproverId && !selectedDestroy.destroyedAt"
                    type="danger" :disabled="!!selectedDestroyAppraisalIssue" :loading="busy('destroy-execute-' + selectedDestroy.id)" @click="executeDestroy(selectedDestroy)">执行销毁</el-button>
                  <el-button v-if="selectedDestroy.destroyedAt" @click="openSupervision(selectedDestroy)">查看销毁记录</el-button>
                </div>
              </footer>
            </main>
            <main v-else class="destroy-stage destroy-stage--empty">
              <el-empty description="选择一张销毁鉴定单查看复核进度与执行条件" :image-size="90" />
            </main>
          </div>
        </div>

        <template v-else>
          <div style="display:flex; gap:8px; margin-bottom:10px">
            <el-button v-if="canCreateDestroy" type="success" @click="openDestroy">发起销毁申请</el-button>
            <el-button type="info" plain @click="loadDestroy">刷新列表</el-button>
          </div>
          <SkeletonList v-if="loading" :rows="8" :cols="5" />
          <el-table :data="pagedDestroy" size="small" border stripe v-else empty-text="暂无数据" v-loading="loading">
            <el-table-column label="申请编号" width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.destroyCode || '销毁编号待同步' }}</template>
            </el-table-column>
            <el-table-column label="销毁档案" min-width="280" show-overflow-tooltip>
              <template #default="{ row }">
                <div v-if="archiveNamesFromIds(row.archiveIds).length">
                  <el-tag v-for="(name, index) in archiveNamesFromIds(row.archiveIds)" :key="`${index}-${name}`" size="small" style="margin:2px">{{ name }}</el-tag>
                </div>
                <span v-else style="color:#c0c4cc">—</span>
              </template>
            </el-table-column>
            <el-table-column prop="destroyReason" label="销毁理由" min-width="200" show-overflow-tooltip sortable />
            <el-table-column label="申请人" width="110">
              <template #default="{ row }">{{ personLabel(row.applicantName, row.applicantId) }}</template>
            </el-table-column>
            <el-table-column v-if="showUserNameCols" label="工号" width="100">
              <template #default="{ row }">{{ row.applicantUserName || '—' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="120" align="center">
              <template #default="{ row }"><el-tag :type="destroyTag(row)" size="small">{{ destroyStatusLabel(row) }}</el-tag></template>
            </el-table-column>
            <el-table-column label="已销毁" width="90" align="center">
              <template #default="{ row }"><el-tag :type="row.destroyedAt ? 'danger' : 'info'" size="small">{{ row.destroyedAt ? '已执行' : '未执行' }}</el-tag></template>
            </el-table-column>
            <el-table-column label="操作" width="270" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canApproveDestroy && isDestroyPending(row)" link size="small" type="primary" @click="approveDestroy(row, true)">签署</el-button>
                <el-button v-if="canApproveDestroy && isDestroyPending(row)" link size="small" type="danger" @click="approveDestroy(row, false)">驳回</el-button>
                <el-button v-if="canExecuteDestroy && row.approvalStatus === 'APPROVED' && row.secondApproverId && !row.destroyedAt" link size="small" type="danger" @click="executeDestroy(row)">执行销毁</el-button>
                <el-button link size="small" type="primary" @click="openSupervision(row)">{{ row.destroyedAt ? '销毁记录' : '监销与回执' }}</el-button>
              </template>
            </el-table-column>
          </el-table>
          <TablePager :pager="pagerDestroy" @change="loadDestroy" />
        </template>
      </el-tab-pane>

      <!-- 归档整理（scope=filing）／档案库（scope=library） -->
      <el-tab-pane label="归档整理" name="archive">
        <div v-if="isFiling" class="filing-workspace" :data-phase="filingPhase">
          <header class="filing-workspace__head">
            <div>
              <span class="filing-eyebrow">实体归档工作台</span>
              <h2>把单据或自行登记的档案按顺序装进一卷</h2>
              <p>已对接系统可从待归档单据建卷；没有系统对接也可直接手动登记。建卷、入件、编页与归档前校验在同一张工作台完成。</p>
            </div>
            <div v-if="canEditVolume" class="filing-workspace__actions">
              <el-button icon="EditPen" @click="$router.push('/archive/manual')">手动录入</el-button>
              <el-button type="primary" icon="FolderAdd" @click="openArchive">从单据建卷</el-button>
            </div>
            <div v-else-if="canApproveArchive" class="filing-workspace__actions">
              <el-button type="primary" plain icon="Checked" @click="openApprovalPool">待我审批</el-button>
            </div>
          </header>

          <section v-if="isFiling" class="filing-workspace__head" aria-label="自动预检待处理清单">
            <div>
              <span class="filing-eyebrow">自动预检</span>
              <h3>预检待处理（{{ autoPendingTotal }}）</h3>
              <p>业务办结后自动建卷并执行四性预检；不通过项保留在此，处理后请重新检测。</p>
            </div>
            <el-button icon="Refresh" :loading="autoPendingLoading" @click="loadAutoPending">刷新</el-button>
          </section>
          <el-table v-if="isFiling" :data="autoPendingRows" v-loading="autoPendingLoading" size="small" empty-text="暂无自动预检不通过项">
            <el-table-column prop="archiveNo" label="档案号" min-width="150" />
            <el-table-column label="失败维度" min-width="240">
              <template #default="{ row }">{{ autoPendingFailures(row) }}</template>
            </el-table-column>
            <el-table-column prop="score" label="得分" width="80" />
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openAutoPending(row)">查看详情</el-button>
                <el-button link type="primary" @click="downloadAutoPendingReport(row)">报告</el-button>
              </template>
            </el-table-column>
          </el-table>

          <section v-if="canRunArchive" class="batch-toolbar" aria-label="批量归档工作区">
            <el-checkbox
              :model-value="filingAllSelected"
              :indeterminate="filingSomeSelected"
              :disabled="!archives.length || busy('batch-archive')"
              @change="(value) => setBatchSelection('filing', value)"
            >全选本页</el-checkbox>
            <span>已选 <strong>{{ batchFilingIds.length }}</strong> 卷</span>
            <el-button link type="primary" :disabled="!batchFilingIds.length" @click="clearBatchSelection('filing')">清空选择</el-button>
            <el-button type="primary" icon="Checked" :loading="busy('batch-archive')" :disabled="!batchFilingIds.length" @click="runBatch('archive')">批量归档</el-button>
          </section>

          <ol class="filing-flow" aria-label="归档整理进度">
            <li v-for="(step, index) in filingSteps" :key="step.label" :class="{ 'is-done': index < filingFlowStep, 'is-current': index === filingFlowStep }">
              <span>{{ String(index + 1).padStart(2, '0') }}</span>
              <div><strong>{{ step.label }}</strong><small>{{ step.hint }}</small></div>
            </li>
          </ol>

          <div class="filing-layout">
            <aside class="filing-shelf" aria-label="待归档卷架">
              <div class="filing-shelf__head">
                <div><strong>待归档卷架</strong><small>{{ archives.length }} 卷 · 第 {{ pagerArchive.pageNum }} 页</small></div>
                <el-button link type="primary" @click="reload">刷新</el-button>
              </div>
              <div class="filing-shelf__search">
                <el-input v-model="archQ.keyword" placeholder="凭证号 / 档案号 / 关联单号 / 题名" clearable
                          @keyup.enter="archSearch" @clear="archSearch">
                  <template #prefix><el-icon><Search /></el-icon></template>
                </el-input>
                <el-button type="primary" plain @click="archSearch">查询</el-button>
              </div>
              <div v-loading="loading" class="filing-shelf__list">
                <div
                  v-for="row in archives"
                  :key="row.id"
                  role="button"
                  tabindex="0"
                  class="filing-shelf-card"
                  :class="{ 'is-selected': String(row.id) === String(filingVolumeId), 'is-checked': isBatchSelected('filing', row.id), 'is-empty': itemCountOf(row) === 0 }"
                  :aria-pressed="String(row.id) === String(filingVolumeId)"
                  @click="selectFilingVolume(row)"
                  @keydown.enter.prevent="selectFilingVolume(row)"
                  @keydown.space.prevent="selectFilingVolume(row)"
                >
                  <el-checkbox
                    class="batch-card-checkbox"
                    :model-value="isBatchSelected('filing', row.id)"
                    :disabled="busy('batch-archive')"
                    :aria-label="`选择档案 ${archiveRealNo(row) || row.title || row.id}`"
                    @click.stop
                    @keydown.stop
                    @change="(value) => toggleBatchRow('filing', row, value)"
                  />
                  <span class="filing-shelf-card__object"><ArchiveVolume
                    :title="row.title"
                    :archive-no="archiveRealNo(row)"
                    :archive-type="archiveTypeLabel(row.archiveType)"
                    :archive-year="row.archiveYear"
                    :status="row.archiveStatus"
                    :carrier-type="row.carrierType"
                    :interactive="false"
                  /></span>
                  <span class="filing-shelf-card__text">
                    <strong>{{ row.title || archiveRealNo(row) || '未命名案卷' }}</strong>
                    <small>{{ archiveRealNo(row) || '档案号待生成' }}</small>
                    <span><el-tag size="small" :type="archTag(row.archiveStatus)">{{ archStatusLabel(row.archiveStatus) }}</el-tag><em>{{ itemCountOf(row) ?? '—' }} 件</em></span>
                  </span>
                </div>
                <el-empty v-if="!loading && !archives.length" description="还没有待归档案卷" :image-size="64" />
              </div>
              <TablePager :pager="pagerArchive" @change="loadArchive" />
            </aside>

            <main v-loading="loading || !!volumeItemsLoading[filingVolumeId]" class="filing-stage">
              <el-alert v-if="filingNotice" class="filing-notice" :title="filingNotice" type="success" show-icon closable @close="filingNotice = ''" />
              <el-empty v-if="!selectedFilingVolume" description="从左侧卷架选择一卷档案开始整理" :image-size="82" />
              <template v-else>
                <header class="filing-volume-head">
                  <div class="filing-volume-object" :class="{ 'is-empty': itemCountOf(selectedFilingVolume) === 0 }">
                    <ArchiveVolume
                      :title="selectedFilingVolume.title"
                      :archive-no="archiveRealNo(selectedFilingVolume)"
                      :archive-type="archiveTypeLabel(selectedFilingVolume.archiveType)"
                      :archive-year="selectedFilingVolume.archiveYear"
                      :status="selectedFilingVolume.archiveStatus"
                      :carrier-type="selectedFilingVolume.carrierType"
                      :interactive="false"
                    />
                  </div>
                  <div class="filing-volume-summary">
                    <div class="filing-volume-summary__title">
                      <div><span>当前案卷</span><h3>{{ selectedFilingVolume.title || archiveRealNo(selectedFilingVolume) || '未命名案卷' }}</h3><small>{{ archiveRealNo(selectedFilingVolume) || '档案号待生成' }}</small></div>
                      <el-tag :type="archTag(selectedFilingVolume.archiveStatus)">{{ archStatusLabel(selectedFilingVolume.archiveStatus) }}</el-tag>
                    </div>
                    <dl class="filing-volume-stats">
                      <div><dt>年度 / 期间</dt><dd>{{ selectedFilingVolume.archiveYear || '—' }} / {{ selectedFilingVolume.archivePeriod || '—' }}</dd></div>
                      <div><dt>卷内件数</dt><dd>{{ itemCountOf(selectedFilingVolume) ?? '—' }} 件</dd></div>
                      <div><dt>保管期限</dt><dd>{{ selectedFilingVolume.retentionYears || '—' }} 年</dd></div>
                      <div><dt>载体</dt><dd>{{ selectedFilingVolume.carrierType === 'ELECTRONIC' ? '电子载体' : '纸质载体' }}</dd></div>
                    </dl>
                    <div class="filing-carrier-row">
                      <el-select
                        v-if="canEditFilingVolume"
                        :model-value="selectedFilingVolume.carrierType || 'PAPER'"
                        :loading="busy('archive-carrier-' + selectedFilingVolume.id)"
                        aria-label="案卷载体类型"
                        @change="(value) => changeCarrier(selectedFilingVolume, value)"
                      >
                        <el-option label="纸质载体 · 须编页" value="PAPER" />
                        <el-option label="电子载体 · 按件计数" value="ELECTRONIC" />
                      </el-select>
                      <span v-else>{{ selectedFilingVolume.carrierType === 'ELECTRONIC' ? '电子档案按件与文件核对，不强制编页' : '纸质档案按件号与连续页码核对实物' }}</span>
                      <el-button link type="primary" :loading="!!volumeItemsLoading[selectedFilingVolume.id]" @click="loadVolumeItems(selectedFilingVolume.id)">刷新卷内目录</el-button>
                    </div>
                  </div>
                </header>

                <!-- 上轮被驳回的卷退回待归档：把原因摆在卷内目录前面，整改才有依据 -->
                <el-alert
                  v-if="selectedFilingVolume.archiveStatus === 'PENDING' && filingApprovalRound && filingApprovalRound.status === 'REJECTED'"
                  class="filing-reject-note"
                  type="warning"
                  show-icon
                  :closable="false"
                  :title="`第 ${filingApprovalRound.roundNo} 轮归档审批被驳回：${filingApprovalRound.remark || '（未填写原因）'}`"
                  description="按意见整改卷内件后，可重新执行归档进入下一轮审批。"
                />

                <section class="filing-items" aria-label="卷内单据目录">
                  <div class="filing-section-title">
                    <div><span>单据顺序入卷</span><small>件号按加入顺序续编，归档前不得出现空洞或重号</small></div>
                    <el-button v-if="canEditFilingVolume" type="primary" plain icon="Plus" @click="openAppendItems(selectedFilingVolume)">追加件</el-button>
                  </div>
                  <!-- 只读岗：整块 fieldset 被禁用，按钮外观仍像可用，这里显式说明原因，避免"点了没反应" -->
                  <p v-if="!canEditFilingVolume" style="margin:0 0 8px; color:#909399; font-size:12px">
                    当前账号无档案编辑权限：卷内件的编页、移除与电子文件操作不可用，仅可查看目录。
                  </p>

                  <fieldset :disabled="!canEditFilingVolume || filingPhase !== 'idle'" class="filing-items-fieldset">
                    <div v-if="volumeItemsLoading[selectedFilingVolume.id]" class="filing-items-loading"><SkeletonList :rows="3" :cols="4" /></div>
                    <div v-else-if="!filingItems.length" class="filing-empty-volume">
                      <span class="filing-empty-volume__object"><ArchiveVolume :title="selectedFilingVolume.title" :archive-no="archiveRealNo(selectedFilingVolume)" :carrier-type="selectedFilingVolume.carrierType" :interactive="false" /></span>
                      <div><strong>这是一卷空档案</strong><p>加入业务单据后才能执行归档；建错的空卷可直接删除，单据本身不会受影响。</p>
                        <el-button v-if="canEditFilingVolume" type="primary" @click="openAppendItems(selectedFilingVolume)">加入第一件</el-button>
                      </div>
                    </div>
                    <article v-for="item in filingItems" :key="item.id" class="filing-item" :class="{ 'needs-pages': selectedFilingVolume.carrierType !== 'ELECTRONIC' && !hasItemPages(item) }">
                      <span class="filing-item__seq">{{ String(item.seqNo ?? '—').padStart(2, '0') }}</span>
                      <div class="filing-item__body">
                        <div class="filing-item__heading">
                          <div><strong>{{ filingItemTitle(item) }}</strong><small>{{ item.archiveNo ? `${item.archiveNo} · ` : '' }}{{ item.billNo || item.voucherNo || '单据编号待同步' }} · {{ formatDate(item.itemDate) || '日期待同步' }}</small></div>
                          <span class="filing-item__files">
                            <el-button link type="primary" size="small" @click="openItemFiles(selectedFilingVolume, item)">电子文件（{{ item.fileCount ?? 0 }}）</el-button>
                            <el-tag v-if="selectedFilingVolume.carrierType !== 'ELECTRONIC'" size="small" :type="hasItemPages(item) ? 'success' : 'warning'">
                              {{ hasItemPages(item) ? pageRangeLabel(item) : '待编页' }}
                            </el-tag>
                          </span>
                        </div>
                        <div v-if="selectedFilingVolume.carrierType !== 'ELECTRONIC' && canEditFilingVolume" class="filing-item__pages">
                          <label>起页<el-input-number v-model="item.pageFrom" :min="1" :precision="0" :controls="false" size="small" aria-label="第 {{ item.seqNo }} 件起页" /></label>
                          <span>至</span>
                          <label>页数<el-input-number v-model="item.pageCount" :min="1" :precision="0" :controls="false" size="small" aria-label="第 {{ item.seqNo }} 件页数" /></label>
                          <el-button link type="primary" :loading="busy('archive-item-pages-' + item.id)" @click="saveItemPages(selectedFilingVolume, item)">保存编页</el-button>
                        </div>
                        <p v-if="item.remark">{{ item.remark }}</p>
                      </div>
                      <el-tag v-if="volumeLocked(selectedFilingVolume)" size="small" type="info">审批中已锁定</el-tag>
                      <el-button v-else-if="canEditFilingVolume" link type="danger" :loading="busy('archive-item-remove-' + item.id)" @click="removeVolumeItem(selectedFilingVolume, item)">移出卷</el-button>
                    </article>
                  </fieldset>
                </section>

                <section class="filing-preflight" :class="{ 'is-ready': filingPreflight.ready }" aria-label="归档前校验">
                  <div class="filing-preflight__icon">{{ filingPreflight.ready ? '✓' : '!' }}</div>
                  <div>
                    <strong>{{ filingPreflight.ready ? '归档前校验已通过' : '归档前还需处理' }}</strong>
                    <ul v-if="!filingPreflight.ready"><li v-for="failure in filingPreflight.failures" :key="failure">{{ failure }}</li></ul>
                    <p v-else>件号连续，载体对应规则已满足，可以发起归档审批。执行后卷内目录将锁定。</p>
                  </div>
                </section>

                <!-- 归档审批：通过即定稿，驳回退回待归档；无权限账号只读看结论 -->
                <section
                  v-if="selectedFilingVolume.archiveStatus === 'ARCHIVING'"
                  v-loading="filingApprovalLoading"
                  class="filing-approval"
                  aria-label="归档审批"
                >
                  <div class="filing-approval__head">
                    <div>
                      <span class="filing-approval__eyebrow">归档审批</span>
                      <strong>
                        {{ filingApprovalRound
                          ? `第 ${filingApprovalRound.roundNo} 轮 · ${filingApprovalRound.status === 'PENDING' ? '待签署' : filingApprovalRound.status === 'APPROVED' ? '已通过' : '已驳回'}`
                          : '审批单核对中' }}
                      </strong>
                      <small v-if="filingApprovalRound">
                        发起人 {{ filingApprovalRound.applicantName || '—' }} · 提交 {{ formatDateTime(filingApprovalRound.createTime) || '—' }}
                      </small>
                    </div>
                    <div v-if="filingApprovalDecidable" class="filing-approval__actions">
                      <el-button type="primary" :loading="busy('archive-approval-' + filingApprovalRound.id)" @click="decideFilingApproval(true)">通过并归档</el-button>
                      <el-button type="danger" plain :loading="busy('archive-approval-' + filingApprovalRound.id)" @click="decideFilingApproval(false)">驳回</el-button>
                    </div>
                  </div>
                  <p v-if="filingApprovalRound && filingApprovalRound.status === 'REJECTED' && filingApprovalRound.remark" class="filing-approval__remark">
                    驳回原因：{{ filingApprovalRound.remark }}
                  </p>
                  <p v-else class="filing-approval__note">{{ filingApprovalNote }}</p>
                </section>

                <div v-if="filingPhase === 'archiving'" class="filing-motion" role="status">
                  <div class="filing-motion__object"><ArchiveVolume :title="selectedFilingVolume.title" :archive-no="archiveRealNo(selectedFilingVolume)" :carrier-type="selectedFilingVolume.carrierType" :interactive="false" /><span>归</span></div>
                  <div><strong>正在发起归档审批</strong><small>保留当前件序与编页结果，不提前宣称已定稿。</small></div>
                </div>

                <div v-if="filingPhase === 'success' && filingResult" class="filing-result" role="status">
                  <span class="filing-result__stamp">归</span>
                  <div><span>归档审批已发起</span><strong>{{ filingResult.archiveNo }}</strong><small>{{ filingResult.itemCount }} 件 · 卷内目录已进入审批锁定</small></div>
                </div>

                <footer class="filing-actionbar">
                  <span class="filing-actionbar__status" :class="{ 'is-ready': filingPreflight.ready }" role="status">{{ filingArchiveBlockedReason || '校验通过，可执行归档' }}</span>
                  <div>
                    <el-button :loading="busy('archive-files-' + selectedFilingVolume.id)" @click="viewVolumeFiles(selectedFilingVolume)">查看卷内文件</el-button>
                    <el-button @click="openMetadata(selectedFilingVolume)">元数据著录</el-button>
                    <el-button v-if="canEditFilingVolume && itemCountOf(selectedFilingVolume) === 0" type="danger" plain @click="deleteEmptyVolume(selectedFilingVolume)">删除空卷</el-button>
                    <el-button v-if="!volumeLocked(selectedFilingVolume) && selectedFilingVolume.archiveStatus !== 'DISPOSED'" type="primary" icon="Checked" :loading="busy('archive-do-' + selectedFilingVolume.id)" :disabled="!filingCanArchive" @click="doArchive(selectedFilingVolume)">执行归档</el-button>
                  </div>
                </footer>
              </template>
            </main>
          </div>
        </div>

        <div v-if="isLibrary" class="library-workspace" :data-check-state="libraryCheck.phase">
          <header class="library-workspace__head">
            <div>
              <span class="library-eyebrow">在册档案库</span>
              <h2>从实体案卷核验每一份归档内容</h2>
              <p>按档案号、年度与类型定位案卷，查看卷内目录并重新比对归档快照。</p>
            </div>
            <div class="library-head-actions">
              <el-button icon="Download" @click="exportArchiveCsv('page')">导出本页目录</el-button>
              <el-button icon="Download" type="primary" plain :loading="exportingAll" @click="exportArchiveCsv('all')">导出全部结果</el-button>
            </div>
          </header>

          <section class="library-metrics" aria-label="本页档案概况">
            <article><span>检索结果</span><strong>{{ pagerArchive.total }}</strong><small>卷已归档档案</small></article>
            <article class="is-verified"><span>本页已校验</span><strong>{{ librarySummary.verified }}</strong><small>完整性结论为通过</small></article>
            <article :class="{ 'is-alert': librarySummary.attention }"><span>本页需关注</span><strong>{{ librarySummary.attention }}</strong><small>不一致或缺少归档快照</small></article>
          </section>

          <section class="batch-toolbar" aria-label="档案库批量工作区">
            <el-checkbox
              :model-value="libraryAllSelected"
              :indeterminate="librarySomeSelected"
              :disabled="!archives.length || batchBusy"
              @change="(value) => setBatchSelection('library', value)"
            >全选本页</el-checkbox>
            <span>已选 <strong>{{ batchLibraryIds.length }}</strong> 卷</span>
            <el-button link type="primary" :disabled="!batchLibraryIds.length || batchBusy" @click="clearBatchSelection('library')">清空选择</el-button>
            <el-button icon="Download" :loading="busy('batch-export')" :disabled="!batchLibraryIds.length" @click="runBatch('export')">批量导出</el-button>
            <el-button icon="Printer" :loading="busy('batch-print')" :disabled="!batchLibraryIds.length" @click="openBatchPrint">批量打印</el-button>
            <el-button v-if="canEditVolume" icon="Position" :loading="busy('batch-move')" :disabled="!batchLibraryIds.length" @click="openBatchMove">批量移库</el-button>
          </section>

          <section class="library-filters" aria-label="档案库筛选">
            <el-input v-model="archQ.keyword" placeholder="全文检索：凭证号 / 档案号 / 题名 / 附件文件名" clearable @keyup.enter="archSearch" @clear="archSearch">
              <template #prefix><el-icon><Search /></el-icon></template>
            </el-input>
            <el-select v-model="archQ.archiveType" clearable placeholder="全部档案类型" @change="archSearch">
              <el-option v-for="(label, value) in archiveTypeOptions" :key="value" :label="label" :value="value" />
            </el-select>
            <el-input-number v-model="archQ.archiveYear" :min="1900" :max="2200" :controls="false" placeholder="年度" @change="archSearch" />
            <el-select v-model="archiveSortValue" placeholder="排序" style="width:170px" aria-label="排序方式">
              <el-option v-for="opt in archiveSortOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
            </el-select>
            <el-popover placement="bottom-start" :width="300" trigger="click">
              <template #reference>
                <el-button plain>更多筛选</el-button>
              </template>
              <div class="lib-adv-filter">
                <label>归档年度区间</label>
                <div class="lib-adv-filter__row">
                  <el-input-number v-model="archQ.yearFrom" :min="1900" :max="2200" :controls="false" placeholder="起始年" />
                  <span>至</span>
                  <el-input-number v-model="archQ.yearTo" :min="1900" :max="2200" :controls="false" placeholder="结束年" />
                </div>
                <label>保管期限</label>
                <el-select v-model="archQ.retentionYears" clearable placeholder="全部期限" style="width:100%">
                  <el-option :value="10" label="10 年" />
                  <el-option :value="30" label="30 年" />
                </el-select>
                <label>归档时间</label>
                <el-date-picker v-model="archQ.archivedRange" type="daterange" value-format="YYYY-MM-DD"
                  start-placeholder="起始日" end-placeholder="结束日" style="width:100%" />
                <div class="lib-adv-filter__foot">
                  <el-button size="small" @click="archQ.yearFrom=null;archQ.yearTo=null;archQ.retentionYears=null;archQ.archivedRange=[];archSearch()">清空</el-button>
                  <el-button size="small" type="primary" @click="archSearch">应用条件</el-button>
                </div>
              </div>
            </el-popover>
            <el-button type="primary" plain @click="archSearch">查询</el-button>
            <el-button :loading="loading" @click="loadArchive">刷新</el-button>
          </section>

          <div v-if="archQ.keyword" class="library-hit-note">
            <el-icon><Search /></el-icon>
            全文检索「<strong>{{ archQ.keyword }}</strong>」命中 <strong>{{ pagerArchive.total }}</strong> 卷
          </div>
          <div v-if="archiveFilterChips.length" class="library-chips" aria-label="已生效筛选条件">
            <el-tag v-for="chip in archiveFilterChips" :key="chip.key" closable effect="plain" @close="chip.clear(); archSearch()">{{ chip.label }}</el-tag>
            <el-button link type="primary" size="small" @click="clearAllArchiveFilters">清空全部条件</el-button>
          </div>

          <div class="library-layout">
            <aside class="library-cabinet" aria-label="在册案卷架">
              <div class="library-cabinet__head">
                <div><strong>在册案卷架</strong><small>第 {{ pagerArchive.pageNum }} 页 · {{ archives.length }} 卷</small></div>
                <span>实体视图</span>
              </div>
              <div v-loading="loading" class="library-cabinet__grid">
                <div
                  v-for="row in archives"
                  :key="row.id"
                  role="button"
                  tabindex="0"
                  class="library-volume-card"
                  :class="{ 'is-selected': String(row.id) === String(libraryVolumeId), 'is-checked': isBatchSelected('library', row.id), 'is-attention': ['MISMATCH', 'UNVERIFIABLE'].includes(row.integrityStatus) }"
                  :aria-pressed="String(row.id) === String(libraryVolumeId)"
                  @click="selectLibraryVolume(row)"
                  @keydown.enter.prevent="selectLibraryVolume(row)"
                  @keydown.space.prevent="selectLibraryVolume(row)"
                >
                  <el-checkbox
                    class="batch-card-checkbox"
                    :model-value="isBatchSelected('library', row.id)"
                    :disabled="batchBusy"
                    :aria-label="`选择档案 ${archiveRealNo(row) || row.title || row.id}`"
                    @click.stop
                    @keydown.stop
                    @change="(value) => toggleBatchRow('library', row, value)"
                  />
                  <span class="library-volume-card__object"><ArchiveVolume
                    :title="row.title"
                    :archive-no="archiveRealNo(row)"
                    :archive-type="archiveTypeLabel(row.archiveType)"
                    :archive-year="row.archiveYear"
                    :status="row.archiveStatus"
                    :carrier-type="row.carrierType"
                    :interactive="false"
                  /></span>
                  <span class="library-volume-card__caption">
                    <strong>{{ row.title || archiveRealNo(row) || '未命名案卷' }}</strong>
                    <small>{{ archiveRealNo(row) || '档案号待生成' }} · {{ itemCountOf(row) ?? '—' }} 件</small>
                    <span class="library-integrity-badge" :class="`is-${integrityTag(row.integrityStatus)}`">
                      <i />{{ integrityLabel(row.integrityStatus) }}
                    </span>
                  </span>
                </div>
                <el-empty v-if="!loading && !archives.length" description="没有符合条件的在册档案" :image-size="70" />
              </div>
              <TablePager :pager="pagerArchive" @change="loadArchive" />
            </aside>

            <main v-loading="loading || !!volumeItemsLoading[libraryVolumeId]" class="library-stage">
              <el-empty v-if="!selectedLibraryVolume" description="从案卷架选择一卷档案" :image-size="86" />
              <template v-else>
                <header class="library-volume-head">
                  <div class="library-volume-object" :class="{ 'is-scanning': libraryCheck.phase === 'checking' }">
                    <ArchiveVolume
                      :title="selectedLibraryVolume.title"
                      :archive-no="archiveRealNo(selectedLibraryVolume)"
                      :archive-type="archiveTypeLabel(selectedLibraryVolume.archiveType)"
                      :archive-year="selectedLibraryVolume.archiveYear"
                      :status="selectedLibraryVolume.archiveStatus"
                      :carrier-type="selectedLibraryVolume.carrierType"
                      :interactive="false"
                    />
                    <span v-if="libraryCheck.phase === 'checking'" class="library-scan" aria-hidden="true" />
                  </div>
                  <div class="library-volume-summary">
                    <div class="library-volume-summary__title">
                      <div><span>当前在册案卷</span><h3>{{ selectedLibraryVolume.title || archiveRealNo(selectedLibraryVolume) || '未命名案卷' }}</h3><small>{{ archiveRealNo(selectedLibraryVolume) || '档案号待生成' }}</small></div>
                      <div class="library-head-actions">
                        <el-tag :type="archTag(selectedLibraryVolume.archiveStatus)">{{ archStatusLabel(selectedLibraryVolume.archiveStatus) }}</el-tag>
                        <el-button size="small" plain :loading="fourNatureBusy" :disabled="!canRunLibraryCheck"
                                   :title="canRunLibraryCheck ? '' : '当前账号无档案编辑权限，不能执行四性检测'"
                                   @click="runFourNature(selectedLibraryVolume)">
                          <el-icon><CircleCheck /></el-icon>四性检测
                        </el-button>
                        <el-button v-if="fourNatureResult" size="small" link type="primary" @click="openFourNatureReport">查看报告</el-button>
                        <el-button v-if="canManageSecurity" size="small" plain @click="openSecurity(selectedLibraryVolume)">密级</el-button>
                      </div>
                    </div>
                    <dl class="library-volume-stats">
                      <div><dt>年度 / 期间</dt><dd>{{ selectedLibraryVolume.archiveYear || '—' }} / {{ selectedLibraryVolume.archivePeriod || '—' }}</dd></div>
                      <div><dt>卷内件数</dt><dd>{{ itemCountOf(selectedLibraryVolume) ?? '—' }} 件</dd></div>
                      <div><dt>保管期限</dt><dd>{{ selectedLibraryVolume.retentionYears || '—' }} 年</dd></div>
                      <div><dt>载体</dt><dd>{{ selectedLibraryVolume.carrierType === 'ELECTRONIC' ? '电子载体' : '纸质载体' }}</dd></div>
                    </dl>
                    <div class="library-location">
                      <el-icon><Location /></el-icon>
                      <span>{{ libraryLocationText(selectedLibraryVolume) }}</span>
                    </div>
                  </div>
                </header>

                <section class="library-integrity" :class="`is-${libraryIntegrityTone}`" aria-label="完整性校验">
                  <div class="library-integrity__mark">
                    <el-icon v-if="libraryCheck.phase === 'checking'" class="is-spinning"><Loading /></el-icon>
                    <el-icon v-else-if="libraryIntegrityTone === 'success'"><CircleCheck /></el-icon>
                    <el-icon v-else-if="libraryIntegrityTone === 'danger'"><CircleClose /></el-icon>
                    <el-icon v-else><Warning /></el-icon>
                  </div>
                  <div class="library-integrity__body">
                    <span>完整性校验</span>
                    <strong>{{ libraryIntegrityTitle }}</strong>
                    <p>{{ libraryIntegrityMessage }}</p>
                    <small v-if="selectedLibraryVolume.integrityHash">服务端将重新计算档案身份、业务键与附件摘要，并与归档时固化的快照比对。</small>
                    <small v-else>该卷未固化完整性快照，校验会返回“无法校验”，不会将缺少快照误判为篡改。</small>
                  </div>
                  <el-button
                    type="primary"
                    plain
                    :loading="busy('archive-verify-' + selectedLibraryVolume.id)"
                    :disabled="!canRunLibraryCheck || libraryCheck.phase === 'checking'"
                    :title="canRunLibraryCheck ? '' : '当前账号无档案编辑权限，不能执行完整性校验'"
                    @click="verifyArchive(selectedLibraryVolume)"
                  >{{ libraryCheck.phase === 'checking' ? '正在比对快照' : '执行完整性校验' }}</el-button>
                </section>

                <section class="library-contents" aria-label="卷内目录">
                  <div class="library-section-title">
                    <div><span>卷内目录</span><small>{{ libraryContentSummary }}</small></div>
                    <el-button :loading="!!volumeItemsLoading[selectedLibraryVolume.id]" @click="loadVolumeItems(selectedLibraryVolume.id)">刷新目录</el-button>
                  </div>
                  <div v-if="libraryItems.length" class="library-item-list">
                    <article v-for="item in libraryItems" :key="item.id" class="library-item">
                      <span class="library-item__seq">{{ String(item.seqNo).padStart(2, '0') }}</span>
                      <div>
                        <strong>{{ filingItemTitle(item) }}</strong>
                        <small>
                          {{ item.itemDate ? formatDate(item.itemDate) : '日期未登记' }} ·
                          <el-button link size="small" type="primary" class="library-item__files"
                                     @click="openItemFiles(selectedLibraryVolume, item)">
                            {{ item.fileCount ? `${item.fileCount} 个电子文件` : '查看电子文件' }}
                          </el-button>
                        </small>
                      </div>
                      <span class="library-item__position">{{ selectedLibraryVolume.carrierType === 'ELECTRONIC' ? '电子件' : pageRangeLabel(item) }}</span>
                    </article>
                  </div>
                  <el-empty v-else :description="volumeItems[selectedLibraryVolume.id] === undefined ? '正在读取卷内目录' : '本卷暂无卷内件'" :image-size="60" />
                </section>

                <footer class="library-actions">
                  <span>校验结论以本次服务端返回为准，并写入档案校验留痕。</span>
                  <el-button type="primary" :loading="busy('archive-files-' + selectedLibraryVolume.id)" @click="viewVolumeFiles(selectedLibraryVolume)">查看卷内文件</el-button>
                </footer>
              </template>
            </main>
          </div>
        </div>

      </el-tab-pane>
    </el-tabs>

    <WorkPanel v-model="dlgAutoPending" title="自动预检详情" :size="720">
      <template v-if="autoPendingDetail">
        <p><strong>{{ autoPendingDetail.archiveNo }}</strong> · {{ formatDateTime(autoPendingDetail.checkTime) }} · 得分 {{ autoPendingDetail.score }}/100</p>
        <el-descriptions :column="1" border>
          <el-descriptions-item v-for="dim in autoPendingDimensions(autoPendingDetail)" :key="dim.label" :label="dim.label">
            <el-tag :type="dim.status === 'FAIL' ? 'danger' : 'warning'" size="small">{{ dim.status }}</el-tag>
            <span>{{ dim.detail }}</span>
          </el-descriptions-item>
        </el-descriptions>
      </template>
      <template #footer>
        <el-button @click="dlgAutoPending = false">关闭</el-button>
        <el-button v-if="autoPendingDetail" type="primary" @click="downloadAutoPendingReport(autoPendingDetail)">下载报告</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="dlgAccess" title="发起档案调阅申请" :size="620">
      <div class="access-form-intro">
        <span class="access-form-intro__object"><ArchiveVolume :title="accessFormArchive?.title || '待选择案卷'" :archive-no="archiveRealNo(accessFormArchive)" :archive-year="accessFormArchive?.archiveYear" :carrier-type="accessFormArchive?.carrierType" :interactive="false" /></span>
        <div><strong>先选定案卷，再明确调阅范围</strong><p>电子调阅按申请授权；实物调阅仅适用于纸质载体，并在库位台办理。</p></div>
      </div>
      <el-form ref="accessFormRef" :model="accForm" :rules="accessRules" label-width="100px" size="small">
        <el-form-item label="调阅档案" prop="archiveId">
          <div style="display:flex; gap:8px; width:100%">
            <el-input :model-value="selectedArchiveLabel" disabled placeholder="请选择要调阅的档案" style="flex:1" />
            <el-button type="primary" plain @click="openArchivePicker('single')">选择档案</el-button>
          </div>
        </el-form-item>
        <el-form-item label="调阅类型" prop="accessType">
          <el-radio-group v-model="accForm.accessType" class="access-choice">
            <el-radio label="READ"><strong>查阅</strong><small>在授权范围内只读查看</small></el-radio>
            <el-radio label="COPY"><strong>复制副本</strong><small>按申请获取调阅副本</small></el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="调阅介质" prop="accessMedium">
          <el-radio-group v-model="accForm.accessMedium" class="access-choice">
            <el-radio label="ELECTRONIC"><strong>电子调阅</strong><small>批准后在线查看卷内文件</small></el-radio>
            <el-radio label="PHYSICAL" :disabled="accessFormArchive?.carrierType === 'ELECTRONIC'"><strong>实物调阅</strong><small>纸质案卷到库位台取阅</small></el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="申请理由" prop="reason">
          <el-input id="access-request-reason" v-model="accForm.reason" type="textarea" :rows="3" placeholder="请简要说明调阅目的，如：审计核查2025年度报销凭证" />
        </el-form-item>
        <el-form-item label="申请人">
          <el-input :model-value="currentUserName" disabled />
        </el-form-item>
      </el-form>
      <div class="access-form-boundary"><el-icon><Lock /></el-icon><span>提交后进入审批流；批准前不开放档案内容，申请内容不可编辑。</span></div>
      <template #footer>
        <el-button @click="dlgAccess = false">取消</el-button>
        <!-- 不按空值 disable：置灰按钮点下去毫无反馈，等同「提交没反应」。让点击走校验，由 rules 逐项给出提示 -->
        <el-button type="primary" :loading="busy('access-create')" @click="saveAccess">提交申请</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="dlgAppraisal" title="到期价值研判" :size="680">
      <div class="appraisal-volume" v-if="appraisalArchive">
        <span class="destroy-form-volume__object"><ArchiveVolume :title="appraisalArchive.title || appraisalArchive.archiveName" :archive-no="archiveRealNo(appraisalArchive)" :archive-year="appraisalArchive.archiveYear" :carrier-type="appraisalArchive.carrierType" :interactive="false" /></span>
        <div><strong>{{ archiveDisplayTitle(appraisalArchive) }}</strong><small>{{ archiveRealNo(appraisalArchive) || '档案号待同步' }} · {{ archiveTypeLabel(appraisalArchive.archiveType) }}</small><span>保管期至 {{ formatDate(appraisalArchive.destroyDate) }}</span></div>
        <el-button type="primary" plain @click="openArchivePicker('single', 'appraisal')">重新选择</el-button>
      </div>
      <el-empty v-else description="请选择保管期限已届满的档案卷" :image-size="70"><el-button type="primary" plain @click="openArchivePicker('single', 'appraisal')">选择档案</el-button></el-empty>
      <el-alert v-if="appraisalIssue" :title="appraisalIssue" type="warning" :closable="false" show-icon class="appraisal-alert" />
      <el-alert v-else title="结论将追加到研判台账；选择续存会顺延到期日，并作废该卷未执行的销毁申请。" type="info" :closable="false" show-icon class="appraisal-alert" />
      <el-form v-if="appraisalArchive" label-position="top" :disabled="busy('appraisal-save')">
        <el-form-item label="研判意见">
          <el-input id="appraisal-opinion" v-model="appraisalForm.opinion" type="textarea" :rows="4" maxlength="1000" show-word-limit placeholder="说明档案价值、利用需求、历史意义及续存或销毁依据" />
        </el-form-item>
        <el-form-item label="处置结论">
          <el-radio-group id="appraisal-decision" v-model="appraisalForm.decision" aria-label="处置结论">
            <el-radio-button value="DESTROY">销毁</el-radio-button>
            <el-radio-button value="RETAIN">续存</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="appraisalForm.decision === 'RETAIN'" label="续存年限">
          <el-input-number id="appraisal-extend-years" v-model="appraisalForm.extendYears" :min="1" :max="30" controls-position="right" style="width: 180px" />
          <div class="panel-hint">自当前到期日起顺延 1–30 年；续存后未重新研判销毁前，不得申请或执行销毁。</div>
        </el-form-item>
      </el-form>
      <section class="appraisal-history" aria-label="历次价值研判">
        <div class="destroy-section-title"><span>历次研判</span><small>按登记时间倒序，历史记录不覆盖</small></div>
        <div v-loading="appraisalLoading">
          <el-empty v-if="!appraisalLoading && !appraisalHistory.length" description="尚无研判记录" :image-size="54" />
          <article v-for="row in appraisalHistory" :key="row.id">
            <div><el-tag :type="row.decision === 'RETAIN' ? 'success' : 'danger'" size="small">{{ row.decision === 'RETAIN' ? '续存' : '销毁' }}</el-tag><strong>{{ row.appraisalNo }}</strong><time>{{ formatDateTime(row.createTime) }}</time></div>
            <p>{{ row.opinion }}</p>
            <small>{{ row.decision === 'RETAIN' ? `续存 ${row.extendYears} 年：${row.oldDestroyDate || '—'} → ${row.newDestroyDate || '—'}` : `到期日 ${row.oldDestroyDate || '—'} · 结论为销毁` }} · {{ row.operatorName || '经办人信息待同步' }}</small>
          </article>
        </div>
      </section>
      <template #footer>
        <el-button @click="dlgAppraisal = false">关闭</el-button>
        <el-button type="primary" :disabled="!appraisalCanSubmit" :loading="busy('appraisal-save')" @click="saveAppraisal">登记研判结论</el-button>
      </template>
    </WorkPanel>

    <!-- 销毁申请工作面板 -->
    <WorkPanel v-model="dlgDestroy" title="发起档案销毁申请" :size="680">
      <div class="destroy-form-intro">
        <span class="destroy-form-intro__seal"><el-icon><DocumentChecked /></el-icon></span>
        <div><strong>先核对范围与保管期限，再提交复核</strong><p>申请仅登记鉴定范围；双人复核、监销回执齐备后，才可执行不可逆销毁。</p></div>
      </div>
      <el-form ref="destroyFormRef" :model="destroyModel" :rules="destroyRules" label-width="100px" size="small">
        <el-form-item label="销毁档案" prop="archiveIds">
          <div class="destroy-form-picker">
            <div class="destroy-form-selected">
              <article v-for="archive in selectedDestroyArchives" :key="archive.id" class="destroy-form-volume">
                <span class="destroy-form-volume__object"><ArchiveVolume :title="archive.title || archive.archiveName" :archive-no="archiveRealNo(archive)" :archive-year="archive.archiveYear" :carrier-type="archive.carrierType" :interactive="false" /></span>
                <div><strong>{{ archiveDisplayTitle(archive) }}</strong><small>{{ archiveRealNo(archive) || '档案号待同步' }} · {{ archiveTypeLabel(archive.archiveType) }}</small><span :class="{ 'is-blocked': destroyArchiveIssue(archive) }">{{ destroyArchiveIssue(archive) || `保管期至 ${formatDate(archive.destroyDate)}` }}</span></div>
                <el-button link type="danger" @click="removeDestroyArchive(archive.id)">移出</el-button>
              </article>
              <div v-if="!selectedDestroyArchives.length" class="destroy-form-empty">尚未选择档案；提交前请确认每一卷的到期销毁日期。</div>
            </div>
            <el-button type="primary" plain @click="openArchivePicker('multi')">选择档案</el-button>
          </div>
        </el-form-item>
        <el-form-item label="销毁理由" prop="destroyReason">
          <el-input id="destroy-request-reason" v-model="destroyReason" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="请说明鉴定依据、保管期限届满情况及销毁范围" />
        </el-form-item>
        <el-form-item label="申请人"><el-input :model-value="currentUserName" disabled /></el-form-item>
      </el-form>
      <div v-if="destroyFormIssue" class="destroy-form-boundary is-blocked"><el-icon><WarningFilled /></el-icon><span>{{ destroyFormIssue }}</span></div>
      <div v-else class="destroy-form-boundary"><el-icon><Lock /></el-icon><span>提交即进入销毁审批流；申请内容只读，未满足到期、双签或监销回执条件时不得执行。</span></div>
      <template #footer>
        <el-button @click="dlgDestroy = false">取消</el-button>
        <el-button type="danger" :disabled="destroyCreateBlocked" :loading="busy('destroy-create')" @click="saveDestroy">提交销毁申请</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="dlgArchive" title="新建案卷" :size="560">
      <div class="filing-form-intro">
        <span class="filing-form-intro__object"><ArchiveVolume :title="arForm.archivePeriod || '新案卷'" :archive-year="arForm.archiveYear" :carrier-type="arForm.carrierType" :interactive="false" /></span>
        <div><strong>先确定载体，再按顺序加入单据</strong><p>纸质卷须逐件编页；电子卷按件和文件计数。输入顺序就是卷内件号。</p></div>
      </div>
      <el-form ref="archiveFormRef" :model="arForm" :rules="archiveFormRules" label-width="100px" size="small">
        <el-form-item label="档案类型" prop="archiveType">
          <el-select v-model="arForm.archiveType" style="width:100%">
            <!-- 选项集与 archiveTypeLabel 名称表对齐（8 项）。只给 4 项时，
                 现网占多数的 BILL（单据档案）库里能存、列表能显示、新建却选不到。
                 权威名称表由后端白名单把守（ArchiveService.ARCHIVE_TYPES），前端不再自造第 9 个值。 -->
            <el-option label="单据档案" value="BILL" />
            <el-option label="凭证档案" value="VOUCHER" />
            <el-option label="报销凭证" value="EXPENSE" />
            <el-option label="付款凭证" value="PAYMENT" />
            <el-option label="合同" value="CONTRACT" />
            <el-option label="发票" value="INVOICE" />
            <el-option label="报表" value="REPORT" />
            <el-option label="会计账簿" value="LEDGER" />
            <el-option label="其他" value="OTHER" />
          </el-select>
        </el-form-item>
        <el-form-item label="载体类型" prop="carrierType">
          <el-radio-group v-model="arForm.carrierType" class="filing-carrier-choice">
            <el-radio label="PAPER"><strong>纸质载体</strong><small>件号 + 连续页码核对实物</small></el-radio>
            <el-radio label="ELECTRONIC"><strong>电子载体</strong><small>件号 + 文件数核对内容</small></el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="入卷单据" prop="billIds">
          <ArchiveBillPicker id="filing-create-bill-ids" v-model="arForm.billIds" :disabled="busy('archive-volume-create')" />
        </el-form-item>
        <el-form-item label="年度" prop="archiveYear">
          <el-input-number v-model="arForm.archiveYear" :min="2000" :max="2100" style="width:100%" />
        </el-form-item>
        <el-form-item label="期间" prop="archivePeriod">
          <el-input id="filing-create-period" v-model="arForm.archivePeriod" placeholder="如：2026-08" maxlength="20" />
        </el-form-item>
        <el-form-item label="保管期限" prop="retentionPeriod">
          <el-select v-model="arForm.retentionPeriod" style="width:100%">
            <el-option label="3年" :value="3" />
            <el-option label="5年" :value="5" />
            <el-option label="10年" :value="10" />
            <el-option label="15年" :value="15" />
            <el-option label="30年（永久）" :value="30" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dlgArchive = false">取消</el-button>
        <el-button type="primary" :loading="busy('archive-volume-create')" @click="saveArchive">创建案卷</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="metadataPanel" title="案卷元数据" :size="680">
      <div class="metadata-volume-summary">
        <span class="metadata-volume-summary__object"><ArchiveVolume :title="metadataArchive?.title || '未命名案卷'" :archive-no="archiveRealNo(metadataArchive)" :archive-year="metadataArchive?.archiveYear" :carrier-type="metadataArchive?.carrierType" :interactive="false" /></span>
        <div><strong>{{ archiveDisplayTitle(metadataArchive) }}</strong><small>{{ archiveRealNo(metadataArchive) || '档案号待生成' }} · {{ archiveTypeLabel(metadataArchive?.archiveType) }}</small></div>
      </div>
      <el-alert v-if="!metadataEditable" class="metadata-readonly-alert" title="当前卷已进入审批或归档阶段，元数据仅可查看" type="info" :closable="false" show-icon />
      <section class="catalog-assist">
        <header class="catalog-assist__head">
          <div>
            <strong>智能著录（辅助）</strong>
            <small>从数电票 XML、文本或含文本层的 PDF 抽取要素；结果为待确认建议，采用后仍需点击“保存元数据”才写入系统。</small>
          </div>
        </header>
        <el-input
          v-model="assistText"
          type="textarea"
          :rows="3"
          maxlength="200000"
          :disabled="!metadataEditable"
          placeholder="粘贴发票文本，或选择 XML / PDF / TXT 文件"
        />
        <div class="catalog-assist__actions">
          <el-upload
            :auto-upload="false"
            :show-file-list="false"
            :disabled="!metadataEditable"
            accept=".xml,.pdf,.txt"
            :on-change="onAssistFile"
          >
            <el-button :disabled="!metadataEditable">选择文件</el-button>
          </el-upload>
          <span v-if="assistFile" class="catalog-assist__file">{{ assistFile.name }}</span>
          <el-button type="primary" plain :loading="assistLoading" :disabled="!metadataEditable" @click="runAssist">识别建议</el-button>
        </div>
        <el-alert v-if="assistMessage" :title="assistMessage" type="info" :closable="false" show-icon class="catalog-assist__message" />
        <el-table v-if="assistFields.length" :data="assistFields" size="small" class="catalog-assist__table">
          <el-table-column prop="label" label="字段" width="100" />
          <el-table-column prop="value" label="识别值" min-width="170" show-overflow-tooltip />
          <el-table-column label="置信度" width="80">
            <template #default="{ row }">{{ Math.round(Number(row.confidence) * 100) }}%</template>
          </el-table-column>
          <el-table-column label="状态" width="80">
            <template #default><el-tag type="warning" size="small" effect="plain">待确认</el-tag></template>
          </el-table-column>
          <el-table-column label="操作" width="110">
            <template #default="{ row }">
              <el-button v-if="assistTargets[row.code]" link type="primary" @click="adoptAssist(row)">采用</el-button>
              <el-tooltip v-else content="当前元数据模板未配置该字段，可在归档规则中补充后再采用" placement="top">
                <span class="catalog-assist__unmatched">未匹配</span>
              </el-tooltip>
            </template>
          </el-table-column>
        </el-table>
      </section>
      <div v-loading="metadataLoading" class="metadata-form-wrap">
        <el-empty v-if="!metadataLoading && !metadataRows.length" description="当前档案类型未配置元数据模板" :image-size="64" />
        <el-form v-else label-position="top" size="small" class="metadata-form">
          <el-form-item v-for="row in metadataRows" :key="row.fieldCode">
            <template #label><span>{{ row.fieldName }}<span v-if="row.required" class="metadata-required">*</span></span></template>
            <el-date-picker
              v-if="row.fieldType === 'date'"
              v-model="metadataValues[row.fieldCode]"
              type="date"
              value-format="YYYY-MM-DD"
              :disabled="!metadataEditable"
              :placeholder="`请输入${row.fieldName}`"
              style="width:100%"
            />
            <el-input
              v-else
              v-model="metadataValues[row.fieldCode]"
              :type="row.fieldType === 'number' ? 'number' : 'text'"
              :disabled="!metadataEditable"
              :placeholder="`请输入${row.fieldName}`"
              maxlength="1000"
              show-word-limit
            />
          </el-form-item>
        </el-form>
      </div>
      <template #footer>
        <el-button @click="metadataPanel = false">关闭</el-button>
        <el-button v-if="metadataEditable" type="primary" :loading="metadataSaving" @click="saveMetadata">保存元数据</el-button>
      </template>
    </WorkPanel>

    <WorkPanel v-model="dlgAppend" title="向本卷追加单据" :size="520">
      <div class="filing-append-target"><span>当前案卷</span><strong>{{ appendVolumeNo }}</strong><small>新单据按选择顺序续编件号，已在卷内的单据不会重复加入。</small></div>
      <ArchiveBillPicker id="filing-append-bill-ids" v-model="appendBills" :disabled="busy('archive-item-add-' + appendVolumeId)" />
      <template #footer>
        <el-button @click="dlgAppend = false">取消</el-button>
        <el-button type="primary" :disabled="!appendBills.length" :loading="busy('archive-item-add-' + appendVolumeId)" @click="submitAppendItems">加入本卷</el-button>
      </template>
    </WorkPanel>

    <!-- 归档待审批池：审批人不进入卷架也能一次看完全部待签署的归档申请 -->
    <WorkPanel v-model="dlgApprovalPool" title="归档待审批" :size="860">
      <el-table :data="approvalPool" v-loading="approvalPoolLoading" size="small" empty-text="当前没有待审批的归档申请">
        <el-table-column label="档案号" min-width="150">
          <template #default="{ row }">{{ row.archiveNo || ('#' + row.archiveId) }}</template>
        </el-table-column>
        <el-table-column label="题名" min-width="200">
          <template #default="{ row }">{{ row.archiveTitle || '—' }}</template>
        </el-table-column>
        <el-table-column label="载体" width="80">
          <template #default="{ row }">{{ row.carrierType === 'ELECTRONIC' ? '电子' : '纸质' }}</template>
        </el-table-column>
        <el-table-column label="轮次" width="70">
          <template #default="{ row }">第 {{ row.roundNo }} 轮</template>
        </el-table-column>
        <el-table-column label="发起人" width="100">
          <template #default="{ row }">{{ row.applicantName || '—' }}</template>
        </el-table-column>
        <el-table-column label="提交时间" width="165">
          <template #default="{ row }">{{ formatDateTime(row.createTime) || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openApprovalTarget(row)">查看案卷</el-button>
            <el-button v-if="row.canDecide" link type="primary" size="small" :loading="busy('archive-approval-' + row.id)" @click="decideApprovalRow(row, true)">通过</el-button>
            <el-button v-if="row.canDecide" link type="danger" size="small" :loading="busy('archive-approval-' + row.id)" @click="decideApprovalRow(row, false)">驳回</el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="dlgApprovalPool = false">关闭</el-button>
        <el-button type="primary" plain :loading="approvalPoolLoading" @click="loadApprovalPool">刷新</el-button>
      </template>
    </WorkPanel>

    <!-- 档案选择器弹窗（借阅单选 / 销毁多选共用） -->
    <el-dialog v-model="dlgPicker" :title="pickerMode === 'multi' ? '选择档案（可多选）' : '选择档案'" width="780px" append-to-body>
      <div style="margin-bottom:12px; display:flex; gap:8px; align-items:center">
        <el-input v-model="pickerSearch" placeholder="全文检索：单号/标题/附件文件名" clearable size="small" style="width:260px" @input="filterArchives" />
        <el-select v-model="pickerTypeFilter" placeholder="档案类型" clearable size="small" style="width:140px" @change="filterArchives">
          <el-option label="单据档案" value="BILL" />
          <el-option label="报销凭证" value="EXPENSE" />
          <el-option label="付款凭证" value="PAYMENT" />
          <el-option label="合同" value="CONTRACT" />
          <el-option label="发票" value="INVOICE" />
        </el-select>
        <el-button size="small" @click="pickerSearch = ''; pickerTypeFilter = ''; filterArchives()">重置</el-button>
        <span style="color:#909399; font-size:12px">共 {{ filteredArchives.length }} 条</span>
      </div>
      <el-table v-loading="loading" empty-text="暂无数据"
        :data="filteredArchives"
        size="small"
        border
        stripe
        max-height="380"
        @selection-change="onPickerSelection"
        @row-click="onPickerRowClick"
        style="cursor:pointer"
        :row-key="(r) => r.id"
        ref="pickerTable"
      >
        <el-table-column v-if="pickerMode === 'multi'" type="selection" width="45" />
        <el-table-column v-else label="" width="80" align="center">
          <template #default="{ row }">
            <el-button link :type="String(pickerSingleId) === String(row.id) ? 'primary' : 'info'" @click.stop="onPickerRowClick(row)">
              {{ String(pickerSingleId) === String(row.id) ? '已选择' : '选择' }}
            </el-button>
          </template>
        </el-table-column>
        <!-- 选择器这张表也绑 archiveNo（真卷号），不是恒空的冗余列 archiveCode -->
        <el-table-column prop="archiveNo" label="档案编码" min-width="150" show-overflow-tooltip  sortable />
        <el-table-column label="类型" width="110" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="archiveTypeTag(row.archiveType)">{{ archiveTypeLabel(row.archiveType) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="archiveYear" label="年度" width="80" align="center"  sortable />
        <el-table-column prop="archivePeriod" label="期间" width="90" align="center"  sortable />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="archTag(row.archiveStatus)" size="small">{{ archStatusLabel(row.archiveStatus) }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="dlgPicker = false">取消</el-button>
        <el-button type="primary" @click="confirmPicker">确认选择</el-button>
      </template>
    </el-dialog>
  </el-card>
  <!-- 卷内文件查看器：文件清单与取流令牌都走案卷自己的端点（档案岗无单据归属，不要经单据详情取流） -->
  <!-- 件级电子文件：附件属于「件」而非整卷，逐件查看/上传/排序 -->
  <el-drawer v-model="itemFilesVisible" :title="itemFilesTitle" size="820px" append-to-body>
    <div class="item-files-head">
      <div class="item-files-meta">
        <el-tag size="small" effect="plain">第 {{ String(itemFilesTarget?.item?.seqNo ?? '').padStart(2, '0') }} 件</el-tag>
        <span>{{ itemFilesTarget?.item?.title || '—' }}</span>
      </div>
      <el-upload v-if="itemFilesEditable" :show-file-list="false" :http-request="uploadItemFile" :disabled="itemFilesUploading">
        <el-button size="small" type="primary" :loading="itemFilesUploading">上传附件到本件</el-button>
      </el-upload>
    </div>
    <p class="item-files-hint">
      附件归属本件（DA/T 22—2015「正文、附件为一件」）。件内顺序按
      「记账凭证 → 报销单 → 发票 → 合同 → 其他附件」排列，可直接改角色后再调整上下顺序。
    </p>
    <el-table :data="itemFilesRows" size="small" border v-loading="itemFilesLoading" empty-text="本件暂无电子文件">
      <el-table-column label="#" width="50" align="center">
        <template #default="{ $index }">{{ String($index + 1).padStart(2, '0') }}</template>
      </el-table-column>
      <el-table-column label="件内角色" width="118" align="center">
        <template #default="{ row }">
          <el-select v-if="itemFilesEditable && isLocalRef(row.fileId)" :model-value="row.docRole || 'OTHER'"
                     size="small" @change="(v) => changeItemFileRole(row, v)">
            <el-option v-for="r in docRoles" :key="r.value" :value="r.value" :label="r.label" />
          </el-select>
          <el-tag v-else size="small" effect="plain">{{ docRoleLabel(row.docRole) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="fileName" label="文件名" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">{{ row.fileName || '未命名附件' }}</template>
      </el-table-column>
      <el-table-column label="大小" width="76" align="right">
        <template #default="{ row }">{{ formatFileSize(row.fileSize) }}</template>
      </el-table-column>
      <el-table-column label="页区间" width="160" align="center">
        <template #default="{ row }">
          <div v-if="itemFilesEditable && isLocalRef(row.fileId)" class="item-file-pages">
            <el-input-number v-model="row.pageFrom" :min="1" :max="99999" :controls="false" size="small"
                             placeholder="起页" aria-label="起页" style="width:48px" />
            <span>–</span>
            <el-input-number v-model="row.pageCount" :min="1" :max="99999" :controls="false" size="small"
                             placeholder="页数" aria-label="页数" style="width:48px" />
            <el-button link size="small" type="primary" :loading="row.savingPages"
                       @click="saveItemFilePages(row)">保存</el-button>
          </div>
          <span v-else>{{ formatPageRange(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="source" label="来源" width="86" />
      <el-table-column label="操作" width="176" align="center">
        <template #default="{ row }">
          <el-button link size="small" type="primary" @click="previewItemFile(row)">预览</el-button>
          <template v-if="itemFilesEditable && isLocalRef(row.fileId)">
            <el-button link size="small" :disabled="!canMoveFile(row, -1)" @click="moveItemFile(row, -1)">上移</el-button>
            <el-button link size="small" :disabled="!canMoveFile(row, 1)" @click="moveItemFile(row, 1)">下移</el-button>
            <el-button link size="small" type="danger" @click="removeItemFile(row)">删除</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>
    <p class="item-files-foot">
      整卷共用的卷内目录、备考表、四性检测报告不挂到件上，仍归卷级附件管理。
    </p>
  </el-drawer>

  <el-drawer v-model="batchResultVisible" :title="batchResultTitle" size="720px" append-to-body>
    <div class="batch-result-summary">
      <span>共 <strong>{{ batchResultRows.length }}</strong> 卷</span>
      <span class="is-success">成功 <strong>{{ batchResultSuccess }}</strong> 卷</span>
      <span class="is-danger">失败 <strong>{{ batchResultFailed }}</strong> 卷</span>
      <el-checkbox v-model="batchFailuresOnly" :disabled="!batchResultFailed">仅看失败项</el-checkbox>
    </div>
    <el-table :data="visibleBatchResultRows" size="small" border max-height="520" row-key="id" empty-text="没有需要显示的处理结果">
      <el-table-column label="档案" min-width="190">
        <template #default="{ row }">
          <strong>{{ row.title || '未命名案卷' }}</strong>
          <small class="batch-result-sub">{{ row.archiveNo || '档案号待生成' }}</small>
        </template>
      </el-table-column>
      <el-table-column label="结果" width="92" align="center">
        <template #default="{ row }"><el-tag :type="row.success ? 'success' : 'danger'" size="small">{{ row.success ? '成功' : '失败' }}</el-tag></template>
      </el-table-column>
      <el-table-column label="明细" min-width="220">
        <template #default="{ row }">
          <span>{{ batchResultMessage(row) }}</span>
          <small v-if="!row.success" class="batch-result-error">错误码 {{ row.errorCode }}</small>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="150" align="center">
        <template #default="{ row }">
          <el-button v-if="batchResultAction === 'print' && row.success" link type="primary" @click="previewBatchPrint(row)">预览</el-button>
          <el-button link type="primary" @click="locateBatchResult(row)">定位档案</el-button>
        </template>
      </el-table-column>
    </el-table>
    <template #footer>
      <el-button @click="batchResultVisible = false">关闭</el-button>
      <el-button v-if="batchResultAction === 'print' && batchResultSuccess" type="primary" :loading="batchPrinting" @click="printAllSuccessful">打印全部成功项</el-button>
    </template>
  </el-drawer>

  <el-dialog v-model="dlgBatchPrint" title="批量打印参数" width="520px" append-to-body>
    <div class="batch-dialog-intro">已选择 <strong>{{ batchLibraryIds.length }}</strong> 卷，每卷独立生成打印留痕；失败项不会影响其他卷。</div>
    <el-form label-position="top" :disabled="busy('batch-print')">
      <el-form-item label="打印类型">
        <el-select v-model="batchPrintForm.printType" aria-label="批量打印类型" style="width:100%">
          <el-option v-for="item in PRINT_TYPES" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </el-form-item>
      <el-form-item label="每卷份数">
        <el-input-number v-model="batchPrintForm.copies" :min="1" :max="100" controls-position="right" aria-label="每卷打印份数" style="width:100%" />
      </el-form-item>
    </el-form>
    <p class="batch-dialog-hint">打印范围为整卷。提交后可逐卷预览，并一次打印全部成功项。</p>
    <template #footer>
      <el-button @click="dlgBatchPrint = false">取消</el-button>
      <el-button type="primary" :loading="busy('batch-print')" @click="runBatch('print')">开始批量打印</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="dlgBatchMove" title="批量移库参数" width="560px" append-to-body>
    <div class="batch-dialog-intro">已选择 <strong>{{ batchLibraryIds.length }}</strong> 卷。仅已入柜纸质档案可转移，服务端将逐卷核对。</div>
    <el-form label-position="top" :disabled="busy('batch-move')">
      <div class="batch-move-grid">
        <el-form-item label="交出方"><el-input v-model="batchMoveForm.fromParty" maxlength="100" placeholder="当前保管单位或档案室" /></el-form-item>
        <el-form-item label="接收方"><el-input v-model="batchMoveForm.toParty" maxlength="100" placeholder="接收单位或档案室" /></el-form-item>
      </div>
      <el-form-item label="目标档案盒">
        <el-select v-model="batchMoveForm.newBoxId" clearable filterable :loading="batchBoxesLoading" aria-label="批量移库目标档案盒" style="width:100%" placeholder="保持当前档案盒；如需换盒请选择">
          <el-option v-for="box in availableBatchBoxes" :key="box.id" :label="`${box.boxNo} · ${box.shelfCode || '货架待同步'}`" :value="box.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="备注"><el-input v-model="batchMoveForm.remark" type="textarea" :rows="3" maxlength="500" placeholder="交接说明" /></el-form-item>
    </el-form>
    <p class="batch-dialog-hint">不选择目标档案盒时仅变更保管方；换盒后目标盒必须具备有效货架号且未封盒。</p>
    <template #footer>
      <el-button @click="dlgBatchMove = false">取消</el-button>
      <el-button type="primary" :loading="busy('batch-move')" :disabled="!batchMoveForm.fromParty.trim() || !batchMoveForm.toParty.trim()" @click="runBatch('move')">确认批量移库</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="batchPreviewVisible" :title="batchPreviewTitle" width="760px" append-to-body>
    <div v-loading="batchPreviewLoading" class="batch-preview-stage">
      <PrintDocument v-if="batchPreviewData" :data="batchPreviewData" :print-type="batchPrintForm.printType" :type-label="batchPrintTypeLabel" />
      <el-empty v-else description="打印内容读取失败，请关闭后重试" :image-size="70" />
    </div>
    <template #footer>
      <el-button @click="batchPreviewVisible = false">关闭</el-button>
      <el-button type="primary" :loading="batchPrinting" @click="printAllSuccessful">打印全部成功项</el-button>
    </template>
  </el-dialog>

  <div v-if="batchPrintDocuments.length" class="batch-print-root">
    <div v-for="doc in batchPrintDocuments" :key="doc.id" class="batch-print-page">
      <PrintDocument :data="doc.data" :print-type="batchPrintForm.printType" :type-label="batchPrintTypeLabel" />
    </div>
  </div>

  <!-- 密级调整：仅管理员/安全保密员可见，强制填写原因并保留变更历史 -->
  <el-dialog v-model="dlgSecurity" title="档案密级管理" width="560px" append-to-body>
    <div v-if="securityArchive" class="security-dialog">
      <p class="security-dialog__archive"><strong>{{ securityArchive.archiveNo }}</strong> · {{ securityArchive.title }}</p>
      <el-form label-position="top">
        <el-form-item label="密级">
          <el-select v-model="securityForm.level" style="width:100%">
            <el-option v-for="item in securityLevelOptions" :key="item.code" :label="item.name" :value="item.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="变更原因（至少 5 个字）">
          <el-input v-model="securityForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <h4>变更历史</h4>
      <el-table :data="securityChanges" v-loading="securityLoading" size="small" empty-text="暂无变更记录" max-height="220">
        <el-table-column label="变更" min-width="130"><template #default="{ row }">{{ securityLevelLabel(row.fromLevel) }} → {{ securityLevelLabel(row.toLevel) }}</template></el-table-column>
        <el-table-column prop="reason" label="原因" min-width="180" show-overflow-tooltip />
        <el-table-column prop="operatorName" label="操作人" width="100" align="center" />
        <el-table-column label="时间" width="160" align="center"><template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template></el-table-column>
      </el-table>
    </div>
    <template #footer>
      <el-button @click="dlgSecurity = false">关闭</el-button>
      <el-button type="primary" :loading="securitySubmitting" @click="submitSecurity">保存密级</el-button>
    </template>
  </el-dialog>

  <FileViewer ref="fileViewer" />
  </div>
</template>

<script setup>

import { onMounted, ref, computed, watch, reactive, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { archiveApi, archiveAccessApi, archiveDestroyApi, archiveApprovalApi, archiveAttachmentApi, archiveMetadataApi, fourNatureApi, shelfApi } from '@/api/archive'
import { securityApi, securityLevelLabel, securityLevelTag } from '@/api/security'
import { lifecycleApi, PRINT_TYPES } from '@/api/lifecycle'
import { store } from '@/api/http'
import SkeletonList from '@/components/SkeletonList.vue'
import FileViewer from '@/components/FileViewer.vue'
import { BillStatus, STATUS_LABEL, STATUS_TYPE } from '@/constants/billStatus.js'
import InlineActions from '@/components/InlineActions.vue'
import { useKeyboard } from '@/composables/useKeyboard'
import { formatDate, formatDateTime, showRowDetail } from '@/utils/format'
import { archiveLocationText, resolveArchiveLocation } from '@/utils/archiveLocation'
import { useTablePager } from '@/composables/useTablePager'
import { useFormRules } from '@/composables/useFormRules'
import { useSubmitGuard } from '@/composables/useSubmitGuard'
import { useArchiveTypes } from '@/composables/useArchiveTypes'
import TablePager from '@/components/common/TablePager.vue'
import WorkPanel from '@/components/common/WorkPanel.vue'
import ArchiveVolume from '@/components/archive/ArchiveVolume.vue'
import ArchiveBillPicker from '@/components/archive/ArchiveBillPicker.vue'
import PrintDocument from '@/components/archive/PrintDocument.vue'
import { hasPerm } from '@/utils/perm'
import { useI18n } from 'vue-i18n'
const { t } = useI18n()
const router = useRouter()
const route = useRoute()
// 快捷键
useKeyboard({
  'ctrl+r': () => { try { reload() } catch { /* noop */ } },
})

// P: tab 页拆分——由菜单/工作区传入 tab，只显示该页并隐藏 tab 导航条（一 TAB = 一菜单）
// scope：档案 tab 的用途分流——'filing'＝归档整理（在办卷）、'library'＝档案库（已归档目录）；空＝全量
const props = defineProps({
  tab: { type: String, default: '' },
  scope: { type: String, default: '' },
})
const isSingle = computed(() => !!props.tab)
const isLibrary = computed(() => props.tab === 'archive' && props.scope === 'library')
const isFiling = computed(() => props.tab === 'archive' && props.scope === 'filing')
const isAccess = computed(() => props.tab === 'access')
const isDestroy = computed(() => props.tab === 'destroy')
const tab = ref(props.tab || 'access')
const loading = ref(false)
const accesses = ref([])
const destroys = ref([])
const archives = ref([])
// 三个页签全部切 server 模式（后端均有分页接口；原 local 会把第一页当全量导致截断）
const pagerAccess = useTablePager({ mode: 'server', storageKey: 'archive_access' })
const pagerDestroy = useTablePager({ mode: 'server', storageKey: 'archive_destroy' })
const pagerArchive = useTablePager({ mode: 'server', storageKey: 'archive_archive' })
const { pagedData: pagedAccess } = pagerAccess
const { pagedData: pagedDestroy } = pagerDestroy
const { pagedData: pagedArchive } = pagerArchive

// 调阅记录状态筛选（ALL=全部，端点默认值 PENDING 保持不变）
const accessStatusFilter = ref('ALL')
const accessKeywords = ref('')
function accessSearch() { pagerAccess.resetPage(); loadAccess() }
const accessStatusOptions = [
  { label: '全部申请', value: 'ALL' },
  { label: '待审批', value: 'PENDING' },
  { label: '已批准', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' },
]
const selectedAccessId = ref(null)
const selectedAccess = computed(() => accesses.value.find((row) => String(row.id) === String(selectedAccessId.value)) || null)
const accessSummary = computed(() => ({
  pending: accesses.value.filter((row) => row.approvalStatus === 'PENDING').length,
  approved: accesses.value.filter((row) => row.approvalStatus === 'APPROVED').length,
  accessed: accesses.value.filter((row) => !!row.accessedAt).length,
}))
const selectedAccessReadable = computed(() => canReadAccessRow(selectedAccess.value))

const destroyStatusFilter = ref('ALL')
const destroyKeywords = ref('')
function destroySearch() { pagerDestroy.resetPage(); loadDestroy() }
const destroyStatusOptions = [
  { label: '全部申请', value: 'ALL' },
  { label: '待复核', value: 'PENDING' },
  { label: '已双签', value: 'APPROVED' },
  { label: '已驳回', value: 'REJECTED' },
]
const selectedDestroyId = ref(null)
const selectedDestroy = computed(() => destroys.value.find((row) => String(row.id) === String(selectedDestroyId.value)) || null)
const selectedDestroyArchiveRows = computed(() => destroyArchiveIds(selectedDestroy.value).map(findArchiveRow).filter(Boolean))
const selectedDestroyExpiry = computed(() => destroyExpiryState(selectedDestroyArchiveRows.value, destroyArchiveIds(selectedDestroy.value).length))
const selectedDestroyAppraisalIssue = computed(() => {
  const ids = destroyArchiveIds(selectedDestroy.value)
  if (!ids.length || selectedDestroyArchiveRows.value.length < ids.length) return '档案目录待核对，无法确认价值研判结论'
  return selectedDestroyArchiveRows.value.map(row => destroyAppraisalIssue(row.id)).find(Boolean) || ''
})
const destroyReceiptState = ref({})
const selectedDestroyReceipt = computed(() => destroyReceiptState.value[String(selectedDestroy.value?.id)] || null)
const destroySummary = computed(() => ({
  pending: destroys.value.filter((row) => isDestroyPending(row)).length,
  approved: destroys.value.filter((row) => row.approvalStatus === 'APPROVED' && !row.destroyedAt).length,
  destroyed: destroys.value.filter((row) => !!row.destroyedAt).length,
}))
const selectedDestroyConditions = computed(() => {
  const row = selectedDestroy.value
  if (!row) return []
  const signed = row.approvalStatus === 'APPROVED' && !!row.secondApproverId
  const receipt = selectedDestroyReceipt.value
  return [
    { label: '保管期限', state: selectedDestroyExpiry.value.state === 'expired' ? 'done' : 'blocked', value: selectedDestroyExpiry.value.label },
    { label: '价值研判', state: selectedDestroyAppraisalIssue.value ? 'blocked' : 'done', value: selectedDestroyAppraisalIssue.value || '最新结论为销毁' },
    { label: '双人复核', state: signed ? 'done' : row.approvalStatus === 'REJECTED' ? 'blocked' : 'waiting', value: signed ? '两名不同复核人已签署' : row.approverId ? '第一签已留痕，等待第二人' : '等待复核签署' },
    { label: '监销回执', state: receipt?.ready ? 'done' : 'waiting', value: receipt?.error ? '回执状态读取失败' : receipt?.ready ? '方案与回执已齐备' : receipt?.loading ? '正在核对监销记录' : '尚未确认回执齐备' },
    { label: '执行结果', state: row.destroyedAt ? 'done' : 'waiting', value: row.destroyedAt ? `已于 ${formatDateTime(row.destroyedAt)} 执行` : '条件齐备后另行确认执行' },
  ]
})
const destroyCreateBlocked = computed(() => !selectedDestroyArchives.value.length || !!destroyFormIssue.value)
const destroyFormIssue = computed(() => selectedDestroyArchives.value.map(destroyArchiveIssue).find(Boolean) || '')
// 当前登录用户（身份来自 JWT claims，见 api/http.js 的 store）
const currentUserId = computed(() => store.user?.userId ?? store.user?.id ?? 0)
const currentUserName = computed(() => store.user?.realName || store.user?.nickName || store.user?.username || store.user?.userName || '当前用户')

// 档案选择器
const dlgPicker = ref(false)
const pickerMode = ref('single')
const pickerPurpose = ref('access')
const pickerSearch = ref('')
const pickerTypeFilter = ref('')
const filteredArchives = ref([])
// 选择器独立数据源（主表格已分页，当前页不再是全集；打开弹窗时按需拉取）
const pickerSource = ref([])
const pickerSingleId = ref(null)
const pickerMultiSelection = ref([])
const pickerTable = ref(null)

const dlgAccess = ref(false)
// 密级调整（R05）
const dlgSecurity = ref(false)
const securityArchive = ref(null)
const securityForm = ref({ level: 'INTERNAL', reason: '' })
const securityChanges = ref([])
const securityLoading = ref(false)
const securitySubmitting = ref(false)
const canManageSecurity = computed(() => hasPerm('compliance:archive:security'))
const securityLevelOptions = [
  { code: 'PUBLIC', name: '公开' },
  { code: 'INTERNAL', name: '内部' },
  { code: 'CONFIDENTIAL', name: '秘密' },
  { code: 'SECRET', name: '机密' },
]
const accForm = ref({ archiveId: null, accessType: 'READ', accessMedium: 'ELECTRONIC', reason: '' })
const selectedArchiveLabel = computed(() => {
  if (!accForm.value.archiveId) return ''
  const row = findArchiveRow(accForm.value.archiveId)
  if (!row) return '档案信息待同步'
  return `${archiveDisplayTitle(row)} · ${archiveLabel(accForm.value.archiveId, row)}`
})
const accessFormArchive = computed(() => findArchiveRow(accForm.value.archiveId))

// 销毁申请
const dlgDestroy = ref(false)
const destroyReason = ref('')
const selectedDestroyArchives = ref([])
const destroyAppraisals = ref({})
const destroyAppraisalLoading = ref({})
const destroyAppraisalErrors = ref({})

const dlgAppraisal = ref(false)
const appraisalArchive = ref(null)
const appraisalForm = ref({ decision: 'DESTROY', opinion: '', extendYears: 5 })
const appraisalHistory = ref([])
const appraisalLoading = ref(false)
const appraisalError = ref('')
const appraisalIssue = computed(() => {
  const archive = appraisalArchive.value
  if (!archive) return ''
  const issue = archiveDestructionExpiryIssue(archive)
  if (issue) return issue
  return destroyAppraisalErrors.value[String(archive.id)] || ''
})
const appraisalCanSubmit = computed(() => Boolean(canCreateDestroy.value && appraisalArchive.value
  && !appraisalIssue.value && appraisalForm.value.opinion.trim()
  && (!['RETAIN'].includes(appraisalForm.value.decision)
    || (Number.isInteger(appraisalForm.value.extendYears) && appraisalForm.value.extendYears >= 1 && appraisalForm.value.extendYears <= 30))
  && !busy('appraisal-save')))

// 凭证归档
const dlgArchive = ref(false)
const arForm = ref({
  billIds: [], archiveType: 'EXPENSE', carrierType: 'PAPER',
  archiveYear: new Date().getFullYear(), archivePeriod: '', retentionPeriod: 10,
})

/** 卷内件清单的增删＝写动作，与服务端同一个码；无该码只读，不给假入口 */
const canEditVolume = computed(() => hasPerm('compliance:archive:create'))
/** 完整性校验与四性检测都会写结论（integrity_status / 检测记录），按服务端同款写码门控 */
const canRunLibraryCheck = computed(() => hasPerm('compliance:archive:create'))
// 以下四个＝各页签写动作的服务端同款码：本岗没有就不要渲染按钮，不要等点了才吃「缺少权限」红字。
const canRunArchive = computed(() => hasPerm('compliance:archive:archive'))
const canRequestAccess = computed(() => hasPerm('compliance:archiveaccess:request'))
const canCreateDestroy = computed(() => hasPerm('compliance:archivedestroy:create'))
const canApproveDestroy = computed(() => hasPerm('compliance:archivedestroy:approve'))
const canExecuteDestroy = computed(() => hasPerm('compliance:archivedestroy:execute'))
/** 审批/授予入口按服务端同款权限码门控：无 compliance:archiveaccess:approve 的人不应看到按钮 */
const canApproveAccess = computed(() => hasPerm('compliance:archiveaccess:approve'))
/** 归档审批（本机）：无 compliance:archive:approve 只读看结论，不渲染签署按钮 */
const canApproveArchive = computed(() => hasPerm('compliance:archive:approve'))

// 校验规则唯一规则＝中央登记表（useFormRules）；页面不再本地手写规则对象
const accessFormRef = ref(null)
const destroyFormRef = ref(null)
const archiveFormRef = ref(null)
const { rules: accessRules } = useFormRules('ARCHIVE_ACCESS')
const { rules: destroyRules } = useFormRules('ARCHIVE_DESTROY')
const { rules: archiveFormRules } = useFormRules('ARCHIVE_CREATE')
const { submit: guardAccess } = useSubmitGuard(accessFormRef)
const { submit: guardDestroy } = useSubmitGuard(destroyFormRef)
const { submit: guardArchive } = useSubmitGuard(archiveFormRef)
// 销毁档案是选择器（非表单控件），把已选 ID 映射进模型，prop="archiveIds" 才解析得到
const destroyModel = computed(() => ({
  archiveIds: selectedDestroyArchives.value.map((a) => a.id),
  destroyReason: destroyReason.value,
}))

/**
 * 假失败＋重复起流程：长耗时写动作（起流程类）在途锁。
 * 提交在飞或慢响应窗口里连点两次，会把同一批档案起两条流程（前端 20s 断连时，
 * archive-destroy/create 服务端其实已建 wf_instance）；useSubmitGuard 只管必填校验、无在途态，
 * 这里按「动作＋对象」维度补上：整批动作（销毁申请）一个 key，逐行动作（执行归档/执行销毁）每行一个 key。
 */
const inFlight = reactive({})
const busy = (key) => !!inFlight[key]

async function openSecurity(row) {
  securityArchive.value = row
  securityForm.value = { level: row.securityLevel || 'INTERNAL', reason: '' }
  securityChanges.value = []
  dlgSecurity.value = true
  securityLoading.value = true
  try {
    securityChanges.value = await securityApi.changes(row.id) || []
  } catch {
    securityChanges.value = []
  } finally {
    securityLoading.value = false
  }
}
async function submitSecurity() {
  if (!securityArchive.value) return
  if (!securityForm.value.reason || securityForm.value.reason.trim().length < 5) {
    ElMessage.warning('调整密级必须填写原因（至少 5 个字）')
    return
  }
  securitySubmitting.value = true
  try {
    await securityApi.updateArchive(securityArchive.value.id, securityForm.value)
    ElMessage.success('密级已调整')
    securityArchive.value.securityLevel = securityForm.value.level
    securityForm.value.reason = ''
    securityChanges.value = await securityApi.changes(securityArchive.value.id) || []
    await loadArchive()
  } finally {
    securitySubmitting.value = false
  }
}
async function runLocked(key, fn) {
  if (inFlight[key]) return
  inFlight[key] = true
  try { return await fn() } finally { inFlight[key] = false }
}

const batchFilingIds = ref([])
const batchLibraryIds = ref([])
const filingAllSelected = computed(() => archives.value.length > 0 && batchFilingIds.value.length === archives.value.length)
const filingSomeSelected = computed(() => batchFilingIds.value.length > 0 && !filingAllSelected.value)
const libraryAllSelected = computed(() => archives.value.length > 0 && batchLibraryIds.value.length === archives.value.length)
const librarySomeSelected = computed(() => batchLibraryIds.value.length > 0 && !libraryAllSelected.value)
const batchBusy = computed(() => ['archive', 'export', 'print', 'move'].some((action) => busy(`batch-${action}`)))

function isBatchSelected(scope, id) {
  const selected = scope === 'filing' ? batchFilingIds.value : batchLibraryIds.value
  return selected.some((selectedId) => String(selectedId) === String(id))
}

function toggleBatchRow(scope, row, checked) {
  const selected = scope === 'filing' ? batchFilingIds : batchLibraryIds
  const others = selected.value.filter((id) => String(id) !== String(row.id))
  selected.value = checked ? [...others, row.id] : others
}

function setBatchSelection(scope, checked) {
  const selected = scope === 'filing' ? batchFilingIds : batchLibraryIds
  selected.value = checked ? archives.value.map((row) => row.id) : []
}

function clearBatchSelection(scope) {
  const selected = scope === 'filing' ? batchFilingIds : batchLibraryIds
  selected.value = []
}

const batchResultVisible = ref(false)
const batchResultAction = ref('')
const batchResultRows = ref([])
const batchFailuresOnly = ref(false)
const batchResultSuccess = computed(() => batchResultRows.value.filter((row) => row.success).length)
const batchResultFailed = computed(() => batchResultRows.value.length - batchResultSuccess.value)
const visibleBatchResultRows = computed(() => batchFailuresOnly.value
  ? batchResultRows.value.filter((row) => !row.success)
  : batchResultRows.value)
const batchResultTitle = computed(() => ({
  archive: '批量归档结果', export: '批量导出结果', print: '批量打印结果', move: '批量移库结果',
}[batchResultAction.value] || '批量处理结果'))

const dlgBatchPrint = ref(false)
const batchPrintForm = reactive({ printType: 'ARCHIVE_COVER', copies: 1 })
const batchPrintTypeLabel = computed(() => PRINT_TYPES.find((item) => item.value === batchPrintForm.printType)?.label || '打印预览')
const dlgBatchMove = ref(false)
const batchMoveForm = reactive({ fromParty: '档案室', toParty: '', newBoxId: null, remark: '' })
const batchBoxes = ref([])
const batchBoxesLoading = ref(false)
const availableBatchBoxes = computed(() => batchBoxes.value.filter((box) => box.shelfCode && !['SEALED', 'DESTROYED'].includes(box.status)))
const batchPreviewVisible = ref(false)
const batchPreviewLoading = ref(false)
const batchPreviewData = ref(null)
const batchPreviewTitle = ref('打印预览')
const batchPrintDocuments = ref([])
const batchPrinting = ref(false)

function openBatchPrint() {
  if (!batchLibraryIds.value.length || busy('batch-print')) return
  dlgBatchPrint.value = true
}

async function openBatchMove() {
  if (!batchLibraryIds.value.length || busy('batch-move')) return
  batchMoveForm.newBoxId = null
  batchMoveForm.toParty = ''
  batchMoveForm.remark = ''
  dlgBatchMove.value = true
  batchBoxesLoading.value = true
  try {
    batchBoxes.value = await shelfApi.boxes() || []
  } catch (e) {
    batchBoxes.value = []
    ElMessage.error(e?.message || '档案盒列表读取失败')
  } finally {
    batchBoxesLoading.value = false
  }
}

async function runBatch(action) {
  const scope = action === 'archive' ? 'filing' : 'library'
  const selectedIds = scope === 'filing' ? batchFilingIds.value : batchLibraryIds.value
  const selectedRows = archives.value.filter((row) => selectedIds.some((id) => String(id) === String(row.id)))
  if (!selectedIds.length || selectedRows.length !== selectedIds.length) {
    ElMessage.warning('当前页选择已变化，请重新勾选档案')
    return
  }
  if (action === 'move' && (!batchMoveForm.fromParty.trim() || !batchMoveForm.toParty.trim())) {
    ElMessage.warning('请填写交出方和接收方')
    return
  }
  if (action === 'archive') {
    try {
      await ElMessageBox.confirm(`将对已选 ${selectedIds.length} 卷逐卷执行原有归档校验并发起审批，失败项会单独列出。`, '批量归档', { type: 'warning' })
    } catch { return }
  }
  await runLocked(`batch-${action}`, async () => {
    try {
      const ids = selectedRows.map((row) => row.id)
      let result
      if (action === 'archive') result = await archiveApi.batchArchive(ids)
      else if (action === 'export') result = await archiveApi.batchExport(ids)
      else if (action === 'print') result = await archiveApi.batchPrint(ids, batchPrintForm.printType, batchPrintForm.copies)
      else result = await archiveApi.batchMove({
        archiveIds: ids,
        fromParty: batchMoveForm.fromParty.trim(),
        toParty: batchMoveForm.toParty.trim(),
        newBoxId: batchMoveForm.newBoxId,
        remark: batchMoveForm.remark.trim() || null,
      })
      dlgBatchPrint.value = false
      dlgBatchMove.value = false
      showBatchResult(action, result?.items || [], selectedRows)
      if (action === 'export') downloadBatchCsv(result?.items || [])
      clearBatchSelection(scope)
      if (action === 'archive' || action === 'move') await loadArchive()
    } catch (e) {
      ElMessage.error(e?.message || '批量操作失败，请稍后重试')
    }
  })
}

function showBatchResult(action, items, selectedRows) {
  batchResultAction.value = action
  batchFailuresOnly.value = false
  batchResultRows.value = items.map((item) => {
    const source = selectedRows.find((row) => String(row.id) === String(item.id)) || {}
    const data = item.data || {}
    return {
      ...item,
      title: data.title || source.title || '档案信息待同步',
      archiveNo: data.archiveNo || source.archiveNo || source.archiveCode || archiveRealNo(source),
    }
  })
  batchResultVisible.value = true
}

function batchResultMessage(row) {
  if (!row.success) return row.message || '该卷处理失败'
  if (batchResultAction.value === 'archive') return '归档审批已发起'
  if (batchResultAction.value === 'export') return '目录已读取并计入导出文件'
  if (batchResultAction.value === 'print') return `打印批次 ${row.data || '待同步'}`
  return `交接单已生成：${row.data || '待同步'}`
}

function downloadBatchCsv(items) {
  const rows = items.filter((item) => item.success && item.data).map((item) => item.data)
  if (!rows.length) { ElMessage.warning('没有可导出的档案'); return }
  const cols = [
    { label: '档案编号', get: (row) => row.archiveNo },
    { label: '题名', get: (row) => row.title },
    { label: '关联单据', get: (row) => row.refNo },
    { label: '类型', get: (row) => archiveTypeLabel(row.archiveType) },
    { label: '年度', get: (row) => row.archiveYear },
    { label: '期间', get: (row) => row.archivePeriod },
    { label: '保管期限', get: (row) => row.retentionYears },
    { label: '状态', get: (row) => archStatusLabel(row.archiveStatus) },
    { label: '完整性', get: (row) => integrityLabel(row.integrityStatus) },
    { label: '立卷时间', get: (row) => formatDateTime(row.filingTime) },
  ]
  const cell = (value) => {
    if (value === null || value === undefined) return ''
    let text = String(value)
    if (/^[=+\-@\t\r]/.test(text)) text = `'${text}`
    return /[,"\r\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
  }
  const csv = '\ufeff' + [cols.map((col) => col.label).join(','),
    ...rows.map((row) => cols.map((col) => cell(col.get(row))).join(','))].join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = `批量档案目录_${new Date().toISOString().slice(0, 10)}.csv`
  anchor.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
  ElMessage.success(`已导出 ${rows.length} 卷档案目录`)
}

async function locateBatchResult(row) {
  batchResultVisible.value = false
  const keyword = row.archiveNo || row.title
  if (keyword && keyword !== '档案信息待同步') {
    archQ.keyword = keyword
    pagerArchive.resetPage()
    await loadArchive()
  }
  const target = archives.value.find((archive) => String(archive.id) === String(row.id))
  if (!target) { ElMessage.warning('该卷不在当前工作区，请按档案号另行检索'); return }
  if (isLibrary.value) await selectLibraryVolume(target)
  else await selectFilingVolume(target)
}

async function previewBatchPrint(row) {
  batchPreviewVisible.value = true
  batchPreviewLoading.value = true
  batchPreviewData.value = null
  batchPreviewTitle.value = `${row.title || '档案'} · 打印预览`
  try {
    batchPreviewData.value = await lifecycleApi.printData(row.id)
  } catch (e) {
    ElMessage.error(e?.message || '打印内容读取失败')
  } finally {
    batchPreviewLoading.value = false
  }
}

async function printAllSuccessful() {
  if (batchPrinting.value || batchResultAction.value !== 'print') return
  const successful = batchResultRows.value.filter((row) => row.success)
  if (!successful.length) { ElMessage.warning('没有可打印的档案'); return }
  batchPrinting.value = true
  try {
    const documents = []
    for (const row of successful) {
      documents.push({ id: row.id, data: await lifecycleApi.printData(row.id) })
    }
    batchPrintDocuments.value = documents
    await nextTick()
    window.print()
  } catch (e) {
    ElMessage.error(e?.message || '打印内容读取失败，请重试')
  } finally {
    batchPrinting.value = false
  }
}

/**
 * 列表一律以业务编号定位，不要内部主键上屏。
 * 若只显示内部主键，历史档案会退化成无业务含义的数字：
 * 档案分页出参是裸实体 OpArchive（billNo 可能为空），
 * ⇒ 这列可能永远显示主键。单号其实一直在 ref_no 里（ArchiveService.fillCatalogFromSourceBill）。
 */
function billRefText(row) {
  return row.billNo || row.refNo || '—'
}

function accessTag(s) { return STATUS_TYPE[s] || 'info' }
function accessStatusLabel(s) { return STATUS_LABEL[s] || s || '未知' }

/**
 * 后端对 access_type 无白名单（历史接口写入过 VIEW 等越词值），故未知值原样显示，不并入「复制」。
 * VIEW 是历史接口经 /request 写入的值（申请弹窗只会产生 READ/COPY），语义与 READ 同为线上查阅；
 * 名称表缺这个键就会把英文码直出到列表，且 tag 取空串触发 ElementPlus 校验告警。
 */
function accessTypeLabel(t) { return ({ READ: '查阅', VIEW: '查阅', COPY: '复制副本' })[t] || t || '—' }
function accessTypeTag(t) { return t === 'COPY' ? 'warning' : 'info' }

function destroyTag(row) {
  if (row?.destroyedAt) return 'danger'
  if (row?.approvalStatus === 'APPROVED') return 'success'
  if (row?.approvalStatus === 'REJECTED') return 'danger'
  return 'warning'
}
function isDestroyPending(row) {
  return !row?.destroyedAt && (row?.approvalStatus === 'PENDING' || row?.approvalStatus == null)
}
function destroyStatusLabel(row) {
  if (row?.destroyedAt) return '已执行销毁'
  if (row?.approvalStatus === 'APPROVED') return '双签完成'
  if (row?.approvalStatus === 'REJECTED') return '已驳回'
  if (row?.approverId) return '待第二人复核'
  return '待首签'
}
function destroyVolumeLabel(row) {
  const count = destroyArchiveIds(row).length
  if (row?.destroyedAt) return `${count} 卷已销毁`
  if (row?.approvalStatus === 'APPROVED') return `${count} 卷待销毁`
  if (row?.approvalStatus === 'REJECTED') return `${count} 卷随单驳回`
  return `${count} 卷待鉴定`
}

function archTag(s) { return s === BillStatus.ARCHIVED ? 'success' : s === 'DISPOSED' ? 'danger' : 'warning' }
function archStatusLabel(s) { return ({ ARCHIVED: '已归档', ARCHIVING: '归档中', DISPOSED: '已销毁', PENDING: '待归档' })[s] || s || '未知' }

function integrityTag(s) { return s === 'VERIFIED' ? 'success' : s === 'MISMATCH' ? 'danger' : s === 'UNVERIFIABLE' ? 'warning' : 'info' }
// 销毁最终状态 NOT_APPLICABLE 独立成像（已按制度销毁 ⇒ 完整性"不适用"），
// 不再与真实篡改的 MISMATCH 混成同一个"不一致"标记
// UNVERIFIABLE（历史档案未固化哈希，无法校验）独立成像，不再冒充"被篡改"
function integrityLabel(s) {
  if (s === 'NOT_APPLICABLE') return '不适用（已销毁）'
  if (s === 'UNVERIFIABLE') return '无法校验（未固化哈希）'
  return s === 'VERIFIED' ? '已校验' : s === 'MISMATCH' ? '不一致' : '未校验'
}

function archiveTypeLabel(t) { return archiveTypeOptions.value[t] || t || '—' }
function archiveTypeTag(t) { return ({ BILL: 'info', VOUCHER: 'info', EXPENSE: '', PAYMENT: 'success', CONTRACT: 'warning', INVOICE: 'danger' })[t] || 'info' }

/**
 * 档案目录缓存：调阅记录表与销毁申请表上只有裸 archive_id，「档案编码」列只能拿
 * archives（＝凭证归档 tab 的<b>当前页</b>，别的 tab 根本不加载它）本地 join，
 * 于是恒退化成「#12」——列上拿不到真档案号，「档案编码列全空」在调阅/销毁两页都是这个形态。
 * 故按需拉一次档案目录（与选择器同一端点、同一份数据）作为回落源。
 */
const archiveDir = ref([])
// 目录只尝试拉一次：无 compliance:archive:list 的人反复切 tab 会反复吃权限报错
let archiveDirTried = false

async function ensureArchiveDir() {
  if (archiveDir.value.length || archiveDirTried) return
  archiveDirTried = true
  await refreshPickerSource()
}

/** 按档案主键找目录行（跨 tab 可用；archives 只覆盖当前页，目录缓存覆盖首 200 卷，取不到返回 null） */
function findArchiveRow(id) {
  if (id === null || id === undefined || id === '') return null
  const k = String(id)
  return archives.value.find((x) => String(x.id) === k)
    || archiveDir.value.find((x) => String(x.id) === k)
    || null
}

/**
 * 沿用「取<b>真档案号</b>的唯一规则」。
 * 优先序 archive_no → archive_code（184 已把它做成编号镜像，老卷仍 NULL）→ 目录回落；
 * 全都取不到时返回<b>空串</b>，由调用方整段不显号——绝不再把 null/undefined 拼进文案。
 */
function archiveRealNo(row) {
  if (!row) return ''
  const direct = row.archiveNo || row.archiveCode
  if (direct) return String(direct)
  const hit = findArchiveRow(row.archiveId ?? row.id)
  return hit && (hit.archiveNo || hit.archiveCode) ? String(hit.archiveNo || hit.archiveCode) : ''
}

/** 确认框用档案号或题名定位；两者缺失时只说明状态，不暴露内部主键。 */
function archiveSubject(row) {
  const title = archiveDisplayTitle(row)
  if (archiveRealNo(row)) return `档案「${archiveRealNo(row)}」`
  if (title && title !== '档案名称待同步') return `档案「${title}」`
  return '该档案（档案编号尚未生成）'
}

function archiveLabel(id, row) {
  return archiveRealNo(row || findArchiveRow(id)) || '档案号待同步'
}

function archiveDisplayTitle(row) {
  const archive = row || findArchiveRow(row?.archiveId ?? row?.id)
  return archive?.title || archive?.archiveName || archive?.archiveTitle
    || archiveRealNo(archive) || '档案名称待同步'
}

/** 姓名优先使用后端回填字段；缺失时显示同步状态。 */
function personLabel(name, id) {
  return name || (id ? '人员信息待同步' : '—')
}

/** 工号列默认隐藏，勾出才显示（同一开关管调阅与销毁两张表） */
const showUserNameCols = ref(false)

/** 无公司字典时只显示已同步的保管位置，不把单位主键当作名称。 */
function paperKeeperText(row) {
  return row.paperLocation || '保管单位待同步'
}

function destroyArchiveIds(row) {
  let ids = row?.archiveIds ?? row
  if (typeof ids === 'string') {
    try { ids = JSON.parse(ids) } catch { ids = ids.split(',') }
  }
  if (!Array.isArray(ids)) return []
  return ids.map(value => Number(value)).filter(value => Number.isSafeInteger(value) && value > 0)
}

function destroyArchiveTitle(id) {
  return archiveDisplayTitle(findArchiveRow(id))
}

function destroyAppraisalIssue(id) {
  const key = String(id)
  if (destroyAppraisalLoading.value[key]) return '正在核对最新价值研判结论'
  if (destroyAppraisalErrors.value[key]) return destroyAppraisalErrors.value[key]
  const latest = destroyAppraisals.value[key]?.[0]
  if (!latest) return '尚未完成到期价值研判，请先填写意见并选择销毁或续存'
  if (latest.decision !== 'DESTROY') return '最新价值研判结论为续存，禁止申请或执行销毁'
  return ''
}

function archiveDestructionExpiryIssue(archive) {
  if (!archive) return '档案目录信息缺失，请重新选择'
  if (archive.archiveStatus === 'DISPOSED' || archive.status === 'DESTROYED') return '该档案已销毁，不可重复申请'
  if (!archive.destroyDate) return '未设置到期销毁日期，禁止销毁'
  const expiry = new Date(`${archive.destroyDate}T00:00:00`)
  if (Number.isNaN(expiry.getTime())) return '到期销毁日期格式无效'
  if (expiry.getTime() > Date.now()) return `保管期至 ${formatDate(archive.destroyDate)} 尚未届满`
  return ''
}

function destroyArchiveIssue(archive) {
  if (!archive) return '档案目录信息缺失，请重新选择'
  return archiveDestructionExpiryIssue(archive) || destroyAppraisalIssue(archive.id)
}

async function loadArchiveAppraisals(archiveId, target = 'destroy') {
  if (!archiveId) return []
  const key = String(archiveId)
  if (!hasPerm('compliance:archivedestroy:list')) {
    const message = '当前账号没有销毁台账读取权限，无法核对价值研判结论'
    if (target === 'appraisal') appraisalError.value = message
    else destroyAppraisalErrors.value[key] = message
    return []
  }
  if (target === 'appraisal') {
    appraisalLoading.value = true
    appraisalError.value = ''
  } else {
    destroyAppraisalLoading.value[key] = true
    destroyAppraisalErrors.value[key] = ''
  }
  try {
    const rows = await archiveDestroyApi.appraisals(archiveId)
    const list = (Array.isArray(rows) ? rows : []).slice().sort((a, b) => Number(b.id) - Number(a.id))
    if (target === 'appraisal') appraisalHistory.value = list
    else destroyAppraisals.value[key] = list
    return list
  } catch (e) {
    const message = e.message || '价值研判记录读取失败'
    if (target === 'appraisal') appraisalError.value = message
    else destroyAppraisalErrors.value[key] = message
    return []
  } finally {
    if (target === 'appraisal') appraisalLoading.value = false
    else delete destroyAppraisalLoading.value[key]
  }
}

async function refreshDestroyAppraisals(rows) {
  await Promise.all(rows.filter(Boolean).map(row => loadArchiveAppraisals(row.id)))
}

function openAppraisal(archive = null) {
  appraisalArchive.value = archive || null
  appraisalForm.value = { decision: 'DESTROY', opinion: '', extendYears: 5 }
  appraisalHistory.value = []
  appraisalError.value = ''
  dlgAppraisal.value = true
  if (archive) loadArchiveAppraisals(archive.id, 'appraisal')
}

async function saveAppraisal() {
  if (!appraisalCanSubmit.value) return
  await runLocked('appraisal-save', async () => {
    const archive = appraisalArchive.value
    try {
      const result = await archiveDestroyApi.appraise(archive.id, {
        decision: appraisalForm.value.decision,
        opinion: appraisalForm.value.opinion.trim(),
        extendYears: appraisalForm.value.decision === 'RETAIN' ? appraisalForm.value.extendYears : null,
      })
      if (result?.newDestroyDate) archive.destroyDate = result.newDestroyDate
      const directoryRow = findArchiveRow(archive.id)
      if (directoryRow && result?.newDestroyDate) directoryRow.destroyDate = result.newDestroyDate
      destroyAppraisals.value[String(archive.id)] = result
        ? [result, ...appraisalHistory.value.filter(row => row.id !== result.id)]
        : appraisalHistory.value
      await loadArchiveAppraisals(archive.id, 'appraisal')
      ElMessage.success(appraisalForm.value.decision === 'RETAIN' ? '续存结论已登记，到期日已顺延，未执行销毁申请已作废' : '销毁结论已登记，可继续发起销毁申请')
      dlgAppraisal.value = false
      try { await loadDestroy(true) } catch { ElMessage.warning('研判已登记，销毁列表回读失败，请刷新核对') }
    } catch (e) { ElMessage.error(e.message) }
  })
}

function destroyDateLabel(id) {
  const date = findArchiveRow(id)?.destroyDate
  return date ? `保管期至 ${formatDate(date)}` : '到期日待核对'
}

function destroyExpiryState(rows, total) {
  if (!total) return { state: 'unknown', label: '未关联有效档案' }
  if (rows.length < total) return { state: 'unknown', label: '部分档案目录待核对' }
  const missing = rows.find(row => !row.destroyDate)
  if (missing) return { state: 'blocked', label: '未设置到期销毁日期，禁止销毁' }
  const issues = rows.map((row) => {
    const expiry = new Date(`${row.destroyDate}T00:00:00`)
    if (Number.isNaN(expiry.getTime())) return '到期销毁日期格式无效'
    if (expiry.getTime() > Date.now()) return `保管期至 ${formatDate(row.destroyDate)} 尚未届满`
    return ''
  }).filter(Boolean)
  if (issues.length) return { state: 'blocked', label: issues[0] }
  const dates = rows.map(row => row.destroyDate).sort()
  return { state: 'expired', label: `均已届满（最近到期 ${formatDate(dates.at(-1))}）` }
}

function archiveNamesFromIds(ids) {
  // 后端 archive_ids 落的是 JSON 字符串（"[12,24]"），不是数组——只判 Array.isArray 会让本列恒为「—」。
  let list = ids
  if (typeof list === 'string') {
    try { list = JSON.parse(list) } catch { list = list.split(',') }
  }
  if (!Array.isArray(list)) return []
  return list.filter((v) => v !== null && v !== undefined && v !== '').map((id) => {
    return archiveLabel(id)
  })
}

// 档案选择器
async function openArchivePicker(mode, purpose = mode === 'multi' ? 'destroy' : 'access') {
  pickerMode.value = mode
  pickerPurpose.value = purpose
  pickerSearch.value = ''
  pickerTypeFilter.value = ''
  pickerSingleId.value = purpose === 'appraisal' ? appraisalArchive.value?.id || null : accForm.value.archiveId || null
  pickerMultiSelection.value = [...selectedDestroyArchives.value]
  await refreshPickerSource()
  filterArchives()
  dlgPicker.value = true
  // 恢复多选选中状态
  if (mode === 'multi' && pickerTable.value) {
    setTimeout(() => {
      filteredArchives.value.forEach((row) => {
        if (selectedDestroyArchives.value.find((x) => x.id === row.id)) {
          pickerTable.value.toggleRowSelection(row, true)
        }
      })
    }, 100)
  }
}

async function filterArchives() {
  const kw = (pickerSearch.value || '').trim()
  if (kw) {
    try {
      const params = { pageNum: 1, pageSize: 50, keyword: kw, fullText: true }
      if (pickerTypeFilter.value) params.archiveType = pickerTypeFilter.value
      const res = await archiveApi.page(params)
      const hits = (res && res.list) || []
      filteredArchives.value = hits
      const known = {}
      archiveDir.value.forEach((x) => { known[String(x.id)] = true })
      archiveDir.value = archiveDir.value.concat(hits.filter((x) => !known[String(x.id)]))
    } catch (e) {
      filteredArchives.value = []
    }
    return
  }
  let list = pickerSource.value
  if (pickerTypeFilter.value) {
    list = list.filter((a) => a.archiveType === pickerTypeFilter.value)
  }
  filteredArchives.value = list
}

// 打开选择器时按需拉取归档目录（原逻辑复用主表格全量数据，分页后需独立拉取）
async function refreshPickerSource() {
  try {
    const res = await archiveApi.page({ pageNum: 1, pageSize: 200 })
    pickerSource.value = res.list || []
  } catch (e) { pickerSource.value = archives.value }
  // 同一份目录也供调阅/销毁两张表的「档案编码」列回落使用（它们只有裸 archive_id）
  archiveDir.value = pickerSource.value
}

function onPickerSelection(rows) {
  pickerMultiSelection.value = rows
}

function onPickerRowClick(row) {
  if (pickerMode.value === 'single') {
    pickerSingleId.value = row.id
  }
}

async function confirmPicker() {
  if (pickerMode.value === 'single') {
    const row = filteredArchives.value.find(item => String(item.id) === String(pickerSingleId.value)) || findArchiveRow(pickerSingleId.value)
    if (!row) { ElMessage.warning(t('archive.main.Please')); return }
    pickerSingleId.value = String(row.id)
    if (pickerPurpose.value === 'appraisal') {
      appraisalArchive.value = row || null
      appraisalHistory.value = []
      appraisalError.value = ''
      if (row) await loadArchiveAppraisals(row.id, 'appraisal')
    } else {
      accForm.value.archiveId = pickerSingleId.value
    }
  } else {
    if (!pickerMultiSelection.value.length) { ElMessage.warning(t('archive.main.Select')); return }
    selectedDestroyArchives.value = [...pickerMultiSelection.value]
    await refreshDestroyAppraisals(selectedDestroyArchives.value)
  }
  dlgPicker.value = false
}

function removeDestroyArchive(id) {
  selectedDestroyArchives.value = selectedDestroyArchives.value.filter((x) => x.id !== id)
}

// 档案调阅
function accessArchiveTitle(row) {
  return row?.archiveTitle || row?.title || row?.archiveName || archiveDisplayTitle(findArchiveRow(row?.archiveId))
}

function accessArchiveYear(row) {
  return findArchiveRow(row?.archiveId)?.archiveYear || ''
}

function canReadAccessRow(row) {
  // 批准只是“该不该放”，授予才是“现在可以放”：闸门落在 grantedAt，不再用 accessedAt 判可读
  if (!row || row.approvalStatus !== 'APPROVED' || !row.grantedAt || row.accessMedium === 'PHYSICAL') return false
  if (!hasPerm('compliance:archiveaccess:request')) return false
  return String(row.requesterId) === String(currentUserId.value) || hasPerm('compliance:archive:list')
}

function accessPermissionTitle(row) {
  if (row.approvalStatus === 'PENDING') return '审批前不开放档案内容'
  if (row.approvalStatus === 'REJECTED') return '申请已驳回，不开放档案内容'
  if (row.accessMedium === 'PHYSICAL') return '实物调阅按纸质案卷办理'
  if (!row.grantedAt) return '已批准，等待授予访问'
  return canReadAccessRow(row) ? '仅限本次调阅范围' : '当前账号不在授权读取范围'
}

function accessPermissionText(row) {
  if (row.approvalStatus === 'PENDING') return '申请已进入审批流。批准前不展示卷内文件，也不产生取阅留痕。'
  if (row.approvalStatus === 'REJECTED') return row.approvalRemark
    ? `驳回原因：${row.approvalRemark}。如需查阅，请按原因补充材料后重新发起申请。`
    : '驳回结论已留痕。如需查阅，请核对理由后重新发起申请。'
  if (row.accessMedium === 'PHYSICAL') return '仅纸质载体可申请实物调阅；请凭申请编号到库位台核对并办理取还。'
  if (!row.grantedAt) return '审批已完成；档案岗【授予访问】后，申请人或档案复核人才能按申请查看卷内文件。'
  return canReadAccessRow(row)
    ? '只展示本申请所属案卷。申请内容、审批结论与档案目录均不可编辑。'
    : '只有申请人本人或持档案查看权限的复核人可读取，不因持有列表权限而扩大范围。'
}

async function setAccessStatus(status) {
  if (accessStatusFilter.value === status) return
  accessStatusFilter.value = status
  pagerAccess.resetPage()
  await loadAccess()
}

function selectAccess(row) {
  if (row) selectedAccessId.value = row.id
}

function syncAccessSelection() {
  if (!accesses.value.some((row) => String(row.id) === String(selectedAccessId.value))) {
    selectedAccessId.value = accesses.value[0]?.id || null
  }
}

async function loadAccess(quiet) {
  try {
    await pagerAccess.load(async ({ pageNum, pageSize }) => {
      const r = await archiveAccessApi.pendingPage({ pageNum, pageSize, status: accessStatusFilter.value, keyword: accessKeywords.value || undefined })
      accesses.value = r.list || []
      return { list: accesses.value, total: r.total || 0 }
    })
    await ensureArchiveDir()
    syncAccessSelection()
  } catch (e) {
    if (quiet !== true) ElMessage.error(e.message); else throw e
  }
}

function openAccess() {
  accForm.value = { archiveId: null, accessType: 'READ', accessMedium: 'ELECTRONIC', reason: '' }
  dlgAccess.value = true
}

async function saveAccess() {
  await guardAccess(async () => {
    await runLocked('access-create', async () => {
      try {
        const body = {
          archiveId: accForm.value.archiveId,
          accessType: accForm.value.accessType,
          accessMedium: accForm.value.accessMedium,
          reason: accForm.value.reason,
          requesterId: currentUserId.value,
        }
        await archiveAccessApi.request(body)
        ElMessage.success(t('archive.main.Retrieval'))
        dlgAccess.value = false
        accessStatusFilter.value = 'ALL'
        pagerAccess.resetPage()
        try {
          await loadAccess(true)
        } catch {
          ElMessage.warning(t('archive.main.Retrieval2'))
        }
      } catch (e) { ElMessage.error(e.message) }
    })
  })
}

async function approveAccess(row, approved) {
  let remark = ''
  if (!approved) {
    // 驳回必须留原因：原因会写入调阅时间线，申请人据此核对后重新发起。
    try {
      const { value } = await ElMessageBox.prompt('驳回后本次申请不再开放档案内容。请填写驳回原因，原因将写入审批时间线。', '驳回调阅申请', {
        type: 'warning',
        confirmButtonText: '确认驳回',
        cancelButtonText: '取消',
        inputType: 'textarea',
        inputPlaceholder: '如：调阅范围与审计事项不符，请补充说明后重新申请',
        inputValidator: (value) => (value && value.trim() ? true : '驳回原因不能为空'),
      })
      remark = (value || '').trim()
    } catch { return }
  }
  await runLocked('access-approve-' + row.id, async () => {
    try {
      await archiveAccessApi.approve(row.id, currentUserId.value, approved, remark)
      ElMessage.success(approved ? '调阅申请已批准' : '调阅申请已驳回')
      await loadAccess()
    } catch (e) { ElMessage.error(e.message) }
  })
}

async function grantAccess(row) {
  await runLocked('access-grant-' + row.id, async () => {
    try {
      await archiveAccessApi.grant(row.id)
      ElMessage.success(t('archive.main.Archive2'))
      await loadAccess()
    } catch (e) { ElMessage.error(e.message) }
  })
}

// 档案销毁
async function loadDestroy(quiet) {
  try {
    await pagerDestroy.load(async ({ pageNum, pageSize }) => {
      const r = await archiveDestroyApi.listPage({
        pageNum,
        pageSize,
        approvalStatus: destroyStatusFilter.value === 'ALL' ? undefined : destroyStatusFilter.value,
        keyword: destroyKeywords.value || undefined,
      })
      destroys.value = r.list || []
      return { list: destroys.value, total: r.total || 0 }
    })
    await ensureArchiveDir()
    syncDestroySelection()
    await loadDestroyReceipt(selectedDestroy.value)
    await refreshDestroyAppraisals(selectedDestroyArchiveRows.value)
  } catch (e) {
    if (quiet !== true) ElMessage.error(e.message)
    else throw e
  }
}

async function setDestroyStatus(status) {
  if (destroyStatusFilter.value === status) return
  destroyStatusFilter.value = status
  pagerDestroy.resetPage()
  await loadDestroy()
}

function selectDestroy(row) {
  if (!row) return
  selectedDestroyId.value = row.id
  loadDestroyReceipt(row)
  refreshDestroyAppraisals(destroyArchiveIds(row).map(findArchiveRow))
}

function syncDestroySelection() {
  if (!destroys.value.some(row => String(row.id) === String(selectedDestroyId.value))) {
    selectedDestroyId.value = destroys.value[0]?.id || null
  }
}

async function loadDestroyReceipt(row, force = false) {
  if (!row || row.approvalStatus !== 'APPROVED' || row.destroyedAt) return null
  const key = String(row.id)
  if (!force && !hasPerm('compliance:archive:list')) {
    destroyReceiptState.value[key] = { ready: false, loading: false, error: '待档案查看权核对监销回执' }
    return destroyReceiptState.value[key]
  }
  destroyReceiptState.value[key] = { ready: false, loading: true, error: '' }
  try {
    const result = await lifecycleApi.receiptReady(row.id)
    destroyReceiptState.value[key] = { ready: typeof result === 'boolean' ? result : !!result?.ready, loading: false, error: '' }
  } catch (e) {
    destroyReceiptState.value[key] = { ready: false, loading: false, error: e.message || '监销回执状态读取失败' }
  }
  return destroyReceiptState.value[key]
}

function openDestroy() {
  selectedDestroyArchives.value = []
  destroyReason.value = ''
  dlgDestroy.value = true
}

async function saveDestroy() {
  await guardDestroy(async () => {
    await runLocked('destroy-create', async () => {
      try {
        const ids = selectedDestroyArchives.value.map((archive) => archive.id)
        await archiveDestroyApi.create(ids, destroyReason.value, currentUserId.value)
        ElMessage.success('销毁申请已提交，进入双人复核流程')
        dlgDestroy.value = false
        destroyStatusFilter.value = 'ALL'
        pagerDestroy.resetPage()
        try {
          await loadDestroy(true)
        } catch {
          ElMessage.warning('申请已提交，列表回读失败，请刷新核对')
        }
      } catch (e) {
        if (e?.timeout) {
          dlgDestroy.value = false
          loadDestroy()
        } else {
          ElMessage.error(e.message)
        }
      }
    })
  })
}

async function approveDestroy(row, approved) {
  let remark = ''
  if (!approved) {
    // 驳回必须留原因（≥5 字），原因写入销毁单并在时间线展示
    try {
      const { value } = await ElMessageBox.prompt(
        '驳回后本次申请终止，不再进入监销与销毁环节。请填写驳回原因（至少 5 个字）。',
        '确认驳回销毁申请',
        {
          type: 'warning',
          confirmButtonText: '确认驳回',
          cancelButtonText: '取消',
          inputType: 'textarea',
          inputPlaceholder: '如：监销方案未落实，退回补充',
          inputValidator: (value) => (value && value.trim().length >= 5 ? true : '驳回原因至少 5 个字'),
        },
      )
      remark = (value || '').trim()
    } catch { return }
  }
  await runLocked('destroy-approve-' + row.id, async () => {
    try {
      await archiveDestroyApi.approve(row.id, currentUserId.value, approved, remark)
      ElMessage.success(approved ? '本次复核签署已留痕' : '销毁申请已驳回')
      await loadDestroy()
    } catch (e) {
      ElMessage.error(e.message)
    }
  })
}

async function executeDestroy(row) {
  await runLocked('destroy-execute-' + row.id, async () => {
    const receipt = await loadDestroyReceipt(row, true)
    if (!receipt?.ready) {
      ElMessage.warning(receipt?.error || '监销方案或销毁回执未齐备，不得执行销毁')
      return
    }
    const code = row.destroyCode
    if (!code) {
      ElMessage.warning('销毁单号未同步，无法核对不可逆操作，请刷新后重试')
      return
    }
    try {
      await ElMessageBox.prompt(
        `即将永久销毁 ${destroyArchiveIds(row).length} 卷档案。请输入完整销毁单号「${code}」进行二次确认。`,
        '不可逆操作二次确认',
        {
          type: 'warning',
          inputPlaceholder: code,
          confirmButtonText: '确认永久销毁',
          cancelButtonText: '取消',
          inputValidator: value => value.trim() === code || '请输入完整销毁单号',
        }
      )
    } catch { return }
    try {
      await archiveDestroyApi.execute(row.id)
      await loadDestroy()
      ElMessage.success('档案已执行销毁，审批与监销记录继续保留')
    } catch (e) {
      ElMessage.error(e.message)
    }
  })
}

function openSupervision(row) {
  const archiveId = destroyArchiveIds(row)[0]
  if (!archiveId) {
    ElMessage.warning('销毁申请未关联有效档案，请联系管理员核对')
    return
  }
  router.push({ path: '/lifecycle', query: { archiveId, panel: 'destroy' } })
}

// 归档整理／档案库
// 目录筛选：整理页默认「在办」＝待归档＋归档中；档案库固定出已归档；深链（scope 空）＝不限
const archQ = reactive({
  keyword: '', archiveType: '', archiveYear: null,
  // 组合检索条件：年度区间、保管期限、归档时间区间（服务端下推，见 ArchiveService.page 12 参重载）
  yearFrom: null, yearTo: null, retentionYears: null, archivedRange: [], expiringDays: null,
  status: props.scope === 'library' ? 'ARCHIVED' : (props.scope === 'filing' ? 'PENDING,ARCHIVING' : ''),
  // 服务端排序：字段白名单由后端 applyArchiveSort 校验，前端只传字段名与方向
  sortBy: '', sortDir: '',
})
const archiveSortOptions = [
  { value: '', label: '默认排序（立卷时间↓）' },
  { value: 'archivedAt:desc', label: '归档时间 ↓' },
  { value: 'archivedAt:asc', label: '归档时间 ↑' },
  { value: 'archiveNo:asc', label: '档案号 ↑' },
  { value: 'archiveNo:desc', label: '档案号 ↓' },
  { value: 'archiveYear:desc', label: '归档年度 ↓' },
  { value: 'retentionYears:asc', label: '保管期限 ↑' },
  { value: 'destroyDate:asc', label: '到期日 ↑（先到期）' },
  { value: 'destroyDate:desc', label: '到期日 ↓' },
]
const archiveSortValue = computed({
  get: () => (archQ.sortBy ? `${archQ.sortBy}:${archQ.sortDir || 'desc'}` : ''),
  set: (value) => {
    if (!value) { archQ.sortBy = ''; archQ.sortDir = '' }
    else { const [field, dir] = value.split(':'); archQ.sortBy = field; archQ.sortDir = dir || 'desc' }
    archSearch()
  },
})
function onArchiveSortChange({ prop, order }) {
  if (!order || !prop) { archQ.sortBy = ''; archQ.sortDir = '' }
  else { archQ.sortBy = prop; archQ.sortDir = order === 'ascending' ? 'asc' : 'desc' }
  archSearch()
}
// 已生效筛选条件（可一键移除），让"为什么只剩这几卷"一眼可见
const archiveFilterChips = computed(() => {
  const chips = []
  if (archQ.keyword) chips.push({ key: 'keyword', label: `关键词：${archQ.keyword}`, clear: () => { archQ.keyword = '' } })
  if (archQ.archiveType) chips.push({ key: 'type', label: `类型：${archiveTypeLabel(archQ.archiveType)}`, clear: () => { archQ.archiveType = '' } })
  if (archQ.archiveYear) chips.push({ key: 'year', label: `年度：${archQ.archiveYear}`, clear: () => { archQ.archiveYear = null } })
  if (archQ.yearFrom || archQ.yearTo) chips.push({ key: 'yearRange', label: `年度区间：${archQ.yearFrom || '不限'}–${archQ.yearTo || '不限'}`, clear: () => { archQ.yearFrom = null; archQ.yearTo = null } })
  if (archQ.retentionYears) chips.push({ key: 'retention', label: `保管期限：${archQ.retentionYears} 年`, clear: () => { archQ.retentionYears = null } })
  if (archQ.archivedRange && archQ.archivedRange.length === 2) chips.push({ key: 'archived', label: `归档时间：${archQ.archivedRange[0]} ~ ${archQ.archivedRange[1]}`, clear: () => { archQ.archivedRange = [] } })
  if (archQ.expiringDays != null) chips.push({ key: 'expiring', label: archQ.expiringDays === 0 ? '仅已过期' : `${archQ.expiringDays} 天内到期`, clear: () => { archQ.expiringDays = null } })
  return chips
})
function clearAllArchiveFilters() {
  archQ.keyword = ''; archQ.archiveType = ''; archQ.archiveYear = null
  archQ.yearFrom = null; archQ.yearTo = null; archQ.retentionYears = null
  archQ.archivedRange = []; archQ.expiringDays = null
  archSearch()
}
// ── 四性检测（真实性/完整性/可用性/安全性）：手工复检 + 报告导出 ──
const fourNatureBusy = ref(false)
const fourNatureResult = ref(null)
async function runFourNature(row) {
  if (!row || !row.id) return
  if (!canRunLibraryCheck.value) {
    ElMessage.warning('当前账号无档案编辑权限，不能执行四性检测')
    return
  }
  fourNatureBusy.value = true
  try {
    const r = await fourNatureApi.check(row.id, 'MANUAL')
    fourNatureResult.value = r
    const text = { PASS: '四维全部通过', WARN: '存在提示项（不阻断归档）', FAIL: '存在不通过项' }[r.overallStatus] || r.overallStatus
    const msg = `四性检测：${text}，得分 ${r.score}/100`
    if (r.overallStatus === 'FAIL') ElMessage.error(msg)
    else if (r.overallStatus === 'WARN') ElMessage.warning(msg)
    else ElMessage.success(msg)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    fourNatureBusy.value = false
  }
}
const autoPendingRows = ref([])
const autoPendingTotal = ref(0)
const autoPendingLoading = ref(false)
const autoPendingDetail = ref(null)
const dlgAutoPending = ref(false)
function autoPendingDimensions(row) {
  return [
    { label: '真实性', status: row.authenticityStatus, detail: row.authenticityDetail },
    { label: '完整性', status: row.integrityStatus, detail: row.integrityDetail },
    { label: '可用性', status: row.usabilityStatus, detail: row.usabilityDetail },
    { label: '安全性', status: row.securityStatus, detail: row.securityDetail },
  ]
}
function autoPendingFailures(row) {
  return autoPendingDimensions(row).filter(dim => dim.status === 'FAIL').map(dim => dim.label).join('、') || '—'
}
async function loadAutoPending() {
  if (!isFiling.value) return
  autoPendingLoading.value = true
  try {
    const res = await fourNatureApi.page({ pageNum: 1, pageSize: 50, overallStatus: 'FAIL', triggerSource: 'AUTO_ARCHIVE' })
    autoPendingRows.value = res.list || []
    autoPendingTotal.value = res.total || 0
  } catch (e) { ElMessage.error(e.message) }
  finally { autoPendingLoading.value = false }
}
function openAutoPending(row) {
  autoPendingDetail.value = row
  dlgAutoPending.value = true
}
async function downloadAutoPendingReport(row) {
  if (!row?.id) return
  try {
    const blob = await fourNatureApi.report(row.id)
    const url = URL.createObjectURL(new Blob([blob], { type: 'text/html' }))
    window.open(url, '_blank')
    setTimeout(() => URL.revokeObjectURL(url), 60000)
  } catch (e) { ElMessage.error(e.message) }
}
async function openFourNatureReport() {
  const r = fourNatureResult.value
  if (!r || !r.id) { ElMessage.info('请先执行四性检测'); return }
  try {
    const blob = await fourNatureApi.report(r.id)
    const url = URL.createObjectURL(new Blob([blob], { type: 'text/html' }))
    window.open(url, '_blank')
    setTimeout(() => URL.revokeObjectURL(url), 60000)
  } catch (e) { ElMessage.error(e.message) }
}

/** 列表/导出共用的查询条件（状态按当前视图决定），保证「导出全部」与屏幕所见同一批筛选 */
function archiveQueryBase() {
  const status = isLibrary.value ? 'ARCHIVED'
    : (archQ.status && archQ.status !== 'ALL' ? archQ.status : undefined)
  return {
    keyword: archQ.keyword || undefined,
    fullText: archQ.keyword ? true : undefined,
    archiveType: archQ.archiveType || undefined,
    archiveYear: archQ.archiveYear || undefined,
    archiveStatus: status,
    yearFrom: archQ.yearFrom || undefined,
    yearTo: archQ.yearTo || undefined,
    retentionYears: archQ.retentionYears || undefined,
    archivedFrom: (archQ.archivedRange && archQ.archivedRange[0]) || undefined,
    archivedTo: (archQ.archivedRange && archQ.archivedRange[1]) || undefined,
    // 0＝只看已过期，不能被 `||` 吞成 undefined
    expiringDays: archQ.expiringDays != null ? archQ.expiringDays : undefined,
    sortBy: archQ.sortBy || undefined,
    sortDir: archQ.sortDir || undefined,
  }
}

async function loadArchive() {
  batchFilingIds.value = []
  batchLibraryIds.value = []
  try {
    await pagerArchive.load(async ({ pageNum, pageSize }) => {
      const res = await archiveApi.page({ pageNum, pageSize, ...archiveQueryBase() })
      archives.value = res.list || []
      return { list: archives.value, total: res.total || 0 }
    })
    // 件数由档案列表端点一次批量带回（row.itemCount，服务端 GROUP BY），不要逐卷再打一次接口
    if (isLibrary.value) await syncLibrarySelection()
    else await syncFilingSelection()
  } catch (e) { ElMessage.error(e.message) }
}
function archSearch() { pagerArchive.resetPage(); loadArchive() }

/**
 * 卷内件数：优先用本地缓存（追加/移出件后刚刷新过），否则用列表端点带的 row.itemCount。
 * undefined＝未知（不置灰按钮，结论交给服务端入口闸），0＝空卷（置灰＋提示）。
 */
function itemCountOf(row) {
  if (!row) return undefined
  const cached = volumeItemCount[row.id]
  if (cached !== undefined) return cached
  return typeof row.itemCount === 'number' ? row.itemCount : undefined
}

/**
 * 卷内目录（件清单）与件数：卷 id → 行数组／件数。
 * 卷架卡片、档案库详情与「执行归档」按钮都读这两张表；undefined＝件数未知（按钮不置灰）。
 */
const volumeItems = reactive({})
const volumeItemCount = reactive({})
const volumeItemsLoading = reactive({})
const fileViewer = ref(null)

const filingVolumeId = ref(null)
const filingPhase = ref('idle')
const filingResult = ref(null)
const filingNotice = ref('')
const libraryVolumeId = ref(null)
const libraryCheck = reactive({ archiveId: null, phase: 'idle', status: '', message: '' })
const { typeMap: archiveTypeMap, load: loadArchiveTypes } = useArchiveTypes()
const archiveTypeOptions = archiveTypeMap
const filingSteps = [
  { label: '新建案卷', hint: '确定类型与载体' },
  { label: '顺序入卷', hint: '件号连续不重号' },
  { label: '载体整理', hint: '纸质编页／电子核文件' },
  { label: '归档前校验', hint: '内容物齐套' },
  { label: '发起归档', hint: '进入审批锁定' },
]
const selectedFilingVolume = computed(() => archives.value.find((row) => String(row.id) === String(filingVolumeId.value)) || null)
const filingItems = computed(() => volumeItems[filingVolumeId.value] || [])
const canEditFilingVolume = computed(() => Boolean(canEditVolume.value && selectedFilingVolume.value?.archiveStatus === 'PENDING'))

/**
 * 归档审批（本机）。
 *
 * <p>「执行归档」后卷进入 ARCHIVING 并开一张审批单；审批通过即定稿、驳回退回待归档。
 * 这里只做本机入口：外部会计系统 FM_ARCHIVE 回调仍由服务端幂等收尾，
 * 同一张单谁先定论谁生效，前端不各记一套状态。</p>
 */
const filingApproval = ref(null)
const filingApprovalLoading = ref(false)
const approvalPool = ref([])
const approvalPoolLoading = ref(false)
const dlgApprovalPool = ref(false)

const filingApprovalRound = computed(() => filingApproval.value)
const filingApprovalDecidable = computed(() => Boolean(
  canApproveArchive.value
  && filingApproval.value
  && filingApproval.value.status === 'PENDING'
  && filingApproval.value.canDecide !== false,
))
/** 不可签署时把原因说清楚：无权限、本人发起、单子已结束各有不同下一步（原因由服务端给出，避免前端自造措辞） */
const filingApprovalNote = computed(() => {
  const row = filingApproval.value
  if (!row) return '未找到本卷的归档审批单，请联系档案管理员核对归档状态'
  if (row.status !== 'PENDING') {
    return `第 ${row.roundNo} 轮审批已${row.status === 'APPROVED' ? '通过' : '驳回'}`
  }
  if (!canApproveArchive.value) return '当前账号无归档审批权限，仅可查看审批结论'
  if (row.decideBlockedReason) return row.decideBlockedReason
  return '通过即定稿归档（卷内目录锁定）；驳回需写明原因（≥5 字）退回整改'
})

async function loadFilingApproval(archiveId) {
  filingApproval.value = null
  if (!archiveId) return
  const row = archives.value.find((item) => String(item.id) === String(archiveId))
  // 只有「归档中」与刚被驳回退回的「待归档」需要读审批单，其余状态白跑一次请求
  if (!row || !['ARCHIVING', 'PENDING'].includes(row.archiveStatus)) return
  if (!hasPerm('compliance:archive:list')) return
  filingApprovalLoading.value = true
  try {
    const rows = await archiveApprovalApi.byArchive(archiveId)
    filingApproval.value = (rows || [])[0] || null
  } catch (e) {
    filingApproval.value = null
  } finally {
    filingApprovalLoading.value = false
  }
}

async function loadApprovalPool() {
  if (!canApproveArchive.value) return
  approvalPoolLoading.value = true
  try {
    approvalPool.value = await archiveApprovalApi.list({ status: 'PENDING' })
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    approvalPoolLoading.value = false
  }
}

async function openApprovalPool() {
  dlgApprovalPool.value = true
  await loadApprovalPool()
}

/** 审阅案卷：跳到归档整理页并聚焦该卷（签署入口在卷内目录下方，审批人要先看到内容物） */
function openApprovalTarget(row) {
  dlgApprovalPool.value = false
  router.push({ path: '/archive/filing', query: { archiveId: row.archiveId, panel: 'approval', approvalId: row.id } })
}

async function decideApprovalRow(row, approved) {
  if (!row) return
  let remark = ''
  if (approved) {
    try {
      await ElMessageBox.confirm(
        `确认通过案卷 ${row.archiveNo || row.archiveId} 的归档审批？通过即定稿归档，卷内目录不可再改。`,
        '通过归档审批',
        { type: 'warning', confirmButtonText: '确认通过', cancelButtonText: '取消' },
      )
    } catch { return }
  } else {
    try {
      const { value } = await ElMessageBox.prompt('请填写驳回原因（至少 5 个字），立卷人据此整改后重新执行归档。', '驳回归档审批', {
        inputType: 'textarea',
        inputPlaceholder: '如：卷内第 3 件缺少签收记录，请补签后重新提交',
        inputValidator: (value) => (value && value.trim().length >= 5) || '驳回原因至少 5 个字',
        confirmButtonText: '确认驳回',
        cancelButtonText: '取消',
      })
      remark = String(value || '').trim()
    } catch { return }
  }
  await runLocked('archive-approval-' + row.id, async () => {
    try {
      await archiveApprovalApi.decide(row.id, approved, remark)
      ElMessage.success(approved ? '归档审批已通过，案卷定稿归档' : '已驳回，案卷退回待归档')
      await loadArchive()
      if (isFiling.value) await loadFilingApproval(filingVolumeId.value)
      if (dlgApprovalPool.value) await loadApprovalPool()
    } catch (e) { ElMessage.error(e.message) }
  })
}

async function decideFilingApproval(approved) {
  await decideApprovalRow(filingApproval.value, approved)
}

const metadataPanel = ref(false)
const metadataArchive = ref(null)
const metadataRows = ref([])
const metadataValues = reactive({})
const metadataLoading = ref(false)
const metadataSaving = ref(false)
const metadataEditable = computed(() => Boolean(canEditVolume.value && metadataArchive.value?.archiveStatus === 'PENDING'))

const assistText = ref('')
const assistFile = ref(null)
const assistFields = ref([])
const assistMessage = ref('')
const assistLoading = ref(false)
const assistTargets = computed(() => {
  const targets = {}
  metadataRows.value.forEach((row) => { targets[row.fieldCode] = row })
  return targets
})

function resetAssist() {
  assistText.value = ''
  assistFile.value = null
  assistFields.value = []
  assistMessage.value = ''
}

function onAssistFile(uploadFile) {
  const raw = uploadFile?.raw || null
  if (raw && raw.size > 10 * 1024 * 1024) {
    ElMessage.warning('文件不能超过 10MB')
    return
  }
  assistFile.value = raw
  assistText.value = ''
}

function readFileBase64(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => {
      const result = String(reader.result || '')
      const comma = result.indexOf(',')
      resolve(comma >= 0 ? result.slice(comma + 1) : '')
    }
    reader.onerror = () => reject(reader.error || new Error('文件读取失败'))
    reader.readAsDataURL(file)
  })
}

async function runAssist() {
  if (!metadataEditable.value || assistLoading.value) return
  const text = assistText.value.trim()
  if (!assistFile.value && !text) {
    ElMessage.warning('请粘贴发票文本或选择 XML / PDF / TXT 文件')
    return
  }
  assistLoading.value = true
  assistMessage.value = ''
  try {
    let contentBase64 = null
    if (assistFile.value) {
      contentBase64 = await readFileBase64(assistFile.value)
    }
    const result = await archiveMetadataApi.assistSuggest({
      text: text || null,
      fileName: assistFile.value?.name || null,
      contentBase64,
    })
    assistFields.value = result?.fields || []
    assistMessage.value = result?.message || ''
  } catch (e) {
    assistFields.value = []
    ElMessage.error(e?.message || '识别失败')
  } finally {
    assistLoading.value = false
  }
}

function adoptAssist(field) {
  const target = assistTargets.value[field.code]
  if (!target) return
  metadataValues[field.code] = String(field.value ?? '')
  ElMessage.success(`已填入「${target.fieldName}」，请核对后保存元数据`)
}

async function openMetadata(row) {
  if (!row?.id) return
  metadataArchive.value = row
  metadataRows.value = []
  Object.keys(metadataValues).forEach((key) => delete metadataValues[key])
  resetAssist()
  metadataPanel.value = true
  await loadMetadata()
}

async function loadMetadata() {
  const archiveId = metadataArchive.value?.id
  if (!archiveId) return
  metadataLoading.value = true
  try {
    const rows = await archiveMetadataApi.byArchive(archiveId)
    metadataRows.value = rows || []
    Object.keys(metadataValues).forEach((key) => delete metadataValues[key])
    metadataRows.value.forEach((row) => { metadataValues[row.fieldCode] = row.fieldValue || '' })
  } catch (e) {
    ElMessage.error(e?.message || '元数据加载失败')
  } finally {
    metadataLoading.value = false
  }
}

async function saveMetadata() {
  if (!metadataEditable.value || metadataSaving.value) return
  const missing = metadataRows.value.find((row) => row.required && !String(metadataValues[row.fieldCode] ?? '').trim())
  if (missing) { ElMessage.warning(`请填写必填元数据：${missing.fieldName}`); return }
  const values = {}
  metadataRows.value.forEach((row) => {
    const value = metadataValues[row.fieldCode]
    values[row.fieldCode] = value === null || value === undefined ? '' : String(value)
  })
  metadataSaving.value = true
  try {
    await archiveMetadataApi.saveArchive(metadataArchive.value.id, values)
    ElMessage.success('元数据已保存')
    assistFields.value = []
    assistMessage.value = ''
    await loadMetadata()
  } catch (e) {
    ElMessage.error(e?.message || '元数据保存失败')
  } finally {
    metadataSaving.value = false
  }
}

function hasItemPages(item) {
  return Number(item?.pageFrom) > 0 && Number(item?.pageCount) > 0
}

function pageRangeLabel(item) {
  if (!hasItemPages(item)) return '待编页'
  const from = Number(item.pageFrom)
  return `${from}–${from + Number(item.pageCount) - 1} 页`
}

function filingItemTitle(item) {
  return item.title || item.voucherNo || item.billNo || '单据名称待同步'
}

const filingPreflight = computed(() => {
  const volume = selectedFilingVolume.value
  if (!volume) return { ready: false, failures: ['请选择一卷档案'] }
  if (volumeItemsLoading[volume.id] || volumeItems[volume.id] === undefined) {
    return { ready: false, failures: ['正在读取卷内目录'] }
  }
  const items = filingItems.value
  const failures = []
  if (!items.length) {
    failures.push('卷内无件，请先按顺序加入业务单据')
  } else if (items.some((item, index) => Number(item.seqNo) !== index + 1)) {
    failures.push('卷内件号不连续，请刷新目录核对件序')
  }
  const anyPages = items.some(hasItemPages)
  const allPages = items.length > 0 && items.every(hasItemPages)
  if (volume.carrierType !== 'ELECTRONIC' && items.length && !anyPages) {
    failures.push('纸质卷尚未编页：请逐件填写起页与页数，或改为电子载体')
  }
  if (anyPages && !allPages) {
    failures.push('卷内件页号只编了一部分，须全卷一起编页')
  } else if (anyPages) {
    let expected = 1
    for (const item of items) {
      if (Number(item.pageFrom) !== expected) {
        failures.push(`卷内页号不连续：第 ${item.seqNo} 件应从第 ${expected} 页起`)
        break
      }
      expected += Number(item.pageCount)
    }
  }
  return { ready: failures.length === 0, failures }
})

const filingArchiveBlockedReason = computed(() => {
  if (!selectedFilingVolume.value) return '请选择一卷档案'
  if (volumeItemsLoading[selectedFilingVolume.value.id] || volumeItems[selectedFilingVolume.value.id] === undefined) return '正在读取卷内目录'
  if (!canRunArchive.value) return '当前账号无归档执行权限'
  if (volumeLocked(selectedFilingVolume.value) || selectedFilingVolume.value.archiveStatus === 'DISPOSED') return '当前卷已锁定，不能重复执行归档'
  if (filingPhase.value !== 'idle') return '归档请求处理中'
  return filingPreflight.value.failures[0] || ''
})

const filingCanArchive = computed(() => Boolean(canRunArchive.value && selectedFilingVolume.value
  && !volumeLocked(selectedFilingVolume.value) && selectedFilingVolume.value.archiveStatus !== 'DISPOSED'
  && filingPreflight.value.ready && filingPhase.value === 'idle'))

const filingFlowStep = computed(() => {
  if (!selectedFilingVolume.value) return 0
  if (filingPhase.value === 'archiving' || ['ARCHIVING', 'ARCHIVED'].includes(selectedFilingVolume.value.archiveStatus)) return 4
  if (filingPreflight.value.ready) return 3
  return filingItems.value.length ? 2 : 1
})

const submittingVolume = ref(false)

async function selectFilingVolume(row) {
  if (!row || submittingVolume.value) return
  filingVolumeId.value = row.id
  filingPhase.value = 'idle'
  filingResult.value = null
  filingNotice.value = ''
  await loadVolumeItems(row.id)
  await loadFilingApproval(row.id)
}

async function syncFilingSelection() {
  if (!isFiling.value || submittingVolume.value) return
  if (!archives.value.some((row) => String(row.id) === String(filingVolumeId.value))) {
    filingVolumeId.value = archives.value[0]?.id || null
    filingPhase.value = 'idle'
    filingResult.value = null
  }
  if (filingVolumeId.value) {
    await loadVolumeItems(filingVolumeId.value)
    await loadFilingApproval(filingVolumeId.value)
  }
}

async function loadVolumeItems(volumeId) {
  if (volumeId === null || volumeId === undefined || volumeId === '') return
  volumeItemsLoading[volumeId] = true
  try {
    const list = await archiveApi.items(volumeId)
    volumeItems[volumeId] = list || []
    volumeItemCount[volumeId] = (list || []).length
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    volumeItemsLoading[volumeId] = false
  }
}

const selectedLibraryVolume = computed(() => archives.value.find((row) => String(row.id) === String(libraryVolumeId.value)) || null)
const libraryItems = computed(() => volumeItems[libraryVolumeId.value] || [])
const librarySummary = computed(() => ({
  verified: archives.value.filter((row) => row.integrityStatus === 'VERIFIED').length,
  attention: archives.value.filter((row) => ['MISMATCH', 'UNVERIFIABLE'].includes(row.integrityStatus)).length,
}))
const libraryIntegrityStatus = computed(() => {
  if (libraryCheck.archiveId === selectedLibraryVolume.value?.id && libraryCheck.phase === 'result') return libraryCheck.status
  return selectedLibraryVolume.value?.integrityStatus || 'UNKNOWN'
})
const libraryIntegrityTone = computed(() => {
  if (libraryCheck.phase === 'checking') return 'info'
  return ({ VERIFIED: 'success', MISMATCH: 'danger', UNVERIFIABLE: 'warning' })[libraryIntegrityStatus.value] || 'info'
})
const libraryIntegrityTitle = computed(() => {
  if (libraryCheck.phase === 'checking') return '正在重新计算并比对归档快照'
  return ({ VERIFIED: '归档内容与固化快照一致', MISMATCH: '归档内容与固化快照不一致', UNVERIFIABLE: '缺少固化快照，本次无法校验' })[libraryIntegrityStatus.value] || '尚未执行完整性校验'
})
const libraryIntegrityMessage = computed(() => {
  if (libraryCheck.archiveId === selectedLibraryVolume.value?.id && libraryCheck.phase === 'result' && libraryCheck.message) return libraryCheck.message
  return ({
    VERIFIED: '档案身份、业务键与附件摘要均与归档时记录一致。',
    MISMATCH: '请暂停利用并核查归档文件或关键元数据的变更记录。',
    UNVERIFIABLE: '本次不产生篡改结论；缺失快照与内容被改动是两种不同情形。',
  })[libraryIntegrityStatus.value] || '归档状态不代表当前内容一定未变化，执行校验后以服务端结论为准。'
})
const libraryContentSummary = computed(() => {
  const items = libraryItems.value
  if (!items.length) return '卷内目录暂无内容'
  if (selectedLibraryVolume.value?.carrierType === 'ELECTRONIC') {
    return `${items.length} 件 · ${items.reduce((sum, item) => sum + (Number(item.fileCount) || 0), 0)} 个文件`
  }
  return `${items.length} 件 · ${items.reduce((sum, item) => sum + (Number(item.pageCount) || 0), 0)} 页`
})
function libraryLocationText(row) {
  const location = archiveLocationText(resolveArchiveLocation(row))
  return row.shelvedAt ? `${location} · 入柜 ${formatDateTime(row.shelvedAt)}` : location
}
async function selectLibraryVolume(row) {
  if (!row || libraryCheck.phase === 'checking') return
  libraryVolumeId.value = row.id
  Object.assign(libraryCheck, { archiveId: null, phase: 'idle', status: '', message: '' })
  await loadVolumeItems(row.id)
}
async function syncLibrarySelection() {
  if (!isLibrary.value || libraryCheck.phase === 'checking') return
  if (!archives.value.some((row) => String(row.id) === String(libraryVolumeId.value))) {
    libraryVolumeId.value = archives.value[0]?.id || null
    Object.assign(libraryCheck, { archiveId: null, phase: 'idle', status: '', message: '' })
  }
  if (libraryVolumeId.value) await loadVolumeItems(libraryVolumeId.value)
}

/** 定稿／审批在途的卷：卷内件清单不可增删（与服务端同一判据，这里提前显出来） */
function volumeLocked(row) {
  return row.archiveStatus === 'ARCHIVING' || row.archiveStatus === BillStatus.ARCHIVED
}

function openAppendItems(row) {
  appendVolumeId.value = row.id
  appendVolumeNo.value = archiveRealNo(row) || `第 ${row.archiveYear || ''} 年 ${row.archivePeriod || ''} 期`
  appendBills.value = []
  dlgAppend.value = true
}

async function submitAppendItems() {
  if (!appendBills.value.length) { ElMessage.warning(t('archive.main.Please2')); return }
  const ids = appendBills.value.map((bill) => bill.id)
  await runLocked('archive-item-add-' + appendVolumeId.value, async () => {
    try {
      const n = await archiveApi.addItems(appendVolumeId.value, ids)
      ElMessage.success(`已加入 ${n ?? 0} ${t('archive.main.Items')}`)
      dlgAppend.value = false
      appendBills.value = []
      filingNotice.value = `已按顺序加入 ${n ?? 0} 件，请继续核对载体与编页`
      await loadVolumeItems(appendVolumeId.value)
      await loadArchive()
    } catch (e) { ElMessage.error(e.message) }
  })
}

async function removeVolumeItem(volume, item) {
  await runLocked('archive-item-remove-' + item.id, async () => {
    try {
      await ElMessageBox.confirm(
        `确认把${item.seqNo ? `第 ${item.seqNo} 件` : '这一件'}（${item.billNo || item.title || item.voucherNo || '单据名称待同步'}）移出${archiveSubject(volume)}？单据本身不删除，可再加入其他案卷。`,
        '移出卷内件', { type: 'warning' })
      await archiveApi.removeItem(volume.id, item.id)
      ElMessage.success(t('archive.main.Removed'))
      filingNotice.value = '单据已移出本卷，件序已重新核对'
      await loadVolumeItems(volume.id)
      await loadArchive()
    } catch (e) {
      if (e === 'cancel' || e === 'close') return // 用户取消，静默
      ElMessage.error(e.message)
    }
  })
}

/**
 * 件级编页：起页＋页数成对提交（服务端同一把尺校验：区间不得与卷内其它件重叠，
 * 且全卷要么都编、要么都不编，否则执行归档会被定稿判据拦下）。
 */
async function saveItemPages(volume, item) {
  const from = item.pageFrom == null || item.pageFrom === '' ? null : Number(item.pageFrom)
  const count = item.pageCount == null || item.pageCount === '' ? null : Number(item.pageCount)
  if ((from === null) !== (count === null)) {
    ElMessage.warning(t('archive.main.Start'))
    return
  }
  // 0/小数页数会让后件起页按错误页码累计，提交前与服务端同口径拦下
  if ((from !== null && (!Number.isInteger(from) || from < 1))
    || (count !== null && (!Number.isInteger(count) || count < 1))) {
    ElMessage.warning(`第 ${item.seqNo} 件起页与页数须为 ≥1 的整数`)
    return
  }
  await runLocked('archive-item-pages-' + item.id, async () => {
    try {
      await archiveApi.itemPages(volume.id, item.id, { pageFrom: from, pageCount: count })
      ElMessage.success(from === null ? '已清除该件页号' : `第 ${item.seqNo} 件编页：${from} 起、共 ${count} ${t('archive.main.Pages')}`)
      await loadVolumeItems(volume.id)
    } catch (e) {
      ElMessage.error(e.message)
      await loadVolumeItems(volume.id) // 服务端拒绝（重叠/非可改窗口）时把行回读成库里真值，别留下假的编辑态
    }
  })
}

/**
 * 改载体类型。不要乐观更新——服务端拒绝（非待归档窗口）时选择框保持旧值，
 * 由 :model-value 绑行数据回显，不出现"界面已改、库里没改"的假态。
 */
async function changeCarrier(volume, carrierType) {
  if (!volume || (volume.carrierType || 'PAPER') === carrierType) return
  await runLocked('archive-carrier-' + volume.id, async () => {
    try {
      await archiveApi.carrier(volume.id, carrierType)
      volume.carrierType = carrierType
      ElMessage.success(carrierType === 'ELECTRONIC'
        ? '已改为电子载体：执行归档不再强制逐件编页'
        : '已改为纸质载体：执行归档前须逐件填写起页与页数')
    } catch (e) {
      ElMessage.error(e.message)
    }
  })
}

// ── 件级附件（一件 = 正文 + 附件，DA/T 22—2015 5.1.1 / DA/T 94—2022 16.1 c）──
const itemFilesVisible = ref(false)
const itemFilesTarget = ref(null)          // { volume, item }
const itemFilesRows = ref([])
const itemFilesLoading = ref(false)
const itemFilesUploading = ref(false)
const docRoles = ref([
  { value: 'VOUCHER', label: '记账凭证' },
  { value: 'EXPENSE', label: '报销单' },
  { value: 'INVOICE', label: '发票' },
  { value: 'CONTRACT', label: '合同' },
  { value: 'OTHER', label: '其他附件' },
])
const itemFilesTitle = computed(() => {
  const t = itemFilesTarget.value
  return t ? `第 ${String(t.item.seqNo ?? '').padStart(2, '0')} 件 · ${filingItemTitle(t.item)}` : '卷内件电子文件'
})
// 只有「手动登记的件 + 待归档卷 + 有维护权」才允许增删；来源单据入卷的件由来源系统负责
const itemFilesEditable = computed(() => {
  const t = itemFilesTarget.value
  if (!t) return false
  return canEditVolume.value && !isLibrary.value && !volumeLocked(t.volume) && t.item.billType === 'MANUAL'
})
function isLocalRef(fileId) {
  return String(fileId || '').startsWith('local:')
}
function localAttachmentId(row) {
  return String(row.fileId).slice('local:'.length)
}
function docRoleLabel(role) {
  const hit = docRoles.value.find((r) => r.value === role)
  return hit ? hit.label : '其他附件'
}
function formatFileSize(size) {
  if (size === null || size === undefined || size === '') return '—'
  const n = Number(size)
  if (!Number.isFinite(n)) return '—'
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / 1024 / 1024).toFixed(1)} MB`
}
function localSiblings() {
  return itemFilesRows.value.filter((r) => isLocalRef(r.fileId))
}
function canMoveFile(row, offset) {
  const idx = localSiblings().findIndex((r) => String(r.fileId) === String(row.fileId))
  if (idx < 0) return false
  const next = idx + offset
  return next >= 0 && next < localSiblings().length
}
async function openItemFiles(volume, item) {
  itemFilesTarget.value = { volume, item }
  itemFilesVisible.value = true
  await loadItemFiles()
}
async function loadItemFiles() {
  const t = itemFilesTarget.value
  if (!t) return
  itemFilesLoading.value = true
  try {
    const rows = await archiveApi.itemFiles(t.volume.id, t.item.id)
    itemFilesRows.value = Array.isArray(rows) ? rows : []
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    itemFilesLoading.value = false
  }
}
async function uploadItemFile(option) {
  const t = itemFilesTarget.value
  if (!t) return
  if (option.file.size > 64 * 1024 * 1024) {
    ElMessage.warning('单次上传不能超过 64 MB')
    return
  }
  itemFilesUploading.value = true
  try {
    await archiveApi.uploadManualFile(t.volume.id, t.item.id, option.file)
    ElMessage.success('附件已挂到本件')
    await loadItemFiles()
    await loadVolumeItems(t.volume.id)
  } catch (e) {
    ElMessage.error(e.message)
  } finally {
    itemFilesUploading.value = false
  }
}
async function moveItemFile(row, offset) {
  const t = itemFilesTarget.value
  if (!t) return
  try {
    await archiveAttachmentApi.move(localAttachmentId(row), t.volume.id, offset)
    await loadItemFiles()
  } catch (e) {
    ElMessage.error(e.message)
  }
}
function formatPageRange(row) {
  const from = Number(row?.pageFrom)
  const count = Number(row?.pageCount)
  if (!Number.isInteger(from) || !Number.isInteger(count) || from < 1 || count < 1) return '—'
  return `第 ${from}–${from + count - 1} 页（${count} 页）`
}
async function saveItemFilePages(row) {
  const t = itemFilesTarget.value
  if (!t) return
  const rawFrom = row.pageFrom === '' || row.pageFrom == null ? null : Number(row.pageFrom)
  const rawCount = row.pageCount === '' || row.pageCount == null ? null : Number(row.pageCount)
  if ((rawFrom == null) !== (rawCount == null)) {
    ElMessage.warning('起页与页数必须同时填写，或同时清空')
    return
  }
  if (rawFrom != null && (!Number.isInteger(rawFrom) || rawFrom < 1 || !Number.isInteger(rawCount) || rawCount < 1)) {
    ElMessage.warning('起页与页数必须为正整数')
    return
  }
  row.savingPages = true
  try {
    await archiveAttachmentApi.updatePages(localAttachmentId(row), t.volume.id, rawFrom, rawCount)
    ElMessage.success(rawFrom == null ? '已清除页区间' : `页区间已保存：第 ${rawFrom}–${rawFrom + rawCount - 1} 页`)
    await loadItemFiles()
  } catch (e) {
    ElMessage.error(e.message)
    await loadItemFiles()
  } finally {
    row.savingPages = false
  }
}
async function changeItemFileRole(row, docRole) {
  const t = itemFilesTarget.value
  if (!t) return
  try {
    await archiveAttachmentApi.updateRole(localAttachmentId(row), t.volume.id, docRole)
    row.docRole = docRole
    ElMessage.success('件内角色已更新')
  } catch (e) {
    ElMessage.error(e.message)
  }
}
async function removeItemFile(row) {
  const t = itemFilesTarget.value
  if (!t) return
  try {
    await ElMessageBox.confirm('删除后该附件进入回收站，30 天内可在「回收站」恢复；超过 30 天或永久清除后不可恢复。确认删除？', '删除件内附件', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await archiveApi.deleteManualFile(t.volume.id, localAttachmentId(row))
    ElMessage.success('已删除')
    await loadItemFiles()
    await loadVolumeItems(t.volume.id)
  } catch (e) {
    ElMessage.error(e.message)
  }
}
async function previewItemFile(row) {
  const t = itemFilesTarget.value
  if (!t) return
  const localFile = isLocalRef(row.fileId)
  const localId = localFile ? localAttachmentId(row) : null
  const opts = {
    [row.fileId]: {
      name: row.fileName || '未命名附件',
      source: localFile ? '本系统上传' : '来源系统原始件',
      ...(localFile
        ? { url: `/api/tenant/compliance/archive/${t.volume.id}/local-files/${localId}/download` }
        : { tokenProvider: (fileId) => archiveApi.volumeFileToken(t.volume.id, fileId) }),
      access: { recorded: true, source: '卷内件附件', note: '本次取流操作记入服务端操作日志。' },
    },
  }
  fileViewer.value?.open([row.fileId], `第 ${t.item.seqNo} 件 · ${row.fileName || '附件'}`, opts)
}

/**
 * 查看卷内文件：清单与取流令牌都取自案卷自己的端点。
 * 不能走单据详情接口——档案岗不在「单据归属」白名单里，必被 4030 拦死，点了没反应。
 * FileViewer 第三个参数按 fileId 索引，给了 name 就不再打文件域详情接口、给了 tokenProvider 就不打文件域令牌。
 */
async function viewVolumeFiles(row) {
  await runLocked('archive-files-' + row.id, async () => {
    try {
      const files = await archiveApi.volumeFiles(row.id)
      const list = (files || []).filter((f) => f && f.fileId !== null && f.fileId !== undefined)
      if (!list.length) { ElMessage.info(t('archive.main.No')); return }
      const opts = {}
      const ids = []
      list.forEach((f) => {
        if (ids.some((x) => String(x) === String(f.fileId))) return
        ids.push(f.fileId)
        const localFile = String(f.fileId).startsWith('local:')
        const localId = localFile ? String(f.fileId).slice('local:'.length) : null
        opts[f.fileId] = {
          ...f,
          name: f.fileName || '未命名附件',
          source: localFile ? '本系统上传' : '案卷卷内件',
          ...(localFile
            ? { url: `/api/tenant/compliance/archive/${row.id}/local-files/${localId}/download` }
            : { tokenProvider: (fileId) => archiveApi.volumeFileToken(row.id, fileId) }),
          access: { recorded: true, source: '案卷卷内件', note: '本次取流操作记入服务端操作日志。' },
        }
      })
      fileViewer.value?.open(ids, `卷内文件 - ${archiveRealNo(row) || archiveDisplayTitle(row)}`, opts)
    } catch (e) { ElMessage.error(e.message) }
  })
}

/**
 * 借阅取阅：用「调阅申请」当授权凭证打开卷内文件。
 *
 * <p>与档案岗的 viewVolumeFiles 共用同一个 FileViewer，只是清单与取流换成 archive-access 自己的端点：
 * 申请人通常没有 compliance:archive:list，走档案岗端点必 4030；而给他补这个权限＝全库可读，
 * 借阅审批就失去意义。</p>
 *
 * <p>首次打开时后端会落 accessed_at（取阅留痕），列表刷新后该行的「授予」按钮自然消失。</p>
 */
async function viewAccessFiles(row) {
  await runLocked('access-files-' + row.id, async () => {
    try {
      const files = await archiveAccessApi.files(row.id)
      const list = (files || []).filter((f) => f && f.fileId !== null && f.fileId !== undefined)
      if (!list.length) { ElMessage.info(t('archive.main.No')); return }
      const opts = {}
      const ids = []
      list.forEach((f) => {
        if (ids.some((x) => String(x) === String(f.fileId))) return
        ids.push(f.fileId)
        const localFile = String(f.fileId).startsWith('local:')
        const localId = localFile ? String(f.fileId).slice('local:'.length) : null
        opts[f.fileId] = {
          ...f,
          name: f.fileName || '未命名附件',
          source: localFile ? '本系统上传' : '调阅授权文件',
          ...(localFile
            ? { url: `/api/tenant/compliance/archive-access/${row.id}/local-files/${localId}/download` }
            : { tokenProvider: (fileId) => archiveAccessApi.fileToken(row.id, fileId) }),
          access: { recorded: true, source: '调阅授权', note: '取阅时间由服务端记录，取流操作记入操作日志。' },
        }
      })
      fileViewer.value?.open(ids, `调阅档案 - ${archiveRealNo(row) || accessArchiveTitle(row)}`, opts)
      // 取阅会写 accessed_at，回读列表让「授权时间」列与按钮状态跟库一致
      loadAccess()
    } catch (e) { ElMessage.error(e.message) }
  })
}

/** 调阅申请行的「查看」＝只读详情。这里不能挂 openArchive()（那是新建档案目录表单，且不接 row），否则点了查看出来一张空白写单。 */
function viewAccess(row) {
  return showRowDetail({
    id: row.accessNo || '申请编号待同步',
    archive: archiveLabel(row.archiveId, row),
    accessType: accessTypeLabel(row.accessType),
    accessReason: row.accessReason,
    requester: personLabel(row.requesterName, row.requesterId),
    approver: personLabel(row.approverName, row.approverId),
    approvalStatus: accessStatusLabel(row.approvalStatus),
    grantTime: formatDateTime(row.approvedAt || row.accessedAt) || '—',
  }, {
    title: '调阅申请详情',
    labels: { id: '申请编号', archive: '档案', accessType: '调阅类型', accessReason: '申请理由',
      requester: '申请人', approver: '审批人', approvalStatus: '状态', grantTime: '授权时间' },
  })
}

function openArchive() {
  arForm.value = {
    billIds: [], archiveType: 'EXPENSE', carrierType: 'PAPER',
    archiveYear: new Date().getFullYear(), archivePeriod: '', retentionPeriod: 10,
  }
  dlgArchive.value = true
}

// 卷内追加件弹窗
const dlgAppend = ref(false)
const appendVolumeId = ref(null)
const appendVolumeNo = ref('')
const appendBills = ref([])

async function saveArchive() {
  await guardArchive(async () => {
    if (!arForm.value.billIds.length) { ElMessage.warning(t('archive.main.Select2')); return }
    const ids = arForm.value.billIds.map((bill) => bill.id)
    await runLocked('archive-volume-create', async () => {
      submittingVolume.value = true
      try {
        const { archiveType, carrierType, archiveYear, archivePeriod, retentionPeriod } = arForm.value
        const volumeId = await archiveApi.createVolume({ archiveType, carrierType, archiveYear, archivePeriod, retentionPeriod, billIds: ids })
        ElMessage.success(`案卷已创建，卷内 ${ids.length} ${t('archive.main.Items')}`)
        dlgArchive.value = false
        arForm.value.billIds = []
        filingNotice.value = `案卷已创建，${ids.length} 件单据已按选择顺序入卷`
        await loadArchive()
        filingVolumeId.value = volumeId
        filingPhase.value = 'idle'
        filingResult.value = null
        await loadVolumeItems(volumeId)
      } catch (e) { ElMessage.error(e.message) }
      finally { submittingVolume.value = false }
    })
  })
}

async function doArchive(row) {
  if (isFiling.value && !filingCanArchive.value) {
    ElMessage.warning(filingArchiveBlockedReason.value || '归档前校验尚未通过')
    return
  }
  await runLocked('archive-do-' + row.id, async () => {
    if (isFiling.value) {
      submittingVolume.value = true
      filingPhase.value = 'archiving'
      filingResult.value = null
    }
    try {
      await ElMessageBox.confirm(`确认执行归档${archiveSubject(row)}？将发起凭证归档审批流。`, '执行归档', { type: 'warning' })
      await archiveApi.do(row.id)
      ElMessage.success(t('archive.main.Archiving2'))
      if (isFiling.value) {
        filingResult.value = { archiveNo: archiveRealNo(row), itemCount: filingItems.value.length }
        filingPhase.value = 'success'
        filingNotice.value = '归档审批已发起，卷内目录进入审批锁定'
      }
      await loadArchive()
    } catch (e) {
      if (isFiling.value) filingPhase.value = 'idle'
      if (e === 'cancel' || e === 'close') return
      if (e?.timeout) { await loadArchive(); return }
      ElMessage.error(e.message)
    } finally {
      if (isFiling.value) submittingVolume.value = false
    }
  })
}

/**
 * 内控红线，销毁不可逆：行内的【销毁】不能直调旧「一键销毁」接口，那样会绕过到期校验与
 * 双签，未届满档案一键就变 DISPOSED。这里带入该卷打开「发起销毁申请」弹窗——
 * 提交走 ArchiveDestroyService 合规链（到期校验＋双人复核），本页不直接落销毁。
 */
function destroyArchive(row) {
  openDestroy()
  selectedDestroyArchives.value = [row]
  refreshDestroyAppraisals([row])
}

/** 删除空卷（服务端只放行「待归档＋0 件」；非空/已归档由服务端拒并报原文，不在前端假装能删） */
async function deleteEmptyVolume(row) {
  try {
    await ElMessageBox.confirm(`确认删除空案卷${archiveSubject(row)}？该卷没有任何卷内件，删除后不可恢复，单据不受影响。`, '删除空卷', { type: 'warning' })
    await archiveApi.deleteVolume(row.id)
    if (isFiling.value && String(filingVolumeId.value) === String(row.id)) {
      filingVolumeId.value = null
      filingPhase.value = 'idle'
      filingResult.value = null
    }
    ElMessage.success(t('archive.main.Empty'))
    if (isFiling.value) {
      filingNotice.value = '空卷已删除，卷内业务单据不受影响'
      await loadArchive()
    } else {
      loadArchive()
    }
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e.message)
  }
}

/**
 * 校验会写库：结论要落 integrity_status，必须走显式 POST，不能用 GET——
 * GET 带写副作用的话，反复点「校验」就会反复写状态、把审计时间列污染（GET 不去重）。
 * 故走 archiveApi.verify（POST /{id}/verify），服务端持久化后回读列表刷新完整性状态列。
 */
async function verifyArchive(row) {
  if (!canRunLibraryCheck.value) {
    ElMessage.warning('当前账号无档案编辑权限，不能执行完整性校验')
    return
  }
  await runLocked('archive-verify-' + row.id, async () => {
    if (isLibrary.value) Object.assign(libraryCheck, { archiveId: row.id, phase: 'checking', status: '', message: '' })
    try {
      const motionDelay = isLibrary.value
        ? new Promise((resolve) => setTimeout(resolve, window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : 900))
        : Promise.resolve()
      const [r] = await Promise.all([archiveApi.verify(row.id), motionDelay])
      const status = r && typeof r === 'object' ? r.status : (r ? 'VERIFIED' : 'MISMATCH')
      const message = r?.message || ''
      row.integrityStatus = status
      if (isLibrary.value) Object.assign(libraryCheck, { phase: 'result', status, message })
      if (status === 'VERIFIED') ElMessage.success(message || t('archive.main.Integrity'))
      else if (status === 'UNVERIFIABLE') ElMessage.warning(message || t('archive.main.Cannot'))
      else ElMessage.error(message || t('archive.main.Integrity2'))
      await loadArchive()
    } catch (e) {
      if (isLibrary.value) Object.assign(libraryCheck, { phase: 'idle', status: '', message: '' })
      ElMessage.error(e.message)
    }
  })
}

// 初始化
// 三个页签不能在挂载时并发查询：只有「档案调阅」权限的人一进页面就吃两次
// 「缺少权限：compliance:archivedestroy:list」红色报错（数据没用到，请求却已经发了）。故按当前页签查询。
const TAB_LOADERS = {
  access: loadAccess,
  destroy: loadDestroy,
  archive: loadArchive,
}

async function reload() {
  loading.value = true
  try {
    await (TAB_LOADERS[tab.value] || loadAccess)()
    if (tab.value === 'archive') await loadAutoPending()
  } finally {
    loading.value = false
  }
}

watch(tab, reload)

async function focusArchiveById(archiveId) {
  if (!(isFiling.value || isLibrary.value)) return false
  const id = Number(archiveId)
  if (!Number.isSafeInteger(id) || id <= 0) return false
  const row = await archiveApi.getById(id)
  if (!row) return false
  archQ.keyword = row.archiveNo || row.title || ''
  pagerArchive.resetPage()
  await reload()
  return true
}

// 全局搜索命中后 router.push 同一路由只改 query，组件不会重挂载，须在 query 变化时重新聚焦目标卷
watch(() => route.query.archiveId, async (value) => {
  try { await focusArchiveById(value) } catch (e) { ElMessage.error(e.message) }
})

onMounted(async () => {
  loadArchiveTypes()
  const keyword = typeof route.query.keyword === 'string' ? route.query.keyword.trim() : ''
  if (keyword) archQ.keyword = keyword

  const expiring = Number(route.query.expiring)
  if (Number.isFinite(expiring) && expiring >= 0 && route.query.expiring !== undefined) {
    archQ.expiringDays = expiring
    archQ.archiveYear = null
  }

  const accessId = Number(route.query.accessId)
  if (isAccess.value && Number.isSafeInteger(accessId) && accessId > 0) {
    const row = await archiveAccessApi.getById(accessId)
    if (row) {
      await ensureArchiveDir()
      accesses.value = [row]
      pagerAccess.rows.value = [row]
      pagerAccess.total.value = 1
      selectedAccessId.value = row.id
      return
    }
  }

  const destroyId = Number(route.query.destroyId)
  if (isDestroy.value && Number.isSafeInteger(destroyId) && destroyId > 0) {
    const row = await archiveDestroyApi.getById(destroyId)
    if (row) {
      await ensureArchiveDir()
      destroys.value = [row]
      pagerDestroy.rows.value = [row]
      pagerDestroy.total.value = 1
      selectedDestroyId.value = row.id
      await loadDestroyReceipt(row)
      return
    }
  }

  let focused = false
  try { focused = await focusArchiveById(route.query.archiveId) } catch (e) { ElMessage.error(e.message) }
  // 待办/外部链接带着 panel=approval 进来：直接打开待审批池，省掉「再点一次」的找路成本
  if (route.query.panel === 'approval' && canApproveArchive.value) {
    await loadApprovalPool()
    dlgApprovalPool.value = true
  }
  if (focused) return
  await reload()
})

/**
 * 档案目录导出。scope='page' 只导当前页；scope='all' 按当前筛选分页拉全量再导，
 * 供离职交接／审计取档时不必「导出十几次再手工合并」。
 */
const exportingAll = ref(false)
async function fetchAllArchives() {
  const pageSize = 200
  const collected = []
  let pageNum = 1
  for (;;) {
    const res = await archiveApi.page({ pageNum, pageSize, ...archiveQueryBase() })
    const list = res.list || []
    collected.push(...list)
    const total = res.total || 0
    if (!list.length || list.length < pageSize || collected.length >= total) break
    pageNum += 1
    if (pageNum > 1000) break
  }
  return collected
}
/** 导出筛选条件的人读描述：写进水印，便于事后回答“这份文件是按什么条件导出的” */
function exportFilterText() {
  const parts = []
  if (archQ.keyword) parts.push(`关键字=${archQ.keyword}`)
  if (archQ.archiveType) parts.push(`类型=${archiveTypeLabel(archQ.archiveType)}`)
  if (archQ.archiveYear) parts.push(`年度=${archQ.archiveYear}`)
  if (archQ.retentionYears) parts.push(`保管期限=${archQ.retentionYears}年`)
  if (archQ.yearFrom || archQ.yearTo) parts.push(`年度区间=${archQ.yearFrom || '不限'}~${archQ.yearTo || '不限'}`)
  if (archQ.expiringDays != null) parts.push(`到期预警=${archQ.expiringDays}天`)
  return parts.length ? parts.join('；') : `全部（${isLibrary.value ? '档案库' : '归档整理'}当前视图）`
}

/** 当前导出结果中的最高密级：密级越高导出越要提示，审计取证也依赖这个标记 */
function highestSecurityLevel(rows) {
  const order = ['PUBLIC', 'INTERNAL', 'CONFIDENTIAL', 'SECRET']
  let top = 'PUBLIC'
  for (const row of rows) {
    const level = row.securityLevel || 'INTERNAL'
    if (order.indexOf(level) > order.indexOf(top)) top = level
  }
  return top
}

async function exportArchiveCsv(scope = 'page') {
  let rows
  if (scope === 'all') {
    exportingAll.value = true
    try { rows = await fetchAllArchives() } catch (e) { ElMessage.error(e.message); return } finally { exportingAll.value = false }
  } else {
    rows = archives.value
  }
  if (!rows.length) { ElMessage.warning(t('useBill.main.There')); return }
  // 导出即脱离系统边界：二次确认 + 文件内水印（导出人/时间/筛选/最高密级）
  const level = highestSecurityLevel(rows)
  const scopeText = scope === 'all' ? '全部筛选结果' : '当前页'
  try {
    await ElMessageBox.confirm(
      `本次导出${scopeText}共 ${rows.length} 卷，最高密级为「${securityLevelLabel(level)}」。\n`
      + `筛选条件：${exportFilterText()}\n`
      + '导出文件会写入导出人、导出时间、筛选条件与密级水印；请按对应密级要求保管，不得脱离受控范围流转。',
      '确认导出档案目录',
      { type: level === 'CONFIDENTIAL' || level === 'SECRET' ? 'warning' : 'info', confirmButtonText: '确认导出', cancelButtonText: '取消' },
    )
  } catch { return }
  const cols = [
    { label: '档案编号', get: (r) => r.archiveNo },
    { label: '题名', get: (r) => r.title },
    { label: '关联单据', get: (r) => billRefText(r) },
    { label: '类型', get: (r) => archiveTypeLabel(r.archiveType) },
    { label: '年度', get: (r) => r.archiveYear },
    { label: '期间', get: (r) => r.archivePeriod },
    { label: '保管期限', get: (r) => r.retentionYears },
    { label: '密级', get: (r) => securityLevelLabel(r.securityLevel) },
    { label: '状态', get: (r) => archStatusLabel(r.archiveStatus) },
    { label: '完整性', get: (r) => integrityLabel(r.integrityStatus) },
    { label: '立卷时间', get: (r) => formatDateTime(r.filingTime) },
  ]
  const header = cols.map((c) => c.label).join(',')
  const lines = rows.map((row) => cols.map((c) => {
    const v = c.get(row); if (v == null) return ''
    let s = String(v)
    if (s.includes(',') || s.includes('"') || s.includes('\n')) s = '"' + s.replace(/"/g, '""') + '"'
    return s
  }).join(','))
  const exporter = store.user?.nickName || store.user?.realName || store.user?.userName || store.user?.username || `用户${currentUserId.value}`
  const watermark = [
    '# 会计档案目录导出（受控件）',
    `# 导出人：${exporter}`,
    `# 导出时间：${formatDateTime(new Date())}`,
    `# 导出范围：${scopeText} 共 ${rows.length} 卷`,
    `# 筛选条件：${exportFilterText()}`,
    `# 最高密级：${securityLevelLabel(level)}`,
    '# 本文件按上述密级要求保管，不得脱离受控范围流转；再次分发须重新登记。',
    '',
  ]
  const csv = '\ufeff' + [...watermark, header, ...lines].join('\r\n')
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `${isLibrary.value ? '档案库目录' : '归档整理'}${scope === 'all' ? '_全部结果' : '_本页'}_${new Date().toISOString().slice(0, 10)}.csv`
  a.click(); URL.revokeObjectURL(a.href)
  ElMessage.success(`${t('useBill.main.CSV')}（${rows.length} 卷，最高密级：${securityLevelLabel(level)}）`)
}
</script>

<style scoped>
.pager { margin-top: 10px; justify-content: flex-end; }
/* 一 TAB = 一菜单：从菜单深链进来（tab 命中）时隐藏 tab 导航条，只显示该页 */
.tabless :deep(.el-tabs__header) { display: none; }

.batch-toolbar { display: flex; gap: 12px; align-items: center; flex-wrap: wrap; padding: 12px 14px; border: 1px solid #cadbd4; border-radius: 14px; background: #f4faf7; }
.batch-toolbar > span { color: #64777a; font-size: 12px; }
.batch-toolbar > span strong { color: #0e6963; font-size: 16px; font-variant-numeric: tabular-nums; }
.batch-toolbar > .el-button:first-of-type { margin-left: auto; }
.batch-card-checkbox { position: absolute; z-index: 4; top: 8px; right: 8px; }
.filing-shelf-card, .library-volume-card { box-sizing: border-box; }
.filing-shelf-card.is-checked, .library-volume-card.is-checked { border-color: #72afa3; background: #fff; box-shadow: 0 0 0 3px rgba(14, 105, 99, .08), 0 11px 23px rgba(32, 72, 68, .1); }
.library-volume-card.is-checked { border-color: #72afa3; }
.batch-result-summary { display: flex; gap: 18px; align-items: center; flex-wrap: wrap; margin-bottom: 14px; padding: 13px 15px; border-radius: 12px; background: #f3f7f5; color: #64777a; font-size: 12px; }
.batch-result-summary strong { color: #17343b; font-size: 18px; font-variant-numeric: tabular-nums; }
.batch-result-summary .is-success strong { color: #26775f; }
.batch-result-summary .is-danger strong { color: #b24d43; }
.batch-result-summary .el-checkbox { margin-left: auto; }
.batch-result-sub, .batch-result-error { display: block; margin-top: 4px; color: #849699; font-size: 10px; line-height: 1.5; }
.batch-result-error { color: #b24d43; }
.batch-dialog-intro { margin-bottom: 18px; padding: 12px 14px; border-radius: 10px; color: #536b68; background: #f1f8f4; font-size: 12px; line-height: 1.7; }
.batch-dialog-intro strong { color: #0e6963; font-size: 16px; }
.batch-dialog-hint { margin: 14px 0 0; color: #849699; font-size: 11px; line-height: 1.7; }
.batch-move-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.batch-preview-stage { max-height: 65vh; overflow: auto; padding: 4px; }
.batch-print-root { display: none; }
:global(html.dark .batch-toolbar) { border-color: #40534f; background: #263a36; }
:global(html.dark .batch-toolbar > span), :global(html.dark .batch-dialog-hint) { color: #9eb0ae; }
:global(html.dark .batch-result-summary) { background: #263a36; }
:global(html.dark .batch-result-summary strong) { color: #e3eeea; }
:global(html.dark .batch-dialog-intro) { color: #b9cfca; background: #263a36; }
@media (max-width: 640px) {
  .batch-toolbar > .el-button:first-of-type { margin-left: 0; }
  .batch-move-grid { grid-template-columns: minmax(0, 1fr); gap: 0; }
}
@media print {
  :global(body) * { visibility: hidden !important; }
  .batch-print-root, .batch-print-root * { visibility: visible !important; }
  .batch-print-root { position: absolute; top: 0; left: 0; display: block; width: 100%; padding: 0; }
  .batch-print-root :deep(.print-document) { width: 100%; min-height: 0; border: 0; box-shadow: none; }
  .batch-print-page + .batch-print-page { break-before: page; page-break-before: always; }
}

.access-workspace {
  --access-ink: #17343b;
  --access-muted: #708488;
  --access-line: #dce5df;
  --access-surface: rgba(255, 255, 255, .92);
  --access-accent: #0e6963;
  --access-paper: #fffdf7;
  display: grid;
  gap: 22px;
  padding: 24px;
  color: var(--access-ink);
}
.access-workspace__head { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; }
.access-eyebrow { display: block; margin-bottom: 7px; color: var(--access-accent); font-size: 11px; font-weight: 700; letter-spacing: .16em; }
.access-workspace__head h2 { margin: 0; font-size: 29px; line-height: 1.35; letter-spacing: -.02em; }
.access-workspace__head p { margin: 9px 0 0; color: var(--access-muted); font-size: 13px; line-height: 1.7; }
.access-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 13px; }
.access-metrics article { display: grid; grid-template-columns: 1fr auto; gap: 5px 12px; align-items: center; padding: 16px 18px; border: 1px solid var(--access-line); border-radius: 14px; background: var(--access-surface); box-shadow: 0 10px 24px rgba(29, 55, 58, .04); }
.access-metrics article > span { color: var(--access-muted); font-size: 11px; }
.access-metrics article strong { grid-row: span 2; color: var(--access-accent); font-size: 27px; font-weight: 500; font-variant-numeric: tabular-nums; }
.access-metrics article small { color: var(--access-muted); font-size: 10px; }
.access-metrics article.is-pending { border-color: #ead4a8; background: #fffaf0; }
.access-metrics article.is-pending strong { color: #b7792b; }
.access-metrics article.is-approved { border-color: #bcdccc; background: #f3fbf7; }
.access-metrics article.is-accessed { border-color: #b9d8e5; background: #f2f9fc; }
.access-filterbar { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 12px 14px; border: 1px solid var(--access-line); border-radius: 15px; background: var(--access-surface); flex-wrap: wrap; }
.access-filterbar__search { display: flex; align-items: center; gap: 8px; flex: 1 1 320px; min-width: 260px; }
.access-filterbar__search .el-input { flex: 1 1 auto; }
.access-status-tabs { display: flex; gap: 6px; flex-wrap: wrap; }
.access-status-tabs button { padding: 8px 14px; border: 1px solid transparent; border-radius: 999px; color: var(--access-muted); background: transparent; font: inherit; font-size: 12px; cursor: pointer; transition: background .18s ease, color .18s ease, border-color .18s ease; }
.access-status-tabs button:hover { color: var(--access-accent); background: rgba(14, 105, 99, .06); }
.access-status-tabs button.is-active { border-color: rgba(14, 105, 99, .2); color: var(--access-accent); background: rgba(14, 105, 99, .1); font-weight: 700; }
.access-layout { display: grid; grid-template-columns: minmax(320px, 390px) minmax(0, 1fr); gap: 20px; align-items: start; }
.access-tray { position: sticky; top: 84px; overflow: hidden; border: 1px solid #c9bda8; border-radius: 17px; background: linear-gradient(180deg, #f4eddf, #e8eee8); box-shadow: inset 0 1px rgba(255, 255, 255, .9), 0 18px 38px rgba(65, 53, 34, .08); }
.access-tray__head { position: relative; display: flex; align-items: center; justify-content: space-between; padding: 18px 18px 15px; border-bottom: 1px solid rgba(116, 92, 56, .14); background: rgba(255, 253, 247, .58); }
.access-tray__head span, .access-tray__head small { display: block; }
.access-tray__head div > span { font-size: 14px; font-weight: 700; }
.access-tray__head small { margin-top: 4px; color: #7b817c; font-size: 10px; }
.access-tray__clip { width: 38px; height: 13px; border: 1px solid var(--access-muted); border-radius: 4px; background: var(--access-line); box-shadow: inset 0 1px rgba(255, 255, 255, .7); }
.access-tray__list { display: grid; gap: 12px; max-height: 690px; padding: 16px; overflow: auto; }
.access-slip { position: relative; display: grid; gap: 11px; width: 100%; padding: 14px; overflow: hidden; border: 1px solid #ddd5c6; border-left: 4px solid #c7b998; border-radius: 4px 12px 12px 4px; color: var(--access-ink); background: repeating-linear-gradient(0deg, rgba(125, 105, 70, .018) 0 1px, transparent 1px 4px), var(--access-paper); box-shadow: 0 7px 16px rgba(65, 53, 34, .07); text-align: left; font: inherit; cursor: pointer; transition: transform .18s ease, border-color .18s ease, box-shadow .18s ease; }
.access-slip::after { position: absolute; right: -12px; bottom: -12px; width: 54px; height: 54px; border: 1px solid rgba(14, 105, 99, .12); border-radius: 50%; content: ''; }
.access-slip:hover { transform: translateY(-2px); border-color: #9ebbb2; box-shadow: 0 11px 21px rgba(65, 53, 34, .1); }
.access-slip.is-selected { border-color: #3e9b87; border-left-color: #0e6963; box-shadow: 0 0 0 2px rgba(14, 105, 99, .12), 0 12px 24px rgba(65, 53, 34, .1); }
.access-slip.is-pending { border-left-color: #c9963f; }
.access-slip.is-rejected { border-left-color: #c65f55; }
.access-slip.is-approved { border-left-color: #3f9275; }
.access-slip__top, .access-slip__foot { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.access-slip__top strong { color: var(--access-accent); font-size: 11px; letter-spacing: .04em; }
.access-slip__body { display: flex; align-items: center; gap: 12px; min-width: 0; }
.access-slip__volume { display: block; flex: 0 0 70px; height: 88px; }
.access-slip__volume :deep(.archive-volume) { transform: scale(.39); transform-origin: top left; }
.access-slip__copy { display: grid; gap: 4px; min-width: 0; }
.access-slip__copy strong { overflow: hidden; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.access-slip__copy small { color: var(--access-muted); font-size: 10px; }
.access-slip__copy > span { display: -webkit-box; overflow: hidden; color: #66736f; font-size: 11px; line-height: 1.5; -webkit-box-orient: vertical; -webkit-line-clamp: 2; }
.access-slip__foot { padding-top: 9px; border-top: 1px dashed rgba(116, 92, 56, .18); color: var(--access-muted); font-size: 10px; }
.access-stage { overflow: hidden; border: 1px solid var(--access-line); border-radius: 18px; background: var(--access-surface); box-shadow: 0 18px 40px rgba(29, 55, 58, .055); }
.access-stage__head { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 19px 22px; border-bottom: 1px solid var(--access-line); }
.access-stage__head span { color: var(--access-muted); font-size: 10px; letter-spacing: .12em; }
.access-stage__head h3 { margin: 5px 0 0; font-size: 19px; }
.access-volume-card { display: flex; align-items: center; gap: 26px; margin: 20px 22px 0; padding: 22px; border: 1px solid #e4ddcf; border-radius: 14px; background: linear-gradient(135deg, #faf7ef, #f0f5f1); }
.access-volume-card__object { flex: 0 0 176px; height: 224px; }
.access-volume-card__summary { display: grid; flex: 1; gap: 16px; min-width: 0; margin: 0; }
.access-volume-card__summary div { display: grid; gap: 5px; }
.access-volume-card__summary dt { color: var(--access-muted); font-size: 10px; }
.access-volume-card__summary dd { margin: 0; font-size: 13px; font-weight: 600; line-height: 1.5; }
.access-reason-card { margin: 16px 22px 0; padding: 16px 18px; border-left: 3px solid #83b5a8; border-radius: 0 10px 10px 0; background: rgba(14, 105, 99, .045); }
.access-reason-card span { color: var(--access-muted); font-size: 10px; }
.access-reason-card p { margin: 7px 0 0; font-size: 13px; line-height: 1.75; white-space: pre-wrap; }
.access-timeline { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; margin: 20px 22px 0; }
.access-timeline article { position: relative; display: flex; gap: 10px; padding: 13px; border: 1px solid var(--access-line); border-radius: 11px; background: rgba(255, 255, 255, .45); }
.access-timeline article > span { display: grid; flex: 0 0 27px; height: 27px; place-items: center; border: 1px solid #cbd7d2; border-radius: 50%; color: #8a9994; font-size: 10px; }
.access-timeline article strong, .access-timeline article small { display: block; }
.access-timeline article strong { font-size: 11px; }
.access-timeline article small { margin-top: 4px; color: var(--access-muted); font-size: 9px; line-height: 1.45; }
.access-timeline article.is-done { border-color: #bcdccc; background: #f3fbf7; }
.access-timeline article.is-done > span { border-color: #3f9275; color: #fff; background: #3f9275; }
.access-timeline article.is-rejected { border-color: #e4bcb7; background: #fff6f4; }
.access-timeline article.is-rejected > span { border-color: #c65f55; background: #c65f55; }
.access-permission { display: flex; align-items: flex-start; gap: 13px; margin: 18px 22px 0; padding: 16px 18px; border: 1px solid #ead4a8; border-radius: 12px; background: #fffaf0; }
.access-permission__icon { display: grid; flex: 0 0 34px; height: 34px; place-items: center; border-radius: 10px; color: #a66f27; background: rgba(183, 121, 43, .1); font-size: 17px; }
.access-permission strong { font-size: 13px; }
.access-permission p { margin: 5px 0 0; color: #756c5d; font-size: 11px; line-height: 1.65; }
.access-permission.is-approved { border-color: #bcdccc; background: #f3fbf7; }
.access-permission.is-approved .access-permission__icon { color: #2f7d66; background: rgba(47, 125, 102, .1); }
.access-permission.is-rejected { border-color: #e4bcb7; background: #fff6f4; }
.access-permission.is-rejected .access-permission__icon { color: #b34f46; background: rgba(179, 79, 70, .1); }
.access-actions { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-top: 20px; padding: 17px 22px; border-top: 1px solid var(--access-line); background: rgba(247, 250, 248, .65); }
.access-actions > span { color: var(--access-muted); font-size: 10px; line-height: 1.5; }
.access-actions > div { display: flex; gap: 8px; flex-wrap: wrap; justify-content: flex-end; }
.access-stage--empty { display: grid; min-height: 480px; place-items: center; }
.access-form-intro { display: flex; align-items: center; gap: 20px; margin-bottom: 20px; padding: 18px; border: 1px solid #e4ddcf; border-radius: 14px; background: linear-gradient(135deg, #faf7ef, #f0f5f1); }
.access-form-intro__object { display: block; flex: 0 0 124px; height: 158px; }
.access-form-intro__object :deep(.archive-volume) { transform: scale(.7); transform-origin: top left; }
.access-form-intro strong { font-size: 14px; }
.access-form-intro p { margin: 7px 0 0; color: #708488; font-size: 11px; line-height: 1.7; }
.access-choice { display: flex; gap: 10px; width: 100%; }
.access-choice :deep(.el-radio) { flex: 1; height: auto; margin: 0; padding: 10px 12px; border: 1px solid #dce5df; border-radius: 9px; }
.access-choice :deep(.el-radio__label) { white-space: normal; line-height: 1.4; }
.access-choice strong, .access-choice small { display: block; }
.access-choice small { margin-top: 3px; color: #708488; font-size: 10px; }
.access-form-boundary { display: flex; align-items: flex-start; gap: 8px; margin-top: 18px; padding: 12px 14px; border-radius: 10px; color: #65746f; background: rgba(14, 105, 99, .05); font-size: 11px; line-height: 1.6; }
.access-form-boundary .el-icon { margin-top: 2px; color: #0e6963; }

:global(html.dark .access-workspace) {
  --access-ink: #e3eeea;
  --access-muted: #b3c6c1;
  --access-line: #344b48;
  --access-surface: rgba(27, 43, 41, .94);
  --access-accent: #7cc4b2;
  --access-paper: #20302e;
}
:global(html.dark .access-tray) { border-color: #40534f; background: linear-gradient(180deg, #263a36, #1e302d); }
:global(html.dark .access-tray__head) { border-color: #40534f; background: rgba(255, 255, 255, .025); }
:global(html.dark .access-slip) { border-color: #40534f; box-shadow: 0 8px 18px rgba(0, 0, 0, .16); }
:global(html.dark .access-slip__copy > span), :global(html.dark .access-form-intro p) { color: #9eb0ae; }
:global(html.dark .access-volume-card), :global(html.dark .access-form-intro) { border-color: #40534f; background: linear-gradient(135deg, #233834, #20322e); }
:global(html.dark .access-timeline article) { border-color: #344b48; background: rgba(255, 255, 255, .025); }
:global(html.dark .access-timeline article.is-done) { border-color: #3f6d5d; background: #203a31; }
:global(html.dark .access-permission) { border-color: #66563c; background: #352f25; }
:global(html.dark .access-permission p) { color: #c4b79f; }
:global(html.dark .access-permission.is-approved) { border-color: #3f6d5d; background: #203a31; }
:global(html.dark .access-permission.is-rejected) { border-color: #714942; background: #382725; }
:global(html.dark .access-actions) { border-color: #344b48; background: rgba(255, 255, 255, .025); }
:global(html.dark .access-choice) :deep(.el-radio) { border-color: #344b48; }

@media (min-width: 761px) and (max-width: 1100px) {
  .access-workspace { padding: 20px; }
  .access-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .access-layout { grid-template-columns: minmax(0, 1fr); }
  .access-tray { position: static; }
  .access-tray__list { grid-template-columns: minmax(0, 1fr); max-height: none; }
}
@media (max-width: 760px) {
  .access-workspace { gap: 16px; padding: 16px; }
  .access-workspace__head { align-items: flex-start; flex-direction: column; }
  .access-workspace__head h2 { font-size: 24px; }
  .access-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 9px; }
  .access-metrics article { padding: 13px; }
  .access-filterbar { align-items: flex-start; flex-direction: column; }
  .access-layout { grid-template-columns: minmax(0, 1fr); gap: 16px; }
  .access-tray { position: static; }
  .access-tray__list { grid-template-columns: minmax(0, 1fr); max-height: none; }
  .access-volume-card { align-items: flex-start; gap: 16px; margin: 16px 16px 0; padding: 16px; }
  .access-volume-card__object { flex-basis: 132px; height: 168px; }
  .access-volume-card__object :deep(.archive-volume) { transform: scale(.75); transform-origin: top left; }
  .access-reason-card, .access-timeline, .access-permission { margin-right: 16px; margin-left: 16px; }
  .access-timeline { grid-template-columns: minmax(0, 1fr); gap: 8px; }
  .access-actions { align-items: flex-start; flex-direction: column; padding: 16px; }
  .access-actions > div { justify-content: flex-start; }
}
@media (max-width: 440px) {
  .access-metrics article { grid-template-columns: 1fr; }
  .access-metrics article strong { grid-row: auto; }
  .access-volume-card { align-items: stretch; flex-direction: column; }
  .access-volume-card__object { align-self: center; }
  .access-choice { flex-direction: column; }
}
@media (prefers-reduced-motion: reduce) {
  .access-slip, .access-status-tabs button { transition: none; }
  .access-slip:hover { transform: none; }
}

.destroy-workspace {
  --destroy-ink: #17343b;
  --destroy-muted: #708488;
  --destroy-line: #e3ded3;
  --destroy-surface: rgba(255, 255, 255, .94);
  --destroy-accent: #a45147;
  display: grid;
  gap: 22px;
  padding: 24px;
  color: var(--destroy-ink);
}
.destroy-workspace__head { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; }
.destroy-workspace__head > div:last-child { display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }
.destroy-eyebrow { display: block; margin-bottom: 7px; color: var(--destroy-accent); font-size: 11px; font-weight: 700; letter-spacing: .16em; }
.destroy-workspace__head h2 { margin: 0; font-size: 29px; line-height: 1.35; letter-spacing: -.02em; }
.destroy-workspace__head p { margin: 9px 0 0; color: var(--destroy-muted); font-size: 13px; line-height: 1.7; }
.destroy-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 13px; }
.destroy-metrics article { display: grid; grid-template-columns: 1fr auto; gap: 5px 12px; align-items: center; padding: 16px 18px; border: 1px solid var(--destroy-line); border-radius: 14px; background: var(--destroy-surface); box-shadow: 0 10px 24px rgba(29, 55, 58, .04); }
.destroy-metrics article > span, .destroy-metrics article small { color: var(--destroy-muted); font-size: 10px; }
.destroy-metrics article strong { grid-row: span 2; color: var(--destroy-accent); font-size: 27px; font-weight: 500; font-variant-numeric: tabular-nums; }
.destroy-metrics article.is-pending { border-color: #ead4a8; background: #fffaf0; }
.destroy-metrics article.is-pending strong { color: #b7792b; }
.destroy-metrics article.is-approved { border-color: #bcdccc; background: #f3fbf7; }
.destroy-metrics article.is-approved strong { color: #2f7d66; }
.destroy-metrics article.is-destroyed { border-color: #e4bcb7; background: #fff6f4; }
.destroy-filterbar { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 12px 14px; border: 1px solid var(--destroy-line); border-radius: 15px; background: var(--destroy-surface); flex-wrap: wrap; }
.destroy-filterbar__search { display: flex; align-items: center; gap: 8px; flex: 1 1 320px; min-width: 260px; }
.destroy-filterbar__search .el-input { flex: 1 1 auto; }
.destroy-status-tabs { display: flex; gap: 6px; flex-wrap: wrap; }
.destroy-status-tabs button { padding: 8px 14px; border: 1px solid transparent; border-radius: 999px; color: var(--destroy-muted); background: transparent; font: inherit; font-size: 12px; cursor: pointer; transition: background .18s ease, color .18s ease, border-color .18s ease; }
.destroy-status-tabs button:hover { color: var(--destroy-accent); background: rgba(164, 81, 71, .06); }
.destroy-status-tabs button.is-active { border-color: rgba(164, 81, 71, .22); color: var(--destroy-accent); background: rgba(164, 81, 71, .09); font-weight: 700; }
.destroy-layout { display: grid; grid-template-columns: minmax(320px, 390px) minmax(0, 1fr); gap: 20px; align-items: start; }
.destroy-tray { position: sticky; top: 84px; overflow: hidden; border: 1px solid #c9bda8; border-radius: 17px; background: linear-gradient(180deg, #f1eadf, #e9ece6); box-shadow: inset 0 1px rgba(255, 255, 255, .9), 0 18px 38px rgba(65, 53, 34, .08); }
.destroy-tray__head { display: flex; align-items: center; justify-content: space-between; padding: 18px 18px 15px; border-bottom: 1px solid rgba(116, 92, 56, .14); background: rgba(255, 253, 247, .58); }
.destroy-tray__head span, .destroy-tray__head small { display: block; }
.destroy-tray__head div > span { font-size: 14px; font-weight: 700; }
.destroy-tray__head small { margin-top: 4px; color: #7b817c; font-size: 10px; }
.destroy-tray__clip { width: 38px; height: 13px; border: 1px solid var(--destroy-muted); border-radius: 4px; background: var(--destroy-line); box-shadow: inset 0 1px rgba(255, 255, 255, .7); }
.destroy-tray__list { display: grid; gap: 12px; max-height: 690px; padding: 16px; overflow: auto; }
.destroy-dossier { position: relative; display: grid; gap: 12px; width: 100%; padding: 15px; overflow: hidden; border: 1px solid #ddd5c6; border-left: 4px solid #c7b998; border-radius: 4px 12px 12px 4px; color: var(--destroy-ink); background: #fffdf7; box-shadow: 0 7px 16px rgba(65, 53, 34, .07); text-align: left; font: inherit; cursor: pointer; transition: transform .18s ease, border-color .18s ease, box-shadow .18s ease; }
.destroy-dossier::after { position: absolute; right: 10px; bottom: 8px; width: 34px; height: 34px; border: 1px solid rgba(164, 81, 71, .12); border-radius: 50%; content: ''; }
.destroy-dossier:hover { transform: translateY(-2px); border-color: #b9a89a; box-shadow: 0 11px 21px rgba(65, 53, 34, .1); }
.destroy-dossier.is-selected { border-color: #b56d63; border-left-color: #a45147; box-shadow: 0 0 0 2px rgba(164, 81, 71, .12), 0 12px 24px rgba(65, 53, 34, .1); }
.destroy-dossier.is-rejected, .destroy-dossier.is-destroyed { border-left-color: #a45147; }
.destroy-dossier.is-approved { border-left-color: #3f9275; }
.destroy-dossier__top, .destroy-dossier__foot { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.destroy-dossier__top strong { color: #81534c; font-size: 11px; letter-spacing: .04em; }
.destroy-dossier__body { display: flex; align-items: center; gap: 12px; min-width: 0; }
.destroy-dossier__body > span:last-child { display: grid; flex: 1; gap: 4px; min-width: 0; }
.destroy-dossier__body strong { font-size: 13px; }
.destroy-dossier__body small { overflow: hidden; color: var(--destroy-muted); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.destroy-dossier__icon { display: grid; flex: 0 0 42px; height: 48px; place-items: center; border: 1px solid #d8c7b6; border-radius: 5px; color: #9b6259; background: linear-gradient(135deg, #fbf6ee, #eee2d5); font-size: 21px; }
.destroy-dossier__foot { padding-top: 9px; border-top: 1px dashed rgba(116, 92, 56, .18); color: var(--destroy-muted); font-size: 10px; }
.destroy-stage { overflow: hidden; border: 1px solid var(--destroy-line); border-radius: 18px; background: var(--destroy-surface); box-shadow: 0 18px 40px rgba(29, 55, 58, .055); }
.destroy-stage__head { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 19px 22px; border-bottom: 1px solid var(--destroy-line); }
.destroy-stage__head span { color: var(--destroy-muted); font-size: 10px; letter-spacing: .12em; }
.destroy-stage__head h3 { margin: 5px 0 0; font-size: 19px; }
.destroy-volume-card { display: flex; align-items: center; gap: 30px; min-height: 290px; margin: 20px 22px 0; padding: 22px; border: 1px solid #e4ddcf; border-radius: 14px; background: linear-gradient(135deg, #faf7ef, #f2ece4); }
.destroy-volume-stack { position: relative; flex: 0 0 250px; height: 238px; }
.destroy-volume-stack :deep(.archive-volume) { position: absolute; transform-origin: top left; }
.destroy-volume-stack :deep(.archive-volume:nth-child(1)) { z-index: 3; left: 18px; top: 4px; transform: rotate(-5deg); }
.destroy-volume-stack :deep(.archive-volume:nth-child(2)) { z-index: 2; left: 48px; top: 10px; transform: rotate(2deg); }
.destroy-volume-stack :deep(.archive-volume:nth-child(3)) { z-index: 1; left: 76px; top: 16px; transform: rotate(7deg); }
.destroy-volume-stack__more { position: absolute; z-index: 4; right: 4px; bottom: 4px; display: grid; width: 36px; height: 36px; place-items: center; border-radius: 50%; color: #fff; background: #8e5b52; font-size: 12px; font-weight: 700; }
.destroy-volume-card__summary { display: grid; flex: 1; gap: 16px; min-width: 0; margin: 0; }
.destroy-volume-card__summary div { display: grid; gap: 5px; }
.destroy-volume-card__summary dt { color: var(--destroy-muted); font-size: 10px; }
.destroy-volume-card__summary dd { margin: 0; font-size: 13px; font-weight: 600; line-height: 1.5; }
.destroy-archive-list, .destroy-conditions { margin: 20px 22px 0; }
.destroy-section-title { display: flex; align-items: baseline; justify-content: space-between; gap: 14px; margin-bottom: 10px; }
.destroy-section-title span { font-size: 13px; font-weight: 700; }
.destroy-section-title small { color: var(--destroy-muted); font-size: 10px; }
.destroy-archive-list article { display: flex; align-items: center; gap: 12px; padding: 11px 13px; border: 1px solid var(--destroy-line); border-radius: 10px; background: rgba(255, 255, 255, .45); }
.destroy-archive-list article + article { margin-top: 8px; }
.destroy-archive-list__mark { display: grid; flex: 0 0 32px; height: 36px; place-items: center; border-radius: 7px; color: #8e5b52; background: #f4e9e1; }
.destroy-archive-list article > div { display: grid; flex: 1; gap: 3px; min-width: 0; }
.destroy-archive-list strong { overflow: hidden; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.destroy-archive-list small, .destroy-archive-list__date { color: var(--destroy-muted); font-size: 10px; }
.destroy-archive-list__date { flex: 0 0 auto; }
.destroy-reason-card { margin: 16px 22px 0; padding: 16px 18px; border-left: 3px solid #b9897f; border-radius: 0 10px 10px 0; background: rgba(164, 81, 71, .045); }
.destroy-reason-card span { color: var(--destroy-muted); font-size: 10px; }
.destroy-reason-card p { margin: 7px 0 0; font-size: 13px; line-height: 1.75; white-space: pre-wrap; }
.destroy-timeline { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 10px; margin: 20px 22px 0; }
.destroy-timeline article { display: flex; gap: 9px; padding: 13px 11px; border: 1px solid var(--destroy-line); border-radius: 11px; background: rgba(255, 255, 255, .45); }
.destroy-timeline article > span { display: grid; flex: 0 0 27px; height: 27px; place-items: center; border: 1px solid #cbd7d2; border-radius: 50%; color: #8a9994; font-size: 10px; }
.destroy-timeline strong, .destroy-timeline small { display: block; }
.destroy-timeline strong { font-size: 11px; }
.destroy-timeline small { margin-top: 4px; color: var(--destroy-muted); font-size: 9px; line-height: 1.45; }
.destroy-timeline article.is-done { border-color: #bcdccc; background: #f3fbf7; }
.destroy-timeline article.is-done > span { border-color: #3f9275; color: #fff; background: #3f9275; }
.destroy-timeline article.is-rejected { border-color: #e4bcb7; background: #fff6f4; }
.destroy-timeline article.is-rejected > span { border-color: #a45147; background: #a45147; }
.destroy-conditions { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 9px; }
.destroy-conditions .destroy-section-title { grid-column: 1 / -1; margin-bottom: 0; }
.destroy-conditions article { display: flex; align-items: flex-start; gap: 10px; padding: 13px; border: 1px solid var(--destroy-line); border-radius: 11px; background: rgba(255, 255, 255, .45); }
.destroy-conditions article > .el-icon { margin-top: 1px; color: #b7792b; font-size: 17px; }
.destroy-conditions article strong, .destroy-conditions article small { display: block; }
.destroy-conditions article strong { font-size: 11px; }
.destroy-conditions article small { margin-top: 4px; color: var(--destroy-muted); font-size: 10px; line-height: 1.5; }
.destroy-conditions article.is-done { border-color: #bcdccc; background: #f3fbf7; }
.destroy-conditions article.is-done > .el-icon { color: #2f7d66; }
.destroy-conditions article.is-blocked { border-color: #e4bcb7; background: #fff6f4; }
.destroy-conditions article.is-blocked > .el-icon { color: #a45147; }
.destroy-actions { display: flex; align-items: center; justify-content: space-between; gap: 16px; margin-top: 20px; padding: 17px 22px; border-top: 1px solid var(--destroy-line); background: rgba(247, 250, 248, .65); }
.destroy-actions > span { color: var(--destroy-muted); font-size: 10px; line-height: 1.5; }
.destroy-actions > div { display: flex; gap: 8px; flex-wrap: wrap; justify-content: flex-end; }
.destroy-stage--empty { display: grid; min-height: 480px; place-items: center; }
.destroy-form-intro { display: flex; align-items: center; gap: 16px; margin-bottom: 20px; padding: 18px; border: 1px solid #e4ddcf; border-radius: 14px; background: linear-gradient(135deg, #faf7ef, #f2ece4); }
.destroy-form-intro__seal { display: grid; flex: 0 0 54px; height: 62px; place-items: center; border: 1px solid #cda99e; border-radius: 8px; color: #a45147; background: #f8eae4; font-size: 27px; }
.destroy-form-intro strong { font-size: 14px; }
.destroy-form-intro p { margin: 7px 0 0; color: var(--destroy-muted); font-size: 11px; line-height: 1.7; }
.destroy-form-picker { display: flex; align-items: flex-start; gap: 10px; width: 100%; }
.destroy-form-selected { display: grid; flex: 1; gap: 8px; min-width: 0; }
.destroy-form-volume { display: flex; align-items: center; gap: 12px; padding: 10px; border: 1px solid #e4ddcf; border-radius: 10px; background: #fffdf8; }
.destroy-form-volume__object { display: block; flex: 0 0 58px; height: 74px; overflow: hidden; }
.destroy-form-volume__object :deep(.archive-volume) { transform: scale(.33); transform-origin: top left; }
.destroy-form-volume > div { display: grid; flex: 1; gap: 4px; min-width: 0; }
.destroy-form-volume strong { overflow: hidden; font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.destroy-form-volume small, .destroy-form-volume div > span { color: var(--destroy-muted); font-size: 10px; }
.destroy-form-volume div > span.is-blocked { color: #a45147; font-weight: 700; }
.destroy-form-empty { padding: 18px; border: 1px dashed #d8c7b6; border-radius: 10px; color: #8a8176; background: #faf7f1; font-size: 12px; line-height: 1.6; }
.destroy-form-boundary { display: flex; align-items: flex-start; gap: 8px; margin-top: 18px; padding: 12px 14px; border-radius: 10px; color: #65746f; background: rgba(14, 105, 99, .05); font-size: 11px; line-height: 1.6; }
.destroy-form-boundary .el-icon { margin-top: 2px; color: #0e6963; }
.destroy-form-boundary.is-blocked { color: #8e4c43; background: #fff1ed; }
.destroy-form-boundary.is-blocked .el-icon { color: #a45147; }
.appraisal-volume { display: flex; align-items: center; gap: 12px; padding: 12px; border: 1px solid #e4ddcf; border-radius: 10px; background: #fffdf8; }
.appraisal-volume > div { display: grid; flex: 1; gap: 4px; min-width: 0; }
.appraisal-volume strong { overflow: hidden; font-size: 13px; text-overflow: ellipsis; white-space: nowrap; }
.appraisal-volume small, .appraisal-volume div > span { color: var(--destroy-muted); font-size: 11px; }
.appraisal-alert { margin-top: 14px; }
.appraisal-history { margin-top: 22px; }
.appraisal-history article { margin-top: 9px; padding: 12px 14px; border: 1px solid var(--destroy-line); border-radius: 10px; background: var(--destroy-surface); }
.appraisal-history article > div { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; }
.appraisal-history strong { font-size: 12px; }
.appraisal-history time { margin-left: auto; color: var(--destroy-muted); font-size: 10px; }
.appraisal-history p { margin: 9px 0; color: var(--destroy-ink); font-size: 12px; line-height: 1.7; white-space: pre-wrap; }
.appraisal-history small { color: var(--destroy-muted); font-size: 10px; line-height: 1.6; }

:global(html.dark .destroy-workspace) {
  --destroy-ink: #eee4dc;
  --destroy-muted: #c9bbb3;
  --destroy-line: #4b403b;
  --destroy-surface: rgba(38, 33, 31, .95);
  --destroy-accent: #d99285;
}
:global(html.dark .destroy-tray) { border-color: #51463f; background: linear-gradient(180deg, #302b27, #252d2a); }
:global(html.dark .destroy-tray__head) { border-color: #51463f; background: rgba(255, 255, 255, .025); }
:global(html.dark .destroy-dossier) { border-color: #51463f; color: var(--destroy-ink); background: #2e2926; box-shadow: 0 8px 18px rgba(0, 0, 0, .16); }
:global(html.dark .destroy-dossier__top strong) { color: #d99285; }
:global(html.dark .destroy-dossier__icon) { border-color: #665046; color: #d99285; background: #3a2e29; }
:global(html.dark .destroy-volume-card), :global(html.dark .destroy-form-intro) { border-color: #51463f; background: linear-gradient(135deg, #332d29, #2b2c28); }
:global(html.dark .destroy-archive-list article), :global(html.dark .destroy-timeline article), :global(html.dark .destroy-conditions article) { border-color: #4b403b; background: rgba(255, 255, 255, .025); }
:global(html.dark .destroy-timeline article.is-done), :global(html.dark .destroy-conditions article.is-done) { border-color: #3f6d5d; background: #203a31; }
:global(html.dark .destroy-timeline article.is-rejected), :global(html.dark .destroy-conditions article.is-blocked) { border-color: #714942; background: #382725; }
:global(html.dark .destroy-actions) { border-color: #4b403b; background: rgba(255, 255, 255, .025); }
:global(html.dark .destroy-form-volume) { border-color: #51463f; background: #2e2926; }
:global(html.dark .destroy-form-empty) { border-color: #665046; color: #b6a79e; background: #2e2926; }
:global(html.dark .destroy-form-boundary.is-blocked) { color: #e0a097; background: #382725; }

@media (min-width: 761px) and (max-width: 1100px) {
  .destroy-workspace { padding: 20px; }
  .destroy-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .destroy-layout { grid-template-columns: minmax(0, 1fr); }
  .destroy-tray { position: static; }
  .destroy-tray__list { grid-template-columns: minmax(0, 1fr); max-height: none; }
}
@media (max-width: 760px) {
  .destroy-workspace { gap: 16px; padding: 16px; }
  .destroy-workspace__head { align-items: flex-start; flex-direction: column; }
  .destroy-workspace__head h2 { font-size: 24px; }
  .destroy-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 9px; }
  .destroy-metrics article { padding: 13px; }
  .destroy-filterbar { align-items: flex-start; flex-direction: column; }
  .destroy-layout { grid-template-columns: minmax(0, 1fr); gap: 16px; }
  .destroy-tray { position: static; }
  .destroy-tray__list { grid-template-columns: minmax(0, 1fr); max-height: none; }
  .destroy-volume-card { align-items: stretch; flex-direction: column; gap: 12px; margin: 16px 16px 0; padding: 16px; }
  .destroy-volume-stack { align-self: center; }
  .destroy-archive-list, .destroy-conditions, .destroy-timeline { margin-right: 16px; margin-left: 16px; }
  .destroy-timeline { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .destroy-reason-card { margin-right: 16px; margin-left: 16px; }
  .destroy-actions { align-items: flex-start; flex-direction: column; padding: 16px; }
  .destroy-actions > div { justify-content: flex-start; }
  .destroy-section-title { align-items: flex-start; flex-direction: column; gap: 4px; }
  .destroy-form-picker { flex-direction: column; }
  .destroy-form-picker > .el-button { align-self: flex-end; }
}
@media (max-width: 440px) {
  .destroy-metrics article { grid-template-columns: 1fr; }
  .destroy-metrics article strong { grid-row: auto; }
  .destroy-volume-stack { transform: scale(.82); transform-origin: top center; margin-bottom: -38px; }
  .destroy-timeline, .destroy-conditions { grid-template-columns: minmax(0, 1fr); }
  .destroy-archive-list article { align-items: flex-start; flex-wrap: wrap; }
  .destroy-archive-list__date { width: 100%; padding-left: 44px; }
}
@media (prefers-reduced-motion: reduce) {
  .destroy-dossier, .destroy-status-tabs button { transition: none; }
  .destroy-dossier:hover { transform: none; }
}

.library-workspace {
  --library-ink: #17343b;
  --library-muted: #708488;
  --library-line: #dce5df;
  --library-surface: rgba(255, 255, 255, .9);
  --library-accent: #0e6963;
  display: grid;
  gap: 22px;
  padding: 24px;
  color: var(--library-ink);
}
.library-workspace__head { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; }
.library-eyebrow { display: block; margin-bottom: 7px; color: var(--library-accent); font-size: 11px; font-weight: 700; letter-spacing: .16em; }
.library-workspace__head h2 { margin: 0; font-size: 29px; line-height: 1.35; letter-spacing: -.02em; }
.library-workspace__head p { margin: 9px 0 0; color: var(--library-muted); font-size: 13px; line-height: 1.7; }
.library-metrics { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.library-metrics article { display: grid; grid-template-columns: 1fr auto; gap: 5px 12px; align-items: center; padding: 17px 19px; border: 1px solid var(--library-line); border-radius: 15px; background: var(--library-surface); box-shadow: 0 10px 25px rgba(29, 55, 58, .045); }
.library-metrics article > span { color: var(--library-muted); font-size: 11px; }
.library-metrics article strong { grid-row: span 2; color: var(--library-accent); font-size: 28px; font-weight: 500; font-variant-numeric: tabular-nums; }
.library-metrics article small { color: var(--library-muted); font-size: 10px; }
.library-metrics article.is-alert { border-color: #e6c7a6; background: #fffaf3; }
.library-metrics article.is-alert strong { color: #b36b28; }
.library-filters { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; padding: 14px; border: 1px solid var(--library-line); border-radius: 15px; background: var(--library-surface); }
.library-filters .el-input { width: min(300px, 100%); }
.library-filters .el-select { width: 170px; }
.library-filters .el-input-number { width: 120px; }
.library-hit-note { display: flex; align-items: center; gap: 6px; margin-top: 10px; padding: 8px 12px; border-radius: 10px; background: #eef7f3; color: #0e6963; font-size: 12px; }
.library-hit-note strong { color: #0b534d; }
.library-chips { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin-top: 10px; }
.library-chips :deep(.el-tag) { max-width: 260px; overflow: hidden; text-overflow: ellipsis; }
.library-layout { display: grid; grid-template-columns: minmax(320px, 370px) minmax(0, 1fr); gap: 20px; align-items: start; }
.library-cabinet { position: sticky; top: 84px; overflow: hidden; border: 1px solid #c9bda8; border-radius: 17px; background: linear-gradient(180deg, #f4eddf, #e8eee8); box-shadow: inset 0 1px rgba(255, 255, 255, .9), 0 18px 38px rgba(65, 53, 34, .08); }
.library-cabinet__head { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 16px 17px 13px; border-bottom: 1px solid rgba(116, 92, 56, .14); background: rgba(255, 253, 247, .58); }
.library-cabinet__head strong, .library-cabinet__head small { display: block; }
.library-cabinet__head strong { font-size: 14px; }
.library-cabinet__head small { margin-top: 4px; color: var(--library-muted); font-size: 10px; }
.library-cabinet__head > span { padding: 4px 8px; border: 1px solid #d2c5ae; border-radius: 99px; color: #8a7250; font-size: 9px; }
.library-cabinet__grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; max-height: 690px; min-height: 360px; padding: 15px 13px; overflow-y: auto; background: repeating-linear-gradient(90deg, transparent 0 calc(50% - 1px), rgba(113, 88, 50, .06) calc(50% - 1px) 50%); }
.library-volume-card { display: flex; flex-direction: column; align-items: stretch; min-width: 0; padding: 10px 9px 12px; overflow: hidden; border: 1px solid transparent; border-radius: 12px; color: inherit; background: rgba(255, 255, 255, .64); cursor: pointer; text-align: left; transition: border-color .2s, box-shadow .2s, transform .2s, background .2s; }
.library-volume-card:hover { transform: translateY(-3px); border-color: #b9cfc6; background: rgba(255, 255, 255, .94); }
.library-volume-card:focus-visible { outline: 3px solid rgba(14, 105, 99, .22); outline-offset: 1px; }
.library-volume-card.is-selected { border-color: #72afa3; background: #fff; box-shadow: 0 0 0 3px rgba(14, 105, 99, .08), 0 11px 23px rgba(32, 72, 68, .1); }
.library-volume-card.is-attention { border-color: #e7c6a6; }
.library-volume-card__object { align-self: center; width: 176px; height: 126px; transform: scale(.56); transform-origin: top center; margin-bottom: -98px; }
.library-volume-card__object :deep(.archive-volume) { width: 176px; height: 224px; }
.library-volume-card__caption { display: flex; flex-direction: column; min-width: 0; margin-top: 98px; }
.library-volume-card__caption > strong, .library-volume-card__caption > small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.library-volume-card__caption > strong { font-size: 11px; line-height: 1.5; }
.library-volume-card__caption > small { margin-top: 4px; color: var(--library-muted); font-size: 9px; }
.library-integrity-badge { display: inline-flex; gap: 5px; align-items: center; align-self: flex-start; margin-top: 9px; padding: 3px 6px; border-radius: 99px; color: #64777a; background: #edf1f0; font-size: 9px; white-space: nowrap; }
.library-integrity-badge i { width: 5px; height: 5px; border-radius: 50%; background: currentColor; }
.library-integrity-badge.is-success { color: #26775f; background: #e6f4ed; }
.library-integrity-badge.is-danger { color: #b24d43; background: #fbeae7; }
.library-integrity-badge.is-warning { color: #a46a24; background: #fbf0dd; }
.library-cabinet :deep(.el-pagination) { padding: 10px 12px 14px; background: rgba(255, 253, 247, .58); }
.library-stage { display: grid; gap: 18px; min-width: 0; padding: 24px; border: 1px solid var(--library-line); border-radius: 20px; background: var(--library-surface); box-shadow: 0 20px 50px rgba(30, 61, 61, .07); }
.library-volume-head { display: grid; grid-template-columns: 190px minmax(0, 1fr); gap: 24px; align-items: center; padding-bottom: 22px; border-bottom: 1px solid var(--library-line); }
.library-volume-object { position: relative; display: flex; align-items: center; justify-content: center; min-height: 244px; overflow: hidden; border: 1px solid #e3ddcf; border-radius: 16px; background: radial-gradient(circle at 50% 65%, #dcebe3, transparent 64%), linear-gradient(135deg, #f5f1e6, #e9efe9); }
.library-volume-object::after { position: absolute; right: 12px; bottom: 10px; left: 12px; height: 8px; border-radius: 50%; background: rgba(48, 65, 55, .08); filter: blur(4px); content: ''; }
.library-volume-object :deep(.archive-volume) { z-index: 1; }
.library-scan { position: absolute; z-index: 2; right: 12px; left: 12px; height: 34px; border-top: 2px solid #3fa78e; background: linear-gradient(180deg, rgba(73, 180, 151, .23), transparent); box-shadow: 0 -7px 20px rgba(73, 180, 151, .13); animation: library-scan 1.15s ease-in-out infinite alternate; }
@keyframes library-scan { from { top: 24px; } to { top: 190px; } }
.library-volume-summary { min-width: 0; }
.library-volume-summary__title { display: flex; gap: 14px; align-items: flex-start; justify-content: space-between; }
.library-volume-summary__title > div { min-width: 0; }
.library-volume-summary__title span { color: var(--library-muted); font-size: 10px; letter-spacing: .08em; }
.library-volume-summary__title h3 { margin: 6px 0 0; font-size: 22px; line-height: 1.4; overflow-wrap: anywhere; }
.library-volume-summary__title small { display: block; margin-top: 6px; color: var(--library-accent); font-size: 11px; }
.library-volume-stats { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 15px 12px; margin: 20px 0 16px; }
.library-volume-stats div { min-width: 0; }
.library-volume-stats dt { color: var(--library-muted); font-size: 10px; }
.library-volume-stats dd { margin: 5px 0 0; font-size: 12px; font-weight: 650; line-height: 1.5; overflow-wrap: anywhere; }
.library-location { display: flex; gap: 7px; align-items: center; min-height: 30px; padding: 7px 10px; border-radius: 9px; color: var(--library-muted); background: rgba(14, 105, 99, .055); font-size: 10px; line-height: 1.5; }
.library-integrity { display: grid; grid-template-columns: 48px minmax(0, 1fr) auto; gap: 15px; align-items: center; padding: 18px; border: 1px solid #cadbd4; border-radius: 15px; background: #f1f8f4; transition: border-color .25s, background .25s; }
.library-integrity.is-success { border-color: #add5c2; background: #edf8f1; }
.library-integrity.is-danger { border-color: #e4b7af; background: #fff2ef; }
.library-integrity.is-warning { border-color: #e5c99e; background: #fff8ec; }
.library-integrity__mark { display: flex; align-items: center; justify-content: center; width: 46px; height: 46px; border: 1px solid currentColor; border-radius: 50%; color: #5d8177; background: rgba(255, 255, 255, .62); font-size: 24px; }
.library-integrity.is-success .library-integrity__mark { color: #2d8968; }
.library-integrity.is-danger .library-integrity__mark { color: #c15d50; }
.library-integrity.is-warning .library-integrity__mark { color: #b97c30; }
.library-integrity__body { min-width: 0; }
.library-integrity__body > span { color: var(--library-muted); font-size: 9px; letter-spacing: .1em; }
.library-integrity__body strong { display: block; margin-top: 3px; font-size: 15px; }
.library-integrity__body p { margin: 6px 0 0; color: var(--library-muted); font-size: 11px; line-height: 1.65; }
.library-integrity__body small { display: block; margin-top: 7px; color: var(--library-muted); font-size: 9px; line-height: 1.6; }
.library-contents { padding-top: 2px; }
.library-section-title { display: flex; gap: 14px; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.library-section-title span, .library-section-title small { display: block; }
.library-section-title span { font-size: 14px; font-weight: 650; }
.library-section-title small { margin-top: 4px; color: var(--library-muted); font-size: 10px; }
.library-item-list { display: grid; gap: 8px; max-height: 330px; overflow-y: auto; }
.library-item { display: grid; grid-template-columns: 38px minmax(0, 1fr) auto; gap: 12px; align-items: center; padding: 11px 13px; border: 1px solid var(--library-line); border-radius: 11px; background: rgba(248, 250, 247, .75); }
.library-item__seq { display: flex; align-items: center; justify-content: center; width: 34px; height: 34px; border: 1px solid #c7d8d1; border-radius: 9px; color: var(--library-accent); background: #fff; font-size: 12px; font-weight: 650; }
.library-item > div { min-width: 0; }
.library-item strong, .library-item small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.library-item strong { font-size: 12px; }
.library-item small { margin-top: 4px; color: var(--library-muted); font-size: 9px; }
.library-item__position { padding: 4px 8px; border-radius: 99px; color: #637b76; background: #e8f0ec; font-size: 9px; white-space: nowrap; }
.library-actions { display: flex; gap: 16px; align-items: center; justify-content: space-between; padding-top: 16px; border-top: 1px solid var(--library-line); }
.library-actions > span { color: var(--library-muted); font-size: 10px; line-height: 1.6; }
.is-spinning { animation: library-spin .9s linear infinite; }
@keyframes library-spin { to { transform: rotate(360deg); } }

:global(html.dark .library-workspace) { --library-ink: #e3eeea; --library-muted: #9eb0ae; --library-line: #344b48; --library-surface: rgba(27, 43, 41, .94); --library-accent: #7cc4b2; }
:global(html.dark .library-cabinet) { border-color: #5e5545; background: linear-gradient(180deg, #3a352b, #263833); }
:global(html.dark .library-cabinet__head) { border-color: #514b3e; background: rgba(14, 25, 22, .35); }
:global(html.dark .library-cabinet__head > span) { border-color: #625945; color: #c7b58f; }
:global(html.dark .library-volume-card) { background: rgba(12, 27, 23, .52); }
:global(html.dark .library-volume-card:hover), :global(html.dark .library-volume-card.is-selected) { background: #203831; }
:global(html.dark .library-volume-card.is-attention) { border-color: #76553c; }
:global(html.dark .library-metrics article.is-alert) { border-color: #675338; background: #3b3426; }
:global(html.dark .library-metrics article.is-alert strong) { color: #dec697; }
:global(html.dark .library-volume-object) { border-color: #465149; background: radial-gradient(circle at 50% 65%, #2f4d43, transparent 64%), linear-gradient(135deg, #29362f, #22322d); }
:global(html.dark .library-integrity) { border-color: #3d5d51; background: #263b32; }
:global(html.dark .library-integrity.is-success) { border-color: #3d6554; background: #263d32; }
:global(html.dark .library-integrity.is-danger) { border-color: #76504a; background: #432f2c; }
:global(html.dark .library-integrity.is-warning) { border-color: #675338; background: #3b3426; }
:global(html.dark .library-integrity__mark) { background: rgba(9, 23, 19, .45); }
:global(html.dark .library-location) { background: rgba(124, 196, 178, .07); }
:global(html.dark .library-item) { border-color: #344b48; background: #20302e; }
:global(html.dark .library-item__seq) { border-color: #446158; background: #263d36; }
:global(html.dark .library-item__position) { color: #b6cbc3; background: #2b423a; }
:global(html.dark .library-integrity-badge) { color: #b5c3c0; background: #2e403c; }
:global(html.dark .library-integrity-badge.is-success) { color: #9bd2b7; background: #294638; }
:global(html.dark .library-integrity-badge.is-danger) { color: #efb0a7; background: #4a302d; }
:global(html.dark .library-integrity-badge.is-warning) { color: #dec697; background: #433a2a; }

@media (min-width: 761px) and (max-width: 1100px) {
  .library-workspace { padding: 20px; }
  .library-layout { grid-template-columns: minmax(0, 1fr); gap: 16px; }
  .library-cabinet { position: static; }
  .library-cabinet__grid { grid-template-columns: repeat(3, minmax(0, 1fr)); min-height: auto; max-height: 450px; }
}
@media (max-width: 760px) {
  .library-workspace { gap: 16px; padding: 14px; }
  .library-workspace__head { align-items: flex-start; flex-direction: column; gap: 14px; }
  .library-workspace__head h2 { font-size: 24px; }
  .library-metrics { gap: 8px; }
  .library-metrics article { grid-template-columns: 1fr; padding: 12px; }
  .library-metrics article strong { grid-row: auto; font-size: 23px; }
  .library-filters { align-items: stretch; }
  .library-filters .el-input, .library-filters .el-select { width: 100%; }
  .library-filters .el-input-number { flex: 1; }
  .library-layout { grid-template-columns: minmax(0, 1fr); gap: 16px; }
  .library-cabinet { position: static; }
  .library-cabinet__grid { grid-template-columns: repeat(2, minmax(0, 1fr)); min-height: auto; max-height: 460px; }
  .library-stage { padding: 16px; }
  .library-volume-head { grid-template-columns: minmax(0, 1fr); }
  .library-volume-object { min-height: 225px; }
  .library-integrity { grid-template-columns: 38px minmax(0, 1fr); padding: 14px; }
  .library-integrity__mark { width: 36px; height: 36px; font-size: 20px; }
  .library-integrity > .el-button { grid-column: 2; justify-self: start; }
  .library-item { grid-template-columns: 34px minmax(0, 1fr); gap: 10px; }
  .library-item__position { grid-column: 2; justify-self: start; }
  .library-actions { align-items: flex-start; flex-direction: column; }
}
@media (max-width: 440px) {
  .library-workspace { padding: 10px; }
  .library-cabinet__grid { grid-template-columns: minmax(0, 1fr); }
  .library-volume-card { display: grid; grid-template-columns: 116px minmax(0, 1fr); gap: 8px; align-items: center; }
  .library-volume-card__object { align-self: start; justify-self: start; width: 176px; transform: scale(.6); transform-origin: top left; margin-bottom: -90px; }
  .library-volume-card__caption { margin-top: 0; }
  .library-volume-stats { gap: 14px 8px; }
  .library-item { padding: 10px; }
}
@media (prefers-reduced-motion: reduce) {
  .library-volume-card { transition: none; }
  .library-volume-card:hover { transform: none; }
  .library-scan, .is-spinning { animation: none !important; }
}

.filing-workspace {
  --filing-ink: #17343b;
  --filing-muted: #6d8185;
  --filing-line: #dce7e3;
  --filing-paper: #fffdf7;
  --filing-surface: rgba(255, 255, 255, .86);
  --filing-accent: #0e6963;
  --filing-soft: #edf7f3;
  display: grid;
  gap: 22px;
  padding: 24px;
  color: var(--filing-ink);
}

.filing-workspace__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
}

.filing-eyebrow {
  display: block;
  margin-bottom: 7px;
  color: var(--filing-accent);
  font-size: 11px;
  font-weight: 700;
  letter-spacing: .16em;
}

.filing-workspace__head h2 { margin: 0; font-size: clamp(24px, 2.3vw, 34px); letter-spacing: -.04em; }
.filing-workspace__head p { max-width: 760px; margin: 9px 0 0; color: var(--filing-muted); font-size: 13px; line-height: 1.8; }
.filing-workspace__actions { display: flex; flex: 0 0 auto; flex-wrap: wrap; gap: 10px; }
.filing-workspace__actions .el-button { margin-left: 0; }

.filing-flow {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 0;
  margin: 0;
  padding: 0;
  overflow: hidden;
  list-style: none;
  border: 1px solid var(--filing-line);
  border-radius: 16px;
  background: var(--filing-surface);
  box-shadow: 0 12px 32px rgba(31, 64, 65, .05);
}

.filing-flow li {
  position: relative;
  display: flex;
  align-items: center;
  gap: 11px;
  min-height: 76px;
  padding: 15px 18px;
  color: #8a9b9d;
  background: rgba(246, 249, 247, .58);
}

.filing-flow li + li { border-left: 1px solid var(--filing-line); }
.filing-flow li::after {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 3px;
  content: '';
  background: transparent;
}

.filing-flow li.is-done { color: var(--filing-accent); background: #f3faf6; }
.filing-flow li.is-current { color: var(--filing-ink); background: #fff; }
.filing-flow li.is-current::after, .filing-flow li.is-done::after { background: var(--filing-accent); }
.filing-flow li > span { font-size: 20px; font-weight: 300; font-variant-numeric: tabular-nums; }
.filing-flow li strong, .filing-flow li small { display: block; }
.filing-flow li strong { font-size: 13px; }
.filing-flow li small { margin-top: 4px; color: var(--filing-muted); font-size: 10px; }

.filing-layout { display: grid; grid-template-columns: minmax(310px, 360px) minmax(0, 1fr); gap: 20px; align-items: start; }
.filing-shelf {
  position: sticky;
  top: 84px;
  display: flex;
  flex-direction: column;
  min-height: 600px;
  overflow: hidden;
  border: 1px solid var(--filing-line);
  border-radius: 18px;
  background: linear-gradient(180deg, rgba(250, 247, 237, .94), rgba(239, 245, 240, .96));
  box-shadow: inset 0 1px rgba(255, 255, 255, .8), 0 18px 40px rgba(35, 60, 57, .06);
}

.filing-shelf__head { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 18px 18px 12px; }
.filing-shelf__head strong, .filing-shelf__head small { display: block; }
.filing-shelf__head strong { font-size: 14px; }
.filing-shelf__head small { margin-top: 4px; color: var(--filing-muted); font-size: 11px; }
.filing-shelf__search { display: flex; gap: 8px; align-items: center; padding: 0 18px 12px; }
.filing-shelf__search .el-input { flex: 1 1 auto; min-width: 0; }
.filing-shelf__list { display: grid; gap: 12px; min-height: 410px; padding: 8px 14px 18px; overflow-y: auto; }

.filing-shelf-card {
  position: relative;
  display: grid;
  grid-template-columns: 112px minmax(0, 1fr);
  gap: 13px;
  align-items: center;
  width: 100%;
  min-height: 164px;
  padding: 13px 11px;
  border: 1px solid transparent;
  border-radius: 14px;
  color: inherit;
  background: rgba(255, 255, 255, .66);
  cursor: pointer;
  text-align: left;
  transition: border-color .2s, box-shadow .2s, transform .2s, background .2s;
}

.filing-shelf-card:hover { transform: translateY(-2px); border-color: #bed8d0; background: rgba(255, 255, 255, .95); }
.filing-shelf-card:focus-visible { outline: 3px solid rgba(14, 105, 99, .2); outline-offset: 2px; }
.filing-shelf-card.is-selected { border-color: #72afa3; background: #fff; box-shadow: 0 0 0 3px rgba(14, 105, 99, .08), 0 12px 26px rgba(32, 72, 68, .08); }
.filing-shelf-card.is-selected::before { position: absolute; top: 18px; bottom: 18px; left: 0; width: 3px; border-radius: 0 4px 4px 0; content: ''; background: var(--filing-accent); }
.filing-shelf-card__object { align-self: start; transform: scale(.61); transform-origin: top left; width: 176px; height: 137px; }
.filing-shelf-card__object :deep(.archive-volume) { width: 176px; height: 224px; }
.filing-shelf-card__text { min-width: 0; }
.filing-shelf-card__text > strong, .filing-shelf-card__text > small { display: block; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.filing-shelf-card__text > strong { font-size: 13px; line-height: 1.5; }
.filing-shelf-card__text > small { margin-top: 5px; color: var(--filing-muted); font-size: 10px; }
.filing-shelf-card__text > span { display: flex; align-items: center; justify-content: space-between; gap: 6px; margin-top: 18px; }
.filing-shelf-card__text em { color: var(--filing-muted); font-size: 10px; font-style: normal; white-space: nowrap; }

.filing-stage {
  display: grid;
  gap: 18px;
  min-width: 0;
  padding: 24px;
  border: 1px solid var(--filing-line);
  border-radius: 20px;
  background: var(--filing-surface);
  box-shadow: 0 20px 50px rgba(30, 61, 61, .07);
}

.filing-notice { border-radius: 12px; }
.filing-volume-head { display: grid; grid-template-columns: 190px minmax(0, 1fr); gap: 24px; align-items: center; padding-bottom: 24px; border-bottom: 1px solid var(--filing-line); }
.filing-volume-object { display: flex; align-items: center; justify-content: center; min-height: 240px; border-radius: 16px; background: radial-gradient(circle at 50% 65%, #dfeee7, transparent 63%), repeating-linear-gradient(90deg, transparent 0 19px, rgba(93, 111, 103, .035) 20px), #f5f1e6; }
.filing-volume-object.is-empty { filter: saturate(.72); }
.filing-volume-summary { min-width: 0; }
.filing-volume-summary__title { display: flex; align-items: flex-start; justify-content: space-between; gap: 14px; }
.filing-volume-summary__title span { color: var(--filing-muted); font-size: 11px; letter-spacing: .08em; }
.filing-volume-summary__title h3 { margin: 5px 0 0; font-size: 23px; line-height: 1.4; overflow-wrap: anywhere; }
.filing-volume-summary__title small { display: block; margin-top: 5px; color: var(--filing-accent); font-size: 11px; }
.filing-volume-stats { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin: 22px 0 18px; }
.filing-volume-stats div { min-width: 0; }
.filing-volume-stats dt { color: var(--filing-muted); font-size: 10px; }
.filing-volume-stats dd { margin: 7px 0 0; font-size: 12px; font-weight: 650; line-height: 1.5; overflow-wrap: anywhere; }
.filing-carrier-row { display: flex; align-items: center; gap: 12px; min-height: 32px; }
.filing-carrier-row .el-select { max-width: 210px; }
.filing-carrier-row > span { color: var(--filing-muted); font-size: 11px; line-height: 1.6; }

.filing-section-title { display: flex; align-items: center; justify-content: space-between; gap: 14px; margin-bottom: 14px; }
.filing-section-title span, .filing-section-title small { display: block; }
.filing-section-title span { font-size: 15px; font-weight: 700; }
.filing-section-title small { margin-top: 4px; color: var(--filing-muted); font-size: 11px; }
.filing-items-fieldset { display: grid; gap: 10px; min-width: 0; margin: 0; padding: 0; border: 0; }
.filing-items-loading { padding: 30px 0; }
.filing-empty-volume { display: flex; align-items: center; gap: 30px; min-height: 225px; padding: 20px 30px; border: 1px dashed #c7d8d0; border-radius: 16px; background: #f8faf6; }
.filing-empty-volume__object { flex: 0 0 130px; transform: scale(.73); transform-origin: center; }
.filing-empty-volume strong { font-size: 18px; }
.filing-empty-volume p { max-width: 490px; margin: 8px 0 16px; color: var(--filing-muted); font-size: 12px; line-height: 1.8; }

.filing-item {
  position: relative;
  display: grid;
  grid-template-columns: 44px minmax(0, 1fr) auto;
  gap: 14px;
  align-items: start;
  padding: 15px;
  overflow: hidden;
  border: 1px solid var(--filing-line);
  border-radius: 13px;
  background: #fff;
  transition: border-color .2s, box-shadow .2s, transform .2s;
}

.filing-item::before { position: absolute; top: 0; bottom: 0; left: 0; width: 4px; content: ''; background: #93c4b6; }
.filing-item.needs-pages::before { background: #d3a252; }
.filing-item:hover { border-color: #b6d1c8; box-shadow: 0 8px 20px rgba(29, 65, 61, .06); transform: translateY(-1px); }
.filing-item__seq { display: grid; place-items: center; width: 38px; height: 38px; border: 1px solid #dce8e2; border-radius: 9px; color: var(--filing-accent); background: #f2f8f4; font-size: 14px; font-weight: 750; font-variant-numeric: tabular-nums; }
.filing-item__body { min-width: 0; }
.filing-item__heading { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.filing-item__heading > div { min-width: 0; }
.filing-item__heading strong, .filing-item__heading small { display: block; }
.filing-item__heading strong { font-size: 13px; overflow-wrap: anywhere; }
.filing-item__heading small { margin-top: 5px; color: var(--filing-muted); font-size: 10px; }
.filing-item__files { display: flex; align-items: center; gap: 8px; flex: none; }
.filing-item__pages { display: flex; align-items: flex-end; gap: 7px; margin-top: 12px; padding-top: 10px; border-top: 1px dashed #e5ebe7; }
.filing-item__pages label { display: grid; gap: 4px; color: var(--filing-muted); font-size: 10px; }
.filing-item__pages label :deep(.el-input-number) { width: 92px; }
.filing-item__pages > span { padding-bottom: 7px; color: var(--filing-muted); font-size: 10px; }
.filing-item__pages > button { margin-left: 6px; }
.filing-item__body > p { margin: 10px 0 0; color: var(--filing-muted); font-size: 11px; line-height: 1.6; }

.filing-preflight { display: grid; grid-template-columns: 42px minmax(0, 1fr); gap: 14px; padding: 18px; border: 1px solid #ecd9b7; border-radius: 14px; background: #fffaf0; }
.filing-preflight__icon { display: grid; place-items: center; width: 38px; height: 38px; border-radius: 50%; color: #9d681d; background: #f8e9ce; font-size: 19px; font-weight: 700; }
.filing-preflight strong { font-size: 13px; }
.filing-preflight ul { margin: 8px 0 0; padding-left: 18px; color: #866335; }
.filing-preflight li { margin-top: 4px; font-size: 11px; line-height: 1.7; }
.filing-preflight p { margin: 7px 0 0; color: #54806d; font-size: 11px; line-height: 1.7; }
.filing-preflight.is-ready { border-color: #c9e1d4; background: #f1faf4; }
.filing-preflight.is-ready .filing-preflight__icon { color: #fff; background: #448b6c; }
.filing-preflight.is-ready strong { color: #2c684f; }
.filing-reject-note { border-radius: 12px; }
.filing-approval { padding: 16px 18px; border: 1px solid #d7e3f5; border-radius: 14px; background: #f7faff; }
.filing-approval__head { display: flex; flex-wrap: wrap; gap: 12px; align-items: center; justify-content: space-between; }
.filing-approval__head > div:first-child { display: flex; flex-direction: column; gap: 4px; }
.filing-approval__eyebrow { color: #6b7f9e; font-size: 11px; letter-spacing: 0.08em; }
.filing-approval__head strong { font-size: 14px; color: #26364d; }
.filing-approval__head small { color: #7b8aa0; font-size: 11px; }
.filing-approval__actions { display: flex; gap: 8px; }
.filing-approval__note { margin: 10px 0 0; color: #6b7f9e; font-size: 11px; line-height: 1.7; }
.filing-approval__remark { margin: 10px 0 0; padding: 8px 10px; border-radius: 8px; background: #fdf1f1; color: #a13a3a; font-size: 12px; line-height: 1.7; }

.filing-motion, .filing-result { display: flex; align-items: center; gap: 18px; min-height: 120px; padding: 18px 24px; border-radius: 15px; }
.filing-motion { overflow: hidden; border: 1px solid #c8e0d8; background: linear-gradient(110deg, #eef8f3, #f9fcf7); }
.filing-motion__object { position: relative; flex: 0 0 92px; height: 98px; transform: scale(.42); transform-origin: top left; }
.filing-motion__object > span { position: absolute; top: 65px; left: 62px; display: grid; place-items: center; width: 72px; height: 72px; border: 2px solid #327e6b; border-radius: 50%; color: #327e6b; background: rgba(255, 255, 255, .88); font-size: 27px; font-weight: 750; transform: rotate(-13deg); }
.filing-motion strong, .filing-motion small { display: block; }
.filing-motion strong { font-size: 14px; }
.filing-motion small { margin-top: 7px; color: var(--filing-muted); font-size: 11px; }
.filing-result { border: 1px solid #c7dfd0; background: linear-gradient(135deg, #f0f9f2, #fbfdf7); }
.filing-result__stamp { display: grid; place-items: center; flex: 0 0 64px; width: 64px; height: 64px; border: 3px double #4d8b6e; border-radius: 50%; color: #4d8b6e; font-size: 27px; font-weight: 750; transform: rotate(-9deg); }
.filing-result span:not(.filing-result__stamp) { display: block; color: #4b7762; font-size: 10px; letter-spacing: .12em; }
.filing-result strong { display: block; margin-top: 4px; font-size: 21px; }
.filing-result small { display: block; margin-top: 7px; color: var(--filing-muted); font-size: 11px; }
.filing-workspace[data-phase='archiving'] .filing-motion__object { animation: filing-shelve 1.3s ease-in-out infinite; }
.filing-workspace[data-phase='success'] .filing-result { animation: filing-settle .35s ease-out both; }
@keyframes filing-shelve { 0%, 100% { transform: translateY(0) scale(.42) rotate(-1.5deg); } 50% { transform: translateY(-10px) scale(.42) rotate(1deg); } }
@keyframes filing-settle { from { opacity: .25; transform: translateY(8px); } to { opacity: 1; transform: none; } }

.filing-actionbar { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding-top: 18px; border-top: 1px solid var(--filing-line); }
.filing-actionbar__status { color: #8e682d; font-size: 11px; line-height: 1.6; }
.filing-actionbar__status.is-ready { color: #3c795d; }
.filing-actionbar > div { display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }

.filing-form-intro { display: grid; grid-template-columns: 120px minmax(0, 1fr); gap: 18px; align-items: center; min-height: 166px; margin-bottom: 20px; padding: 14px 18px; border-radius: 15px; background: linear-gradient(135deg, #f3f6ed, #eaf5f0); }
.filing-form-intro__object { transform: scale(.64); transform-origin: top left; width: 176px; height: 140px; }
.filing-form-intro strong { font-size: 14px; }
.filing-form-intro p { margin: 7px 0 0; color: var(--filing-muted); font-size: 11px; line-height: 1.8; }
.filing-carrier-choice { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; width: 100%; }
.filing-carrier-choice :deep(.el-radio) { height: auto; margin: 0; padding: 13px; border: 1px solid var(--filing-line); border-radius: 11px; background: #fff; }
.filing-carrier-choice :deep(.el-radio.is-checked) { border-color: #77aa9b; background: #f1f9f4; box-shadow: 0 0 0 2px rgba(14, 105, 99, .06); }
.filing-carrier-choice :deep(.el-radio__label) { display: grid; gap: 5px; padding-left: 24px; }
.filing-carrier-choice strong { font-size: 12px; }
.filing-carrier-choice small { color: var(--filing-muted); font-size: 10px; line-height: 1.5; }
.filing-append-target { display: grid; gap: 5px; margin-bottom: 16px; padding: 15px; border: 1px solid var(--filing-line); border-radius: 12px; background: #f6faf7; }
.filing-append-target span { color: var(--filing-muted); font-size: 10px; }
.filing-append-target strong { font-size: 14px; }
.filing-append-target small { color: var(--filing-muted); font-size: 10px; line-height: 1.7; }

:global(html.dark .filing-workspace) {
  --filing-ink: #e3eeea;
  --filing-muted: #b3c6c1;
  --filing-line: #344b48;
  --filing-paper: #20302e;
  --filing-surface: rgba(27, 43, 41, .94);
  --filing-accent: #7cc4b2;
  --filing-soft: #263e38;
}

:global(html.dark .filing-flow li) { background: #21332f; }
:global(html.dark .filing-flow li.is-current) { background: #293e39; }
:global(html.dark .filing-flow li.is-done) { background: #253a34; }
:global(html.dark .filing-shelf) { background: linear-gradient(180deg, #28342f, #22342f); }
:global(html.dark .filing-shelf-card) { background: rgba(38, 55, 51, .85); }
:global(html.dark .filing-shelf-card:hover), :global(html.dark .filing-shelf-card.is-selected) { border-color: #5a8c7d; background: #30443e; }
:global(html.dark .filing-volume-object) { background: radial-gradient(circle at 50% 65%, #35574a, transparent 63%), repeating-linear-gradient(90deg, transparent 0 19px, rgba(224, 244, 232, .035) 20px), #2d3730; }
:global(html.dark .filing-item) { background: #263936; }
:global(html.dark .filing-item__seq) { border-color: #3d5b51; background: #2c463d; }
:global(html.dark .filing-empty-volume) { border-color: #3e5c53; background: #263b35; }
:global(html.dark .filing-preflight) { border-color: #675338; background: #3b3426; }
:global(html.dark .filing-preflight strong), :global(html.dark .filing-preflight li) { color: #dec697; }
:global(html.dark .filing-preflight.is-ready) { border-color: #3d6554; background: #263d32; }
:global(html.dark .filing-preflight.is-ready strong), :global(html.dark .filing-preflight.is-ready p) { color: #a6d7b9; }
:global(html.dark .filing-motion), :global(html.dark .filing-result) { border-color: #3f6253; background: #293f35; }
:global(html.dark .filing-form-intro), :global(html.dark .filing-append-target) { background: #293e36; }
:global(html.dark .filing-carrier-choice) :deep(.el-radio) { border-color: #3a514b; background: #263936; }
:global(html.dark .filing-carrier-choice) :deep(.el-radio.is-checked) { border-color: #679b88; background: #304a3f; }

@media (min-width: 761px) and (max-width: 1100px) {
  .filing-workspace { padding: 20px; }
  .filing-flow li { padding: 13px; }
  .filing-flow li small { display: none; }
  .filing-layout { grid-template-columns: minmax(0, 1fr); gap: 16px; }
  .filing-shelf { position: static; min-height: auto; }
  .filing-shelf__list { grid-template-columns: repeat(2, minmax(0, 1fr)); min-height: auto; }
  .filing-shelf-card { grid-template-columns: 96px minmax(0, 1fr); gap: 8px; padding: 10px 8px; }
  .filing-shelf-card__object { transform: scale(.53); }
  .filing-stage { padding: 20px; }
  .filing-volume-head { grid-template-columns: 160px minmax(0, 1fr); gap: 18px; }
  .filing-volume-stats { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .filing-actionbar { align-items: flex-start; flex-direction: column; }
}

@media (max-width: 760px) {
  .filing-workspace { gap: 16px; padding: 14px; }
  .filing-workspace__head { align-items: flex-start; flex-direction: column; gap: 14px; }
  .filing-workspace__head h2 { font-size: 25px; }
  .filing-flow { grid-template-columns: repeat(5, minmax(78px, 1fr)); overflow-x: auto; }
  .filing-flow li { flex-direction: column; gap: 5px; min-height: 66px; padding: 10px 6px; text-align: center; }
  .filing-flow li > span { font-size: 16px; }
  .filing-flow li strong { font-size: 10px; white-space: nowrap; }
  .filing-layout { grid-template-columns: minmax(0, 1fr); }
  .filing-shelf { position: static; min-height: auto; }
  .filing-shelf__list { grid-template-columns: repeat(2, minmax(0, 1fr)); min-height: auto; }
  .filing-shelf-card { grid-template-columns: 86px minmax(0, 1fr); min-height: 142px; }
  .filing-shelf-card__object { transform: scale(.48); }
  .filing-stage { padding: 16px; }
  .filing-volume-head { grid-template-columns: minmax(0, 1fr); }
  .filing-volume-object { min-height: 220px; }
  .filing-volume-summary__title h3 { font-size: 20px; }
  .filing-volume-stats { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .filing-item { grid-template-columns: 38px minmax(0, 1fr); padding: 12px; }
  .filing-item > .el-button { grid-column: 2; justify-self: start; }
  .filing-item__heading { flex-direction: column; gap: 8px; }
  .filing-item__pages { flex-wrap: wrap; }
  .filing-empty-volume { flex-direction: column; gap: 0; padding: 12px 18px 22px; text-align: center; }
  .filing-preflight { grid-template-columns: 34px minmax(0, 1fr); padding: 14px; }
  .filing-preflight__icon { width: 32px; height: 32px; }
  .filing-actionbar > div { width: 100%; }
  .filing-form-intro { grid-template-columns: 96px minmax(0, 1fr); padding: 10px 13px; }
  .filing-form-intro__object { transform: scale(.54); }
}

@media (max-width: 440px) {
  .filing-workspace { padding: 10px; }
  .filing-workspace__head p { font-size: 12px; }
  .filing-shelf__list { grid-template-columns: minmax(0, 1fr); }
  .filing-shelf-card { grid-template-columns: 106px minmax(0, 1fr); }
  .filing-shelf-card__object { transform: scale(.59); }
  .filing-volume-stats { gap: 14px 8px; }
  .filing-carrier-row { align-items: flex-start; flex-direction: column; gap: 7px; }
  .filing-carrier-row .el-select { width: 100%; max-width: none; }
  .filing-section-title { align-items: flex-start; }
  .filing-section-title small { max-width: 220px; line-height: 1.5; }
  .filing-item { grid-template-columns: 32px minmax(0, 1fr); gap: 10px; }
  .filing-item__seq { width: 30px; height: 30px; font-size: 12px; }
  .filing-item__pages label :deep(.el-input-number) { width: 78px; }
  .filing-actionbar > div > .el-button { flex: 1 1 45%; margin-left: 0; }
  .filing-motion, .filing-result { padding: 15px; }
  .filing-form-intro { grid-template-columns: minmax(0, 1fr); padding-top: 0; text-align: center; }
  .filing-form-intro__object { justify-self: center; transform-origin: top center; }
  .filing-carrier-choice { grid-template-columns: minmax(0, 1fr); }
}

@media (prefers-reduced-motion: reduce) {
  .filing-shelf-card, .filing-item { transition: none; }
  .filing-shelf-card:hover, .filing-item:hover { transform: none; }
  .filing-workspace[data-phase='archiving'] .filing-motion__object,
  .filing-workspace[data-phase='success'] .filing-result { animation: none; }
}

/* 组合筛选弹层 */
.lib-adv-filter { display: flex; flex-direction: column; gap: 6px; }
.lib-adv-filter > label { font-size: 11px; letter-spacing: .06em; color: var(--archive-muted, #738488); margin-top: 2px; }
.lib-adv-filter__row { display: flex; align-items: center; gap: 6px; }
.lib-adv-filter__row span { color: var(--archive-muted, #738488); font-size: 11px; }
.lib-adv-filter__foot { display: flex; justify-content: flex-end; gap: 8px; margin-top: 4px; }
.library-head-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

/* ── 件级电子文件抽屉 ── */
.item-files-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.item-files-meta { display: flex; align-items: center; gap: 8px; min-width: 0; }
.item-files-meta span { font-size: 13px; color: #17343b; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.item-files-hint { margin: 10px 0 12px; font-size: 11.5px; line-height: 1.7; color: #6b7c80; }
.item-file-pages { display: flex; gap: 4px; align-items: center; justify-content: center; }
.item-files-foot { margin: 12px 0 0; font-size: 11.5px; color: #849699; }
.library-item__files { padding: 0; height: auto; font-size: 11.5px; vertical-align: baseline; }

.metadata-volume-summary { display: flex; gap: 14px; align-items: center; margin-bottom: 16px; padding: 12px 14px; border: 1px solid #dce7e3; border-radius: 13px; background: #f7fbf9; }
.metadata-volume-summary__object { display: flex; flex-shrink: 0; align-items: center; justify-content: center; width: 92px; height: 62px; overflow: hidden; border-radius: 9px; background: radial-gradient(circle at 50% 70%, #d9ebe4, transparent 70%), #eef5f1; }
.metadata-volume-summary > div { display: flex; flex-direction: column; gap: 6px; min-width: 0; }
.metadata-volume-summary strong { overflow: hidden; font-size: 14px; text-overflow: ellipsis; white-space: nowrap; }
.metadata-volume-summary small { color: #6d8185; font-size: 11px; overflow-wrap: anywhere; }
.metadata-readonly-alert { margin-bottom: 14px; }
.metadata-form-wrap { min-height: 120px; }
.metadata-form { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 0 16px; }
.metadata-form :deep(.el-form-item) { min-width: 0; }
.metadata-required { margin-left: 4px; color: #f56c6c; }
:global(html.dark .metadata-volume-summary) { border-color: #344b48; background: #20302e; }
:global(html.dark .metadata-volume-summary__object) { background: radial-gradient(circle at 50% 70%, #2f4d43, transparent 70%), #263d36; }
:global(html.dark .metadata-volume-summary small) { color: #9eb0ae; }
.catalog-assist { margin-bottom: 18px; padding: 14px 16px; border: 1px dashed #c9ddd6; border-radius: 13px; background: #f9fcfb; }
.catalog-assist__head { margin-bottom: 10px; }
.catalog-assist__head strong { display: block; font-size: 13px; color: #17343b; }
.catalog-assist__head small { display: block; margin-top: 4px; font-size: 11.5px; line-height: 1.7; color: #6b7c80; }
.catalog-assist__actions { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; margin-top: 10px; }
.catalog-assist__file { max-width: 220px; overflow: hidden; font-size: 12px; color: #4b6a70; text-overflow: ellipsis; white-space: nowrap; }
.catalog-assist__message { margin-top: 10px; }
.catalog-assist__table { margin-top: 10px; }
.catalog-assist__unmatched { font-size: 12px; color: #96a6a9; }
:global(html.dark .catalog-assist) { border-color: #3f5a54; background: #22332f; }
:global(html.dark .catalog-assist__head strong) { color: #e3eeea; }
:global(html.dark .catalog-assist__head small), :global(html.dark .catalog-assist__file) { color: #9eb0ae; }
:global(html.dark .catalog-assist__unmatched) { color: #7d918d; }
@media (max-width: 640px) {
  .metadata-form { grid-template-columns: minmax(0, 1fr); }
}
.archive-integrity-time { margin-top: 2px; font-size: 11px; color: #7a8b90; }
</style>
