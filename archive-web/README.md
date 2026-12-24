# 会计档案管理系统 · 前端（独立工程）

从会计系统大工程 `fssc-web`（Vue3 + Vite + Element Plus，src/api.js 2407 行 / 60+ 个 API 分组）
中抽取「会计档案管理」域，落地为**独立可运行的前端工程**。

- 后端：`accounting-archive-server`（独立档案后端），端口 **8096**
- 前端：本工程，端口 **8097**，`/api` 代理到 `http://127.0.0.1:8096`
- 后端统一响应：`{ code, msg, data }`，`code === 0` 成功（前端响应拦截器按 code 判失败）

---

## 一、安装与运行

```bash
cd archive-web

# 1. 安装依赖（Node ≥ 18，实测 Node 22.22.2 / npm 10.9.7）
npm install

# 2. 开发模式（端口 8097，/api 代理到 8096）
npm run dev

# 3. 生产构建（产物在 dist/）
npm run build

# 4. 本地预览构建产物（同样带 /api 代理）
npm run preview
```

### 后端地址可覆盖

```bash
# Windows（cmd）
set ARCHIVE_API_TARGET=http://127.0.0.1:18096 && npm run dev

# Linux / macOS
ARCHIVE_API_TARGET=http://127.0.0.1:18096 npm run dev
```

### 后端未启动时的表现

`vite.config.js` 保留了原工程的兜底逻辑：代理转发失败（ECONNREFUSED / ETIMEDOUT / EHOSTUNREACH）
时，dev server 直接返回 **503 JSON**（`{code:503, msg:'后端服务未启动：请先运行 accounting-archive-server（端口 8096）'}`），
而不是让浏览器拿到一个无响应体的连接错误。

前端响应拦截器识别 503 → 判定「档案服务不可达」→ 页面顶部常驻红色横幅并给出「重试」按钮，
每 10 秒自动重探一次；服务恢复后提示「档案服务已恢复连接」并自动刷新页面。

---

## 二、身份接入

档案系统支持用户名、口令与图形验证码登录，也兼容共享密钥 JWT 单点登录。

| 路径 | 说明 |
| --- | --- |
| 独立登录 | 访问 `#/login`，输入用户名、口令和图形验证码 |
| SSO 跳转 | 外部系统带 `?token=xxx` 跳转，前端落地后写入 localStorage 并从地址栏抹除 |
| 同域部署 | 复用会计系统写在 localStorage 的 `fssc_token` |
| 外部凭证调用 | 签名后的 `/api/open/voucher/view` 跳转，携带限时只读 Token 与凭证号 |

路由守卫判断是否存在登录 Token；Token 有效性由后端业务请求裁决，业务码 401 会返回登录页。
前端从用户信息或 JWT claims 读取 `perms` / `features` 用于按钮显隐，最终权限裁决在后端 `@RequiresPerm` 切面。

---

## 三、页面与路由

| 路由 | 页面 | 说明 |
| --- | --- | --- |
| `/voucher/trace` | `views/voucher/VoucherTrace.vue` | **凭证穿透**：按凭证号查询原始附件、电子案卷与完整实物位置 |
| `/dashboard` | `views/dashboard/ArchiveDashboard.vue` | 档案工作台与数字档案室 |
| `/lifecycle` | `views/lifecycle/LifecycleBoard.vue` | 收集、整理、归档、入柜、借还与销毁工作台 |
| `/archive/filing` | `views/archive/ArchiveBoard.vue`（tab=archive, scope=filing） | 归档整理 |
| `/archive/library` | 同上（scope=library） | 档案库（已归档目录） |
| `/archive/access` | 同上（tab=access） | 借阅利用 |
| `/archive/destroy` | 同上（tab=destroy） | 鉴定销毁 |
| `/shelf` | `views/shelf/ShelfManage.vue` | 先按凭证号、档案号或题名查档案，再展示库房、货架、排、列、层和盒号 |
| `/rule` | `views/rule/ArchiveRuleManage.vue` | 归档规则管理（列表 + 增删改 + 生效规则试算） |
| `/login` | `views/common/Login.vue` | 用户名、口令与验证码登录页 |
| `/sys` | `views/sys/SysAdmin.vue` | 用户、角色、菜单权限与登录日志 |

侧栏菜单按 `perms` 过滤（无权限的人看不到入口，而不是点了才吃「缺少权限」红字）。

---

## 四、目录结构

```
archive-web/
├── index.html
├── package.json
├── vite.config.js              端口 8097；/api → 8096（env 可覆盖）；503 JSON 兜底
├── README.md
└── src/
    ├── main.js                 ElementPlus / 图标 / router / pinia / i18n / 主题
    ├── App.vue                 全局样式 + 后端探活横幅
    ├── api/
    │   ├── http.js             axios 实例（baseURL '/api'、Bearer、按 code 判失败、401 踢登录、perfLog）
    │   └── archive.js          档案域 8 组 API（案卷/调阅/销毁/附件/凭证穿透/库位/规则/取证包）
    ├── router/index.js         档案专用路由表 + 登录态守卫
    ├── i18n/
    │   ├── index.js
    │   └── locales/zh-CN.js    只保留 archive.* 相关词条
    ├── constants/
    │   ├── enums.js            （原样搬运，843 行）
    │   └── billStatus.js       （原样搬运，270 行）
    ├── utils/
    │   ├── perm.js             hasPerm / hasFeature（权限源改为 JWT claims）
    │   └── format.js           （原样搬运，437 行）
    ├── composables/
    │   ├── useTheme.js         深/浅色（CSS 变量 + html.dark）
    │   ├── useTablePager.js    server/local 双模式分页
    │   ├── useFormRules.js     档案域精简版（commonRules + 4 组档案规则）
    │   ├── useSubmitGuard.js   提交前必填校验
    │   ├── useKeyboard.js      全局快捷键
    │   └── useDict.js          **本地常量版**（切断对 162KB api.js 的依赖）
    ├── components/
    │   ├── FileViewer.vue      通用文件预览（三条输入通道）
    │   ├── InlineActions.vue
    │   ├── SkeletonList.vue
    │   └── common/TablePager.vue
    └── views/
        ├── voucher/VoucherTrace.vue
        ├── archive/ArchiveBoard.vue
        ├── shelf/ShelfManage.vue
        ├── rule/ArchiveRuleManage.vue
        └── common/{Layout,Login,NotFound}.vue
```

---

## 五、从原工程搬运时的关键取舍

1. **不复制 `src/api.js`（162KB 巨型文件）**
   原工程 `constants/enums.js` → `composables/useDict.js` → `api.js` 是最大的耦合链。
   本工程新建了**本地常量版 `useDict.js`**：保留同名导出契约（`useDict` / `useDicts` /
   `dictLabelOf` / `dictCssClassOf` / `preloadBuiltinDicts`），但远端字典通道恒返回空，
   调用方自动回落到本地常量表 —— `enums.js` / `billStatus.js` / `format.js` 零改动即可用。

2. **不搬 `BillTraceDrawer.vue` 及其依赖链**（BillChainTimeline + NextActionBar，共 672 行、61 个页面共用）
   档案穿透页自己实现三层下钻展示；档案看板里的所有「追溯」按钮一并删除。

3. **不引入 Font Awesome**
   原工程 24 处 `fa fa-xxx` 悬空标记，档案页零 FA 用法。本工程图标一律 `@element-plus/icons-vue`。

4. **裁掉「单据流转」页签**
   独立后端 8 个 Controller 里**没有任何 dispatch 端点**（原工程的 `/tenant/compliance/dispatch/**`
   属于会计系统合规域），故连同 `dpForm` / 派单导出等逻辑一并删除。

5. **裁掉「待立卷候选」区块，改手工输入单据数字 ID**
   原工程取数口是会计系统的 `opApi.archivePending`；独立后端的 `BillArchiveService.pendingBills`
   **没有对应 Controller 暴露**。而后端 `ArchiveController.parseBillIds` 只接受数字 ID
   （非数字 → 400 并明确报出非法值），故「入卷单据 / 追加件」改为手工输入业务单据数字主键，
   前端本地先拦一道非数字值并指名道姓地提示。

6. **裁掉人员下拉与公司树**
   独立后端没有 `userApi.options` / `orgApi.companyTree` 端点。
   申请人姓名改用后端已回填的 `requesterName` / `applicantName`（服务层 `fillRequesters`），
   工号用 `requesterUserName` / `applicantUserName`；
   「原件保管」降级为 `paperLocation`（无公司字典时如实显示保管单位 ID，不编名字）。

7. **后端响应契约要点**（路径或请求体写错会 404 / 400）
   - 凭证/库位/规则/取证包四组端点**从 `/tenant/compliance/...` 迁到了 `/tenant/archive/...`**；
     案卷/调阅/销毁三组**保持原路径**。
   - `POST /tenant/archive/voucher/batch` 的请求体是**裸数组** `List<Long>`，不是 `{voucherIds:[...]}`。
   - `GET /tenant/archive/evidence/print/{packageNo}` 返回 **ZIP 二进制流**，不走 `{code,msg,data}` 包装，
     API 层已用 `responseType:'blob'` 绕过 code 判失败。

8. **简化版 Layout**：只保留侧栏菜单、面包屑、用户信息、主题切换。
   原工程 585 行的通知中心 / AI 助手 / 水印 / 导出预览 / 新手引导全部不要。

---

## 六、已知后端缺口（前端已做兜底，不静默吞掉）

| 缺口 | 现象 | 前端处理 |
| --- | --- | --- |
| `/api/tenant/archive/file/download` | 只在 `ArchiveJwtAuthFilter` 白名单与 `VoucherTraceService` 中被引用，**没有对应 Controller**，取流会 404 | `FileViewer` 双通道兜底：档案系统路径优先、会计系统 `/tenant/system/file/download?token=` 兜底；两条都失败时如实提示 |
| `/api/health` | 只有白名单声明，无 Controller | 探活改用 `GET /tenant/archive/rule/list`（401 判在线、网络错判离线） |

---

## 七、构建结果

```
npm install   # 依赖安装成功
npm run build # vite build 通过（EXIT=0，耗时约 25s）
```

### 7.1 构建期必须处理的原生模块陷阱（重要）

`npm install` 后直接 `npm run build` 会报：

```
[node_modules/@napi-rs/canvas-win32-x64-msvc/skia.win32-x64-msvc.node (1:3):
 Unexpected character '\0' (Note that you need plugins to import files that are not JavaScript)
```

**根因链路**（两个来源叠加）：

1. `@open-file-viewer/core` 的 office 插件链会动态 `import('emf-converter')`，
   `emf-converter` 内部再动态 `import('@napi-rs/canvas')`；
2. `pdfjs-dist@4.x` 的 `optionalDependencies` 也声明了 `@napi-rs/canvas`。

npm 会把 `@napi-rs/canvas` 装进 `node_modules`，而它的 `js-binding.js` 里是
`require('@napi-rs/canvas-win32-x64-msvc')` —— 该平台包的 `package.json` 的
`main` **直接指向一个 `.node` 二进制文件**，Rollup 按 JS 解析必然报上面的错。

**处置**（`vite.config.js` 的 `nativeModuleStub()` 插件）：

- 按**包名前缀** `@napi-rs/canvas` 拦截解析（不是只拦 `.node` 后缀 —— `require()` 的
  source 是包名，要到解析出 `.node` 路径才看得到后缀，拦不住），顶成一个空模块；
- 生产构建走 Rollup 插件链，命中即生效；
- dev 模式的依赖预打包由 **esbuild** 完成、不走 Rollup 插件，
  故另在 `optimizeDeps.esbuildOptions.loader` 里声明 `'.node': 'empty'`。

浏览器端根本用不到这个原生模块：`emf-converter` 的 `ensureNodeCanvasModule()`
在「存在 `document` 或 `OffscreenCanvas`」时直接返回 `null`，走不到 native 分支
（该能力只在 Node 侧有意义）。另已把 `@open-file-viewer/{core,vue}` 锁在 `0.1.42`
（与 fssc-web 一致），该版本的 `emf-converter` 是 2.x，本身不引原生模块。

> 卸载重装时务必**先删 `node_modules` 与 `package-lock.json`**，否则旧的
> `.node` 依赖树会被 lock 文件固化下来。

### 7.2 浏览器兼容性

生产构建需在支持的 Chromium 浏览器中验证登录、业务页面、文件预览和响应式布局。页面探活定时器会持续运行，自动化验收应直连浏览器调试协议读取运行状态，不使用依赖虚拟时间预算的整页导出方式。

