# ai-output

本目录集中存放 **AI（WorkBuddy）在本项目中生成的产物**，与源码改动分离，便于管理。
源位置：`D:/projects/InventorySystem-fresh/ai-output/`

## 目录结构

| 目录/文件 | 内容 | 来源 |
|-----------|------|------|
| `钉钉OA审批流对接方案.md` | 钉钉 OA 审批流对接方案文档（入库/出库/报修接入审批） | 2026-10-10 |
| `docs/` | 其他文档类交付物 | |
| `docs/库存统计代码分析报告.md` | 库存统计模块代码分析报告 | 2026-10-09 |
| `wx-ui-preview/` | 微信端界面重设计静态预览站（index/list/form/repair 四页 + assets） | 2026-10-14 |
| `scripts/` | 生成的诊断/辅助脚本 | |
| `scripts/ding_js.js`、`diag_preStock.js`、`diag2.js` | 钉钉/预入库诊断脚本 | |
| `web/` | 生成的临时网页 | |
| `web/idx.html`、`dingpage.html` | 临时调试页 | |
| `scratch/` | 调试/构建暂存与日志（**可安全删除的临时产物**） | |
| `scratch/build-fresh`、`build_fix`、`deploy-fixed`、`deploy-pristine-stage`、`patch_build`、`war_stage`、`wxcompile`、`verify`、`stockout` | 构建/部署暂存目录 | |
| `scratch/InventorySystem-push`、`invpush`、`InventorySystem-fresh.broken` | 临时 git 克隆 / 损坏仓库副本 | |
| `scratch/db_backup_before_restore_20261012` | MongoDB 备份（⚠️ 在 git 仓库内，建议 gitignore 或移出仓库） | |
| `scratch/*.log`、`*.txt`、`tmp_pojo`、`tmp_svc`、`patch-inventory-20261012.jar` 等 | 安装/探测/编译日志、临时桩代码、补丁包 | |

## 约定

- 后续由 AI 生成的预览站、方案文档、报告、脚本等，统一放入本目录对应子文件夹，不再散落于项目根目录或 WorkBuddy 工作区。
- 本目录为「生成物」，**不建议纳入 git 版本控制**；如需忽略，在 `.gitignore` 增加 `ai-output/`。
- `scratch/` 内均为可删除的临时调试产物；`db_backup_before_restore_20261012` 属数据备份，体积较大且含库数据，请勿提交进 git。
