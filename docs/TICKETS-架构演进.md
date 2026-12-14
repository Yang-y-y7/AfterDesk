# TICKETS: AfterDesk 架构演进（17 张 tracer-bullet tickets）

> 来源：`docs/架构演进实施规格.md` v1.8（18 条 user stories）+ `docs/架构演进方案PRD.md` v1.10（D1–D25 / R1–R17 决策记录）拆分而成 ｜
> 拆分原则：每张票贯穿 domain→application→adapter→手测形成窄而完整的可验证路径，单票体量可放进一个 fresh context window；每票 = 一次独立 commit（可单 commit revert）+ `mvn verify`（含 ArchUnit）+ 对应手测项通过 ｜
> 状态：**01/02/04 完成；03/05/06/07/10/12/13a 代码完成（真容器/手测项仍挂起）；08/09/11a/11b/13b/14/15 待开工或 ready-for-agent**（2026-12-12 定稿；以逐票 `Status` 为唯一事实源，本行只是摘要；开工前置见票 01/02/03 与 PRD §11 两段式清单）｜ 本地文档，按用户要求不发布 issue tracker ｜
> 评审历程：方案四轮代码级审查收口；Spec 评审 1 轮全部采纳；**拆分评审 2 轮**：v1.0（4 依赖修正 + 2 拆分 + 4 小修全部采纳，15→17 票）→ v1.1（复核通过 + **R1–R5 全部采纳**：03 验收改行级白名单、13a 依赖重排使 R6 真正提前、13b 拆 shadow 钩子防双次分类、补 .gitignore/package-lock、视图换边表）｜
> **真相源规则**：逐票 `Blocked by` 是依赖关系的唯一事实源，下方边表仅为可读视图

## 依赖总览（边表，以逐票 Blocked by 为准）

```text
01 → 02
01 → 03
02 → 05          （05 ← {04, 02}）
03 → 04
04 → 05, 08, 11a
05 → 06
06 → 07, 10
07 → 12          （07+10 → 12）
08 → 09
11a → 11b        （11b ← {11a, 02}）
12 → 13b         （13b ← {13a, 12}）
13a → 13b        （13a ← {07}：旁路日志部分；离线评测部分无依赖，04 后任意时点）
13b → 14
15：无 blocker（建议 13b 之前完成）
```

- **frontier**：01、13a（离线评测部分）、15 可立即开始
- 关键路径：01 → 03 → 04 → (05 → 06 → 07 → 12) ∥ (08 → 09) ∥ (11a → 11b)；12 后 13b（13a 旁路数据已在 07 后开始积累）→ 14
- **03 是 wide refactor 例外**：146 文件机械改动，按 D11 一次性完成、单 commit 可回滚；内部按 T0.1→T0.4 顺序推进，仍一次提交

**Story → Ticket 映射**（Spec 18 条全覆盖）：

| US | 主题 | 票 |
|---|---|---|
| 1–3 | 会话状态机存量行为（幂等关闭 / 排队中关闭 / 已结束转人工） | 05 |
| 8 | 并发接管单赢家 | 05 |
| 13 | 状态机纯函数 24 组合可测 | 05 |
| 15 | conversation→agent 单向依赖 | 06 |
| 9 | 帧格式不变、前端零改造 | 06 + 13b |
| 7 | 支付/退款不重复扣加 | 08 + 09 |
| 6 | 过期审批提示「请重新发起」 | 09 |
| 11 | 工具调用审计（traceId/messageId） | 10 |
| 17 | 基名统一（跟踪文件内清零） | 03 |
| 14 | ArchUnit 卡点真实生效 | 04 |
| 16 | 每票单 commit 可 revert | 全部（纪律） |
| 10 | 交接/滚动摘要互不覆盖 | 12 |
| 4 | 分类器故障逃生阀仍能转人工 | 13b |
| 5 | 投诉优先级 100 不再静默降级 | 13a + 13b |
| 12 | 低置信池闭环 | 14 |
| 18 | Langfuse trace 与成本 | 15 |

---

## 01: JDK 21 构建环境修复

**What to build:** 终端构建恢复可用——当前 JAVA_HOME 指向 JDK 17 而 pom 要求 release 21，`mvn compile` 实测失败于「不支持发行版本 21」。这是后续所有「mvn verify 卡点」的刹车，先让它能踩下去。

**Blocked by:** None（can start immediately）

**Status:** 完成（2026-12-12）——方案为「maven toolchains 锁定」（不用改用户全局 JAVA_HOME）：`.mvn/toolchains.xml` 指向 D:\jdk21 + `.mvn/maven.config` 的 toolchains 选项 + `.mvn/jvm.config` 的 UTF-8（修掉 Windows GBK 平台 forked javac argfile 解码崩溃）；终端 compile 18.8s 全绿

- [x] 终端 `mvn -B -DskipTests compile` 通过（toolchains 锁定 JDK 21，与 JAVA_HOME 解耦）
- [x] Maven 实际使用的编译 JDK 为 21（`Found matching toolchain: JDK[D:\jdk21]`，forked javac 21）
- [x] 构建环境要求写入 README（toolchains/jvm.config 机制与换机改法）

## 02: 测试基建（Testcontainers MySQL + RabbitMQ）

**What to build:** 集成用例能跑在容器化测试环境上且绝不触碰开发库。当前无任何测试基建且 surefire 强制的 test profile 不存在——集成用例会回落到本地开发库（数据丢失风险）；直接挂 init.sql 还会因库级语句连错库且不报错。含 RabbitMQ 容器：11b 的 DLQ 用例验证的是 broker 路由行为（重试耗尽 → DLX → DLQ → 消费），mock 无法验证，需要真实 broker。

**Blocked by:** 01（构建可用）

**Status:** 完成（2026-12-12，无 Docker 路径验证）——verify 全绿：surefire 5 规则 + failsafe IT **Skipped 3**（跳过而非失败）；真容器跑通待 Docker 环境补验

- [x] pom 引入 Testcontainers MySQL、RabbitMQ 与 junit-jupiter（版本由 Spring Boot BOM 管理）
- [x] 新建 test profile 配置：显式覆盖数据源与 RabbitMQ 连接指向容器，不依赖回落
- [x] 派生无库级语句的测试 schema（去掉 CREATE DATABASE / USE），与 init.sql 同步维护的约定成文
- [x] 慢用例隔离：surefire 排除 *IT / failsafe 承接；无 Docker 机器上 `mvn verify` 给「跳过」而非「失败」——实现细节：@BeforeAll assumption 会把类级 abort 统计成 error（failsafe 怪癖），必须用 **ExecutionCondition 扩展**走 disabled 通道；且 JUnit 5.9 的方法名是 `evaluateExecutionCondition` 非 `evaluate`
- [x] 验收：本机 `mvn verify` 跑通（surefire 5 绿 + failsafe skip 3，全程未触碰开发库）；真容器全链路冒烟（mysqlContainerServesFullSchema/admin 种子/RabbitMQ 连接三项）待 Docker 环境执行
- [x] **执行环境已知坑（记录）**：WorkBuddy 会话注入的 `CODEBUDDY_MCP_CONFIG`（18.7KB）使环境块超 Windows CreateProcess 32KB 上限 → failsafe fork JVM 直接崩溃（result=255）——跑 verify 前先 `unset CODEBUDDY_MCP_CONFIG`

## 03: 项目更名 T0（wide refactor 单票）

**What to build:** 全仓基名统一为 AfterDesk：此后所有新代码只落 `com.afterdesk`，跟踪文件内基名清零，避免六边形骨架落在新旧混合基名上。机械改动一次性完成、单 commit 可回滚；内部按 T0.1→T0.4 顺序推进，仍一次提交（expand–contract 不适用于单 commit——它只用来描述验收时新旧标识不得同时生效）；完成后启动冒烟（含商品图加载，防白名单误伤演示数据）。

**Blocked by:** 01（verify 需可用）

**Status:** 代码完成（2026-12-12，commit 207239f + 765ed5c）——基名清零 + verify 绿；**启动冒烟挂起**（MySQL/Redis/RabbitMQ/ES/Milvus 当前未运行，待中间件环境后补：登录 / 聊天 / 知识库检索 / 商品图加载四项）

- [x] Java 基名、主类、Maven 坐标、两个子目录（git mv 保历史）、日志 logger 全部更名
- [x] 配置与运行时标识更名：应用名 / OTel / 配置前缀 / JWT issuer / 指标名与直方图 key（同一次提交）/ Redis key / RabbitMQ 资源名 / 默认库名 / Milvus collection 与 ES index / prompts 自称 / sql 库名（init.sql + demo-data.sql 的 USE 与头注释）/ example yml / OSS 配置键与 prefix
- [x] 旧 git remote 改名 legacy，只留 afterdesk 远端
- [x] 前端包名、品牌文案、页面标题、README 更名；截图目录标注过时；**package-lock.json 的 name 两处**手工同步；**.gitignore 两条旧目录规则**同步更新；.gitignore 补排除 .workbuddy/（无泄密/数据风险，兜底规则在，但影响清零验收）（v1.2 / R4）
- [x] 验收命令用**行级白名单**（v1.2 / R1）：`git grep -i carepilot -- . ':!docs' ':!*.png'` 滤 OSS 域名后 = **0**；OSS 存量 URL 10 行（demo-data.sql，Bucket 实体名不改）由管道放行；`USE carepilot` 与品牌注释已改掉（demo-data.sql 是第二处库级引用）；`git grep` 对未跟踪的 .workbuddy/ 目录天然免疫
- [x] `mvn verify` 绿（14.5s，口径注：此时 = 编译+打包）
- [ ] 启动冒烟四项（**挂起待中间件**：登录 / 聊天 / 知识库检索 / 商品图加载）

## 04: 包骨架 + ArchUnit 架构卡点（T1.1–T1.3）

**What to build:** 六域四层骨架就位、架构卡点真实生效——五条规则（R1 / R2 / R0 / R4 + 分层方向）跑进 `mvn verify`，并用一次故意违规演练证明红灯真实存在（T1 阶段 domain 为空规则恒真，只有演练能证明卡点存在）。ArchUnit 是纯规则检查：不起 Spring 上下文、不连数据库，因此不依赖测试基建票。

**Blocked by:** 03（骨架落新基名；pom 坐标已定，依赖一次加对）

**Status:** 完成（2026-12-12，commit 8ff197b）——五规则全绿（Tests run: 5, Failures: 0）+ 负向演练红过一次（R1 违规 1 次 BUILD FAILURE → 还原绿），卡点真实性已证明

- [x] 六域四层骨架 + platform 就位（25 个 package-info 占位），编译过，旧包暂不动
- [x] archunit-junit5 1.3.0 进 pom；五条规则：R1 domain 无框架 / R2 api 不依赖 adapter+mapper / R0 slices 模块无环（骨架期 allowEmptyShould 渐进绿）/ R4 platform 不依赖 modules / 分层方向（api 唯一入口、domain 只依赖自身、adapter 可被 api/application 装配——修正了「domain 被访问限制」会挡住 adapter 实现 port 的六边形必需方向）
- [x] 负向演练：domain 临时 import @Service → R1 违规 1 次 BUILD FAILURE → 删除还原绿
- [x] 规则按包前缀渐进生效（旧平铺包不含 domain/api/modules 前缀，零误伤）
- [x] `mvn verify` 一键执行（Tests run: 5）；本地验证流程写入 README（含负向演练方法）

## 05: 会话状态机 + 穷举测试 + 并发守卫（T2.1/T2.2）

**What to build:** 会话状态变更全部走枚举转移表：排队中关会话、已结束会话转人工、双击关闭、重复重开这些存量行为按表放行或幂等返回（不再产生 500/409）；并发接管/结束/转人工只剩一个赢家。全项目第一套**业务行为**测试在此诞生（04 已有 ArchUnit 规则用例，02 已有基建样本）。

**Blocked by:** 04（骨架与卡点）、02（并发双接管集成用例需要容器化测试库）

**Status:** 代码完成（2026-12-12）——穷举测试绿（24 组合对账 10+5+9）+ chat 域状态/角色字面量收编清零 + 三处条件更新守卫；**并发集成用例就绪但 skipped**（Docker 未运行，待环境真跑）；**手测挂起**（同 03，待中间件）

- [x] ConversationState / ConversationEvent / ConversationTransition 进 conversation domain；`transition(current, event)` 三值语义（MOVED/UNCHANGED 返回，非法组合抛 IllegalConversationTransitionException）
- [x] 转移表落地（decision-rich，四轮审查定版）：事件 6 / 合法边 10（含 WAITING→WAITING 自环）/ 幂等组 5 / 真非法 9——与 PRD D15/D17/D24 同源
- [x] 24 组合穷举单测全绿（10 MOVED + 5 UNCHANGED + 9 REJECTED；期望表为测试内独立事实源，与实现解耦防同义反复）
- [x] 会话状态字面量 chat 域 grep = 0（29 处收编：ChatService 3 / TransferService 17 / ChatSessionService 6 / WorkbenchController 2 / SessionContextService 1）；消息角色字面量同批收编（新增 **MessageRole** 枚举 USER/AI/AGENT/SYSTEM，含 ChatService 的 USER）；**身份角色 3 处归 identity 迁移批次，不在本票验收**（D21，实测残留 1+1+1）
- [x] 接管 / 用户结束 / 重复转人工改条件更新（以影响行数判定，范式同取消排队）；requestHuman 按三态 in（AI/WAITING/CLOSED = D17 边）+ AGENT 幂等返回 0；并发双接管集成用例（ConversationStateGuardIT：双坐席 CAS 单赢家 + 终态归胜者 + 接待计数=1）**就绪但 skipped 待 Docker**
- [ ] 手测：普通对话 / 排队 / 接管 / 重开 / 异常友好提示行为不变（**挂起待中间件**）

## 06: FrameRouter + FrameSinkPort（T2.3）

**What to build:** 出站帧统一走具名 record 与 port：业务代码不再手拼 Map 帧；agent 域拿到出站能力而 conversation↔agent 保持单向依赖；前端帧行为不变。

**Blocked by:** 05

**Status:** 代码完成（2026-12-12）——序列化线格式回归网 24 用例绿（期望表为测试内独立事实源 = 旧手拼 Map 结构）+ 32 发送点全部收编 + agent 域只依赖 port；**手测挂起**（同 03/05，待中间件，可用 echo 引擎过 18 帧勾选表）

- [x] ChatFrame 具名 record（对照 18 个帧常量，sealed 接口 + 每帧一 record + 工厂方法钉死 type 串；`@JsonInclude(NON_NULL)` 保持旧 Map「null 键缺省」的线格式）+ FrameRouter（toSession/toUser/broadcast——单例 toSession 无「当前连接」概念，快速失败防误用）；`WsSessionRegistry` git mv 退为 adapter/ws 传输实现；每连接轮次视图 **WsTurnSink** 替代旧 sink lambda
- [x] FrameSinkPort 定义在 conversation/domain/port（零框架），agent 域仅依赖该 port（5 文件：AgentContext / AgentReplyEngine / ToolTracer / TicketTools / ApprovalController）；**com.afterdesk.agent 全量迁入 modules.agent.{api,application}**（13 文件，R0 slices 自本票起有真实切片与真实边 agent→conversation，单向验证：conversation 域 grep agent = 0）
- [x] 全部帧构造点收编（实测 32 发送点 / 10 文件与票面一致，含出站接口签名 FrameSink→FrameSinkPort 与 WS 入口 lambda）；FrameSink / WsFrames / WsFrameType 删除（ChatFrame javadoc 保留 18 帧对照表）；验收 grep：`WsFrames.` = 0、`frame.put(` = 0、旧包残留 = 0
- [x] 验收：业务代码无 Map 帧字面量；slices 无环规则对 conversation/agent 生效（ArchUnit 5 规则绿；**分层规则自本票起有真类可查，当场逮住 2 处真实违规并修复**：① adapter→application——ChatApprovalMapper 泛型参数引用 application 实体，mapper 与实体同层停放 application/approval/mapper（mapper 下沉 adapter 归 09 审批域票据处置）；② application→api——ApprovalService 直引 ResultCode（common.api 被 ..api.. 匹配），改 BizException 单参构造（默认仍 BAD_REQUEST，行为不变））
- [ ] 手测：全部帧类型收发行为不变（**挂起待中间件**）

## 07: TurnOrchestrator 收口（T2.4/T2.5）

**What to build:** 一轮对话的编排（幂等落库/状态机调用/分流/异常兜底）收进 conversation 的 application 层，旧编排类删除；工作台直连数据访问收回服务层。完成后 conversation 域 api 层不依赖 adapter。

**Blocked by:** 05, 06

**Status:** 代码完成（2026-12-12）——编排逐行保真迁入 + ChatService 删除（grep=0）+ R2 对 conversation api 负向演练红过一次；**手测挂起**（同 03/05/06，待中间件）

- [x] 消息处理入口的全部编排迁入 TurnOrchestrator（`modules/conversation/application`，handleSend 逐行保真含 MDC/幂等/分流/兜底），WS Handler 直接调用，ChatService 删除
- [x] **ToolRuntime 每轮构建随编排迁入：N/A**（10 未先行无搬迁项；#10 接线时直接落 TurnOrchestrator，票面 D3 的防双改目的已达成）
- [x] 工作台对售后日志表的直连查询移入 TicketService.logs()（经服务层 seam；aftersale 域 port 随 T4.1 落位）；WorkbenchController mapper/实体直连 grep=0
- [x] api 不依赖 adapter 规则对 conversation 域生效：conversation/api 落位 Handler + ChatController + WorkbenchController（PRD 5.1 目标布局）——Handler 经 **WsConnectionGate**（application seam：连接注册/注销 + 轮次 sink 工厂）与 TurnOrchestrator 接线，api 零 adapter import；R2 负向演练：api 注入 WsSessionRegistry → `api_not_adapter` 违规 ×2 BUILD FAILURE → 还原绿
- [ ] 手测链路：普通对话 / 排队 / 接管 / 重开 / 异常友好提示行为不变（**挂起待中间件**）

## 08: 交易域 OrderState + 资金 CAS（T3.1–T3.3）

**What to build:** 订单状态语义进 domain（枚举+守卫），交易域状态字面量与魔法数字四类 grep 清零；资金写入点 CAS 化——并发双取消/双支付只剩一次成功，库存与钱包各只变动一次。守卫边界纪律：domain 只判合法性，跨行抢占的条件更新留在 adapter，禁止降级成读后写。

**Blocked by:** 04（可与 05 并行）、02（并发集成用例需要容器化测试库）

**Status:** 代码完成（2026-12-14）——`mvn verify` 71 单测绿（全量）+ 订单四类 grep/`setSql CASE`/`STATUS_NAMES` 数组全清零 + pay CAS 落地；**TradeConcurrencyIT（双取消/双支付）就绪但 skipped 待 Docker**；**手测挂起**（待中间件）

- [x] OrderState 进 trade domain：枚举 0–6 + label + 守卫（cancellable/refundOnCancel/receivable/shippable/eligibleForAfterSale）+ 状态集常量（CANCEL_CAS/AFTER_SALE_ELIGIBLE/PAYMENT_CAS）+ restoreTarget 时间反推（restoreAfterSale 的 SQL CASE 改为守卫表达 + eq(status=5) CAS，快照无变化窗口）
- [x] 重复中文状态数组合一（OrderQueryService.STATUS_NAMES 删除 → OrderState.label；ship 内联数组同步删除）
- [x] 验收 grep 四类全清零（setStatus(N) / getStatus()==N / eq|in|set(getStatus,N) / LogisticsTrace setStatus(N)→**LogisticsTraceStatus.SHIPPED** 常量）；**Product 的上架状态（p.getStatus()!=1，4 处）不属订单状态范畴，不在本票验收**
- [x] 取消订单的既有 CAS 保留为范式（CANCEL_CAS 目标集枚举化）；**支付确认订单改条件更新**（.eq(status,0) → 冲突抛异常回滚扣款；钱包扣款同 REQUIRED 事务，禁止改 REQUIRES_NEW）
- [x] 并发集成用例（TradeConcurrencyIT）：双取消→库存只回补一次（5+3=8）+ 钱包只加一次（30）；双支付→钱包只扣一次（100-10=90）+ SUCCESS 支付单仅 1 条——**skipped 待 Docker**
- [x] 后台管理对订单表的直连收回查询服务（AdminOrderController 的 OrderMainMapper 移除 → OrderQueryService.pageAll）

- [ ] OrderState 进 trade domain：枚举 0–6 + label + 守卫（取消/收货/售后/还原目标）
- [ ] 重复中文状态数组合一（查询侧改调 label，删除发货方法内联数组）；售后还原的时间反推逻辑由守卫表达、SQL 留 adapter
- [ ] 验收 grep 四类全清零：setStatus(N) / getStatus()==N / eq(getStatus,N) / set(getStatus,N)；物流轨迹状态常量化（否则四类 grep 必红）
- [ ] 取消订单的既有条件更新（防库存重复回补）保留为 CAS 范式；支付确认订单改条件更新（冲突抛异常回滚扣款；钱包扣款同事务，禁止改 REQUIRES_NEW）
- [ ] 并发集成用例：双取消仅一次成功且库存只回补一次；双支付仅扣款一次
- [ ] 后台管理对订单表的直连收回查询服务

## 09: 售后域 + 审批/退款 CAS + 过期提示（T4.1/T4.2）

**What to build:** 工单与审批单状态机进 domain；审批确认与退款改 CAS——并发确认/退款只成功一次；过期审批单落库且用户提示语义正确（「请重新发起」而非「已处理」——修好落库后必须前置过期判断，否则提示退化成无指向的话）。

**Blocked by:** 08（02 经传递满足：三条必红用例为并发集成）

**Status:** 代码完成（2026-12-14）——`mvn verify` 75 单测绿（含 TicketStatus 守卫单测 4）+ IT 9 skip；**三条必红用例就绪但 skipped 待 Docker**；**手测挂起**（待中间件）

- [x] 工单状态机进 domain：**TicketStatus 迁位 modules/aftersale/domain**（git mv，全仓 import 更新）+ 守卫单测 4 条（合法流转/非法流转含状态与动作名/未知动作/label 全覆盖）；**TicketService 迁位 modules/aftersale/application**（AGENTS.md 目标落位；四个引用方 import 同步）；审批单四态判定收敛进 requirePending
- [x] approve 改 CAS：claim 占用（PENDING → APPROVED，抢不到抛冲突）+ 工具执行同事务（失败整体回滚回到 PENDING）+ 结果补写；reject 同样 CAS 占用——双击/双端并发只建一张工单
- [x] 过期落库独立事务：TransactionTemplate REQUIRES_NEW（EXPIRED 独立提交，外层冲突回滚不影响）；**过期判断前置**（EXPIRED 分支单独文案，修好落库后第二次确认仍提示「已过期，请重新发起」而非退化成「审批单已处理」——Spec 评审必-1）
- [x] 三条必红用例就绪（ApprovalRefundConcurrencyIT）：① 并发 approve 仅一次成功（工单数=1）；② 过期后状态=EXPIRED **且两次提示语均为「已过期，请重新发起」**；③ 双线程并发退款 → 退款单 1 条 + 钱包只加一次——**skipped 待 Docker**
- [x] 退款单表补 ticket_no 唯一键（init.sql + test-schema 同步；存量环境先查重再 ALTER：`ALTER TABLE refund_record ADD UNIQUE KEY uk_ticket (ticket_no);`）；取消订单的合成 CANCEL-<orderNo> 路径受订单 CAS 保护不冲突（#08 已回归口径）
- [x] transit 改条件更新（起始状态 CAS + 影响行数判定，双坐席并发操作同一工单单赢家）
- [ ] 手测：工作台接管 → 工单通过/拒绝/退款（**挂起待中间件**）

- [ ] 工单状态机进 domain（现有转移雏形补枚举化）+ 守卫单测；审批单四态进 domain
- [ ] approve 改 CAS：条件更新以影响行数判定（双击/多端并发只成功一次）
- [ ] 过期落库独立事务（REQUIRES_NEW）或定时任务扫描——不再随主事务回滚
- [ ] 过期判断前置/按状态分支提示语：过期后操作提示「已过期，请重新发起」（提示语与状态双断言）
- [ ] 三条必红用例修复转绿：① 并发 approve 仅一次成功；② 过期后状态=EXPIRED 且提示语正确；③ 双线程并发退款同一工单——退款单 1 条、钱包只加一次
- [ ] 退款单表补 ticket_no 唯一键（存量环境先查重再 ALTER；取消订单的合成 ticket_no 路径一并回归，受订单 CAS 保护不冲突）
- [ ] 工单流转改条件更新（内存判断后直接按主键更新的现状移除）

## 10: ToolRuntime + 工具审计（T5.1–T5.3）

**What to build:** 工具上下文显式化：ThreadLocal 删除，工具方法经框架透传拿到本轮 runtime（用户/会话/答复消息/出站 port/引用收集），每次工具调用落审计并与具体答复关联。

**Blocked by:** 06（出站 port 先有归处；可与 07 并行，runtime 构建的搬迁归 07，见 07 验收）

**Status:** 代码完成（2026-12-12）——透传通道运行时证明（真 ReactAgent 循环 + 两段式 stub 模型）+ AgentContext/ToolTracer 删除 grep=0 + 审计接线完整；**审计落库真容器验证挂起待 Docker**（同 02/05 口径）

- [x] ToolRuntime 进 agent application：userId / sessionId / sink（FrameSinkPort，D23）/ citations 收集器（引用传递可变列表）/ traceId（MDC 现场捕获）/ 审计缓冲 + trace 包装（原 ToolTracer 语义逐行保真折叠，含 300 字符截断与异常翻译）
- [x] 通道运行时验证：`ToolContextTransmissionTest`——stub 模型驱动真实 agent 循环，`RunnableConfig.addMetadata("runtime")` → 框架注入 ToolContext → `ToolContextHelper.getMetadataOrDefault(ctx,"runtime")` 取回，userId/sessionId 无损（javap 另证 ToolContextHelper 从 ToolContext.getContext() 取 RunnableConfig 读 metadata）
- [x] 四个工具类（7 个 @Tool 方法）签名加 `ToolContext context` 参数显式取得 runtime；**AgentContext / ToolTracer 删除（grep=0），ThreadLocal 在 modules 域清零**——clear 隐患随之消灭
- [x] 工具审计接线：`AgentToolLog` 实体 + `AgentToolLogMapper`（adapter，表已存在只接线）；统一埋点在 ToolRuntime.trace（调用时定型行数据进缓冲）；**messageId 回填走 ToolAuditLinker**（chat.reply 定义、agent 实现挂回 ReplyContext——回复引擎先于答复存在，工具调用拿不到答复 id，落库后回填是唯一时序合法路径；成功/降级两路径都回填）；**D16 时序矛盾处置**：TurnOrchestrator 直接持有 ToolRuntime 会成 conversation→agent→conversation 环（R0），runtime 改由回复引擎构建、编排层只经 conversation 自有接口回填——PRD 增补记录
- [x] 验收：每次工具调用有审计记录且 traceId/messageId 非空（代码路径保证）；审计真库写入验证**挂起待 Docker**（复用 02 的 Testcontainers 环境后跑通即闭环）
- [ ] 手测：工具调用前端帧不变（挂起待中间件）

## 11a: 知识库 DocumentIndex（T6.1）

**What to build:** 三存储（元数据/检索索引/向量）清理逻辑单点化且可补偿——删除中断后重放不残留孤儿。独立于恢复机制收口，可单独 revert。

**Blocked by:** 04

**Status:** 代码完成（2026-12-14）——`mvn verify` 71 单测绿（含 4 DocumentIndex 重入 + 4 删除编排）；真环境外部索引清理（ES/Milvus 实际生效）手测挂起待中间件

- [x] DocumentIndex port（`modules/knowledge/domain/port`，幂等 `replace`/`delete`）+ `CompositeDocumentIndex` 三存储组合实现（MySQL chunk / ES / Milvus）；三处清理代码（`KbIngestService` 两处 + `KbService.delete` 一处）收口为 port 单点
- [x] 一致性语义可补偿（R5）：`DocumentRemoval` 删除编排——事务内「标记不参与检索」（删 chunk 行，检索召回按 chunk 存在性过滤）+ 删元数据；提交后（`TransactionSynchronization.afterCommit`）清外部索引，成功置 `chunk_count=0` 复用既有列作「已清干净」标记（不加表列）；失败留孤儿由 `KbIngestSweepJob.sweepOrphans` 定时重放（幂等）。写路径失败沿既有 FAILED + 失败表重放承载（`replace` 幂等保证重放安全，恢复器收口归 T6.2）
- [x] 重入测试（`InMemoryDocumentIndex` 内存 adapter）通过：replace 重入只留最后一批 / delete 重复调用无副作用 / 删除中断重放不残留孤儿 / 多文档隔离

## 11b: 知识库 IngestRecovery（T6.2）

**What to build:** 摄取故障的六类职责归一，故障语义单点；「重试耗尽 → DLQ → 手动重试 → 再失败」可自动化验证（依赖 02 的 RabbitMQ 容器——DLQ 验证的是 broker 路由行为，mock 验不了）。

**Blocked by:** 11a（恢复器调用摄取链路）、02（broker 容器）

**Status:** 完成（2026-12-14）——**IngestRecoveryIT 真容器 1 绿（6.6s）**：解析失败 → 重试耗尽 → DLQ → 手动重试 → 再失败全链路通过；`mvn verify` 81 单测 + **IT 10 条全绿**

- [x] IngestRecovery 归一：**六类职责迁入 modules/knowledge/application/ingest/**（git mv：监听 KbIngestConsumer / 恢复器 KbIngestRecoverer / 死信 KbDlqConsumer / 失败表 KbFailureService / 清扫定时 KbIngestSweepJob / 编排 KbIngestService）
- [x] 错误文案两套统一：**IngestRecoveryTexts 单一来源**（friendlyError String/Throwable 双载 + rootMessage + trim480 + 文档已删除常量）——Recoverer 覆盖 parse_error 不再退化为英文根因，与解析时的中文口径一致
- [x] 「重试耗尽 → DLQ → 手动重试 → 再失败」测试通过（**真容器 broker**：file_url 指向不存在文件 → 重试 1s/2s/4s 耗尽 → FAILED + 统一口径 → DLX → 死信消费落失败表 → retry 翻转 resolved + 重投 → 再失败第二条记录）
- [x] 无 Docker 环境：该用例按 02 的隔离策略跳过而非失败（ExecutionCondition 继承）

## 12: 上下文管线（T7）

**What to build:** 一轮对话的上下文从「裸取消息」升级为摘要 + 滑窗 + 指代消解 + 两路分离：分类/审计看原话，模型看消解后的问题——含「它/这个」的指代能检索到正确订单，审计保留用户原话。

**Blocked by:** 07, 10

**Status:** 代码完成（2026-12-12）——Codec 10 用例 + Resolver 回退语义 5 用例绿；**含指代检索订单的 E2E 手测挂起待中间件**（需 LLM + DB 真环境）

- [x] 滚动摘要：`SessionSummaryCodec`（纯 JSON 编解码，canonical `{handoff, rolling}` 双 key + legacy `{summary,at}` 兼容 + 脏数据不抛异常）+ `RollingSummaryService`（读 current / regenerateAsync 每轮结束异步生成，成功与降级路径都刷新；LLM 失败仅告警保留旧摘要）；交接摘要写入迁移 withHandoff（保留 rolling）；**不新增列**；前端契约零改动——`/summary` 端点服务端读 handoff 重建 legacy 形状（AgentDesk `JSON.parse(r.raw).summary` 契约保持）
- [x] 滑动窗口：DB 口径 `history(20)` 保留（消解与摘要生成同源）；模型输入 = 【此前进展】rolling 摘要 + 最近 9 条×300 字窗口（基线不变，新增摘要段覆盖更早上下文）
- [x] 指代消解：`ConversationReferenceResolver`——LLM 改写为自足问题；**回退纪律**（LLM 异常/错误样输出/空输出/无历史→回退原文，无历史跳过 LLM 调用）
- [x] 两路分离：原文落库与审计不变（chat_message USER 行、工具审计、traceId 全部原文路径），模型 userContent 替换为消解后问题（ReplyContext 分字段携带）——#13a classifierHistory 挂点就位
- [x] 验收：Codec/Resolver 单测绿（15 用例）；含指代对话正确检索订单的 E2E **挂起待中间件**
- [ ] 手测链路：普通对话/排队/接管/重开行为不变（**挂起待中间件**）

## 13a: 意图分类（旁路日志 + 离线评测，不接图）

**What to build:** 意图分类器先行落地但**不接路由**：以可开关的 shadow 钩子在现有单 agent 链路里旁路分类打日志（依赖 07 的稳定挂点），外加一批标注样本的离线评测——分类准确率与单次耗时的数据在 07 之后即可开始积累（**R6 风险真正提前兑现**，v1.2 / R2：原依赖 12 会把数据压到一期结束，拆分收益归零），失败不影响线上。与图装配解耦，各自独立 revert。

**Blocked by:** 07（旁路日志挂点；**离线评测部分无依赖**，04 后任意时点可做）；不依赖 12——消解只影响「分类读什么文本」，不影响先跑起来看准确率。诚实折扣：12 之前测的是未消解文本准确率（含指代样本会低估），13b 上线前用 12 之后的数据复测一次，两份一起看。

**Status:** 代码完成（2026-12-12）——`mvn verify` 60 单测绿（含 6 分类器 + 3 shadow 钩子 + 4 D20 映射/优先级）+ ArchUnit 绿；离线评测需真 LLM 密钥，当前环境按 #02 隔离策略跳过（harness 与 36 条标注样本已就位，有 `AI_API_KEY` 即可产出报告）

- [x] IntentClassifier：九类 + 置信度 clamp + 失败兜底「其他」；structured output；提示词含边界案例（售后=换货/保修，无维修）
- [x] 九类→五档映射表与 escalate 参数落地（`IntentLabel.tier()/priority()/reasonCode()` + `TransferTools.transferToHuman(reason, escalate)`；分类结果只经 shadow 日志/审计与工具参数映射，不驱动图路由）
- [x] **shadow 钩子做成可开关配置** `afterdesk.agent.classifier-shadow: true`，默认开启观察（v1.2 / R3）；关闭后单轮零分类调用
- [x] 离线评测：36 条标注样本 → 混淆矩阵 + min/avg/max 耗时报告（`target/intent-eval-report.md`）；真实 LLM 执行挂起待 `AI_API_KEY`（R6 数据；harness 无依赖可先行）
- [x] 验收：分类失败兜底「其他」且对话不中断；intent/confidence/tier/priority/reasonCode 进日志与 `intent_classifier` 审计行；shadow 开关通过 3 个单测验证（默认 1 次 / 关闭 0 次 / 故障仍继续）；真环境日志与审计回填手测待中间件

## 13b: 图路由 + 四专家 agent（T8.2–T8.5）

**What to build:** StateGraph 按五档分发：闲聊零模型、投诉进转人工档且优先级最高、逃生阀兜底仍能转人工——四个专家 agent 各自独立 prompt/工具子集/可配模型，前端帧行为不变。只承担装配风险（分类风险已在 13a 兑现）。

**Blocked by:** 13a（分类结果驱动路由）、12（路由读消解后问题）

**Status:** 代码完成（2026-12-13）——`mvn verify` 63 单测绿（含 6 图路由 + 4 D20 优先级）+ ArchUnit 绿；**18 帧真环境手测挂起待中间件**；**13a 消解前后双份评测归档对比挂起待 AI_API_KEY**（13a 离线评测未实跑，无双份数据可对比，评测 harness 已就位）

- [x] **关闭并移除 13a 的 shadow 分类钩子**（AgentReplyEngine 重写为图路由调度：shadow if 块删除、`classifierShadow` 配置删除、AgentReplyEngineShadowTest 删除）；分类改为 `classify_intent` 正式入口，单轮恰好一次分类由 `AgentGraphRoutingTest` 计数断言
- [x] StateGraph 装配（`ConversationGraph`）：classify_intent → 五档条件边 → 四个 ReactAgent 经框架自带 `asNode(true,false)` 挂为子图节点 + 零模型 script 档；启动打印 Mermaid 核对（日志可见四子图结构）；不新增帧
- [x] 四专家 agent：查询（OrderTools）/售后（TicketTools）/知识（PolicyTools）/转人工（TransferTools），独立 prompt（prompts/ 4 个新 .st）+ 工具子集 + 可独立配模型（`afterdesk.agent.expert-models.*`，T8.5 分类器 `classifier-model` 同步落地）；TransferTools 基座工具挂所有 LLM 档
- [x] 脚本档：闲聊/其他固定话术零模型；「投诉/人工」类关键词规则直调 `TransferService.requestHuman`（不经 agent，失败仍回复不中断轮次）
- [x] 优先级表换意图枚举：`TransferService.PRIORITY` key 换 `IntentLabel`（投诉 100/人工 90/售后 50/商品咨询 30/其余 10，EMOTION 移出）；reasonCode 由 13a 分类结果映射，模型只留 escalate 布尔（`TransferTools.transferToHuman(reason, escalate)`）；按钮转人工固定按 REQUEST_HUMAN=90 由服务端决定（前端零改动）
- [x] 验收（代码层）：闲聊零专家模型调用（stub 计数断言 + 意图审计行）；分类故障兜底「其他」进脚本档仍能转人工；逃生阀失败不中断轮次（审计 success=false）
- [ ] 手测：18 帧全链路（用户端/坐席端/渲染组件）**挂起待中间件**；双份评测对比**挂起待 AI_API_KEY**

## 14: 低置信池闭环（T9）

**What to build:** RAG 弱证据不再「拒答即弃」：落池 → 人工审核 → 生成知识文档 → 走既有摄取管道回写——知识库越用越准的闭环走通。

**Blocked by:** 13b（依赖知识档）

**Status:** 代码完成（2026-12-14）——`mvn verify` 81 单测绿（含 PoolServiceTest 6）+ **真容器 IT 9 条全部转绿**（含挂起的 02/05/08/09 并发用例）；前端 lint + build 绿；**真 LLM 全链路手测挂起**（需 DASHSCOPE_API_KEY：答不上来 → 落池 → 审核补录 → 再问命中）

- [x] 新表 low_confidence_question（问题/来源/最高分/信号/快照/会话/状态/次数/doc_id；init.sql + test-schema 同步，22 表；**signal 列改名 signal_kind——MySQL 8.0 保留字**）
- [x] 弱证据落池：PolicyTools 的 weak/无召回分支 → LowConfidencePoolService.record（**同问题 PENDING 去重只累加次数**）；RetrievalService.Result 增加 topScore 字段
- [x] 审核 API：/api/admin/lcq（list 按次数优先 / approve / reject）
- [x] 管理页：LowConfidencePanel.vue（状态筛选/表格/通过并补录/拒绝）+ AdminView 挂「低置信池」tab + lcqApi
- [x] 审核通过 → 生成 Markdown 知识文档 → **走既有摄取管道回写**：KbService 抽 ingestBytes 公共管道 + uploadText 文本直传重载（不做第二条回写路径）
- [x] 单测：LowConfidencePoolServiceTest 6 条（去重落池计数 / 通过走管道断言 uploadText / 拒绝不碰知识库 / 重复审核拒绝 / 快照截断）
- [ ] 全链路真环境手测（**挂起待 LLM 环境**：弱证据问题 → 落池 → 通过补录 → 同类问题命中）

## 15: 观测 OTel + Langfuse（T10，可插队）

**What to build:** 每轮对话在 Langfuse 可见完整 trace 与成本——建议在图路由（#13b）之前完成，让分类/路由的延迟观测先到位。

**Blocked by:** None（can start immediately，任意时点插队）

**Status:** 代码完成（2026-12-14）——`mvn verify` 84 单测 + IT 10 全绿；**Langfuse 端可见性手测挂起**（需 Langfuse 实例 + DASHSCOPE_API_KEY；启用方法已写入 README）

- [x] micrometer-tracing-bridge-otel + OTLP exporter 接入（版本由 Boot BOM 管理；tracing 默认关闭——无 Collector 时 exporter 反复重连产生噪音，`TRACING_ENABLED=true` 启用，方法写入 README）
- [x] Langfuse 对接：按 **OTel 端点方式**（自托管/云统一 `LANGFUSE_OTEL_ENDPOINT` + `LANGFUSE_BASIC_AUTH` 环境变量注入，不锁部署形态——票面「实施前定」的落地是可配置而非二选一）；成本展示在 Langfuse 侧配模型价格映射
- [x] TraceTagger：意图/置信度/tier/priority/分类耗时写入 span attributes（`afterdesk.intent*` 前缀；分类节点 ConversationGraph.classify 接入）；无 span 上下文（NoopSpan）静默安全——观测层永不阻断业务；单测 3 条（含兜底路径 OTHER 打标）
- [ ] 验收：Langfuse 可见完整 trace 与成本（**挂起待环境**：Langfuse 实例 + API_KEY，启用后由真实对话产生 trace）

---

## 实施注意

1. **01/02/03 是前置三票**：刹车（构建）→ 地基（测试基建）→ 基名（更名）。02 与 03 并行（互不依赖）；04 只依赖 03（ArchUnit 不碰数据库）；05/08 显式依赖 02（并发集成用例）
2. **05 的转移表是唯一 decision-rich 内联结构**：与 PRD D15/D17/D24 同源，实施以票内表为准；穷举用例必须覆盖 24 组合（10 MOVED + 5 UNCHANGED + 9 REJECTED），不是只测合法边
3. **CAS 纪律横跨 05/08/09**：domain 判合法、adapter 抢占（条件更新以影响行数判定）；每票的并发用例必须真并发集成（单线程测不出 CAS 退化）——这是 Spec Testing Decisions 的硬要求
4. **09 的三条用例先写必红再修**：过期落库 bug（写库随事务回滚）会让人误以为"已有守卫"；用例②必须同时断言状态与提示语
5. **13b 的逃生阀是两种机制**：LLM 档挂转人工工具（tool calling 生效）；脚本档关键词规则直调转人工服务（不经 agent，零模型档挂工具是空转）——不要在零模型档上纠结工具挂载
6. **13a/13b 分界是两种风险的分界**：13a 承担分类质量风险（R6，离线评测提前兑现且失败不影响线上）；13b 只承担装配风险
7. **verify 口径分阶段**：03 票时 = 编译+打包；04 起含 ArchUnit；02 起含测试。别把早期绿灯误读为有回归保护
8. **数字出处纪律**：票面计数（29/4/3、32/10、24=10+5+9）为定稿时点 grep 实测值，实施引用前重跑 grep——代码在动，数字会过期
9. **03 完成后 IDEA 需失效缓存重启**（包名 + 子目录改名后短暂红色引用属正常）；WorkBuddy 句柄只锁根目录，子目录改名安全
10. **每票完成标准**：编译过 + 该域测试绿 + `mvn verify`（含当时已生效的全部卡点）+ 票面对应手测项通过——不是"编译通过"
