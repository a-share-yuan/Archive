<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE) -->

<template>
  <div class="shelf-manage">
    <header class="shelf-head">
      <div>
        <span class="shelf-eyebrow">实体库房</span>
        <h1>让每一盒档案都有真实位置</h1>
        <p>从库房分区、金属货架到档案盒，容量与占用情况随业务数据同步更新。</p>
      </div>
      <div class="shelf-head__actions">
        <el-button :loading="loading || boxLoading" @click="loadAll"><el-icon><Refresh /></el-icon>刷新库房</el-button>
        <el-button v-if="canCreate" type="primary" @click="openShelfDialog"><el-icon><Plus /></el-icon>新增库位</el-button>
      </div>
    </header>

    <section class="shelf-metrics" aria-label="库房容量概览">
      <article><span>库房分区</span><strong>{{ areas.length }}</strong><small>按登记区域自动归组</small></article>
      <article><span>库位总数</span><strong>{{ shelves.length }}</strong><small>{{ disabledCount }} 个库位停用</small></article>
      <article class="is-occupied"><span>在架档案盒</span><strong>{{ shelvedBoxCount }}</strong><small>另有 {{ unassignedBoxCount }} 盒待分配</small></article>
      <article class="is-free"><span>剩余容量</span><strong>{{ remainingCapacity === null ? '—' : remainingCapacity }}</strong><small>{{ unlimitedCount ? `${unlimitedCount} 个库位未设上限` : '按已设容量汇总' }}</small></article>
    </section>

    <section class="shelf-locate" aria-label="按档案查询实物位置">
      <div class="shelf-locate__title"><el-icon><Aim /></el-icon><div><strong>先查档案，再找实物</strong><span>输入凭证号、档案号、关联单号或档案名称，无需记住货架号</span></div></div>
      <div class="shelf-locate__form">
        <el-input id="archive-locate-keyword" v-model="locateCode" placeholder="如 VCH-2026-001 / 档案号 / 档案名称" clearable @keyup.enter="doLocate" />
        <el-button type="primary" :loading="locating" @click="doLocate">查询档案位置</el-button>
      </div>
      <div v-if="archiveResults.length" class="shelf-archive-results" aria-label="档案查询结果">
        <button v-for="archive in archiveResults" :key="archive.id" type="button"
                :class="{ 'is-active': sameId(locatedArchive?.id, archive.id) }" @click="focusArchive(archive)">
          <span><strong>{{ archive.archiveNo || '待生成档案号' }}</strong><small>{{ archive.title || archive.refNo || '未命名档案' }}</small></span>
          <em>{{ archive.archiveType || '—' }} · {{ archive.archiveYear || '—' }} 年度</em>
        </button>
      </div>
      <el-alert v-if="locatedArchive" type="success" show-icon :closable="false" :title="locateText" />
      <el-alert v-else-if="locateMiss" type="warning" show-icon :closable="false" title="未找到匹配档案，请核对凭证号、档案号或档案名称" />
      <ol v-if="locatedArchive" class="shelf-locate__route" aria-label="档案实物位置路径">
        <li v-for="(step, index) in locateRoute" :key="`${step.label}-${index}`" :class="{ 'is-target': index === locateRoute.length - 1 }">
          <span>{{ step.label }}</span><strong>{{ step.value }}</strong>
        </li>
      </ol>
      <div v-if="locatedArchive" class="shelf-locate__actions">
        <el-button v-if="canLabel && locatedArchive.archiveNo" type="primary" plain :loading="labelLoading" @click="openArchiveLabel">
          <el-icon><Printer /></el-icon>生成卷标签
        </el-button>
        <span v-else-if="!locatedArchive.archiveNo">档案编号生成后可打印卷标签</span>
      </div>
    </section>

    <div class="shelf-area-tabs" aria-label="库房分区筛选">
      <button :class="{ 'is-active': !areaFilter }" @click="setArea('')">全部库房 <span>{{ shelves.length }}</span></button>
      <button v-for="area in areas" :key="area" :class="{ 'is-active': areaFilter === area }" @click="setArea(area)">{{ area }} <span>{{ areaShelfCount(area) }}</span></button>
      <button v-if="unassignedShelfCount" :class="{ 'is-active': areaFilter === '__UNASSIGNED__' }" @click="setArea('__UNASSIGNED__')">未分区 <span>{{ unassignedShelfCount }}</span></button>
    </div>

    <div class="shelf-workbench">
      <section class="shelf-room-panel">
        <header class="shelf-panel-head">
          <div><span>库房实体场景</span><small>{{ areaFilter ? areaName(areaFilter) : '全部库房' }} · 当前展示 {{ sceneShelves.length }} / {{ areaShelves.length }} 个库位</small></div>
          <el-tag v-if="areaShelves.length > sceneShelves.length" type="info" effect="plain">其余库位请从目录选择</el-tag>
        </header>
        <div class="shelf-room-canvas">
          <ArchiveRoomScene
            :shelves="sceneShelves"
            :boxes="boxes"
            :selected-shelf-code="selectedShelf?.shelfCode || ''"
            :selected-box-no="selectedBox?.boxNo || ''"
            :focus-code="locateResult?.shelfCode || ''"
            :focus-layer="locateLayer"
            @select-rack="selectRack"
            @select-box="selectBox"
            @select-empty="openEmptySlot"
          >
            <template #toolbar>
              <span class="shelf-scene-chip">{{ sceneBoxCount }} 盒在架</span>
              <span class="shelf-scene-chip is-muted">点击货架或档案盒查看详情</span>
            </template>
          </ArchiveRoomScene>
        </div>
        <footer class="shelf-scene-note"><el-icon><InfoFilled /></el-icon>先按档案查询，再按库房、货架、排、列、层和盒号取件；空间排布为实体示意。</footer>
      </section>

      <aside class="shelf-inspector" aria-label="当前库位详情">
        <template v-if="selectedBox">
          <header class="shelf-inspector__head">
            <div><span>当前档案盒</span><h2>{{ selectedBox.boxNo }}</h2></div>
            <el-tag :type="boxStatusTag(selectedBox)" effect="dark">{{ boxStatusLabel(selectedBox) }}</el-tag>
          </header>
          <div class="shelf-selected-box"><ArchiveBox :box="selectedBox" /></div>
          <dl class="shelf-facts">
            <div><dt>年度 / 类型</dt><dd>{{ selectedBox.archiveYear || '—' }} · {{ archiveTypeLabel(selectedBox.archiveType) }}</dd></div>
            <div><dt>库房 / 区域</dt><dd>{{ selectedBoxShelf?.areaName || '未分区' }}</dd></div>
            <div><dt>货架号</dt><dd>{{ selectedBox.shelfCode || selectedBoxShelf?.shelfCode || '待分配' }}</dd></div>
            <div><dt>排 / 列 / 层</dt><dd>{{ selectedBoxShelf?.rowNo ?? '—' }} / {{ selectedBoxShelf?.colNo ?? '—' }} / {{ selectedBoxShelf?.layerNo ?? '—' }}</dd></div>
            <div><dt>盒内纸质件数</dt><dd>{{ selectedBox.volumeCount ?? 0 }} 件</dd></div>
            <div><dt>计数口径</dt><dd>纸质原件与纸质副本各计一件，与「案卷数」不同，盘点按卷统计</dd></div>
            <div><dt>方案编号</dt><dd>{{ selectedBox.schemeNo || '—' }}</dd></div>
            <div><dt>备注</dt><dd>{{ selectedBox.remark || '暂无备注' }}</dd></div>
          </dl>
          <el-button v-if="selectedBox.shelfId" @click="selectRackById(selectedBox.shelfId)">查看所属货架</el-button>
        </template>
        <template v-else-if="selectedShelf">
          <header class="shelf-inspector__head">
            <div><span>当前库位</span><h2>{{ selectedShelf.shelfCode }}</h2></div>
            <el-tag :type="shelfStatusTag(selectedShelf)" effect="dark">{{ shelfStatusLabel(selectedShelf) }}</el-tag>
          </header>
          <div class="shelf-capacity">
            <div><span>容量占用</span><strong>{{ selectedShelf.usedCount ?? 0 }} / {{ capacityLabel(selectedShelf) }} 盒</strong></div>
            <div class="shelf-capacity__track"><i :class="{ 'is-full': occupancyPercent(selectedShelf) >= 100 }" :style="{ width: `${occupancyPercent(selectedShelf)}%` }" /></div>
            <small>{{ capacityMessage(selectedShelf) }}</small>
          </div>
          <dl class="shelf-facts">
            <div><dt>库房 / 区域</dt><dd>{{ selectedShelf.areaName || '未分区' }}</dd></div>
            <div><dt>排 / 列 / 层</dt><dd>{{ selectedShelf.rowNo ?? '—' }} / {{ selectedShelf.colNo ?? '—' }} / {{ selectedShelf.layerNo ?? '—' }}</dd></div>
            <div><dt>备注</dt><dd>{{ selectedShelf.remark || '暂无备注' }}</dd></div>
          </dl>
          <div class="shelf-inspector__section">
            <div class="shelf-section-title"><strong>架上档案盒</strong><span>{{ shelfBoxes(selectedShelf).length }} 盒记录</span></div>
            <div v-loading="boxLoading" class="shelf-box-stack">
              <button v-for="box in shelfBoxes(selectedShelf)" :key="box.id" type="button"
                      :class="{ 'is-selected': sameId(selectedBoxId, box.id), 'is-destroyed': box.status === 'DESTROYED' }"
                      @click="selectBox({ box })">
                <ArchiveBox :box="box" />
              </button>
              <div v-if="!shelfBoxes(selectedShelf).length" class="shelf-empty-box"><el-icon><Box /></el-icon><span>这个货架还没有档案盒</span></div>
            </div>
          </div>
          <el-button v-if="canCreate" type="primary" class="shelf-inspector__action" @click="openBoxDialog(selectedShelf.id)"><el-icon><Plus /></el-icon>向此库位新增档案盒</el-button>
        </template>
        <el-empty v-else description="选择货架或档案盒查看实体详情" :image-size="88" />
      </aside>
    </div>

    <section class="shelf-directory">
      <header class="shelf-panel-head">
        <div><span>库位目录</span><small>按货架号排列，点击任一行查看架上档案盒</small></div>
        <el-button v-if="canCreate" @click="openShelfDialog"><el-icon><Plus /></el-icon>新增库位</el-button>
      </header>
      <el-table :data="areaShelves" v-loading="loading" row-key="id" highlight-current-row size="small"
                :current-row-key="selectedShelfId" empty-text="当前库房暂无库位" @row-click="selectRack">
        <el-table-column prop="shelfCode" label="货架号" min-width="150" sortable />
        <el-table-column prop="areaName" label="库房 / 区域" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.areaName || '未分区' }}</template>
        </el-table-column>
        <el-table-column label="排 / 列 / 层" width="130" align="center">
          <template #default="{ row }">{{ row.rowNo ?? '—' }} / {{ row.colNo ?? '—' }} / {{ row.layerNo ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="容量占用" min-width="180">
          <template #default="{ row }">
            <div class="shelf-table-capacity"><span>{{ row.usedCount ?? 0 }} / {{ capacityLabel(row) }} 盒</span><div><i :style="{ width: `${occupancyPercent(row)}%` }" /></div></div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }"><el-tag :type="shelfStatusTag(row)" size="small">{{ shelfStatusLabel(row) }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="120" align="center">
          <template #default="{ row }"><el-button v-if="canCreate" link type="primary" size="small" @click.stop="openBoxDialog(row.id)">放入档案盒</el-button></template>
        </el-table-column>
      </el-table>
    </section>

    <section class="shelf-box-register">
      <header class="shelf-panel-head">
        <div><span>档案盒登记</span><small>年度筛选只影响下方清单，不改变库房实体场景</small></div>
        <div class="shelf-box-register__tools">
          <el-input v-model="yearFilter" placeholder="年度（留空＝全部）" clearable style="width: 180px" @keyup.enter="loadBoxes" />
          <el-button :loading="boxLoading" @click="loadBoxes">筛选年度</el-button>
          <el-button v-if="canCreate" type="primary" @click="openBoxDialog()"><el-icon><Plus /></el-icon>新增档案盒</el-button>
        </div>
      </header>
      <el-table :data="filteredBoxes" v-loading="boxLoading" row-key="id" size="small" empty-text="暂无档案盒" @row-click="row => selectBox({ box: row })">
        <el-table-column prop="boxNo" label="盒号" min-width="170" sortable />
        <el-table-column prop="archiveYear" label="年度" width="90" align="center" />
        <el-table-column label="类型" width="120" align="center"><template #default="{ row }">{{ archiveTypeLabel(row.archiveType) }}</template></el-table-column>
        <el-table-column label="实物位置" min-width="280"><template #default="{ row }">{{ row.shelfId ? archiveLocationText(resolveArchiveLocation(row, [], shelves)) : '待分配' }}</template></el-table-column>
        <el-table-column prop="volumeCount" label="案卷" width="80" align="center"><template #default="{ row }">{{ row.volumeCount ?? 0 }} 卷</template></el-table-column>
        <el-table-column label="状态" width="100" align="center"><template #default="{ row }"><el-tag :type="boxStatusTag(row)" size="small">{{ boxStatusLabel(row) }}</el-tag></template></el-table-column>
        <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
        <el-table-column label="操作" width="230" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click.stop="openBoxDetail(row)">查看卷</el-button>
            <el-button link type="primary" size="small" :disabled="!canCreate || row.status === 'DESTROYED'"
                       :title="canCreate ? '' : '当前账号无档案编辑权限，不能移库'"
                       @click.stop="openMoveDialog(row)">移库</el-button>
            <el-button v-if="row.status !== 'SEALED'" link type="warning" size="small"
                       :disabled="!canCreate || row.status === 'DESTROYED' || !row.volumeCount"
                       :title="canCreate ? '' : '当前账号无档案编辑权限，不能封盒'"
                       @click.stop="doSealBox(row)">封盒</el-button>
            <el-button v-else link type="danger" size="small" :disabled="!canUnseal"
                       :title="canUnseal ? '' : '当前账号无拆封权限，不能拆封'"
                       @click.stop="doUnsealBox(row)">拆封</el-button>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <WorkPanel v-model="shelfDialog" title="新增实体库位" size="min(560px, 100vw)">
      <div class="shelf-form-scene" aria-hidden="true"><span class="shelf-form-scene__rack"><i /><i /><i /></span><div><strong>登记一个真实货位</strong><p>货架号在租户内唯一，容量按可存放的档案盒数量计算。</p></div></div>
      <el-form ref="shelfFormRef" :model="shelfForm" :rules="shelfRules" label-position="top">
        <div class="shelf-form-grid is-two">
          <el-form-item label="库房 / 区域"><el-input v-model="shelfForm.areaName" placeholder="如 一号库房" maxlength="100" /></el-form-item>
          <el-form-item label="区域代码"><el-input id="new-shelf-area-code" v-model="shelfForm.areaCode" placeholder="生成货架号用，如 A（可空）" maxlength="6" /></el-form-item>
        </div>
        <el-form-item label="货架号" prop="shelfCode">
          <div class="shelf-code-row">
            <el-input id="new-shelf-code" v-model="shelfForm.shelfCode" placeholder="点击右侧按规则生成，如 A-03-02-15" maxlength="64" />
            <el-button :loading="codeLoading" @click="fillShelfCode">按规则生成</el-button>
          </div>
          <small class="shelf-form-hint">规则由服务端统一生成（区域代码-排-列-层，自动补零）；生成后仍可微调，保存时校验唯一性。</small>
        </el-form-item>
        <div class="shelf-form-grid">
          <el-form-item label="排"><el-input-number v-model="shelfForm.rowNo" :min="1" controls-position="right" /></el-form-item>
          <el-form-item label="列"><el-input-number v-model="shelfForm.colNo" :min="1" controls-position="right" /></el-form-item>
          <el-form-item label="层"><el-input-number v-model="shelfForm.layerNo" :min="1" controls-position="right" /></el-form-item>
        </div>
        <el-form-item label="容量（盒）"><el-input-number v-model="shelfForm.capacity" :min="0" controls-position="right" /><small class="shelf-form-hint">容量为 0 时不能新增入盒；未设上限的已有库位仍按服务端规则处理。</small></el-form-item>
        <el-form-item label="状态"><el-radio-group v-model="shelfForm.status"><el-radio value="NORMAL">正常</el-radio><el-radio value="DISABLED">停用</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model="shelfForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit /></el-form-item>
      </el-form>
      <template #footer><el-button @click="shelfDialog = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveShelf">保存库位</el-button></template>
    </WorkPanel>

    <WorkPanel v-model="boxDialog" title="新增实体档案盒" size="min(600px, 100vw)">
      <div class="shelf-box-preview"><ArchiveBox :box="boxForm" /><div><strong>{{ boxForm.boxNo || '待编号档案盒' }}</strong><p>{{ selectedFormShelf?.shelfCode || '待分配' }} · {{ archiveTypeLabel(boxForm.archiveType) }}</p></div></div>
      <el-form ref="boxFormRef" :model="boxForm" :rules="boxRules" label-position="top">
        <div class="shelf-form-grid is-two">
          <el-form-item label="盒号" prop="boxNo">
            <div class="shelf-code-row">
              <el-input id="new-box-code" v-model="boxForm.boxNo" placeholder="如 BX-2026-001" maxlength="64" />
              <el-button :loading="codeLoading" @click="fillBoxCode">生成盒号</el-button>
            </div>
            <small class="shelf-form-hint">点击【生成盒号】按年度流水自动填入，可覆盖为轮次编号；打开弹窗不会自动占用盒号。</small>
          </el-form-item>
          <el-form-item label="年度" prop="archiveYear"><el-input-number v-model="boxForm.archiveYear" :min="1900" :max="2200" controls-position="right" /></el-form-item>
        </div>
        <el-form-item label="档案类型" prop="archiveType"><el-select v-model="boxForm.archiveType" style="width:100%"><el-option v-for="item in archiveTypeList" :key="item.typeCode" :label="item.label" :value="item.typeCode" /></el-select></el-form-item>
        <el-form-item label="方案编号"><el-input v-model="boxForm.schemeNo" placeholder="归档方案编号（可空）" maxlength="64" /></el-form-item>
        <el-form-item label="所属库位"><el-select v-model="boxForm.shelfId" clearable placeholder="选择可用库位（可空）" style="width:100%"><el-option v-for="shelf in availableShelves" :key="shelf.id" :label="shelfOptionLabel(shelf)" :value="shelf.id" :disabled="!isShelfAvailable(shelf)" /></el-select><small class="shelf-form-hint">日常只选不填；下拉已标注剩余容量最多的推荐库位，停用或满盒库位不可选。</small></el-form-item>
        <el-form-item label="状态"><el-radio-group v-model="boxForm.status"><el-radio value="OPEN">在架</el-radio><el-radio value="SEALED">已封</el-radio></el-radio-group></el-form-item>
        <el-form-item label="备注"><el-input v-model="boxForm.remark" type="textarea" :rows="3" maxlength="500" show-word-limit /></el-form-item>
      </el-form>
      <template #footer><el-button @click="boxDialog = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveBox">保存档案盒</el-button></template>
    </WorkPanel>

    <WorkPanel v-model="labelDialog" title="实物卷标签" size="min(760px, 100vw)">
      <div v-loading="labelLoading" class="archive-label-workspace">
        <div v-if="archiveLabel" ref="labelPrintRef" class="archive-label-print">
          <header class="archive-label-print__head">
            <span>会计档案</span>
            <h2>实物卷标签</h2>
            <strong>{{ archiveLabel.archiveNo }}</strong>
          </header>
          <dl class="archive-label-print__facts">
            <div><dt>档案题名</dt><dd>{{ archiveLabel.title || '未命名档案' }}</dd></div>
            <div><dt>年度 / 类型</dt><dd>{{ archiveLabel.archiveYear || '—' }} · {{ archiveTypeLabel(archiveLabel.archiveType) }}</dd></div>
            <div><dt>载体类型</dt><dd>{{ carrierTypeLabel(archiveLabel.carrierType) }}</dd></div>
            <div><dt>实物位置</dt><dd>{{ archiveLabel.location || '未分配实物库位' }}</dd></div>
          </dl>
          <div class="archive-label-print__barcode">
            <img :src="archiveLabel.barcodeImage" :alt="`档案号条码 ${archiveLabel.barcodeText}`" />
            <span>{{ archiveLabel.barcodeText }}</span>
          </div>
          <div class="archive-label-print__scan">
            <img :src="archiveLabel.qrImage" alt="扫码查看对应档案" />
            <div>
              <strong>扫码查看电子件与实物位置</strong>
              <span>标签有效期至 {{ labelExpiry }}</span>
              <small>二维码仅证明标签来源，档案访问仍需登录并具备相应权限。</small>
            </div>
          </div>
          <footer>请将标签粘贴在实物卷或档案盒正面，保持条码与二维码完整、清晰。</footer>
        </div>
        <el-empty v-else-if="!labelLoading" description="尚未生成卷标签" :image-size="72" />
      </div>
      <template #footer>
        <el-button @click="labelDialog = false">关闭</el-button>
        <el-button type="primary" :loading="labelPrinting" :disabled="!archiveLabel" @click="printArchiveLabel">
          <el-icon><Printer /></el-icon>打印标签
        </el-button>
      </template>
    </WorkPanel>
    <WorkPanel v-model="boxLabelVisible" title="档案盒盒脊标签" size="min(760px, 100vw)">
      <div v-loading="boxLabelLoading" class="archive-label-workspace">
        <div v-if="boxLabel" ref="boxLabelPrintRef" class="archive-label-print">
          <header class="archive-label-print__head">
            <span>会计档案</span>
            <h2>档案盒盒脊标签</h2>
            <strong>{{ boxLabel.boxNo }}</strong>
          </header>
          <dl class="archive-label-print__facts">
            <div><dt>年度 / 类型</dt><dd>{{ boxLabel.archiveYear || '—' }} · {{ archiveTypeLabel(boxLabel.archiveType) }}</dd></div>
            <div><dt>盒内件数 / 状态</dt><dd>{{ boxLabel.volumeCount ?? 0 }} 件 · {{ boxStatusLabel(boxLabel) }}</dd></div>
            <div><dt>实物位置</dt><dd>{{ boxLabelLocation }}</dd></div>
            <div><dt>库房区域</dt><dd>{{ boxLabel.areaName || '未分区' }}</dd></div>
          </dl>
          <div class="archive-label-print__barcode">
            <img :src="boxLabel.barcodeImage" :alt="`盒号条码 ${boxLabel.boxNo}`" />
            <span>{{ boxLabel.boxNo }}</span>
          </div>
          <div class="archive-label-print__scan">
            <img :src="boxLabel.qrImage" alt="扫码定位档案盒" />
            <div>
              <strong>扫码定位档案盒</strong>
              <span>打开库位与档案盒页并定位当前盒</span>
              <small>二维码仅用于库位定位，查看档案内容仍需登录并具备相应权限。</small>
            </div>
          </div>
          <footer>请将标签插入档案盒脊背插槽，保持条码与二维码完整、清晰。</footer>
        </div>
        <el-empty v-else-if="!boxLabelLoading" description="尚未生成盒标签" :image-size="72" />
      </div>
      <template #footer>
        <el-button @click="boxLabelVisible = false">关闭</el-button>
        <el-button type="primary" :loading="boxLabelPrinting" :disabled="!boxLabel" @click="printBoxLabel">
          <el-icon><Printer /></el-icon>打印盒标签
        </el-button>
      </template>
    </WorkPanel>
    <WorkPanel v-model="boxDetailVisible" :title="boxDetail?.boxNo ? `档案盒 ${boxDetail.boxNo}` : '档案盒详情'" size="min(760px, 100vw)">
      <div v-loading="boxDetailLoading" class="shelf-box-detail">
        <template v-if="boxDetail">
          <header class="shelf-box-detail__head">
            <div><span>盒号</span><strong>{{ boxDetail.boxNo }}</strong><small>{{ boxDetail.shelfCode || '未分配库位' }} · 盒内纸质件数 {{ boxDetail.volumeCount ?? 0 }} 件</small></div>
            <div class="shelf-box-detail__actions">
              <el-button type="primary" plain :loading="boxLabelLoading" @click="openBoxLabel(boxDetail)">
                <el-icon><Printer /></el-icon>打印盒标签
              </el-button>
              <el-tag :type="boxStatusTag(boxDetail)" effect="dark">{{ boxStatusLabel(boxDetail) }}</el-tag>
            </div>
          </header>
          <section>
            <h3>盒内卷清单（{{ boxVolumes.length }}）</h3>
            <el-table :data="boxVolumes" size="small" empty-text="盒内暂无案卷">
              <el-table-column prop="archiveNo" label="档案号" min-width="150" />
              <el-table-column prop="title" label="题名" min-width="200" show-overflow-tooltip />
              <el-table-column label="载体件" width="100" align="center">
                <template #default="{ row }">
                  <el-tag v-if="row.carrierRole === 'PRINT_COPY'" size="small" type="warning" effect="plain">纸质副本</el-tag>
                  <span v-else>原件</span>
                </template>
              </el-table-column>
              <el-table-column prop="archiveYear" label="年度" width="80" align="center" />
              <el-table-column label="状态" width="110" align="center"><template #default="{ row }">{{ row.lifecycleStage === 'IN_USE' ? '借出中' : '在架' }}</template></el-table-column>
            </el-table>
          </section>
          <section>
            <h3>盒级操作台账（{{ boxOperations.length }}）</h3>
            <el-table :data="boxOperations" size="small" empty-text="暂无封盒/拆封/移库记录">
              <el-table-column label="动作" width="90" align="center"><template #default="{ row }">{{ boxActionLabel(row.action) }}</template></el-table-column>
              <el-table-column label="库位变化" min-width="200"><template #default="{ row }">{{ row.fromShelfCode || '—' }} → {{ row.toShelfCode || '—' }}</template></el-table-column>
              <el-table-column prop="reason" label="原因" min-width="160" show-overflow-tooltip />
              <el-table-column prop="operatorName" label="操作人" width="100" align="center" />
              <el-table-column label="时间" width="160" align="center"><template #default="{ row }">{{ formatTime(row.actedAt) }}</template></el-table-column>
            </el-table>
          </section>
        </template>
        <el-empty v-else-if="!boxDetailLoading" description="未选择档案盒" :image-size="80" />
      </div>
    </WorkPanel>

    <el-dialog v-model="moveVisible" title="整盒移库" width="min(520px, 92vw)" append-to-body destroy-on-close>
      <el-alert type="info" :closable="false" show-icon :title="`将档案盒 ${moveTargetBox?.boxNo || ''} 从 ${moveTargetBox?.shelfCode || '未分配'} 移至目标库位`" />
      <el-form label-position="top" style="margin-top: 14px">
        <el-form-item label="目标库位">
          <el-select v-model="moveForm.shelfId" filterable placeholder="选择正常且未满的库位" style="width:100%">
            <el-option v-for="shelf in shelves" :key="shelf.id"
                       :label="`${shelf.shelfCode} · ${shelf.areaName || '未分区'} · ${shelf.usedCount ?? 0}/${shelf.capacity ?? '不限'} 盒`"
                       :value="shelf.id"
                       :disabled="shelf.status === 'DISABLED' || sameId(shelf.id, moveTargetBox?.shelfId)" />
          </el-select>
        </el-form-item>
        <el-form-item label="原因（选填）">
          <el-input v-model="moveForm.reason" type="textarea" :rows="3" maxlength="200" show-word-limit placeholder="如：库房整理、货架加固" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="moveVisible = false">取消</el-button>
        <el-button type="primary" :loading="moving" :disabled="!moveForm.shelfId" @click="doMoveBox">确认移库</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Aim, Plus, Refresh, InfoFilled, Box, Printer } from '@element-plus/icons-vue'
import ArchiveRoomScene from '@/components/archive/ArchiveRoomScene.vue'
import ArchiveBox from '@/components/archive/ArchiveBox.vue'
import WorkPanel from '@/components/common/WorkPanel.vue'
import { archiveApi, shelfApi } from '@/api/archive'
import { hasPerm } from '@/utils/perm'
import { archiveLocationRoute, archiveLocationText, resolveArchiveLocation } from '@/utils/archiveLocation'
import { useArchiveTypes } from '@/composables/useArchiveTypes'

const shelves = ref([])
const boxes = ref([])
const loading = ref(false)
const boxLoading = ref(false)
const saving = ref(false)
const codeLoading = ref(false)
const route = useRoute()
const areaFilter = ref('')
const yearFilter = ref('')
const selectedShelfId = ref(null)
const selectedBoxId = ref(null)
const locateCode = ref('')
const locating = ref(false)
const archiveResults = ref([])
const locatedArchive = ref(null)
const locateMiss = ref(false)
const shelfDialog = ref(false)
const boxDialog = ref(false)
const labelDialog = ref(false)
const labelLoading = ref(false)
const labelPrinting = ref(false)
const archiveLabel = ref(null)
const labelPrintRef = ref()
const boxLabelVisible = ref(false)
const boxLabelLoading = ref(false)
const boxLabelPrinting = ref(false)
const boxLabel = ref(null)
const boxLabelPrintRef = ref()
const shelfFormRef = ref()
const boxFormRef = ref()
const boxDetailVisible = ref(false)
const boxDetailLoading = ref(false)
const boxDetail = ref(null)
const boxVolumes = ref([])
const boxOperations = ref([])
const moveVisible = ref(false)
const moveTargetBox = ref(null)
const moving = ref(false)
const moveForm = ref({ shelfId: null, reason: '' })

const canCreate = computed(() => hasPerm('compliance:archive:create'))
const canLabel = computed(() => hasPerm('compliance:archive:list'))
const canUnseal = computed(() => hasPerm('compliance:archive:unseal'))
const areas = computed(() => [...new Set(shelves.value.map(shelf => shelf.areaName).filter(Boolean))].sort((a, b) => a.localeCompare(b, 'zh-CN')))
const unassignedShelfCount = computed(() => shelves.value.filter(shelf => !shelf.areaName).length)
const disabledCount = computed(() => shelves.value.filter(shelf => shelf.status === 'DISABLED').length)
const areaShelves = computed(() => shelves.value.filter((shelf) => {
  if (!areaFilter.value) return true
  if (areaFilter.value === '__UNASSIGNED__') return !shelf.areaName
  return shelf.areaName === areaFilter.value
}))
const sceneShelves = computed(() => {
  const selected = shelves.value.find(shelf => sameId(shelf.id, selectedShelfId))
  const ordered = selected && areaShelves.value.some(shelf => sameId(shelf.id, selected.id))
    ? [selected, ...areaShelves.value.filter(shelf => !sameId(shelf.id, selected.id))]
    : areaShelves.value
  return ordered.slice(0, 4)
})
const selectedShelf = computed(() => {
  const id = selectedShelfId.value
  return id == null ? null : shelves.value.find(shelf => sameId(shelf.id, id)) || null
})
const selectedBox = computed(() => {
  const id = selectedBoxId.value
  return id == null ? null : boxes.value.find(box => sameId(box.id, id)) || null
})
const selectedBoxShelf = computed(() => {
  if (!selectedBox.value) return null
  return shelves.value.find(shelf => sameId(shelf.id, selectedBox.value.shelfId))
    || shelves.value.find(shelf => selectedBox.value.shelfCode && shelf.shelfCode === selectedBox.value.shelfCode)
    || null
})
const selectedFormShelf = computed(() => shelves.value.find(shelf => sameId(shelf.id, boxForm.value.shelfId)) || null)
const availableShelves = computed(() => [...shelves.value].sort((a, b) => String(a.shelfCode).localeCompare(String(b.shelfCode), 'zh-CN')))
const recommendedShelf = computed(() => [...shelves.value]
  .filter(isShelfAvailable)
  .sort((a, b) => freeCapacity(b) - freeCapacity(a) || String(a.shelfCode).localeCompare(String(b.shelfCode), 'zh-CN'))[0] || null)
const boxLabelLocation = computed(() => {
  if (!boxLabel.value) return '未分配实物库位'
  const parts = []
  if (boxLabel.value.areaName) parts.push(boxLabel.value.areaName)
  if (boxLabel.value.shelfCode) parts.push(`货架 ${boxLabel.value.shelfCode}`)
  if (boxLabel.value.rowNo != null) parts.push(`排 ${boxLabel.value.rowNo}`)
  if (boxLabel.value.colNo != null) parts.push(`列 ${boxLabel.value.colNo}`)
  if (boxLabel.value.layerNo != null) parts.push(`层 ${boxLabel.value.layerNo}`)
  return parts.length ? parts.join(' · ') : '未分配实物库位'
})
const filteredBoxes = computed(() => {
  const year = Number(yearFilter.value)
  return yearFilter.value === '' || yearFilter.value == null || !Number.isInteger(year)
    ? boxes.value
    : boxes.value.filter(box => Number(box.archiveYear) === year)
})
const shelvedBoxCount = computed(() => boxes.value.filter(box => hasShelf(box) && box.status !== 'DESTROYED').length)
const unassignedBoxCount = computed(() => boxes.value.filter(box => !hasShelf(box) && box.status !== 'DESTROYED').length)
const sceneBoxCount = computed(() => boxes.value.filter(box => hasShelf(box) && box.status !== 'DESTROYED' && areaShelves.value.some(shelf => matchesShelf(box, shelf))).length)
const unlimitedCount = computed(() => shelves.value.filter(shelf => shelf.capacity == null).length)
const remainingCapacity = computed(() => {
  const known = shelves.value.filter(shelf => Number.isFinite(Number(shelf.capacity)))
  if (!known.length) return null
  return known.reduce((sum, shelf) => sum + Math.max(0, Number(shelf.capacity) - Number(shelf.usedCount || 0)), 0)
})
const locateResult = computed(() => locatedArchive.value
  ? resolveArchiveLocation(locatedArchive.value, boxes.value, shelves.value)
  : null)
const locateText = computed(() => locatedArchive.value
  ? `${locatedArchive.value.archiveNo || '待生成档案号'} · ${locatedArchive.value.title || '未命名档案'}：${archiveLocationText(locateResult.value)}`
  : '')
const locateRoute = computed(() => archiveLocationRoute(locateResult.value))
const locateLayer = computed(() => {
  const layer = Number(locateResult.value?.layerNo)
  return Number.isInteger(layer) && layer > 0 ? (layer - 1) % 3 + 1 : null
})
const labelExpiry = computed(() => {
  const value = archiveLabel.value?.expiresAt
  if (Array.isArray(value)) return `${value[0]}-${String(value[1]).padStart(2, '0')}-${String(value[2]).padStart(2, '0')}`
  return value ? String(value).slice(0, 10) : '—'
})
const { types: archiveTypeList, label: archiveTypeLabelFn, load: loadArchiveTypes } = useArchiveTypes()
const requiredText = (message) => ({ required: true, whitespace: true, message, trigger: 'blur' })
const shelfRules = {
  shelfCode: [requiredText('请填写或生成货架号')],
}
const boxRules = {
  boxNo: [requiredText('请填写或生成盒号')],
  archiveYear: [{ required: true, message: '请填写年度', trigger: 'blur' }],
  archiveType: [{ required: true, message: '请选择档案类型', trigger: 'change' }],
}
const shelfForm = ref(defaultShelfForm())
const boxForm = ref(defaultBoxForm())

function defaultShelfForm() {
  return { areaCode: '', shelfCode: '', areaName: '', rowNo: 1, colNo: 1, layerNo: 1, capacity: 10, status: 'NORMAL', remark: '' }
}
function defaultBoxForm() {
  return { boxNo: '', archiveYear: new Date().getFullYear(), archiveType: 'BILL', schemeNo: '', shelfId: null, status: 'OPEN', remark: '' }
}
function sameId(left, right) {
  return left != null && right != null && String(left) === String(right)
}
function matchesShelf(box, shelf) {
  if (shelf.id != null && box.shelfId != null && sameId(box.shelfId, shelf.id)) return true
  return !!shelf.shelfCode && !!box.shelfCode && String(box.shelfCode) === String(shelf.shelfCode)
}
function hasShelf(box) {
  return shelves.value.some(shelf => matchesShelf(box, shelf))
}
function shelfBoxes(shelf) {
  return boxes.value.filter(box => matchesShelf(box, shelf)).sort((a, b) => Number(a.id) - Number(b.id))
}
function areaShelfCount(area) {
  return shelves.value.filter(shelf => shelf.areaName === area).length
}
function areaName(value) {
  return value === '__UNASSIGNED__' ? '未分区' : value || '全部库房'
}
function capacityLabel(shelf) {
  return shelf?.capacity == null ? '不限' : shelf.capacity
}
function occupancyPercent(shelf) {
  if (shelf?.capacity == null || Number(shelf.capacity) <= 0) return 0
  return Math.min(100, Math.max(0, Number(shelf.usedCount || 0) / Number(shelf.capacity) * 100))
}
function capacityMessage(shelf) {
  if (shelf?.status === 'DISABLED') return '库位已停用，不能新增档案盒'
  if (shelf?.capacity == null) return '未设容量上限，实际占用以服务端登记为准'
  const free = Number(shelf.capacity) - Number(shelf.usedCount || 0)
  if (free <= 0) return '容量已满，不能继续新增档案盒'
  return `还可登记 ${free} 盒；容量按盒计数，不按案卷数计数`
}
function freeCapacity(shelf) {
  if (!shelf) return 0
  if (shelf.capacity == null) return 999999
  return Math.max(0, Number(shelf.capacity) - Number(shelf.usedCount || 0))
}
function isShelfAvailable(shelf) {
  return shelf.status !== 'DISABLED' && freeCapacity(shelf) > 0
}
function shelfOptionLabel(shelf) {
  const tag = recommendedShelf.value && sameId(shelf.id, recommendedShelf.value.id) ? '推荐 · ' : ''
  return `${tag}${shelf.shelfCode} · ${shelf.areaName || '未分区'} · ${capacityMessage(shelf)}`
}
function shelfStatusLabel(shelf) {
  return shelf?.status === 'DISABLED' ? '停用' : '正常'
}
function shelfStatusTag(shelf) {
  return shelf?.status === 'DISABLED' ? 'info' : 'success'
}
function boxStatusLabel(box) {
  return ({ SEALED: '已封盒', DESTROYED: '已销毁', OPEN: '在架', IN_STOCK: '在架' })[box?.status] || box?.status || '状态待同步'
}
function boxStatusTag(box) {
  return ({ SEALED: 'warning', DESTROYED: 'danger', OPEN: 'success', IN_STOCK: 'success' })[box?.status] || 'info'
}
function archiveTypeLabel(type) {
  return archiveTypeLabelFn(type)
}
function carrierTypeLabel(type) {
  return ({ ELECTRONIC: '电子', PAPER: '纸质', BOTH: '电子与纸质' })[type] || type || '—'
}
function clearArchiveFocus() {
  locatedArchive.value = null
  locateMiss.value = false
  archiveLabel.value = null
  labelDialog.value = false
}
function setArea(value) {
  areaFilter.value = value
  selectedBoxId.value = null
  selectedShelfId.value = areaShelves.value[0]?.id || null
  clearArchiveFocus()
}
function syncSelection() {
  if (!shelves.value.some(shelf => sameId(shelf.id, selectedShelfId))) {
    selectedShelfId.value = areaShelves.value[0]?.id || shelves.value[0]?.id || null
  }
  if (!boxes.value.some(box => sameId(box.id, selectedBoxId))) selectedBoxId.value = null
}
function selectRack(row) {
  if (!row?.id) return
  selectedShelfId.value = row.id
  selectedBoxId.value = null
  clearArchiveFocus()
}
function selectRackById(id) {
  const shelf = shelves.value.find(row => sameId(row.id, id))
  if (!shelf) return
  if (areaFilter.value && areaFilter.value !== '__UNASSIGNED__' && shelf.areaName !== areaFilter.value) areaFilter.value = shelf.areaName || '__UNASSIGNED__'
  selectRack(shelf)
}
function selectBox({ box }) {
  if (!box) return
  selectedBoxId.value = box.id
  if (box.shelfId) {
    const shelf = shelves.value.find(row => sameId(row.id, box.shelfId))
    if (shelf) {
      if (areaFilter.value && areaFilter.value !== '__UNASSIGNED__' && shelf.areaName !== areaFilter.value) {
        areaFilter.value = shelf.areaName || '__UNASSIGNED__'
      }
      selectedShelfId.value = shelf.id
    }
  } else selectedShelfId.value = null
}
function openEmptySlot({ rack }) {
  if (!rack?.id) return
  selectRack(rack)
  openBoxDialog(rack.id)
}
async function loadShelves() {
  loading.value = true
  try {
    shelves.value = await shelfApi.list() || []
    syncSelection()
  } catch (e) {
    ElMessage.error(e?.message || '库位列表加载失败')
  } finally {
    loading.value = false
  }
}
async function loadBoxes() {
  boxLoading.value = true
  try {
    boxes.value = await shelfApi.boxes() || []
    syncSelection()
  } catch (e) {
    ElMessage.error(e?.message || '档案盒列表加载失败')
  } finally {
    boxLoading.value = false
  }
}
async function loadAll() {
  await Promise.all([loadShelves(), loadBoxes()])
  syncSelection()
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 19) : '—'
}
function boxActionLabel(action) {
  return ({ SEAL: '封盒', UNSEAL: '拆封', MOVE: '移库' })[action] || action || '—'
}
async function openBoxDetail(box) {
  boxDetail.value = box
  boxDetailVisible.value = true
  boxDetailLoading.value = true
  boxVolumes.value = []
  boxOperations.value = []
  try {
    const [volumes, operations] = await Promise.all([
      shelfApi.boxVolumes(box.id),
      shelfApi.boxOperations(box.id),
    ])
    boxVolumes.value = Array.isArray(volumes) ? volumes : []
    boxOperations.value = Array.isArray(operations) ? operations : []
  } catch (e) {
    ElMessage.error(e?.message || '档案盒详情加载失败')
  } finally {
    boxDetailLoading.value = false
  }
}
function openMoveDialog(box) {
  moveTargetBox.value = box
  moveForm.value = { shelfId: null, reason: '' }
  moveVisible.value = true
}
async function doMoveBox() {
  if (!moveTargetBox.value || !moveForm.value.shelfId) return
  moving.value = true
  try {
    await shelfApi.moveBox(moveTargetBox.value.id, moveForm.value.shelfId, moveForm.value.reason || undefined)
    ElMessage.success('整盒移库完成')
    moveVisible.value = false
    await loadAll()
  } finally {
    moving.value = false
  }
}
async function doSealBox(box) {
  try {
    await ElMessageBox.confirm(`封盒后档案盒 ${box.boxNo} 不可再装入其他案卷，需管理员拆封。确认封盒？`, '封盒确认', { type: 'warning' })
  } catch {
    return
  }
  await shelfApi.sealBox(box.id)
  ElMessage.success('已封盒')
  await loadAll()
}
async function doUnsealBox(box) {
  let reason = ''
  try {
    const result = await ElMessageBox.prompt('拆封会破坏封盒完整性，必须记录原因（至少 5 个字）。', `拆封 ${box.boxNo}`, {
      inputType: 'textarea',
      inputPlaceholder: '请填写拆封原因',
      inputValidator: (value) => (value && value.trim().length >= 5) || '原因至少 5 个字',
      type: 'warning',
    })
    reason = result.value
  } catch {
    return
  }
  await shelfApi.unsealBox(box.id, reason.trim())
  ElMessage.success('已拆封')
  await loadAll()
}
async function doLocate() {
  const keyword = String(locateCode.value || '').trim()
  if (!keyword) { ElMessage.warning('请输入凭证号、档案号或档案名称'); return }
  locating.value = true
  archiveResults.value = []
  clearArchiveFocus()
  try {
    const result = await archiveApi.page({ pageNum: 1, pageSize: 12, keyword })
    archiveResults.value = result?.list || result?.records || []
    locateMiss.value = archiveResults.value.length === 0
    if (archiveResults.value.length && (!shelves.value.length || !boxes.value.length)) await loadAll()
    if (archiveResults.value.length === 1) focusArchive(archiveResults.value[0])
  } catch (e) {
    locateMiss.value = true
    ElMessage.error(e?.message || '档案查询失败')
  } finally {
    locating.value = false
  }
}
function focusArchive(archive) {
  const location = resolveArchiveLocation(archive, boxes.value, shelves.value)
  archiveLabel.value = null
  labelDialog.value = false
  locatedArchive.value = archive
  locateMiss.value = false
  selectedBoxId.value = location.boxId
  selectedShelfId.value = location.shelfId
  areaFilter.value = location.shelf ? location.shelf.areaName || '__UNASSIGNED__' : ''
}
async function openArchiveLabel() {
  if (!locatedArchive.value?.id || !canLabel.value || labelLoading.value) return
  labelDialog.value = true
  archiveLabel.value = null
  labelLoading.value = true
  try {
    archiveLabel.value = await archiveApi.label(locatedArchive.value.id)
  } catch (error) {
    archiveLabel.value = null
    ElMessage.error(error?.message || '卷标签生成失败')
  } finally {
    labelLoading.value = false
  }
}
async function printArchiveLabel() {
  if (!archiveLabel.value || labelPrinting.value) return
  labelPrinting.value = true
  try {
    await nextTick()
    await Promise.all([...labelPrintRef.value.querySelectorAll('img')].map(image => image.complete
      ? Promise.resolve()
      : new Promise(resolve => {
        image.addEventListener('load', resolve, { once: true })
        image.addEventListener('error', resolve, { once: true })
      })))
    await document.fonts.ready
    window.print()
  } finally {
    labelPrinting.value = false
  }
}
async function openBoxLabel(box) {
  if (!box?.id || boxLabelLoading.value) return
  boxLabelVisible.value = true
  boxLabel.value = null
  boxLabelLoading.value = true
  try {
    boxLabel.value = await shelfApi.boxLabel(box.id)
  } catch (e) {
    boxLabel.value = null
    ElMessage.error(e?.message || '盒标签生成失败')
  } finally {
    boxLabelLoading.value = false
  }
}
async function printBoxLabel() {
  if (!boxLabel.value || boxLabelPrinting.value) return
  boxLabelPrinting.value = true
  try {
    await nextTick()
    await Promise.all([...boxLabelPrintRef.value.querySelectorAll('img')].map(image => image.complete
      ? Promise.resolve()
      : new Promise(resolve => {
        image.addEventListener('load', resolve, { once: true })
        image.addEventListener('error', resolve, { once: true })
      })))
    await document.fonts.ready
    window.print()
  } finally {
    boxLabelPrinting.value = false
  }
}
function focusScannedBox() {
  const boxNo = Array.isArray(route.query.boxNo) ? route.query.boxNo[0] : route.query.boxNo
  const keyword = String(boxNo || '').trim()
  if (!keyword || !boxes.value.length) return
  const box = boxes.value.find(row => String(row.boxNo || '').trim() === keyword)
  if (!box) {
    ElMessage.warning(`未找到盒号 ${keyword}，请确认盒标签是否过期或已删除`)
    return
  }
  selectBox({ box })
  ElMessage.success(`已定位档案盒 ${box.boxNo}`)
}
function openShelfDialog() {
  const currentArea = areaFilter.value && areaFilter.value !== '__UNASSIGNED__' ? areaFilter.value : ''
  const sameAreaShelf = currentArea ? shelves.value.find(shelf => shelf.areaName === currentArea) : null
  shelfForm.value = {
    ...defaultShelfForm(),
    areaName: currentArea,
    areaCode: sameAreaShelf?.shelfCode ? String(sameAreaShelf.shelfCode).split('-')[0].toUpperCase() : '',
  }
  shelfFormRef.value?.clearValidate()
  shelfDialog.value = true
}
async function fillShelfCode() {
  if (codeLoading.value) return
  codeLoading.value = true
  try {
    const code = await shelfApi.suggestShelfCode({
      areaCode: String(shelfForm.value.areaCode || '').trim(),
      rowNo: shelfForm.value.rowNo,
      colNo: shelfForm.value.colNo,
      layerNo: shelfForm.value.layerNo,
    })
    shelfForm.value.shelfCode = code || ''
    if (code) ElMessage.success(`已生成货架号 ${code}`)
  } catch (e) {
    ElMessage.warning(e?.message || '货架号生成失败，请检查区域代码或排/列/层')
  } finally {
    codeLoading.value = false
  }
}
async function fillBoxCode() {
  if (codeLoading.value) return
  codeLoading.value = true
  try {
    const code = await shelfApi.suggestBoxCode(boxForm.value.archiveYear)
    boxForm.value.boxNo = code || ''
  } catch (e) {
    ElMessage.warning(e?.message || '盒号生成失败，请手动填写')
  } finally {
    codeLoading.value = false
  }
}
async function saveShelf() {
  if (saving.value) return
  if (!await shelfFormRef.value?.validate().catch(() => false)) return
  saving.value = true
  try {
    const shelfPayload = { ...shelfForm.value }
    delete shelfPayload.areaCode
    const id = await shelfApi.createShelf({
      ...shelfPayload,
      shelfCode: shelfForm.value.shelfCode.trim(),
      areaName: shelfForm.value.areaName.trim(),
      remark: shelfForm.value.remark.trim(),
    })
    ElMessage.success('库位已新增，实体货架已更新')
    shelfDialog.value = false
    await loadAll()
    areaFilter.value = ''
    selectRackById(id)
  } catch (e) {
    ElMessage.error(e?.message || '新增库位失败')
  } finally {
    saving.value = false
  }
}
function openBoxDialog(shelfId = null) {
  if (!canCreate.value) return
  const shelf = shelves.value.find(row => sameId(row.id, shelfId))
  if (shelf && !isShelfAvailable(shelf)) {
    ElMessage.warning(capacityMessage(shelf))
    return
  }
  boxForm.value = { ...defaultBoxForm(), shelfId: shelf?.id || null }
  boxFormRef.value?.clearValidate()
  boxDialog.value = true
}
async function saveBox() {
  if (saving.value) return
  if (!await boxFormRef.value?.validate().catch(() => false)) return
  const shelf = shelves.value.find(row => sameId(row.id, boxForm.value.shelfId))
  if (shelf && !isShelfAvailable(shelf)) {
    ElMessage.warning(capacityMessage(shelf))
    return
  }
  saving.value = true
  try {
    const id = await shelfApi.createBox({
      ...boxForm.value,
      boxNo: boxForm.value.boxNo.trim(),
      schemeNo: boxForm.value.schemeNo.trim(),
      remark: boxForm.value.remark.trim(),
      status: boxForm.value.status,
    })
    ElMessage.success('档案盒已新增，库位占用已同步')
    boxDialog.value = false
    await loadAll()
    if (shelf) selectRack(shelf)
    selectedBoxId.value = id
  } catch (e) {
    ElMessage.error(e?.message || '新增档案盒失败')
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  loadArchiveTypes()
  await loadAll()
  focusScannedBox()
})
watch(() => route.query.boxNo, () => focusScannedBox())
</script>

<style scoped>
.shelf-manage { --shelf-ink: #243d3b; --shelf-muted: #71817d; --shelf-line: rgba(39, 73, 68, .12); --shelf-surface: rgba(255, 255, 252, .92); --shelf-teal: #246e67; display: flex; flex-direction: column; gap: 16px; padding-bottom: 24px; color: var(--shelf-ink); }
.shelf-head { display: flex; gap: 20px; align-items: center; justify-content: space-between; padding: 8px 2px 2px; }
.shelf-eyebrow { color: var(--shelf-teal); font-size: 11px; font-weight: 800; letter-spacing: .16em; }
.shelf-head h1 { margin: 7px 0 8px; font-size: clamp(24px, 2.3vw, 34px); line-height: 1.2; letter-spacing: -.04em; }
.shelf-head p { margin: 0; color: var(--shelf-muted); font-size: 13px; line-height: 1.7; }
.shelf-head__actions { display: flex; flex-wrap: wrap; gap: 9px; flex-shrink: 0; }
.shelf-metrics { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.shelf-metrics article { display: flex; flex-direction: column; min-width: 0; padding: 17px 19px; border: 1px solid var(--shelf-line); border-radius: 15px; background: var(--shelf-surface); box-shadow: 0 8px 25px rgba(29, 55, 58, .045); }
.shelf-metrics article > span { color: var(--shelf-muted); font-size: 11px; font-weight: 700; }
.shelf-metrics strong { margin: 8px 0 6px; font-family: Arial, sans-serif; font-size: 30px; line-height: 1; }
.shelf-metrics small { overflow: hidden; color: var(--shelf-muted); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.shelf-metrics .is-occupied strong { color: #997038; }
.shelf-metrics .is-free strong { color: var(--shelf-teal); }
.shelf-locate { display: grid; grid-template-columns: minmax(230px, 1fr) minmax(300px, 420px); gap: 10px 20px; align-items: center; padding: 15px 18px; border: 1px solid var(--shelf-line); border-radius: 15px; background: linear-gradient(120deg, rgba(42, 112, 103, .07), var(--shelf-surface)); }
.shelf-locate__title { display: flex; gap: 11px; align-items: center; }
.shelf-locate__title > .el-icon { box-sizing: content-box; padding: 10px; border-radius: 12px; background: rgba(42, 112, 103, .1); color: var(--shelf-teal); font-size: 19px; }
.shelf-locate__title div { display: flex; flex-direction: column; gap: 4px; }
.shelf-locate__title strong { font-size: 13px; }
.shelf-locate__title span { color: var(--shelf-muted); font-size: 10px; }
.shelf-locate__form { display: flex; gap: 8px; }
.shelf-archive-results { display: grid; grid-column: 1 / -1; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; max-height: 210px; overflow-y: auto; }
.shelf-archive-results button { display: flex; gap: 12px; align-items: center; justify-content: space-between; min-width: 0; padding: 10px 12px; border: 1px solid var(--shelf-line); border-radius: 10px; background: var(--shelf-surface); color: inherit; text-align: left; cursor: pointer; }
.shelf-archive-results button:hover, .shelf-archive-results button.is-active { border-color: var(--shelf-teal); background: rgba(42, 112, 103, .08); }
.shelf-archive-results span { display: flex; min-width: 0; flex-direction: column; gap: 3px; }
.shelf-archive-results strong, .shelf-archive-results small { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.shelf-archive-results strong { font-size: 11px; }
.shelf-archive-results small, .shelf-archive-results em { color: var(--shelf-muted); font-size: 9px; font-style: normal; }
.shelf-archive-results em { flex-shrink: 0; }
.shelf-locate :deep(.el-alert) { grid-column: 1 / -1; margin: 0; }
.shelf-locate__route { display: flex; grid-column: 1 / -1; gap: 18px; overflow-x: auto; margin: 0; padding: 2px; list-style: none; scrollbar-width: thin; }
.shelf-locate__route li { position: relative; display: flex; flex-shrink: 0; gap: 6px; align-items: center; padding: 7px 10px; border: 1px solid var(--shelf-line); border-radius: 9px; background: var(--shelf-surface); font-size: 10px; }
.shelf-locate__route li:not(:last-child)::after { position: absolute; right: -15px; color: var(--shelf-muted); content: '→'; }
.shelf-locate__route span { color: var(--shelf-muted); }
.shelf-locate__route strong { color: var(--shelf-teal); }
.shelf-locate__route .is-target { border-color: var(--shelf-teal); background: rgba(42, 112, 103, .1); }
.shelf-locate__actions { display: flex; grid-column: 1 / -1; align-items: center; gap: 10px; }
.shelf-locate__actions span { color: var(--shelf-muted); font-size: 11px; }
.shelf-area-tabs { display: flex; gap: 8px; overflow-x: auto; padding: 2px; scrollbar-width: thin; }
.shelf-area-tabs button { display: flex; gap: 8px; align-items: center; flex-shrink: 0; padding: 9px 13px; border: 1px solid var(--shelf-line); border-radius: 99px; background: var(--shelf-surface); color: var(--shelf-muted); font-size: 11px; cursor: pointer; transition: background .2s, border-color .2s, color .2s; }
.shelf-area-tabs button span { padding: 1px 6px; border-radius: 99px; background: rgba(64, 91, 86, .07); font-family: Arial, sans-serif; font-size: 10px; }
.shelf-area-tabs button.is-active { border-color: var(--shelf-teal); background: var(--shelf-teal); color: #fff; }
.shelf-area-tabs button.is-active span { background: rgba(255, 255, 255, .16); }
.shelf-workbench { display: grid; grid-template-columns: minmax(0, 1fr) 330px; gap: 15px; align-items: stretch; }
.shelf-room-panel, .shelf-inspector, .shelf-directory, .shelf-box-register { min-width: 0; overflow: hidden; border: 1px solid var(--shelf-line); border-radius: 18px; background: var(--shelf-surface); box-shadow: 0 10px 30px rgba(29, 55, 58, .05); }
.shelf-panel-head { display: flex; gap: 12px; align-items: center; justify-content: space-between; min-height: 66px; padding: 14px 18px; border-bottom: 1px solid var(--shelf-line); }
.shelf-panel-head > div:first-child { display: flex; flex-direction: column; gap: 5px; min-width: 0; }
.shelf-panel-head span { font-size: 14px; font-weight: 800; }
.shelf-panel-head small { overflow: hidden; color: var(--shelf-muted); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
.shelf-room-canvas { position: relative; min-height: 455px; background: radial-gradient(circle at 52% 40%, #f6faf5 0, #e6eee7 58%, #d9e4dc 100%); }
.shelf-room-canvas :deep(.archive-room-scene) { position: relative; min-height: 455px; }
.shelf-room-canvas :deep(.archive-room__svg) { min-height: 455px; }
.shelf-room-canvas :deep(.archive-room__toolbar) { justify-content: flex-end; gap: 7px; padding: 12px 14px 0; }
.shelf-scene-chip { padding: 5px 9px; border: 1px solid rgba(34, 91, 83, .12); border-radius: 99px; background: rgba(255, 255, 255, .74); color: #315e57; font-size: 10px; }
.shelf-scene-chip.is-muted { color: #6f817b; }
.shelf-scene-note { display: flex; gap: 7px; align-items: flex-start; padding: 11px 16px; border-top: 1px solid var(--shelf-line); color: var(--shelf-muted); font-size: 10px; line-height: 1.6; }
.shelf-scene-note .el-icon { flex-shrink: 0; margin-top: 1px; color: var(--shelf-teal); }
.shelf-inspector { display: flex; flex-direction: column; gap: 15px; padding: 18px; }
.shelf-inspector__head { display: flex; gap: 10px; align-items: flex-start; justify-content: space-between; }
.shelf-inspector__head > div { min-width: 0; }
.shelf-inspector__head span { color: var(--shelf-muted); font-size: 10px; }
.shelf-inspector__head h2 { margin: 5px 0 0; overflow-wrap: anywhere; font-family: Arial, sans-serif; font-size: 21px; line-height: 1.25; }
.shelf-capacity { padding: 13px; border: 1px solid var(--shelf-line); border-radius: 12px; background: rgba(42, 112, 103, .045); }
.shelf-capacity > div:first-child { display: flex; gap: 8px; align-items: center; justify-content: space-between; font-size: 10px; }
.shelf-capacity strong { font-size: 11px; }
.shelf-capacity__track { height: 7px; overflow: hidden; margin: 10px 0 7px; border-radius: 99px; background: rgba(40, 85, 77, .1); }
.shelf-capacity__track i { display: block; height: 100%; border-radius: inherit; background: linear-gradient(90deg, #64a398, #28796f); transition: width .4s ease; }
.shelf-capacity__track i.is-full { background: linear-gradient(90deg, #d7a463, #bd624f); }
.shelf-capacity small { color: var(--shelf-muted); font-size: 9px; line-height: 1.5; }
.shelf-facts { display: flex; flex-direction: column; gap: 9px; margin: 0; }
.shelf-facts div { display: grid; grid-template-columns: 86px minmax(0, 1fr); gap: 8px; font-size: 10px; }
.shelf-facts dt { color: var(--shelf-muted); }
.shelf-facts dd { margin: 0; overflow-wrap: anywhere; text-align: right; }
.shelf-inspector__section { min-height: 150px; }
.shelf-section-title { display: flex; gap: 8px; align-items: center; justify-content: space-between; margin-bottom: 11px; }
.shelf-section-title strong { font-size: 11px; }
.shelf-section-title span { color: var(--shelf-muted); font-size: 9px; }
.shelf-box-stack { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; max-height: 238px; overflow-y: auto; padding: 3px; }
.shelf-box-stack > button { min-width: 0; padding: 4px; border: 1px solid transparent; border-radius: 9px; background: transparent; cursor: pointer; transition: border-color .2s, background .2s; }
.shelf-box-stack > button:hover, .shelf-box-stack > button.is-selected { border-color: rgba(35, 111, 101, .5); background: rgba(35, 111, 101, .07); }
.shelf-box-stack > button.is-destroyed { opacity: .55; filter: grayscale(.8); }
.shelf-box-stack :deep(.archive-box) { width: 100%; height: 108px; }
.shelf-box-stack :deep(.archive-box__label) { margin-left: 35px; padding: 6px; }
.shelf-box-stack :deep(.archive-box__label strong) { font-size: 9px; }
.shelf-box-stack :deep(.archive-box__meta) { left: 39px; }
.shelf-empty-box { grid-column: 1 / -1; display: flex; flex-direction: column; gap: 9px; align-items: center; justify-content: center; min-height: 130px; border: 1px dashed var(--shelf-line); border-radius: 12px; color: var(--shelf-muted); font-size: 10px; }
.shelf-empty-box .el-icon { font-size: 27px; }
.shelf-inspector__action { width: 100%; margin-top: auto; }
.shelf-selected-box { display: flex; justify-content: center; padding: 15px; border-radius: 13px; background: rgba(157, 123, 75, .07); }
.shelf-directory :deep(.el-table), .shelf-box-register :deep(.el-table) { --el-table-header-bg-color: rgba(42, 112, 103, .045); }
.shelf-directory :deep(.el-table__row), .shelf-box-register :deep(.el-table__row) { cursor: pointer; }
.shelf-table-capacity { display: flex; flex-direction: column; gap: 6px; }
.shelf-table-capacity > span { font-size: 10px; }
.shelf-table-capacity > div { width: 100%; max-width: 130px; height: 5px; overflow: hidden; border-radius: 99px; background: rgba(42, 112, 103, .09); }
.shelf-table-capacity i { display: block; height: 100%; border-radius: inherit; background: #4c9388; }
.shelf-box-register__tools { display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }
.shelf-form-scene { display: flex; gap: 18px; align-items: center; margin-bottom: 22px; padding: 17px; border-radius: 14px; background: linear-gradient(135deg, rgba(45, 104, 96, .09), rgba(166, 133, 83, .08)); }
.shelf-form-scene__rack { position: relative; display: flex; flex-direction: column; gap: 9px; width: 76px; height: 78px; padding: 8px; border: 5px solid #536b69; border-bottom-width: 9px; background: #304b48; box-shadow: 7px 8px 12px rgba(28, 53, 49, .15); transform: perspective(140px) rotateY(-8deg); }
.shelf-form-scene__rack i { display: block; height: 8px; background: #91a19c; box-shadow: 0 3px #263e39; }
.shelf-form-scene strong, .shelf-box-preview strong { font-size: 13px; }
.shelf-form-scene p, .shelf-box-preview p { margin: 6px 0 0; color: var(--shelf-muted); font-size: 10px; line-height: 1.65; }
.shelf-form-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
.shelf-code-row { display: flex; gap: 8px; width: 100%; }
.shelf-code-row .el-input { flex: 1; min-width: 0; }
.shelf-box-detail__head { display: flex; gap: 12px; align-items: flex-start; justify-content: space-between; }
.shelf-box-detail__actions { display: flex; flex-direction: column; gap: 8px; align-items: flex-end; }
.shelf-form-grid.is-two { grid-template-columns: repeat(2, minmax(0, 1fr)); }
.shelf-form-grid :deep(.el-input-number) { width: 100%; }
.shelf-form-hint { display: block; margin-top: 5px; color: var(--shelf-muted); font-size: 10px; line-height: 1.55; }
.shelf-box-preview { display: flex; gap: 22px; align-items: center; margin-bottom: 22px; padding: 18px; border-radius: 14px; background: rgba(157, 123, 75, .08); }
.shelf-box-preview > div { min-width: 0; }
.archive-label-workspace { min-height: 300px; padding: 10px; }
.archive-label-print { box-sizing: border-box; max-width: 640px; margin: 0 auto; padding: 28px; border: 2px solid #243d3b; border-radius: 4px; background: #fff; color: #172925; box-shadow: 0 16px 42px rgba(20, 45, 40, .16); print-color-adjust: exact; -webkit-print-color-adjust: exact; }
.archive-label-print__head { display: flex; flex-direction: column; gap: 5px; align-items: center; padding-bottom: 16px; border-bottom: 3px double #243d3b; text-align: center; }
.archive-label-print__head span { font-size: 11px; font-weight: 700; letter-spacing: .28em; }
.archive-label-print__head h2 { margin: 0; font-size: 22px; letter-spacing: .18em; }
.archive-label-print__head strong { font-family: Arial, sans-serif; font-size: 24px; letter-spacing: .04em; }
.archive-label-print__facts { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px 22px; margin: 20px 0; }
.archive-label-print__facts div { min-width: 0; }
.archive-label-print__facts div:first-child, .archive-label-print__facts div:last-child { grid-column: 1 / -1; }
.archive-label-print__facts dt { margin-bottom: 4px; color: #64736f; font-size: 10px; }
.archive-label-print__facts dd { margin: 0; overflow-wrap: anywhere; font-size: 13px; font-weight: 600; line-height: 1.55; }
.archive-label-print__barcode { display: flex; flex-direction: column; gap: 7px; align-items: center; padding: 15px 0; border-top: 1px solid #ccd5d1; border-bottom: 1px solid #ccd5d1; }
.archive-label-print__barcode img { display: block; width: 100%; max-width: 560px; height: auto; }
.archive-label-print__barcode span { font-family: 'Courier New', monospace; font-size: 15px; font-weight: 700; letter-spacing: .08em; }
.archive-label-print__scan { display: flex; gap: 20px; align-items: center; justify-content: center; padding: 18px 0; }
.archive-label-print__scan img { flex: none; width: 136px; height: 136px; }
.archive-label-print__scan div { display: flex; flex-direction: column; gap: 8px; max-width: 310px; }
.archive-label-print__scan strong { font-size: 14px; }
.archive-label-print__scan span { font-size: 11px; }
.archive-label-print__scan small { color: #64736f; font-size: 10px; line-height: 1.6; }
.archive-label-print footer { padding-top: 12px; border-top: 1px dashed #9eaaa6; color: #64736f; font-size: 10px; line-height: 1.6; text-align: center; }
:global(html.dark .shelf-manage) { --shelf-ink: #eee4dc; --shelf-muted: #b6a79e; --shelf-line: rgba(236, 217, 199, .12); --shelf-surface: rgba(38, 33, 31, .95); --shelf-teal: #8cc6bb; }
:global(html.dark .shelf-room-canvas) { background: radial-gradient(circle at 52% 40%, #3c4943 0, #293731 58%, #202d29 100%); }
:global(html.dark .shelf-room-canvas .archive-room__svg) { filter: brightness(.78) saturate(.8); }
:global(html.dark .shelf-scene-chip) { border-color: rgba(255, 255, 255, .12); background: rgba(30, 41, 37, .8); color: #c6dbd4; }
@media (max-width: 1180px) {
  .shelf-workbench { grid-template-columns: minmax(0, 1fr) 300px; }
  .shelf-metrics article { padding: 15px; }
}
@media (max-width: 980px) {
  .shelf-workbench { grid-template-columns: minmax(0, 1fr); }
  .shelf-box-stack { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .shelf-inspector__action { width: auto; align-self: flex-end; }
  .shelf-locate { grid-template-columns: minmax(0, 1fr); }
}
@media (max-width: 760px) {
  .shelf-head { align-items: flex-start; flex-direction: column; }
  .shelf-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .shelf-panel-head { align-items: flex-start; flex-direction: column; }
  .shelf-box-register__tools { width: 100%; justify-content: flex-start; }
  .shelf-room-canvas, .shelf-room-canvas :deep(.archive-room-scene), .shelf-room-canvas :deep(.archive-room__svg) { min-height: 350px; }
  .shelf-box-stack { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 440px) {
  .shelf-manage { gap: 12px; }
  .shelf-head h1 { font-size: 25px; }
  .shelf-head__actions { width: 100%; }
  .shelf-head__actions .el-button { flex: 1; margin: 0; }
  .shelf-metrics { gap: 8px; }
  .shelf-metrics article { padding: 13px; }
  .shelf-metrics strong { font-size: 26px; }
  .shelf-locate { padding: 13px; }
  .shelf-locate__form { flex-direction: column; }
  .shelf-archive-results { grid-template-columns: minmax(0, 1fr); }
  .shelf-archive-results em { display: none; }
  .shelf-room-canvas, .shelf-room-canvas :deep(.archive-room-scene), .shelf-room-canvas :deep(.archive-room__svg) { min-height: 300px; }
  .shelf-room-canvas :deep(.archive-room__toolbar) { justify-content: flex-start; }
  .shelf-scene-chip.is-muted { display: none; }
  .shelf-box-stack { grid-template-columns: minmax(0, 1fr); }
  .shelf-box-stack :deep(.archive-box) { width: 150px; margin: auto; }
  .shelf-inspector__action { width: 100%; }
  .shelf-form-grid.is-two { grid-template-columns: minmax(0, 1fr); }
  .archive-label-print { padding: 18px; }
  .archive-label-print__facts { grid-template-columns: minmax(0, 1fr); }
  .archive-label-print__facts div:first-child, .archive-label-print__facts div:last-child { grid-column: auto; }
  .archive-label-print__scan { flex-direction: column; text-align: center; }
}
@media print {
  :global(body) * { visibility: hidden !important; }
  .archive-label-print, .archive-label-print * { visibility: visible !important; }
  .archive-label-print { position: fixed; z-index: 3000; top: 0; left: 0; display: block; width: 100vw; max-width: none; margin: 0; padding: 12mm; border: 2px solid #000; border-radius: 0; box-shadow: none; background: #fff; color: #000; }
  .archive-label-print__facts { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .archive-label-print__facts div:first-child, .archive-label-print__facts div:last-child { grid-column: 1 / -1; }
  .archive-label-print__scan { flex-direction: row; text-align: left; }
  .archive-label-print__barcode img { max-width: 150mm; }
  .archive-label-print__scan img { width: 32mm; height: 32mm; }
}
@media (prefers-reduced-motion: reduce) {
  .shelf-area-tabs button, .shelf-box-stack > button, .shelf-capacity__track i { transition: none; }
}
</style>
