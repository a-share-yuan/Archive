# 电子会计档案管理系统

电子会计档案系统围绕会计档案「收、管、存、用、销」全链条：支持手动录入建卷、编页与附件上传，以及凭证治理、三单匹配和归档整理，按生命周期从提交、整理、归档走到上架入柜。

在库阶段提供档案库检索、借阅利用、调阅取证与鉴定销毁，并配套库位与档案盒管理（换盒、出盒、封盒、拆封、移库）、盘点、物流和接收清单等实物治理。

合规侧覆盖密级管理、长期保存检查、完整性巡检、移交/保管/销毁清册与年报，以及多租户、角色权限和操作审计，形成可追溯的闭环。

![license](https://img.shields.io/badge/license-AGPL--3.0-blue) ![java](https://img.shields.io/badge/JDK-26-orange) ![spring-boot](https://img.shields.io/badge/Spring%20Boot-4.1.0-green) ![vue](https://img.shields.io/badge/Vue-3-brightgreen)

本仓库只发布源码、建库脚本与运维脚本，不发布可执行包、密钥真值、构建产物与业务单据数据。端口与依赖版本以 `archive-server/pom.xml`、`archive-server/src/main/resources/application.yml`、`archive-web/package.json` 为准。

## 目录构成

| 目录 | 作用 |
|---|---|
| `archive-server` | 后端服务：Spring Boot 4.1.0 / JDK 26 / MyBatis-Plus 3.5.15，端口 8096 |
| `archive-web` | 前端工程：Vue 3 / Vite 6 / Element Plus，开发端口由 `vite.config.js` 指定 |
| `db` | MySQL 8 按表 dump（`db/Dump20261224/`，61 支，含表结构与主数据种子），用于空库初始化 |
| `sql` | MySQL 全量建库与增量脚本 1 支（`V1.0.0_archive_full.sql`）；`sql/信创` 为达梦 DM8、人大金仓 KingbaseES 全量脚本各 1 支 |
| `scripts` | 数据库与档案文件备份、恢复演练脚本 |
| `tools` | 开放接口签名生成器与入站推送示例 |
| `docs` | 系统介绍、功能说明书、使用手册、部署运维等配套文档 |

## 界面一览

| 凭证穿透 | 归档整理 |
|---|---|
| ![凭证穿透](docs/images/01-voucher-trace.png) | ![归档整理](docs/images/02-archive-sorting.png) |

| 档案库 | 库位与档案盒 |
|---|---|
| ![档案库](docs/images/03-archive-library.png) | ![库位与档案盒](docs/images/04-shelf-and-box.png) |

| 取证包工作台 | 报表中心 |
|---|---|
| ![取证包工作台](docs/images/05-evidence-package.png) | ![报表中心](docs/images/06-report-center.png) |

![移动利用端](docs/images/07-mobile.png)

## 核心能力

| 能力域 | 说明 |
|---|---|
| 凭证穿透 | 从凭证号查到原始凭证电子件、卷内件与案卷，取证包按穿透页原始查询串重放生成 |
| 归档审批闭环 | 执行归档同事务开审批单，归档整理页提供【通过并归档】【驳回】，外部回调与页面签署共用一张单、先定论者生效，重复回调幂等忽略；审批模式支持本机、外部与并行三种 |
| 四性检测门禁 | 真实性、完整性、可用性、安全性四维独立判定，报告可导出；归档强制门禁拦不通过项 |
| 哈希链与国密 | 内容完整性哈希支持 MD5 与 SM3 双算法，操作审计采用租户内追加式哈希链，支持 RFC 3161 时间戳与 PDF/OFD 签名验签 |
| 全生命周期 | 收集、整理、归档、入柜、利用、鉴定、销毁七阶段；分册、封面打印、封册、盒位分配与移库出盒留痕 |
| 纸电载体件 | 六段库位（库房/货架/排/列/层/盒号）、载体件模型、档案类型配置化，电子卷不出现实体货位 |
| 调阅与取证 | 调阅申请、授权、借出、归还闭环；取证包受控水印说明与下载留痕 |
| 附件回收站 | 附件删除进回收站，30 天内可恢复并挂回原案卷与件内目录，永久清除同步清理落盘或对象存储文件 |
| 站内信与物流 | 站内信与 best-effort Webhook 推送；实物物流台账与交接留痕 |
| 权限与隔离 | 多租户隔离、角色权限点、数据范围、安全保密员与安全审计员三权分立、口令策略与失败锁定 |
| 检索与性能 | 档案检索索引与前缀命中优化，连接池与索引配合支撑百万级卷数据 |

系统页面入口均为登录后从左侧菜单逐级点击：页面功能见 `docs/功能说明书.md`，开放接口契约见 `docs/开放平台与集成.md`。

## 快速开始

### 环境前提

| 项 | 要求 |
|---|---|
| JDK | 26 |
| MySQL | 8.x（库名 `fssc_archive`）；信创目标库可选达梦 DM8 或人大金仓 KingbaseES |
| Node.js | 22（前端工程构建与开发托管） |
| Maven | 3.9+（后端构建） |

### 1. 建库（从 db 目录 dump 导入）

`db/Dump20261224/` 存放按表导出的 MySQL 8 dump（61 支，对应 61 张表），包含完整表结构与主数据种子（角色、菜单、权限点、安全配置、档号规则、元数据模板、归档规则、基线库位，以及内置 `admin` 与演示角色账号）。每支文件自带 `CREATE DATABASE IF NOT EXISTS`、`USE`、`DROP TABLE IF EXISTS` 与 `CREATE TABLE`，顺序导入即可完成初始化：

```bash
for f in db/Dump20261224/*.sql; do
  mysql -u root -p --default-character-set=utf8mb4 < "$f"
done
```

导入会重建目标库中的同名表，仅用于空库或测试环境初始化；已有生产数据请先备份再执行。dump 仅含 BCrypt 口令散列、不含明文口令，内置 `admin` 及 `arc_test_*` 演示账号仅供本地试用，首次登录后须立即修改口令，上线前清理演示账号。

信创目标库不执行上述 MySQL dump，改执行 `sql/信创/V1.9.8_DM8_archive_full.sql` 或 `sql/信创/V1.9.8_KingbaseES_archive_full.sql`，并设置 `ARCHIVE_DB_TYPE=dm` 或 `kingbase`。MySQL 增量全量脚本 `sql/V1.0.0_archive_full.sql` 保留用于结构升级与审计链触发器参考（dump 不含触发器与存储过程）。

### 2. 配置密钥与数据库

```bash
cp .env.example .env
```

为 `.env` 中四把密钥填入随机值（`openssl rand -base64 48`）：`ARCHIVE_JWT_SECRET`、`ARCHIVE_AUDIT_HMAC_SECRET`、`ARCHIVE_OPEN_API_SECRET`、`ARCHIVE_BRIDGE_SECRET`。密钥留空时对应通道按 fail-closed 拒绝服务，`ARCHIVE_JWT_SECRET` 不足 32 字节时后端直接拒绝启动。

按实际环境修改 `archive-server/src/main/resources/application.yml` 中数据库连接，或用 `ARCHIVE_DB_URL`、`ARCHIVE_DB_USERNAME`、`ARCHIVE_DB_PASSWORD` 覆盖。

### 3. 启动后端

```bash
cd archive-server
mvn clean package
java -jar target/accounting-archive-server.jar
```

健康检查：`GET http://localhost:8096/api/health`。

### 4. 启动前端

```bash
cd archive-web
npm ci --no-audit --no-fund
npm run dev
```

浏览器打开 `http://localhost:8097/`，登录后从左侧菜单进入各功能页。生产部署时由 Nginx 托管 `archive-web/dist/`，将 `/api/` 反代到后端 8096。

## 配置要点

| 配置项 | 含义 |
|---|---|
| `ARCHIVE_INTEGRATION_MODE` | `stub` 取数走桩，单机演示；`http` 对接会计系统 `/api/archive-bridge/**` |
| `ARCHIVE_APPROVAL_MODE` | `LOCAL` 只在本机审批；`FSSC` 只认外部回调；`BOTH` 两边并行 |
| `ARCHIVE_CRYPTO_MODE` | `legacy` 用 MD5；`dual` 兼容 MD5 与 SM3；`sm` 仅接受 SM3 |
| `archive.auth.captcha.debug-text` | 演示环境回显验证码文本；生产部署必须关闭或删除本键 |
| `archive.notify.webhook.*` | 配置后启用站内信外部 Webhook 推送，推送失败只记日志 |

## 文档索引

完整配套文档见 [`docs/README.md`](docs/README.md)。核心文档：

| 文档 | 内容 |
|---|---|
| [系统介绍](docs/系统介绍.md)、[系统特点](docs/系统特点.md) | 定位、角色、业务边界与核心能力 |
| [功能说明书](docs/功能说明书.md) | 按左侧菜单逐页说明页面结构、操作、接口与权限边界 |
| [使用手册](docs/使用手册.md) | 按角色与场景逐步说明页面操作 |
| [快速上手](docs/快速上手.md)、[部署手册](docs/部署手册.md)、[部署运维](docs/部署运维.md) | 建库、密钥、启动、升级与日常运维 |
| [业务流程系列](docs/README.md) | 凭证穿透与取证、归档整理与审批、借阅利用与销毁、保管与物流 |
| [架构总览](docs/架构总览.md)、[模块地图](docs/模块地图.md)、[数据模型](docs/数据模型.md) | 分层、包与页面对应、60 张表与单据链 |
| [权限与角色](docs/权限与角色.md)、[术语表](docs/术语表.md)、[代码阅读指南](docs/代码阅读指南.md) | 内置角色与权限点、中文状态口径、代码导航 |
| [开放平台与集成](docs/开放平台与集成.md) | 开放签名、桥接契约、入站推送与外部通知 |

## 许可

以 GNU Affero General Public License v3.0 发布，详见 `LICENSE` 与 `NOTICE`（SPDX：AGPL-3.0-or-later）。
