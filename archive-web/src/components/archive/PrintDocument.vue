<template>
  <article class="print-document" :aria-label="`${typeLabel}打印预览`">
    <header class="print-document__head">
      <span>会计档案管理系统</span>
      <span>{{ typeLabel }}</span>
    </header>
    <div class="print-document__body">
      <template v-if="isCover">
        <div class="print-document__seal" aria-hidden="true">档</div>
        <p class="print-document__eyebrow">ACCOUNTING ARCHIVES</p>
        <h2>{{ typeLabel }}</h2>
        <div class="print-document__title">
          <span>{{ archive.archiveYear || '—' }} 年度</span>
          <strong>{{ archive.title || '未命名档案卷' }}</strong>
        </div>
        <dl class="print-document__fields">
          <div><dt>档案编号</dt><dd>{{ archive.archiveNo || '待生成' }}</dd></div>
          <div><dt>档案类型</dt><dd>{{ archive.archiveType || '—' }}</dd></div>
          <div><dt>归档期间</dt><dd>{{ archive.archivePeriod || '—' }}</dd></div>
          <div><dt>保管期限</dt><dd>{{ archive.retentionYears ? `${archive.retentionYears} 年` : '—' }}</dd></div>
          <div><dt>分册编号</dt><dd>{{ fascicle?.fascicleNo || '整卷' }}</dd></div>
          <div><dt>件数 / 页数</dt><dd>{{ archive.itemCount || 0 }} 件 / {{ fascicle?.totalPages || totalPages }} 页</dd></div>
          <div><dt>实物位置</dt><dd>{{ locationText }}</dd></div>
        </dl>
        <div class="print-document__signature"><span>归档部门</span><span>经办人</span><span>归档日期</span></div>
      </template>

      <template v-else-if="printType === 'TRANSFER_HANDOVER'">
        <p class="print-document__eyebrow">ARCHIVE HANDOVER</p>
        <h2>实物档案交接单</h2>
        <p class="print-document__catalog-meta">{{ handover.handoverNo || '交接单号待同步' }} · {{ handoverStatus }}</p>
        <dl class="print-document__fields print-document__fields--handover">
          <div><dt>档案编号</dt><dd>{{ archive.archiveNo || '待生成' }}</dd></div>
          <div><dt>档案题名</dt><dd>{{ archive.title || '未命名档案卷' }}</dd></div>
          <div><dt>交出方</dt><dd>{{ handover.fromParty || '—' }}</dd></div>
          <div><dt>接收方</dt><dd>{{ handover.toParty || '—' }}</dd></div>
          <div><dt>目标档案盒</dt><dd>{{ handover.boxNo || '待同步' }}</dd></div>
          <div><dt>目标货架</dt><dd>{{ locationText }}</dd></div>
          <div><dt>实际交接</dt><dd>{{ handover.actualAt || '时间待同步' }}</dd></div>
          <div><dt>经办人</dt><dd>{{ handover.operatorName || '人员信息待同步' }}</dd></div>
        </dl>
        <div class="print-document__catalog-head"><strong>交接件清单</strong><span>共 {{ items.length }} 卷</span></div>
        <table class="print-document__table">
          <thead><tr><th>件号</th><th>档案编号</th><th>档案题名</th></tr></thead>
          <tbody>
            <tr v-for="(item, index) in items" :key="item.id || item.archiveId || index">
              <td>{{ String(index + 1).padStart(2, '0') }}</td>
              <td>{{ item.archiveNo || archive.archiveNo || '—' }}</td>
              <td>{{ item.title || archive.title || '—' }}</td>
            </tr>
          </tbody>
        </table>
        <p v-if="!items.length" class="print-document__empty">交接件清单待同步</p>
        <p class="print-document__remark"><strong>备注：</strong>{{ handover.remark || '无' }}</p>
        <div class="print-document__signature"><span>交出方签收</span><span>接收方签收</span><span>经办人</span></div>
      </template>

      <template v-else>
        <p class="print-document__eyebrow">ARCHIVE CATALOG</p>
        <h2>{{ archive.title || '未命名档案卷' }}</h2>
        <p class="print-document__catalog-meta">{{ archive.archiveNo || '待生成档案号' }} · {{ archive.archiveYear || '—' }} 年度 · {{ fascicle?.fascicleNo || '整卷目录' }}</p>
        <p class="print-document__catalog-meta">实物位置：{{ locationText }}</p>
        <div class="print-document__catalog-head"><strong>{{ typeLabel }}</strong><span>共 {{ items.length }} 件</span></div>
        <table class="print-document__table">
          <thead><tr><th>件号</th><th>单据标题</th><th>业务单号</th><th>日期</th><th>页数</th></tr></thead>
          <tbody>
            <tr v-for="item in items" :key="item.id || item.seqNo">
              <td>{{ String(item.seqNo || '—').padStart(2, '0') }}</td>
              <td>{{ item.title || '未命名件' }}</td>
              <td>{{ item.billNo || item.voucherNo || '—' }}</td>
              <td>{{ item.itemDate || '—' }}</td>
              <td>{{ item.pageCount || 0 }}</td>
            </tr>
          </tbody>
        </table>
        <p v-if="!items.length" class="print-document__empty">当前范围暂无件目录</p>
      </template>
    </div>
    <footer class="print-document__footer"><span>{{ archive.archiveNo || '—' }}</span><span>第 1 页</span></footer>
  </article>
</template>

<script setup>
import { computed } from 'vue'
import { archiveLocationText, resolveArchiveLocation } from '@/utils/archiveLocation'

const props = defineProps({
  data: { type: Object, required: true },
  printType: { type: String, required: true },
  fascicle: { type: Object, default: null },
  typeLabel: { type: String, required: true },
})

const archive = computed(() => props.data.archive || {})
const location = computed(() => resolveArchiveLocation({
  ...archive.value,
  ...(archive.value.location || {}),
  ...(props.data.location || {}),
}))
const locationText = computed(() => archiveLocationText(location.value))
const items = computed(() => Array.isArray(props.data.items) ? props.data.items : [])
const handover = computed(() => props.data.handover || {})
const handoverStatus = computed(() => ({ COMPLETED: '已完成交接' })[handover.value.status] || handover.value.status || '状态待同步')
const isCover = computed(() => ['ARCHIVE_COVER', 'BILL_COVER'].includes(props.printType))
const totalPages = computed(() => items.value.reduce((sum, item) => sum + (Number(item.pageCount) || 0), 0))
</script>

<style scoped>
.print-document { width: 100%; min-height: 430px; overflow: hidden; border: 1px solid #d9d2c3; background: #fffef9; color: #263c3e; box-shadow: 0 8px 20px rgba(29, 55, 58, .12); font-family: 'Noto Serif SC', 'Songti SC', SimSun, serif; }
.print-document__head { display: flex; justify-content: space-between; padding: 10px 16px; border-bottom: 1px solid #d9d2c3; background: #f4f0e6; font-size: 9px; letter-spacing: .06em; }
.print-document__body { position: relative; min-height: 364px; padding: 27px 25px 22px; }
.print-document__seal { position: absolute; top: 29px; right: 27px; display: grid; place-items: center; width: 45px; height: 45px; border: 2px double rgba(183, 70, 62, .5); border-radius: 50%; color: rgba(183, 70, 62, .55); font-size: 21px; font-weight: 700; transform: rotate(-12deg); }
.print-document__eyebrow { margin: 0 0 8px; color: #7f857c; font-family: Arial, sans-serif; font-size: 8px; letter-spacing: .24em; }
.print-document h2 { margin: 0; font-size: 25px; letter-spacing: .12em; text-align: center; }
.print-document__title { display: flex; flex-direction: column; gap: 8px; align-items: center; margin: 27px 0 24px; }
.print-document__title span { font-size: 11px; }
.print-document__title strong { font-size: 18px; line-height: 1.5; text-align: center; }
.print-document__fields { display: grid; grid-template-columns: 1fr 1fr; gap: 0 24px; margin: 0; border-top: 1px solid #aeb5ae; }
.print-document__fields > div { display: grid; grid-template-columns: 74px minmax(0, 1fr); gap: 8px; padding: 10px 0; border-bottom: 1px solid #d7d9d2; font-size: 10px; }
.print-document__fields--handover { margin-bottom: 22px; }
.print-document__fields--handover > div { grid-template-columns: 80px minmax(0, 1fr); }
.print-document__remark { margin: 18px 0 0; font-size: 10px; line-height: 1.7; }
.print-document dt { color: #717a75; }
.print-document dd { margin: 0; overflow-wrap: anywhere; font-weight: 600; }
.print-document__signature { display: flex; justify-content: space-between; margin-top: 38px; color: #6e7772; font-size: 10px; }
.print-document__signature span { min-width: 88px; padding-top: 7px; border-bottom: 1px solid #aeb5ae; }
.print-document__catalog-meta { margin: 11px 0 23px; color: #6e7772; font-size: 10px; text-align: center; }
.print-document__catalog-meta + .print-document__catalog-meta { margin-top: -14px; margin-bottom: 18px; }
.print-document__catalog-head { display: flex; justify-content: space-between; padding: 9px 0; border-top: 2px solid #5c7772; font-size: 11px; }
.print-document__catalog-head span { color: #717a75; font-weight: 400; }
.print-document__table { width: 100%; border-collapse: collapse; table-layout: fixed; font-size: 9px; }
.print-document__table th, .print-document__table td { padding: 8px 5px; border: 1px solid #cfd3cc; overflow-wrap: anywhere; text-align: left; }
.print-document__table th { background: #f1eee5; color: #53635e; font-weight: 600; }
.print-document__table th:nth-child(1), .print-document__table td:nth-child(1) { width: 38px; text-align: center; }
.print-document__table th:nth-child(4) { width: 68px; }
.print-document__table th:nth-child(5), .print-document__table td:nth-child(5) { width: 36px; text-align: center; }
.print-document__empty { padding: 35px 0; color: #7a817b; font-size: 11px; text-align: center; }
.print-document__footer { display: flex; justify-content: space-between; padding: 9px 16px; border-top: 1px solid #d9d2c3; color: #7a817b; font-family: Arial, sans-serif; font-size: 8px; }
@media (max-width: 520px) {
  .print-document { min-height: 390px; }
  .print-document__body { min-height: 324px; padding: 24px 16px 18px; }
  .print-document__seal { top: 23px; right: 17px; width: 37px; height: 37px; font-size: 17px; }
  .print-document h2 { font-size: 21px; }
  .print-document__fields { grid-template-columns: 1fr; }
  .print-document__fields > div { padding: 8px 0; }
  .print-document__signature { gap: 10px; margin-top: 28px; }
  .print-document__signature span { min-width: 0; flex: 1; }
  .print-document__table { font-size: 8px; }
  .print-document__table th, .print-document__table td { padding: 7px 3px; }
  .print-document__table th:nth-child(4), .print-document__table td:nth-child(4) { display: none; }
}
</style>
