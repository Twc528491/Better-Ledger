# DATA_MODEL.md

## 1. 核心原则

- Local-first，本地数据为主。
- 金额使用最小货币单位整数保存，不使用 Float / Double。
- 核心实体使用 UUID。
- 历史数据原则上不物理删除。
- 支出、收入、转账严格区分。
- V1 数据结构预留多币种，但单个账本仅允许一种币种。
- 账户（资产）为全局实体，所有账本共享；分类、商家、标签、预算、定时扣款与交易按账本隔离。

---

## 2. 核心实体

### Ledger

```text
id
name
baseCurrency
createdAt
updatedAt
isArchived
```

---

### Account

```text
id
name
type
currency
initialBalance
initialBalanceTime
createdAt
updatedAt
isArchived
isInterestBearing（v0.7.1 / 数据库 v7，默认 false）
annualRateBps?（v0.7.1 / 数据库 v7，万分之一为单位的整数，1–10000）
```

账户不属于任何账本（v0.6 / 数据库 v5 起）：

- 某账本可使用 `currency = Ledger.baseCurrency` 的未归档账户；其他币种账户不在该账本中提供（V1 不做汇率）。
- 归档为全局：归档后所有账本都不再提供该账户。
- 名称不强制唯一；从旧版本升级（或恢复旧版备份）时，不同账本中的同名账户会改名为 `名称（账本名）` 以便区分。

`type`：

```text
CASH
BANK
ALIPAY
WECHAT
CREDIT_CARD
SAVINGS
INVESTMENT
LOAN
OTHER
```

余额语义：

- 正数表示资产。
- 负数表示负债。
- `CREDIT_CARD`、`LOAN` 通常以负余额表示欠款。
- 资产 / 负债分组按余额正负：`balance >= 0` 为资产，`balance < 0` 为负债；账户类型只表示账户性质，不决定分组。

生息账户（`isInterestBearing`）只影响两件事：校准时多出的差额默认记为利息；填了 `annualRateBps` 时显示未入账收益的估算。关闭生息账户时利率一并清空。

---

### BalanceCheckpoint（v0.7.1 / 数据库 v7）

```text
id
accountId   → Account，级联删除
balance     实际余额，最小货币单位，可为负
time
note?
createdAt
updatedAt
```

余额校准点，含义是“在 `time` 时刻，账户余额就是 `balance`”。索引 `(accountId, time)`。

- 不存差额：差额由账单实时算出，因此事后补记校准之前的账单不会再次改动余额。
- 不放进 `transaction` 表：账户是全局实体，而交易必须属于某个账本。
- `time` 不得早于账户的 `initialBalanceTime`，也不得晚于当前时间；已归档账户不能校准。
- 可以删除，不能修改；删除后余额恢复为按上一个校准点（或初始余额）计算。

---

### Transaction

```text
id
ledgerId
type
amount
currency
accountId
targetAccountId?
categoryId?
merchantId?
note?
transactionTime
createdAt
updatedAt
isDeleted
```

`type`：

```text
EXPENSE
INCOME
TRANSFER
```

规则：

- `EXPENSE`、`INCOME` 必须填写分类。
- `TRANSFER` 必须填写转出、转入账户。
- `TRANSFER` 不填写分类。
- 转账不计入收入或支出。
- `amount` 始终为正整数，方向由交易类型决定。
- 账户（转账为两边账户）的 `currency` 必须等于所属账本的 `baseCurrency`；账户可以被任意账本使用。
- 交易时间不得早于所属账户的 `initialBalanceTime`。
- `TRANSFER` 时间不得早于任一相关账户的 `initialBalanceTime`。
- `EXPENSE` 只能关联 `Category.type = EXPENSE` 的分类。
- `INCOME` 只能关联 `Category.type = INCOME` 的分类。

---

### Category

最多两级。

```text
id
ledgerId
name
type
parentId?
sortOrder
isArchived
iconKey?
```

`type`：

```text
EXPENSE
INCOME
```

`type` 创建后不可修改。

`iconKey`：用户在图标库中选择的图标标识（稳定字符串）；`null` 表示按分类名称自动匹配图标。
仅影响显示，不参与唯一性与统计；已发布的 key 不得更改或复用。

新账本预置少量默认分类（收入 / 支出各若干），全部可编辑、可归档；具体清单在实现前单独确定。

层级规则：

- 一级分类：`parentId = null`。
- 二级分类：`parentId` 必须指向同账本的一级分类。
- 父分类与子分类的 `type` 必须一致。
- 禁止三级分类和循环引用。

名称唯一规则：

- 同账本、同类型的一级分类名称唯一。
- 同一父分类下的二级分类名称唯一。
- 因 `parentId` 可为空，实现时不得仅依赖 SQLite 的复合 UNIQUE，
  Repository 必须在事务内进行唯一性校验。

---

### Merchant

```text
id
ledgerId
name
createdAt
isArchived
```

允许同名，UI 应避免误重复创建。

### MerchantAlias（v0.7 / 数据库 v6）

持久化规则表，按账本隔离，将支付通知中含平台前缀或门店后缀的规范化商户键映射到已有 `Merchant`（不另建平行分类记忆表，维持 `Merchant + merchant_category` 单一事实源）：

```text
id
ledgerId
patternKey        -- 规范化键，同账本唯一
rawSample
merchantId        -- 外键 -> merchant(id) CASCADE
hitCount
lastUsedAt
createdAt
updatedAt
```

### ChannelAccountMapping（v0.7 / 数据库 v6）

持久化规则表，全局跨账本共享，按 `(channelKey, currency)` 维护支付渠道 / 银行卡尾号到全局账户的默认映射：

```text
channelKey
currency          -- 联合主键 (channelKey, currency)
accountId         -- 外键 -> account(id) CASCADE
updatedAt
```

### PendingPayment（v0.7 / 数据库 v6）

支付感应识别后的临时待确认收件箱队列，**刻意不建数据库外键**（仅存逻辑 ID，不纳入长期 JSON 备份；恢复整库前先清空）：

```text
id
ledgerId
channelKey
rawMerchant?
predictedType     -- EXPENSE | INCOME | TRANSFER
amount            -- 正整数最小货币单位
currency
predictedAccountId?
predictedTargetAccountId?
predictedCategoryId?
predictedMerchantId?
confidenceLevel
flags             -- 逗号分隔：SUSPECTED_DUPLICATE / CROSS_SOURCE_MERGED / REFUND
dedupFingerprint
mergedSourceSummary?
status            -- PENDING | CONFIRMED | DISMISSED
occurredAt
createdAt
updatedAt
```

规则：
- 打开记账小窗或执行通知快捷确认前，由 `PendingPaymentRepository.validate()` 在事务内实时校验账本、账户、分类与商家有效性（失效/归档自动回退或置空）。
- 仅 `PENDING` 且无任何需人工确认条件（无疑似重复/跨源合并/退款标记、不早于账户 `initialBalanceTime`、无失效回退、必填字段齐全）时允许后台快捷确认。
- 已确认（`CONFIRMED`）或已忽略（`DISMISSED`）记录保留 7 天后自动清理，`PENDING` 永不被自动清理。

---

### Tag

```text
id
ledgerId
name
createdAt
isArchived
```

同账本内名称唯一。

### TransactionTag

```text
transactionId
tagId
```

---

### Budget

```text
id
ledgerId
month
categoryId?
amount
currency
createdAt
updatedAt
```

- `month` 为 `yyyy-MM` 格式（如 `2026-09`），表示预算所属月份。
- V1 每个月生成独立预算记录，不做月度模板；某月还没有任何预算时，可由用户一次复制最近一个设置过预算的月份（跳过已归档分类）。
- 分类预算只能关联 `EXPENSE` 分类。
- 同账本、同月份最多存在一个总预算。
- 同账本、同月份、同分类最多存在一个分类预算。
- 因总预算的 `categoryId = null`，实现时不得仅依赖 SQLite 的复合 UNIQUE，
  Repository 必须在事务内进行唯一性校验。

支持：

```text
categoryId = null   → 总预算（当月全部支出）
categoryId != null  → 分类预算（该分类树当月支出）
```

- 父分类预算包含所有子分类支出。
- 总预算与分类预算互相独立，不要求金额相加一致。
- 预算仅统计支出。

---

## 3. 实体关系

```text
Account（全局，所有账本共享）
└─ BalanceCheckpoint*

Ledger
├─ Category
├─ Merchant
├─ Tag
├─ Budget
├─ RecurringCharge ─→ Account
└─ Transaction
   ├─ Account（任意账本共享的账户，币种 = Ledger.baseCurrency）
   ├─ TargetAccount?
   ├─ Category?
   ├─ Merchant?
   └─ Tag*
```

---

## 4. 币种规则

金额使用最小货币单位：

```text
¥25.36 → 2536
```

币种使用 ISO 4217：

```text
CNY
USD
HKD
JPY
EUR
```

V1 强制（Account 为该账本中使用的账户）：

```text
Account.currency
=
Transaction.currency
=
Budget.currency
=
Ledger.baseCurrency
```

因此：

- 单个账本仅支持一种币种。
- V1 不支持跨币种转账。
- 可通过建立不同账本记录不同币种；其他币种的账户只在同币种账本中可用，资产页单独列出、不计入净资产。
- 后续增加汇率功能时再放开限制。

---

## 5. 账户余额

账户余额由校准点与原始交易计算，汇总**全部账本**中涉及该账户（作为账户或转入账户）的未删除交易：

```text
有校准点：最近校准点的 balance + 晚于该校准点 time 的收入 - 支出 ± 转账
无校准点：initialBalance       + 全部收入                 - 支出 ± 转账
```

- 只有 `transactionTime > checkpoint.time` 才算校准之后；时间相同算校准之前。
- “最近”按 `time` 判断，同一时刻有多个时取最后创建的一个。
- 转账两端各按自己账户的校准点判断：只校准过一端时，同一笔转账可以只影响另一端。
- 校准差额 = 校准余额 − 按该时刻之前的账单与更早校准点算出的余额，实时计算，不存库。
- 资产页、账户详情和合并账户使用同一个查询（`BalanceCheckpointDao`），不在界面层另行累加。

校准时把差额记为利息：在同一事务里写入一笔收入（时间为校准时刻之前 1 毫秒）和校准点，收入走 `TransactionRepository` 的全部校验。补记账单不创建校准点，因为账单本身已补上差额。

未入账收益估算 = 当前账面余额 × `annualRateBps` ÷ 10000 ÷ 365 × 距上次校准的天数，四舍五入到分。只用于显示，不进余额、净资产、统计和预算。

月末净资产（资产页曲线）用同一规则：该时刻及之前最近的校准点 + 之后到该时刻的账单增减，没有校准点时用初始余额；早于账户初始时间的月末即为初始余额。只计未归档的本位币账户。

账户之间的转账可以记在任一账本中，不计入任何账本的收入 / 支出统计。

V1 禁止 `initialBalanceTime` 之前的交易，因此所有交易均计入余额。

交易记录是主要数据源。

统计缓存不得成为唯一数据源。

---

## 6. 归档与删除

以下实体使用归档：

```text
Ledger
Account
Category
Merchant
Tag
```

归档后：

- 不再默认出现在新增交易选择列表。
- 历史交易仍显示原名称。
- 历史统计仍正常按原实体计算。
- 归档可恢复（取消归档），恢复后重新出现在新增交易选择列表。
- 已归档实体可由用户主动“彻底删除”（物理删除）：标签 / 商家清除引用；分类须先把引用迁移到同类型替代分类；账户连同所有账本中涉及它的账单、定时扣款与校准点一起删除；账本删除其全部数据，但保留全局账户及其校准点（只有晚于最近校准点的账单被删除才会改变这些账户的余额）。不可恢复，默认先自动备份。
- 账户归档为全局归档（所有账本均不再提供）。

合并账户（“合并到…”）：

- 只能合并到同币种、未归档的另一个账户；源账户可以是已归档账户。
- 源账户的全部交易（所有账本、含回收站，作为账户或转入账户）与定时扣款改用目标账户。
- 两个账户都没有校准过时：目标 `initialBalance += 源 initialBalance`。任一账户校准过时，由两者当前余额之和反推合并后的 `initialBalance`，并删除两边的校准点。两种情况下合并前后的当前余额之和都不变。
- `initialBalanceTime = min(两者)`；随后删除源账户。
- 源与目标之间的转账合并后会成为自己转给自己（净额为零），直接删除。
- 单个数据库事务内完成，不可撤销，默认先自动备份。

交易删除：

```text
isDeleted = true
```

- 删除的账单进入回收站，可恢复；恢复后重新参与余额和统计。
- 软删除交易不参与正常余额和统计。
- 不自动永久删除；用户可在回收站中手动彻底删除选中账单或清空回收站（同时删除其标签关联与定时扣款执行记录）。

---

## 7. 必须保证的约束

```text
Transaction.amount > 0

EXPENSE / INCOME → categoryId 必填

TRANSFER → targetAccountId 必填
TRANSFER → accountId != targetAccountId
TRANSFER → categoryId = null

Category 最多两级
Category.type 创建后不可修改

分类、商家、标签与交易属于同一 Ledger
账户全局共享：交易 / 定时扣款使用的账户 currency = Ledger.baseCurrency

交易时间不得早于所属账户 initialBalanceTime
TRANSFER 时间不得早于任一账户 initialBalanceTime
修改账户 initialBalanceTime 不得使其晚于该账户已有交易时间或校准时间
initialBalanceTime <= BalanceCheckpoint.time <= 当前时间
annualRateBps != null → isInterestBearing = true

V1 所有金额币种必须等于 Ledger.baseCurrency

EXPENSE → Category.type = EXPENSE
INCOME → Category.type = INCOME

Budget.categoryId != null → Category.type = EXPENSE

Category 二级分类的 parentId 必须指向一级分类
Category 父子 type 必须一致
Category 禁止三级和循环引用
```

---

## 8. V1 暂不处理

```text
跨币种账户与转账
自动汇率
投资收益详细计算
股票 / 基金持仓
贷款还款计划
信用卡账单周期
多设备同步
共享账本
自动导入支付账单
转账手续费建模（手续费另记一笔支出）
回收站自动清理
```