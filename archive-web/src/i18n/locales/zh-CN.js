// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright 2026 The FSSC Project Authors (see LICENSE, NOTICE)

/**
 * 档案系统中文语言包 —— 只保留 archive.* 相关词条。
 *
 * 三类 key：
 * <ol>
 *   <li>{@code archive.*} —— 档案页签的全部文案；</li>
 *   <li>{@code common.*} —— 档案页引用的通用词条（刷新/确定/取消 等）；</li>
 *   <li>{@code purchase.poOrder.Rejected} / {@code useBill.main.CSV} / {@code useBill.main.There}
 *       / {@code useFormRules.main.*} —— 页面与表单规则直接引用的零星 key。</li>
 * </ol>
 */
export default {
  // ── 通用（ArchiveBoard / 各新页面引用） ──
  common: {
    confirm: '确定',
    cancel: '取消',
    save: '保存',
    submit: '提交',
    reset: '重置',
    search: '查询',
    refresh: '刷新',
    close: '关闭',
    back: '返回',
    next: '下一步',
    prev: '上一步',
    loading: '加载中...',
    empty: '暂无数据',
    success: '操作成功',
    failed: '操作失败',
    yes: '是',
    no: '否',
    all: '全部',
    operation: '操作',
    remark: '备注',
    tip: '提示',
  },

  // ── 档案管理（ArchiveBoard.vue 四个页签的全部文案） ──
  archive: {
    main: {
      Archive: '档案管理',
      Archive2: '已授予档案访问权限',
      Archiving: '归档整理 / 档案库 / 借阅利用 / 鉴定销毁',
      Archiving2: '归档已执行，审批流已发起',
      Auditor: '审核员',
      Cannot: '无法校验：该档案未固化完整性哈希（历史档案），本次不产生篡改结论；建议重新归档后再校验',
      Destruction: '销毁申请已提交',
      Destruction2: '销毁已执行',
      Dispatch: '派单已完成',
      Document: '单据流转已发起',
      Document2: '单据标识',
      Empty: '空案卷已删除',
      Escalated: '已升级',
      Fee: '费项',
      Integrity: '完整性校验通过',
      Integrity2: '完整性校验不一致，档案可能被篡改',
      Items: '件',
      No: '本卷暂无文件',
      No2: '编号',
      Pages: '页',
      Please: '请选择一个档案',
      Please2: '请选择要加入本卷的单据',
      Removed: '已移出卷内',
      Retrieval: '调阅申请已提交',
      Retrieval2: '调阅申请已提交成功；当前账号没有「调阅记录」查询权限，列表暂未刷新',
      Select: '请至少选择一个档案',
      Select2: '请至少选择一张待归档单据',
      Start: '起页与页数须同时填写，或同时清空',
      Task: '任务编码',
    },
    // 凭证穿透页（VoucherTrace.vue）
    trace: {
      Title: '凭证穿透查档案',
      Subtitle: '从会计凭证出发，一次拿全「原始凭证电子附件 + 档案信息（含完整实物位置）」',
      ByNo: '按凭证号查',
      VoucherNo: '凭证号',
      Query: '穿透查询',
      Reset: '重置',
      Summary: '凭证摘要',
      Attachments: '原始凭证电子附件',
      ArchiveInfo: '档案信息',
      NotArchived: '该凭证尚未归档',
      NotArchivedTip: '该凭证尚未归档，暂无档案号与实物位置；可先在「归档整理」页签完成归档后再穿透。',
      ShelfCode: '货架号',
      ShelfCodeTip: '完整实物位置包括库房、货架、排、列、层和盒号；电子载体无实体件，此项为空属正常。',
      Generate: '生成取证包',
      Print: '批量打印',
      PackageName: '取证包名称',
      PackageGenerated: '取证包已生成',
      Preview: '预览',
      Empty: '该凭证没有关联的电子附件',
      SelectTip: '勾选需要取证的附件后生成取证包',
      ReadOnlyTip: '当前为只读视角（审计/税务/政府会计），不提供档案室管理操作。',
    },
    // 库位与档案盒（ShelfManage.vue）
    shelf: {
      Title: '库位与档案盒',
      ShelfList: '库位列表',
      BoxList: '档案盒列表',
      NewShelf: '新增库位',
      NewBox: '新增档案盒',
      Locate: '按档案查位置',
      LocateTip: '输入凭证号、档案号、关联单号或档案名称，先查档案再查看完整实物位置',
      ShelfCode: '货架号',
      AreaName: '库房/区域',
      RowNo: '排',
      ColNo: '列',
      LayerNo: '层',
      Capacity: '容量',
      UsedCount: '已占用',
      Status: '状态',
      BoxNo: '盒号',
      ArchiveYear: '年度',
      ArchiveType: '类型',
      SchemeNo: '方案编号',
      ShelfId: '所属库位',
      NotFound: '未找到匹配档案，请核对凭证号、档案号或档案名称',
    },
    // 归档规则（ArchiveRuleManage.vue）
    rule: {
      Title: '归档规则',
      New: '新增规则',
      Edit: '编辑规则',
      BizType: '业务类型',
      RuleName: '规则名称',
      RetentionYears: '保管年限',
      GroupRule: '组卷规则',
      NumberingRule: '编号规则',
      Enabled: '是否启用',
      EffectiveFrom: '生效起',
      EffectiveTo: '生效止',
      EffectiveToTip: '留空＝长期有效',
      Resolve: '生效规则试算',
      ResolveTip: '输入业务类型，看当前生效的规则与保管年限',
      NoRule: '该业务类型尚无生效规则',
      RetentionDefault: '按会计档案管理办法兜底',
    },
  },

  // ── 零星词条（ArchiveBoard.vue / useFormRules.js 直接引用） ──
  purchase: {
    poOrder: {
      Rejected: '已驳回',
    },
  },
  useBill: {
    main: {
      CSV: 'CSV 已导出',
      There: '当前无可导出的数据',
    },
  },
  useFormRules: {
    main: {
      Enter: '请输入银行账号',
      Please: '请输入预算总额（不能为负）',
      Please2: '请输入开户行',
    },
  },
}
