# 参与贡献

欢迎提交缺陷报告、功能建议与代码改进。参与前请先阅读 `LICENSE` 与 `NOTICE`。

## 开发环境

- JDK 26、Maven 3.9+、MySQL 8、Node.js 22。
- 复制 `.env.example` 为 `.env` 并填入本地密钥；不要提交 `.env`、数据库导出、附件样本或真实业务数据。

## 提交前检查

1. 后端编译与单测通过：`cd archive-server && mvn -B -ntp clean verify`。
2. 前端安装与构建通过：`cd archive-web && npm ci --no-audit --no-fund && npm run build`。
3. 涉及数据库结构变更时，在 `sql/` 下新增按版本号升序命名的幂等脚本；MySQL 与信创库分别提供对应脚本。
4. 变更菜单或权限点时，同步更新 `sql/V1.2.0_rbac.sql` 之后的增量种子脚本与相关文档。
5. 检查对外文本用词，直接陈述做法与功能。

## 提交规范

提交信息直接陈述改动内容与原因，不复述删除的内容。按类型前缀书写：

- `feat:` 新功能
- `fix:` 缺陷修复
- `refactor:` 不改变外部行为的代码调整
- `docs:` 文档
- `chore:` 构建、依赖与脚本

## 提问与反馈

通过仓库 issue 提交问题，附上模块名、接口路径、复现步骤与环境形态。安全相关问题按 `SECURITY.md` 处理，不在公开 issue 中披露细节。
