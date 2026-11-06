# 钉钉 OA 审批流对接方案（库存系统）

> 版本：v1.0 ｜ 日期：2026-10-10 ｜ 状态：方案评审稿

## 1. 目标与范围

将库存系统的**入库 / 出库 / 报修**三类业务接入钉钉 OA 审批流：

- 业务人员在库存系统发起申请 → 系统在钉钉发起审批 → 审批人在钉钉内审批 →
  审批通过后系统**自动执行**真实的库存写入（不重写业务，只在前面加一道审批闸）。
- 范围：对接钉钉 OA 审批（非宜搭、非 H5 表单、非纯推送）。
- 环境：目标部署在**公网服务器**，钉钉通过回调 URL 实时通知审批结果（验签）。

## 2. 现状盘点（已读代码确认）

| 项 | 现状 | 结论 |
|---|---|---|
| 钉钉模块 | `DingDing/DingLogin` 仅实现「取 token + 免登换用户身份」 | 地基具备，需扩展 |
| SDK | `com.dingtalk.api`（top-api-sdk，已 install 到本地仓库） | 审批 API 同属该 SDK，可直接用 |
| 凭证 | `appKey / appSecret / corpId` 已配置于 `AppConfig` | 现成 |
| `AccessTokenUtil` | 每次调用都现取 token，**无缓存** | 扩展前必须修（否则限流） |
| `ddlogin` | 用钉钉手机号直接绕过口令登录 | **高危**，对接前必须修 |
| 库存业务 | `StockServiceImpl` / `StockStatisticsServiceImpl` 已有入库、出库、统计逻辑 | 审批通过后可复用，不重写 |

## 3. 总体架构与数据流

```
[库存系统前端] --提交申请--> [ApprovalOrder 建单, status=待审批]
                                      |
                                      v
                            [ApprovalService.create] --processinstance/create--> [钉钉 OA 审批]
                                      |                                              |
                                      v                                              v
                            [钉钉回调 /dingtalk/approval/callback] <----- bpms_instance_change 事件
                                      |
                               (DingTalkEncryptor 验签 + 解密)
                                      |
                                      v
                            [更新 ApprovalOrder.status]
                                      |
                          ┌───────────┴───────────┐
                     status=通过              status=拒绝
                          |                        |
                          v                        v
            [复用现有 StockServiceImpl     [仅记录，不写库存]
             入库/出库/报修逻辑]
```

幂等保障：以钉钉 `processInstanceId` 作为 `ApprovalOrder` 唯一键，重复回调直接幂等返回，防重放篡改。

## 4. 审批模板设计（与库存字段映射）

> 模板在「钉钉管理后台 → OA 审批」中创建，保存后各得一个 `process_code`。

### 4.1 入库审批单（→ `PreStock` / `Stock`）
| 表单字段 | 类型 | 必填 | 映射库存字段 |
|---|---|---|---|
| 设备名称 | 单行文本 | 是 | `Stock.name` |
| 设备型号 | 单行文本 | 否 | `Stock.model` |
| 系统分类 | 下拉 | 否 | `Stock.systemClassification` |
| 货架号/层 | 单行文本 | 否 | `Stock.goodsStorage` |
| 供应商 | 单行文本 | 否 | `Stock.supplier` |
| 品牌 | 单行文本 | 否 | `Stock.brand` |
| 单价(元) | 数字 | 否 | `Stock.price` |
| 计量单位 | 单行文本 | 否 | `Stock.unit` |
| 预计入库数量 | 数字 | 是 | `PreStock.estimatedInventoryQuantity` |
| 实际入库数量 | 数字 | 是 | `PreStock.actualReceiptQuantity` |
| 项目名称 | 单行文本 | 否 | `Stock.entryName` |
| 项目编号 | 单行文本 | 否 | `Stock.itemNo` |
| 预计入库时间 | 日期 | 否 | `PreStock.estimatedWarehousingTime` |
| 负责人 | 人员 | 否 | `PreStock.handler` |
| 备注 | 多行文本 | 否 | — |

### 4.2 出库审批单（→ 减 `Stock.inventory`）
| 表单字段 | 类型 | 必填 | 映射 |
|---|---|---|---|
| 设备名称 | 单行文本 | 是 | `Stock.name` |
| 型号 | 单行文本 | 否 | `Stock.model` |
| 货架号/层 | 单行文本 | 否 | `Stock.goodsStorage` |
| 出库数量 | 数字 | 是 | 减 `Stock.inventory` |
| 使用范围 | 单行文本 | 否 | `Stock.scope` |
| 领用人 | 人员 | 否 | — |
| 项目名称 | 单行文本 | 否 | `Stock.entryName` |
| 出库事由 | 多行文本 | 否 | — |

### 4.3 报修审批单
| 表单字段 | 类型 | 必填 | 映射 |
|---|---|---|---|
| 设备名称 | 单行文本 | 是 | `Stock.name` |
| 型号 | 单行文本 | 否 | `Stock.model` |
| 报修人 | 人员 | 是 | — |
| 故障描述 | 多行文本 | 是 | — |
| 位置/货架 | 单行文本 | 否 | `Stock.goodsStorage` |
| 紧急程度 | 下拉(一般/紧急) | 否 | — |
| 项目名称 | 单行文本 | 否 | `Stock.entryName` |

> 说明：下拉类字段（系统分类、计量单位、紧急程度）在钉钉侧为静态选项；
> 若需与库存系统动态同步，后续可改为「文本录入 + 后端枚举校验」，本期先用静态选项/文本。

## 5. 钉钉后台配置步骤

1. **开发者后台 → 应用管理**：复用现有企业内部应用（已有 `appKey/appSecret`）。
2. **权限管理**：添加审批相关权限，至少包含
   `Workflow.Instance.Write`（发起审批）、`Workflow.Instance.Read`（查询审批）。
3. **OA 审批 → 模板管理**：按第 4 节创建 3 个模板，记录各自 `process_code`。
4. **事件订阅**：
   - 回调 URL：`https://<你的公网域名>/dingtalk/approval/callback`
   - 钉钉生成 `token` 与 `aes_key`，保存备用（写入应用配置）。
   - 订阅事件：`bpms_instance_change`（审批实例状态变更）。
5. **连通性**：确保公网地址 HTTPS 可达、能响应钉钉的 URL 校验（返回 `success` + 签名）。

## 6. 系统侧实施计划

### 前置加固（必须最先做）
- **T1 `AccessTokenUtil` 加缓存**
  - 文件：`DingDing/DingLogin/.../util/AccessTokenUtil.java`
  - 要点：token 有效期 7200s，用 Redis 缓存（key 含 appKey），过期/不存在才重新 `gettoken`；加简单锁防并发回源。
- **T2 修复 `ddlogin` 绕过口令漏洞（P0）**
  - 文件：`Commons/InventoryWebApp/.../controller/LoginController.java` 的 `ddlogin`
  - 要点：钉钉登录只用于「身份认证」，登录后仍需走正常口令/或仅绑定已存在且校验过的账号，不得以库内密码直接构造 token。

### 业务对接
- **T3 `ApprovalService`（审批客户端）**
  - 位置：主应用 `InventoryWebApp`（需访问 `StockServiceImpl`，故不放独立 DingLogin 模块）
  - 方法：
    - `createInstance(processCode, originatorUserId, formValues)` → 调用 `topapi/processinstance/create`
    - `getInstance(processInstanceId)` → 调用 `topapi/processinstance/get`
    - `decryptCallback(body, signature, timestamp, nonce)` → `DingTalkEncryptor` 验签+解密
  - 示例（SDK 风格，类名以实际 SDK 为准）：
    ```java
    DingTalkClient client = new DefaultDingTalkClient(
        "https://oapi.dingtalk.com/topapi/processinstance/create");
    OapiProcessinstanceCreateRequest req = new OapiProcessinstanceCreateRequest();
    req.setProcessCode(processCode);
    req.setOriginatorUserId(originatorUserId);
    req.setFormParamList(formComponentValueVos); // 字段键值对
    OapiProcessinstanceCreateResponse rsp = client.execute(req, accessToken);
    return rsp.getProcessInstanceId();
    ```
- **T4 `ApprovalOrder` 审批单据实体 + Service**
  - 新增 Mongo 实体：`type`(IN/OUT/REPAIR)、`processInstanceId`(唯一)、`bizData`(JSON)、`status`(PENDING/APPROVED/REJECTED)、`createTime`
  - 状态机：`PENDING → APPROVED | REJECTED`；以 `processInstanceId` 唯一索引保证幂等。
- **T5 提交入口改造**
  - 入库/出库/报修的提交接口：先建 `ApprovalOrder(PENDING)` → 调 `ApprovalService.createInstance` → 返回「已提交审批」。
- **T6 回调 Controller（核心安全点）**
  - `POST /dingtalk/approval/callback`
  - 步骤：验签 → 解密 → 解析 `processInstanceId` + 审批结果 → 幂等更新 `ApprovalOrder` →
    若 APPROVED：按 `type` 调用**现有** `StockServiceImpl` 的入库/出库/报修方法（业务不重写）。
- **T7 前端**
  - 入库/出库/报修页加「提交钉钉审批」按钮；列表展示审批状态（待审批/通过/拒绝）。
- **T8 部署联调**
  - 部署到公网 → 配置钉钉回调 URL/事件 → 端到端跑通 3 类审批。

## 7. 安全设计

| 风险 | 措施 |
|---|---|
| 回调被伪造「审批通过」直接改库存 | 回调**必须** `DingTalkEncryptor` 验签 + 解密；校验 `aes_key/token` |
| 重复回调导致重复入库 | `ApprovalOrder.processInstanceId` 唯一索引 + 状态机幂等 |
| `ddlogin` 绕过口令 | T2 修复 |
| token 频繁获取被限流 | T1 Redis 缓存 |
| 表单字段注入库存字段 | `bizData` 入库前做字段白名单校验，仅取映射字段 |

## 8. 前置依赖与风险

- **公网 HTTPS**：钉钉回调要求公网可达，本地 8080 不可直接收回调（已确认有公网服务器）。
- **钉钉权限**：应用需开通审批 API 权限（企业管理员操作）。
- **模板 `process_code`**：需先在后台建好模板才能联调。
- **下拉字段同步**：本期用静态选项，动态同步为后续增强。

## 9. 验收标准

1. 在库存系统提交入库申请 → 钉钉收到审批 → 审批通过后库存数量正确增加。
2. 出库/报修同理，且拒绝时不写库存。
3. 重复回调、伪造回调（无正确签名）均被拒绝，不产生库存变更。
4. `AccessTokenUtil` 缓存生效，2 小时内不重复 `gettoken`。
5. `ddlogin` 无法再绕过口令登录。

## 10. 建议执行顺序

```
T1(缓存) → T2(ddlogin安全) → T3(ApprovalService) → T4(审批单据)
→ T5(提交入口) → T6(回调) → T7(前端) → T8(部署联调)
```
