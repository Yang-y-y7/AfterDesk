# AfterDesk Agent 架构演进需求文档

| 项 | 值 |
| --- | --- |
| 版本 | v1.11（v1.10 基础上实施增补：D16 时序矛盾处置——runtime 构建归回复引擎 + ToolAuditLinker 回填，ticket #10） |
| v1.10 | v1.9 基础上吸收拆分评审二轮：R1 03 验收改行级白名单 + T0.3 补 demo-data 库级引用、R2 13a 依赖重排使 R6 真正提前、R3 13b 拆 shadow 钩子防双次分类、R4 补 .gitignore/package-lock、R5 依赖视图换边表 |
| 日期 | 2026-12-12 |
| 状态 | 待开工（先完成 §11 前置段，全部通过后动 T0） |
| 审查回应 | `docs/架构演进方案审查回应.md`（四轮方案审查，收口）+ `docs/架构演进实施规格评审.md`（Spec 评审，处置见规格尾部）+ `docs/架构演进任务拆分评审回应.md`（拆分评审两轮） |
| 参照项目 | `E:/java-project/llm-client`（com.llmcs / 喵喵优选） |
| 决策方式 | grilling 访谈逐项确认，本文档记录全部结论 |

---

## 1. 背景

CarePilot 当前是单引擎直通式 Agent：所有用户消息（含闲聊）都进入 ReactAgent 多轮循环，无意图分类、无上下文管理（直取最近 20 条裸消息）、工具上下文靠 ThreadLocal 隐式传递（`AgentContext.clear()` 全项目零调用）、领域状态以裸字符串/魔法数字散落在 5+ 个文件、全项目 0 测试。

参照项目 llm-client 在同一技术栈（Spring Boot + Milvus + 百炼）上验证了六边形结构与评估闭环的可行性，其意图分类（九类）与五档路由、上下文三件套（摘要/滑窗/消解）、低置信池闭环可直接借鉴。

**演进立场：不是照抄 llm-client，而是先收口自己的地基（一期），再补齐对方的能力（二期）。** CarePilot 领先于 llm-client 的部分（WS 双向帧实时坐席、审批单强管控、RabbitMQ 摄取补偿）全部保留。

## 2. 目标与非目标

**目标**
- G1 领域状态归一：会话/订单/售后/审批四套状态机各归一个 deep module，可纯转移表测试
- G2 编排收口：`ChatService.handleSend` 的编排职责收进 TurnOrchestrator
- G3 工具契约显式化：消灭 ThreadLocal，工具调用可审计
- G4 图路由 + 多 agent：StateGraph 五档分发，一档一 agent，闲聊零模型
- G5 上下文管线：摘要 + 滑窗 + 指代消解 + 原文/消解两路分离
- G6 质量闭环：低置信池 → 人工审核 → 回写知识库；OTel → Langfuse 可观测
- G7 架构守护：ArchUnit 固化依赖规则，`mvn verify` 卡点
- G8 基名统一：GitHub 仓库已更名 `Yang-y-y7/AfterDesk`，代码内全部 `carepilot` 标识（包名/坐标/配置/指标/key/文案）同步改为 afterdesk

**非目标**
- 不拆微服务（单体边界在这个规模是正确的）
- 不引入 LangGraph4j（用已有的 spring-ai-alibaba-graph-core）
- 不引入 graph checkpoint（挂起复用审批单）
- 不改前端框架与 WS 协议帧语义（只允许新增帧类型）

## 3. 参照项目关键结论（已核实代码）

| 维度 | llm-client 做法 | 借鉴方式 |
| --- | --- | --- |
| 包结构 | `modules/<域>/{api, application, domain, adapter}` + `platform`，ArchUnit 守护 | 直接采用 |
| 意图分类 | LLM 九类（物流/订单/商品咨询/退款退货/售后/投诉/人工/闲聊/其他）+ 0~1 置信度，失败兜底"其他" | 直接采用，边界标准按 CarePilot 业务微调 |
| 路由 | LangGraph4j 15 节点图，五档条件边，SQLite checkpoint 挂起 | 采用五档结构；框架换成 spring-ai-alibaba-graph-core；挂起改审批单 |
| 上下文 | startTurn + 异步摘要 + 滑窗 + 指代消解，原文/消解两路分离 | 二期全量借鉴 |
| 工具 | BusinessToolCatalog + ToolAudit 落库 + 只读重试 | 借鉴审计；只读重试可选 |
| 质量闭环 | 弱证据入低置信池 → 人工审核 → 回写知识库 → 置信度校准 | 二期借鉴闭环主体 |
| 多 agent | 严格说是"一张图 + 一个业务 agent"（两套 system prompt 切换） | CarePilot 做真正的多 agent，超出 llm-client |

## 4. 技术决策记录（全部已确认）

| # | 决策 | 结论 | 理由 |
| --- | --- | --- | --- |
| D1 | 包结构 | 六边形：`modules/<域>/{api, application, domain, adapter}` + `platform`；domain 零框架依赖（不 import Spring MVC / MyBatis） | 状态机下沉 domain 才能纯转移表测试；llm-client 同栈已验证 |
| D2 | 推进方式 | 逐域绞杀：每个工作包独立提交，完成即 `mvn verify` + 该域测试绿 + 全站手测 | 0 测试项目大重构等于盲改 |
| D3 | 范围分期 | 一期只动结构（T1–T6），二期能力（T7–T10）；Langfuse/OTel 埋点例外可并行 | 评估闭环依赖稳定 interface，先动能力会返工 |
| D4 | 路由框架 | spring-ai-alibaba-graph-core 的 StateGraph（pom 已有 1.1.2.0） | 零新增依赖；ReactAgent 本就来自该框架 |
| D5 | agent 切分 | 一档一 agent：转人工 / 知识 / 售后 / 查询 4 个专家 agent + 脚本分支 | 与现有 4 个 Tools 类一一对应，迁移成本最小 |
| D6 | 挂起机制 | 复用审批单（DB 落库 + 15min + WS 确认卡），不用 graph checkpoint | 审批单语义已覆盖"挂起等待用户"；避免第二机制解决同一问题 |
| D7 | 分类模型 | 先与对话同款 + 配置开关 `afterdesk.agent.classifier-model`（v1.2 修正基名），有准确率数据后再降级小模型 | 先验证路由正确性，避免双模型维护成本 |
| D8 | 意图体系 | 九类意图，`IntentLabel` 枚举单点收口，非法/失败一律兜底"其他"（置信度 0） | 分类不可用时对话不中断 |
| D9 | 域划分 | `conversation / agent / aftersale / knowledge / trade（mall+order+catalog）/ identity（user+security）` + `platform（common+config）` | 与全景图六域一致，减少包改名噪音 |
| D10 | 测试底线 | 状态机转移表穷举 + OrderState 守卫 + DocumentIndex 幂等 + 审批单守卫（T4.2）为首批测试；ArchUnit 从 T1 起生效。TurnOrchestrator/FrameRouter 一期不写单测、靠手测清单，T7 时再补（2026-12-11 确认） | "interface is the test surface" |
| D11 | 项目更名 | 统一为 AfterDesk：`com.carepilot`→`com.afterdesk`、子目录 `carepilot-springboot`→`afterdesk-springboot`、`carepilot-vue`→`afterdesk-vue`、坐标/配置前缀/指标/Redis key/品牌文案同步；一次性 T0 完成，先于 T1。**根目录 `carepilot` 保持不变（2026-12-11 确认）** | GitHub 仓库已更名；先统一基名避免六边形骨架落在新旧混合的基名上；根目录改名被 WorkBuddy 会话句柄锁定且无功能收益，放弃 |
| D12 | 执行与分支 | 逐工作包在本地 main 直接 commit，每包完成即 push 到 `afterdesk/main`；不开 refactor 分支 | 单人仓库、每包可单 commit revert；feature 分支会让「手测绿才合」名存实亡（2026-12-11 确认） |
| D13 | 九类→五档映射 | 物流+订单查询→业务档；退款退货+售后→退款档；投诉+人工→转人工档；闲聊+其他→脚本档；商品咨询→知识档（RAG 为主，商品查询工具兜底） | 售后场景的「商品咨询」多为政策类问题，知识库是主打能力（2026-12-11 确认） |
| D14 | 投诉档模型 | 投诉档走转人工 Agent：安抚话术由 LLM 个性化生成 + transfer_human + 工单草稿；「零模型」仅指脚本档（闲聊/其他） | 安抚最忌模板化；消除 5.2 与 T8.4 的表述矛盾（2026-12-11 确认） |
| D15 | 状态机入参 | `ConversationTransition.transition(current, event)` 入参用显式 ConversationEvent 枚举（v1.4 按 N2 合并：TRANSFER_REQUESTED / QUEUE_CANCELLED / AGENT_JOINED / USER_ENDED / SESSION_CLOSED / SESSION_REOPENED 六个；原 AGENT_CLOSED 并入 SESSION_CLOSED，by=user\|agent 为事件 payload 不进 domain），不用意图字符串 | 意图是 LLM 分类产物，驱动会话状态转移的是业务事件；避免「意图」一词双义（2026-12-11 确认，2026-12-12 按 N2 修订） |
| D16 | ToolRuntime 通道 | ReactAgent ToolContext 透传已验证（R1 关闭）：TurnOrchestrator 每轮构建 RunnableConfig，metadata 携带 ToolRuntime；工具方法签名加 `ToolContext` 参数，经 `ToolContextHelper.getMetadata` 读取 | 字节码验证（agent-framework 1.1.2.0 AgentToolNode + spring-ai-model 1.1.2 MethodToolCallback）；只支持 ToolContext 类型参数、不支持纯 Map 参数；退路 A/B 作废（2026-12-11 确认）。**v1.11 实施增补（ticket #10）**：①原文「TurnOrchestrator 构建 RunnableConfig」与 D23 单向冲突——TurnOrchestrator 持有 ToolRuntime 会成 conversation→agent→conversation 环（R0 必红），runtime 改由回复引擎构建，编排层只经 conversation 自有接口回填；②「messageId 落库后传入」的时序落地 = ToolAuditLinker（chat.reply 定义、agent 实现挂回 ReplyContext），成功/降级两路径在 AI 答复落库后回填，工具审计行调用时定型、落库后写库（透传经运行时测试再证） |
| D17 | 转移表边界 | 采纳审查方案 A 并按 N2 升级（v1.4）：「关闭」合并为单事件 `SESSION_CLOSED(by=user\|agent)`——两个 close 方法（`ChatSessionService.close:101` / `TransferService.close:268`）均无状态守卫，按 actor 拆事件会漏 4 组可达路径（(AGENT, 用户关闭) 有意通知坐席、(AI/WAITING, 坐席关闭)）；`WAITING→WAITING(TRANSFER_REQUESTED)` 自环保留重复转人工重新排队。转移表定版 **10 条边 / 6 事件 / 24 组合**（10 合法 + 5 幂等 + 9 真非法），T2.4 的「行为不变」仅指存量合法与幂等链路 | 排队中放弃=关闭、已结束会话仍可求助人工、谁关的由 payload 承载；比 v1.3 的 9 边覆盖更全且组合数更少（2026-12-11 确认，2026-12-12 按 N1/N2 升级） |
| D18 | 更名白名单 | T0.4 验收改为「**白名单外** `grep -ri carepilot` 清零」。白名单：① OSS Bucket 实体名与存量 URL（`carepilot.oss-cn-shenzhen.aliyuncs.com`，改=演示商品图全 404，Bucket 迁移另立项）；② `docs/` 历史决策文档；③ `docs/screenshots/`；④ `.git/`。`OssStorage` 配置键与 prefix 默认值照改——`toKey()` 对完整 URL 先提取 key（OssStorage:95-101），prefix 变更不影响存量对象的读与删 | Bucket 是阿里云实体资源，代码字符串改不动它；机械清零会自伤（2026-12-11 确认） |
| D19 | 会话摘要字段 | 复用已有 `chat_session.ai_summary JSON`（init.sql:143，现存交接摘要 `{summary, at}`），约定内部结构 `{handoff:{...}, rolling:{...}}` 双 key；T7.1 **不新增** summary 列 | 避免两个语义相近字段长期并存；JSON 列天然可扩展（2026-12-11 确认） |
| D20 | 转人工优先级 | `TransferService.PRIORITY`（:48-53 五码）key 换成 `IntentLabel`：投诉 100 / 人工 90 / 退款退货+售后 50 / 商品咨询 30 / 物流+订单+闲聊+其他 10；`reasonCode` 由意图分类结果映射写入，模型不再自由填；`TransferTools.transfer_human` 参数改 `escalate` 布尔（安抚后判断情绪激动 → 升 100），EMOTION 移出 PRIORITY | 九类意图与五码是两套枚举；模型自由填会把投诉静默降到 OTHER=10，投诉排队最久且日志看不出（2026-12-11 确认） |
| D21 | 状态字面量三层拆分 | 原「33 处」混计三种枚举：`ConversationState`（会话状态 29 处）当期收编；`MessageRole`（USER/AI/AGENT/SYSTEM，4 处：ChatService:103/120、ChatMessageService:33、WorkbenchController:131）同批收编（T8 多 agent 依赖）；`SysRole`（USER/AGENT/ADMIN，3 处：SecurityConfig:54、SecurityUtils:30、UserAdminService:25）归 identity 域迁移时处理，**不进 T2 验收**。验收 grep 按枚举分域计数 | 概念混合会让验收永远报红，或诱人把消息角色硬塞进会话状态机（2026-12-11 确认） |
| D22 | ArchUnit 落地版 | pom 补 `com.tngtech.archunit:archunit-junit5`（≥1.3，原清单漏依赖）；规则集落地为五条：R1 domain 无框架 / R2 api 不依赖 adapter+mapper / R0 `slices().should().beFreeOfCycles()` 模块无环 / R4 platform 不依赖 modules / 分层方向（api 唯一入口、application 只被 api/application 调用、domain 只访问 domain、adapter 可被 api/application/adapter 装配）；原 R3「仅经 application/port 调用」的精确约束仍作为注释约定，由分层规则与代码评审兜底。T1.2 验收含**负向演练**：故意在 domain import Spring，`mvn verify` 必须红再还原 | 无依赖时规则是摆设；T1 阶段 0 个 domain 类时 R1 恒真，只有演练能证明卡点真实存在（2026-12-11 确认） |
| D23 | 出站 seam 落位 | `ChatFrame` + `FrameSinkPort` 定义在 `modules/conversation/domain/port`（零框架接口）；`agent` 只依赖该 port，方向固定 agent→conversation 单向；`FrameRouter` 是 conversation 内部组件，实现留 `conversation/adapter/ws`；slices 无环兜底 | 否则 TurnOrchestrator(conversation)→ReplyEngine(agent) 与 ToolRuntime(agent)→FrameSink(conversation) 构成双向环，R3 反而会放行它（2026-12-11 确认） |
| D24 | 转移表三值语义 | `transition()` 返回 `MOVED(newState) / UNCHANGED / REJECTED` 三值（仅 REJECTED 抛 domain 异常），不是二值——5 组现状「幂等无操作」（CLOSED+SESSION_CLOSED、AGENT+TRANSFER_REQUESTED、AI/WAITING/AGENT+SESSION_REOPENED）必须映射为 UNCHANGED 而非异常 | 二值语义会把双击关闭、重复转人工、重复重开这 5 组幂等用户操作变成 409 报错，且被测试绿灯固化（审查 N1，P0 级）；T2.2 口径 24 组合 = 10 合法 + 5 幂等 + 9 真非法（2026-12-12 确认） |
| D25 | 转人工逃生阀 | `TransferTools` 作**基座工具**挂到**所有 LLM 档**（转人工/知识/退款/业务四档），档间只差业务工具子集；脚本档不经 agent——**关键词规则直调 `TransferService.requestHuman`**（零模型、无 tool calling，「挂工具」对零模型档是空转，v1.8 精化表述）；脚本档保留确定性关键词兜底（「人工/客服/投诉/转人工」→ 直调转人工） | 脚本档零工具 + 兜底"其他"会让分类器故障时全站失去转人工能力（审查 N3）；审查附带建议「兜底改落知识档」**不采纳**——兜底场景多为分类故障，知识档同为 LLM 路径同样可能不可用，脚本档+关键词已覆盖逃生需求（2026-12-12 确认；表述按 Spec 评审修-6 精化） |

## 5. 目标架构

### 5.1 包结构（一期完成后）

```text
com.afterdesk
├── platform                  # 原 common + config：异常、Result、traceId、Web/Async/Mybatis 配置
└── modules
    ├── conversation          # 原 chat：WS、会话、转人工、帧出站
    │   ├── api               #   ChatWebSocketHandler、ChatController、WorkbenchController
    │   ├── application       #   TurnOrchestrator、TransferService、ChatSession/MessageService
    │   ├── domain            #   ConversationState 状态机、ChatFrame、FrameSinkPort（D23）、port（仓储接口）
    │   └── adapter           #   persistence（Mapper 实现）、ws（WsSessionRegistry 实现）
    ├── agent                 # 引擎、意图分类、StateGraph 路由、工具、审批
    ├── aftersale             # 工单状态机、审批单状态
    ├── knowledge             # RAG 摄取/检索/DocumentIndex/IngestRecovery
    ├── trade                 # 原 mall + order + catalog：OrderState、订单/支付/钱包/商品
    └── identity              # 原 user + security：JWT、RBAC
```

### 5.2 目标 Agent 链路（二期完成后）

```text
WS Handler → TurnOrchestrator（幂等落库/状态机/分流）
           → 上下文管线（摘要+滑窗 → 指代消解 → 两路分离）
           → StateGraph 图路由
               classify_intent（LLM 九类 + 置信度，失败兜底）
               ├─ 投诉档 → 转人工 Agent（安抚话术 + 转人工 + 工单草稿）
               ├─ 脚本档 → 固定话术（零模型）
               ├─ 知识档 → 知识 Agent（RAG；强证据回答 / 弱证据入池拒答）
               ├─ 退款档 → 售后 Agent（政策校验 → 审批单挂起 → 确认建单）
               └─ 业务档 → 查询 Agent（订单/物流工具）
           → ToolRuntime（显式 sink/trace/citations + 审计落库）
           → FrameRouter（统一出站帧）
```

> 实施注记（v1.3 修正表述）：当前「流式」为伪流式——`agent.call` 阻塞跑完后按 `chunkSize`（默认 **12 字符**，AgentProperties:17）切块、每块 `Thread.sleep(25)` 回放（`AgentReplyEngine:88-100`）；25 是每块 sleep 毫秒数，与块大小是两个维度。另：模型实际只见最近 **9 条**历史/每条 300 字（`AgentReplyEngine:105-114` 截断），非 20 条。非目标不改帧语义，五档路由沿用此机制；升级真流式另行立项。

### 5.3 核心概念定义

| 概念 | 定义 | 现状对应物 |
| --- | --- | --- |
| TurnOrchestrator | 一轮对话编排：幂等落库、状态机调用、分流、异常兜底 | `ChatService.handleSend` 主干 |
| 会话状态机 | AI/WAITING/AGENT/CLOSED 四态 + 10 条合法边（D17）+ 三值语义 MOVED/UNCHANGED/REJECTED（D24）+ 转移表 + 纯函数守卫，domain 层，入参为 ConversationEvent（D15） | 会话状态字面量 29 处 / 6 文件（D21 三层拆分后口径） |
| FrameRouter | 统一出站 seam：toSession / toUser / broadcast，帧为具名 record；对外只暴露 `FrameSinkPort`（D23），实现留 conversation/adapter/ws | FrameSink + WsSessionRegistry 双轨 + WsFrames 手拼 Map（实测 32 发送点 / 10 文件） |
| ToolRuntime | 工具调用显式上下文：userId/sessionId/messageId/sink/citations/trace | `AgentContext` ThreadLocal（clear 零调用） |
| 上下文管线 | 摘要 + 滑窗 + 指代消解 + 两路分离（二期） | `history(sessionId, 20)` 直取，模型实际见 9 条（AgentReplyEngine:105-114 截断） |
| 专家 agent | 一档一 agent，独立 prompt + 工具子集 + 可独立配模型 | 单一 AgentReplyEngine 直通 |
| 审批单 | Human-in-the-loop 挂起机制，15min 有效，确认才建单 | ApprovalService（保留，成为退款档挂起载体） |
| 低置信池 | RAG 弱证据拒答落池 → 审核 → 回写知识库（二期） | 阈值拒答即弃 |

## 6. 一期工作包（T1–T6，顺序即依赖）

> 每个工作包 = 一次独立提交。完成定义：编译过 + 该域测试绿 + `mvn verify`（含 ArchUnit）+ 全站接口手测通过。回滚方式均为单 commit revert。

### T0 项目更名（无依赖，最先做；v1.1 新增）

GitHub 仓库已更名 `Yang-y-y7/AfterDesk`，代码内标识仍为 carepilot，统一改为 AfterDesk。全部为机械改动，单 commit 可回滚；必须在 T1 六边形骨架动工**之前**完成，此后所有新代码直接落在 `com.afterdesk` 下。改动清单（已核实分布）：

**T0.1 Java 基名**（IDE 全局重构，一次完成）
- `com.carepilot` → `com.afterdesk`（146 个 Java 文件的包声明与 import）
- 主类 `CarePilotApplication` → `AfterDeskApplication`
- `application.yml` 日志 logger `com.carepilot: debug` → `com.afterdesk`
**T0.2 Maven 坐标与目录**
- groupId `com.carepilot` → `com.afterdesk`；artifactId `carepilot` → `afterdesk`；name `carepilot-springboot` → `afterdesk-server`
- 目录 `carepilot-springboot` → `afterdesk-springboot`、`carepilot-vue` → `afterdesk-vue`（`git mv` 保留历史）
- `git remote` 双远端处理（v1.3 补漏）：旧 `origin`（WeekendIsMine/carepilot）改名 `legacy` 或删除，只留 `afterdesk`，避免推错仓库
- **项目根目录 `E:\java-project\carepilot` 保持不变**（已确认：WorkBuddy 会话宿主持有该目录句柄无法改名，且对编译 / git / GitHub 远端零功能影响；不要 attempting 改名，重启 WorkBuddy 也不再尝试）
**T0.3 配置与运行时标识**（`application.yml` + 代码内常量）
- `spring.application.name` 与 OTel `application`：`carepilot` → `afterdesk`
- 自定义配置前缀 `carepilot.*` → `afterdesk.*`（yml 与 `@ConfigurationProperties` 绑定同步）
- JWT `issuer: carepilot` → `afterdesk`；dev secret 默认值前缀同步
- 指标名（代码 2 处）：`carepilot.ai.reply` / `carepilot.rag.retrieve` → `afterdesk.*`
- Redis key 前缀（代码 3 处常量）：`carepilot:idem:` / `carepilot:product:` / `carepilot:agent:online:` → `afterdesk:*`
- 默认库名 `MYSQL_DB:carepilot` → `afterdesk`；Milvus collection 与 ES index `carepilot_kb_chunk` → `afterdesk_kb_chunk`（迁移注意见 R9）
- RabbitMQ 资源名（v1.2 补漏，`@Value` 默认值 4 处）：`carepilot.kb.exchange` / `carepilot.kb.ingest.queue` / `carepilot.kb.ingest.dlx` / `carepilot.kb.ingest.dlq` → `afterdesk.kb.*`（当前无部署实例，零迁移）
- `sql/init.sql:4-5` 库名：`CREATE DATABASE carepilot` / `USE carepilot` → afterdesk（v1.3 补漏；漏改则新环境初始化库名与应用连接名不一致）
- `sql/demo-data.sql` 库级与品牌引用（v1.10 / 拆分评审 R1）：`:19` `USE carepilot;` → afterdesk、`:2` 头注释品牌文案 → AfterDesk——demo-data 是**第二处库级引用**，漏改则演示数据导错库（R10 复现一半）；其余 10 行 OSS 存量 URL 保持不动（D18 白名单）
- `application-local.example.yml:21` 的 `carepilot:` 配置前缀同步（v1.3 补漏）
- `OssStorage` 配置键 5 处 `carepilot.oss.*` → `afterdesk.oss.*`、prefix 默认值 `carepilot/` → `afterdesk/`（v1.3 补漏；Bucket 实体名不改，见 D18；`toKey()` 对完整 URL 提取 key，prefix 变更不影响存量读删）。v1.4 补边界约束入 javadoc：**delete/读取路径只接受完整 URL 或当前 prefix 下的裸 key**——传旧 prefix 裸 key 会删不到对象（现状调用点 `ProductAdminService:105/108/138/173` 均传完整 URL，安全）
- `management.metrics.tags.application` 与 `percentiles-histogram` 的 2 个 key 必须与代码指标名**同一次提交**改掉（v1.3 补漏；漏改则 p95/p99 静默消失、Grafana 空白且不报错）
- `resources/prompts/aftersale-agent.st` 中 agent 自称同步
**T0.4 前端与文档**
- 前端 `package.json` name、`AppLayout.vue` 品牌文案、`index.html:6` 标题 `CarePilot · 售后 Agent` → AfterDesk
- README 全文替换；`docs/screenshots` 内含旧品牌 UI 文案，标注过时、待功能稳定后重截
- 验收（v1.3 按 D18 改写）：**白名单外** `grep -ri carepilot` 清零（白名单：OSS Bucket 域名与存量 URL、`docs/` 历史决策文档、`docs/screenshots/`、`.git/`）；`mvn verify` 绿（口径注 v1.6：T0 阶段 ArchUnit 与测试均未引入，verify = 编译+打包，架构卡点自 T1.2 起——勿把绿误读为有回归保护）；启动冒烟（登录 / 聊天 / 知识库检索 / 商品图加载）通过

### T1 工程准备（依赖 T0）

**T1.1 包骨架**
- 新建 `modules/{conversation, agent, aftersale, knowledge, trade, identity}` 四层骨架与 `platform`；旧包暂不动（逐域迁移时删除）
- 验收：编译过；ArchUnit 规则文件就位
**T1.2 ArchUnit 规则**（v1.3 按 D22 重写）
- 前置：pom 补 `com.tngtech.archunit:archunit-junit5`（≥1.3，兼容 Java 21）——原清单漏依赖
- 规则集（`src/test/java/.../ArchitectureTest.java`）：
  - R1 `..domain..` 不依赖 `org.springframework..`、`org.apache.ibatis..`、`com.baomidou..`
  - R2 `..api..` 不依赖 `..adapter..`、`..mapper..`
  - R0 `slices()` 模块间无环（conversation/agent/aftersale/knowledge/trade/identity 六片）
  - R4 `platform` 不依赖 `modules..`
  - 原 R3「仅经 application/port 调用」降级为注释约定（ArchUnit 难精确表达，硬写会长期被跳过等于没有）
- 验收（v1.3 升级）：① 规则对已迁移包生效（包前缀过滤未迁移包）；② **负向演练必须红**——临时在 domain 类 import `org.springframework.*` 跑 `mvn verify` 确认失败再还原。T1 阶段 domain 包为空、R1 恒真，只有演练能证明卡点存在
**T1.3 `mvn verify` 卡点**（v1.3 补环境前置）
- 前置（审查 P0-4 实测复现）：本机 `JAVA_HOME` 指向 JDK 17，终端 `mvn compile` 失败于「不支持发行版本 21」——先设 `JAVA_HOME` 指向 JDK 21（或 toolchains 锁定），流程写入 README
- surefire 绑定单测 + ArchUnit；本地验证流程写入 README
- 验收：终端 `mvn -B -DskipTests compile` 通过；`mvn verify` 一键执行全部检查。注明：一期完成前 0 测试，绿灯只代表「编译+规则」过，不代表有回归保护

**T1.4 测试基建**（v1.8 新增，Spec 评审必-2：当前集成用例缺基建且默认数据源会打到开发库 `localhost:3306/carepilot` root/root——数据丢失风险，开工前必修）
- pom 加 `org.testcontainers:mysql` + `junit-jupiter`（当前 0 命中）
- 新建 `src/test/resources/application-test.yml`：显式覆盖 `spring.datasource.url` 指向容器测试库，**不依赖 profile 回落**（surefire 已强制 `local,test`，`test` profile 配置文件当前不存在）
- schema 初始化**不得直接挂 `sql/init.sql`**——其开头 `CREATE DATABASE carepilot` / `USE carepilot` 会让后续 DDL 落到 carepilot 库而 JDBC URL 指向测试库，连错库且不报错；派生 `sql/test-schema.sql`（去掉库级语句，其余原样），init.sql 变更时同步维护
- 慢用例（Testcontainers）用 surefire groups/failsafe 隔离：无 Docker 机器上 `mvn verify` 给「跳过」而非「失败」，防止卡点变噪音
- 验收：干净机器 `mvn verify` 一次跑通；跑完后 `carepilot` 开发库数据行数不变

### T2 会话域（依赖 T1）

**T2.1 会话状态机**（v1.4 按 D17/D21/D24 重写：单事件 + 自环 + 三值语义）
- 新建 `modules/conversation/domain/ConversationState.java`（枚举）+ `ConversationEvent`（D15，6 事件）+ `ConversationTransition`（转移表 + `transition(current, event)` 返回三值 `MOVED(newState)/UNCHANGED/REJECTED`，仅 REJECTED 抛 domain 异常）
- 合法转移 **10 条边 / 6 事件**（v1.4 按 N2 把「关闭」合并为单事件，by 是事件 payload 不进 domain）：
  - AI→WAITING(TRANSFER_REQUESTED)；**WAITING→WAITING(TRANSFER_REQUESTED)**（重复转人工=重新排队，更新 priority/reason——现状 `requestHuman:62-76` 无守卫覆盖写入，行为保留为自环）
  - WAITING→AI(QUEUE_CANCELLED)、WAITING→AGENT(AGENT_JOINED)
  - AGENT→AI(USER_ENDED)
  - AI→CLOSED、WAITING→CLOSED、AGENT→CLOSED（统一 SESSION_CLOSED(by=user\|agent)：`ChatSessionService.close:101` 与 `TransferService.close:268` 均无状态守卫，任何态、任何一方都可关——v1.3 按 actor 拆两事件漏了 (AGENT, 用户关闭，close:112-117 有意通知坐席) 与 (AI/WAITING, 坐席关闭) 等 4 组可达路径）
  - CLOSED→WAITING(TRANSFER_REQUESTED)、CLOSED→AI(SESSION_REOPENED)
- **幂等组映射（D24，N1）**：CLOSED+SESSION_CLOSED（close:103/272 幂等返回）、AGENT+TRANSFER_REQUESTED（requestHuman:64 返回 0）、AI/WAITING/AGENT+SESSION_REOPENED（reopen:89 原样返回）——这 5 组现状是静默无操作，`transition` 返回 UNCHANGED 不抛异常；双击关闭、重复重开不再变成 409
- 收编来源（D21 三层拆分）：`ConversationState` 29 处 / 6 文件（ChatService 3、TransferService 17、ChatSessionService 6、WorkbenchController 2、SessionContextService 1）；`MessageRole` 4 处同批收编；`SysRole` 3 处归 identity 迁移，不进 T2 验收
- 并发守卫（v1.3 补，审查 R15）：`TransferService.accept:153-158`、`endByUser:244-250`、`requestHuman:60-76` 现为读-判-写（accept 并发接管会双双成功、第二个覆盖第一个）——迁移时一律改条件更新 `update ... where id=? and status='<期望态>'` 以影响行数判定成败（`cancelTransfer:97-102` 已是正确范式）
- 验收（v1.4 升级）：10 条边 + 5 幂等组全组合单测绿；9 组真非法组合抛 domain 异常；grep 按 D21 分域计数清零；accept/endByUser/requestHuman 条件更新改造完成
**T2.2 转移表穷举单测**——全项目第一批测试；4 状态 × 6 ConversationEvent = **24 组合**（10 合法断言 MOVED 新状态 + 5 幂等断言 UNCHANGED + 9 真非法断言抛 domain 异常，D24 三值语义；审查 N1 确认二值口径会把 5 组幂等退化固化进绿灯）；附带并发守卫用例：双坐席并发 accept 同一会话仅一次成功
**T2.3 FrameRouter**（v1.3 补影响面与落位）
- 新建 `ChatFrame`（具名 record，对照 `WsFrameType` 18 个常量）与 `FrameRouter`（toSession/toUser/broadcast）；`WsSessionRegistry` 退为其 adapter；`FrameSinkPort` 下沉 `conversation/domain/port`（D23）
- 影响面（v1.3 实测）：`WsFrames.` 32 处 / 10 文件，`FrameSink` 接口签名与 `ChatWebSocketHandler.sink()` lambda 一并改——不止原清单 3 处收编点
- 收编：`ChatService:60-87`、`TransferService:79-83/160-163/254-292`、`WsFrames` 全部调用点
- 验收：业务代码无 `Map<String,Object>` 帧字面量；slices 无环对 conversation/agent 生效
**T2.4 TurnOrchestrator**
- `handleSend` 全部编排迁入 `modules/conversation/application/TurnOrchestrator`；ChatService 删除，WS Handler 直接调用
- 验收：手测链路（普通对话/排队/接管/重开/异常友好提示）行为不变
**T2.5 Controller 直连收编**
- `WorkbenchController` 的 `AfterSaleTicketLogMapper` 查询移入 TicketService（经 domain.port）
- 验收：R2 规则对该包生效

### T3 交易域（依赖 T1，可与 T2 并行）

**T3.1 OrderState deep module**（v1.3 按 P1-8 补并发边界）
- `modules/trade/domain/OrderState.java`：枚举 0–6（待付款/待发货/已发货/已完成/已取消/售后中/已退款）+ label + 守卫（canCancel/canReceive/canAfterSale/restoreTarget…）
- **守卫边界（v1.3 增补）：OrderState 只判「该动作在该状态下是否合法」；跨行抢占的 CAS 条件更新必须留在 adapter**——`OrderCommandService.cancel:138-141` 的 `update ... where status in (0,1)` 是全交易域唯一并发保护（防库存重复回补），严禁降级成读后 `updateById`（单线程单测必绿，发现不了）
- `restoreAfterSale:189-190` 的 `setSql CASE WHEN receive_time/ship_time` 反推逻辑由 `OrderState.restoreTarget(...)` 表达，SQL 留 adapter
- 重复文案收口：`OrderQueryService.STATUS_NAMES:34` 改调 `OrderState.label()`，删除 `OrderCommandService.ship` 内联数组（:209）
- 收编：`OrderQueryService:34-40/127-131`、`OrderCommandService:111/134/150/162-167/192/208-216`、`PaymentService:99/131`
- 验收含并发集成用例：双请求并发取消同一订单仅一次成功、库存只回补一次
**T3.2 魔法数字替换**（v1.3 按 P1-7 扩大口径）
- 审查实测原「三处」低估：`setStatus(N)` 订单域 4 处（OrderCommandService:111/167/216 + PaymentService:131；**:224 是 LogisticsTrace 物流状态，不属于本验收**）+ 状态比较 ≥12 处 + `.set(OrderMain::getStatus, N)` 3 处（cancel:139 / markAfterSale:177 / markRefunded:199，审查 grep 扩展仍漏此类）+ `setSql CASE` 1 处
- 验收 grep 四类全清零：`setStatus\([0-9]`、`getStatus\(\) == [0-9]`、`eq\(.*getStatus, [0-9]`、`set\(OrderMain::getStatus, [0-9]`
- `LogisticsTrace.status` 同步常量化为 `LogisticsTraceStatus`（v1.4 / M2：OrderCommandService:224 `t.setStatus(1)`）——否则四类 grep 的 `setStatus\([0-9]` 照跑必红，一次到位、不用 grep 排除绕
- **支付路径 CAS 化（v1.6 我方自查补漏，R15 同类、资金路径）**：`PaymentService.pay:129-134` 订单置 1 为读后写——`:99` 仅内存判断 `status != 0`，`WalletService.pay:66-69` 的条件更新只防扣成负数、不防同单重复扣款；并发双 pay 同一订单会双扣余额。改条件更新 `.eq(OrderMain::getStatus, 0)`，影响行数 0 抛冲突回滚扣款（事务内钱包扣款一并回滚）；并发用例：双 pay 同一订单仅扣款一次（复用 T4.2 模式）
- **pay 事务边界约束（v1.7 采纳审查精度 1）**：上述修法成立的前提是 `pay` 保持 `@Transactional`（REQUIRED）且 `walletService.pay` **不得**改成 `REQUIRES_NEW`——有人为「流水单独提交」会这么拆，一旦拆事务「冲突回滚扣款」失效，双扣会以「扣了钱但订单没付」的形式残留。写进 T3.2 实现注释
- **recharge 标注模拟充值（v1.7 采纳审查精度 2，二选一中取「标注」）**：`WalletService.recharge:51-59` → `change()` 无条件 `balance + N`、`bizNo=null`、无幂等键（`WalletController:37-40` 无防重），双击/重放凭空加余额。处置：接口与实现标注「**模拟充值，非真实资金**」即可，不加幂等键——理由：无真实资金流入、幂等键需前端传 requestId 超出范围、演示币双击无实质损失；**前置条件写死：将来接真实支付渠道前必须先加幂等键（客户端 requestId + 唯一约束）再上线**。至此交易域五个资金写入点状态明确：cancel/markAfterSale（CAS ✓）、approve/transit（CAS ✓，T4.2）、pay（CAS ✓，v1.6）、recharge（标注，v1.7）
**T3.3 `AdminOrderController` 直连 `OrderMainMapper` 收回 OrderQueryService**

### T4 售后域（依赖 T3.1）

**T4.1** aftersale 迁入新结构；`TicketStatus` 状态机进 domain（现有 `TicketStatus.target` 已是雏形，补枚举化与单测）
**T4.2** 审批单状态（PENDING/APPROVED/REJECTED/EXPIRED）进 domain + 守卫单测（v1.3 按 P0-2 重写：审查证实「requirePending 已有守卫」不成立）
- 并发改造：`approve` 改 CAS——`UPDATE chat_approval SET status='APPROVED', decided_at=NOW() WHERE approval_no=? AND status='PENDING'` 以影响行数判定；或 `SELECT ... FOR UPDATE`（现状 `findPending:106-110` 无锁，双击/多端并发可生成两张工单）
- 过期落库改造：`requirePending:116-119` 先写 EXPIRED 再抛 `BizException`（extends RuntimeException），随 `@Transactional` 整体回滚，EXPIRED 永远落不了库——过期写库移出主事务（`REQUIRES_NEW`）或由定时任务扫描
- 两条用例（先写必红、修复后转绿）：① 双线程并发 approve 同一 approvalNo 仅一次成功；② 过期审批单处理完成后库中状态 = EXPIRED **且用户提示语为「审批单已过期，请重新发起」**（v1.8 补：修好落库后第二次点击会先命中「已处理」分支——requirePending 需把过期判断前置或按状态分支提示语，否则 User Story「明确提示已过期」退化成无指向的「已处理」；提示语与状态双断言，防「状态对、话不对」）
- 退款幂等（v1.4 并入 N4，资金路径；v1.5 补实施注意 3 条）：`RefundService.refund:54-57`（**mall 域**；审查二轮仅给行号 `:63-70` 系行号偏差，实际方法起于 `:54`、幂等读-判-写在 `:56-57`，包路径为本次核实补充）幂等靠无锁读-判-写、`refund_record.ticket_no` 仅普通索引（init.sql:352，无 uk_ticket）、`TicketService.transit:115-128` 内存判断后 `updateById` 无 CAS——并发退款可双加钱。改造：`refund_record` 加 `UNIQUE KEY uk_ticket (ticket_no)`；`transit` 改条件更新 `where id=? and status='<期望态>'`；用例③双线程并发退款同一工单 → 退款单 1 条、钱包只加一次
- 实施注意（v1.5 采纳审查三条，均已核实）：
  1. `refund_record` 是 `CREATE TABLE IF NOT EXISTS`（init.sql:339）——新环境建表即含 uk_ticket，**存量环境需 ALTER 并先查重**（`SELECT ticket_no, COUNT(*) ... HAVING COUNT(*)>1`）；当前 `sql/demo-data.sql` 0 处退款单 INSERT（实测），现在加零风险
  2. `refund` 是 `@Transactional` 失败整体回滚、不留残行（:72-83 无 FAILED 写入，`FAILED` 仅存在于 DDL 注释），`byTicket` 查不到 → 重试新插安全；**将来补 FAILED 分支必须复用同一行（PENDING→重试→SUCCESS），不得再插新行**，否则唯一键会挡住合法重试——写进 T4.2 实现注释
  3. 同表第二写入方 `PaymentService.refundOnCancel:51-77`（取消订单退款，`ticket_no` 合成 `CANCEL-<orderNo>`，靠 `pay_record` CAS SUCCESS→REFUNDED :55-58 防重，本身安全）：改 `refund_record` 结构时该路径一并回归；同一订单不可二次取消（订单 CAS :138-141 拦截），合成 ticket_no 不会撞 uk_ticket

### T5 Agent 工具层（依赖 T2.3——sink 先有归处）

**T5.1 ToolRuntime**（v1.2：R1 已验证关闭，主路径敲定）
- `modules/agent/application/ToolRuntime.java`：userId / sessionId / **messageId**（v1.3 采纳审查建议：AI 消息落库后传入，`agent_tool_log.message_id` 列已有，把工具调用与具体答复串起来）/ FrameSinkPort（D23）/ citations 收集 / tracer
- 通道（D16 v1.11）：回复引擎每轮构建 `RunnableConfig`（metadata 携带 ToolRuntime）→ `agent.call(input, config)`；编排层不持有 ToolRuntime，只经 conversation 自有接口回填，避免 conversation→agent→conversation 环。工具方法签名加 `ToolContext` 参数，经 `ToolContextHelper.getMetadata(toolContext, "runtime", ToolRuntime.class)` 读取；`messageId` 由 `ToolAuditLinker` 在 AI 答复落库后回填（成功/降级两路径）。
- 已验证事实：agent-framework 1.1.2.0 的 AgentToolNode 构造 ToolContext 时注入 `_AGENT_STATE_` / `_AGENT_CONFIG_` / `_AGENT_STATE_FOR_UPDATE_`；Spring AI 只自动填充 `ToolContext` 类型参数（不暴露给 LLM），**不支持纯 `Map<String,Object>` 参数**；citations 收集器按引用传递可变对象，天然线程安全
- 原 v1.1 退路 A（wrapper agent）/ 退路 B（ThreadLocal 保底）作废，仅作决策记录保留
**T5.2 四个 Tools 类改显式注入；删除 `AgentContext`**
- 验收：`grep AgentContext` 清零；`clear()` 隐患随之消灭
**T5.3 工具审计落库**（v1.3 按 P0-3 修正：表已存在）
- 实测：`agent_tool_log` 已建于 `sql/init.sql:274-287`（session_id/message_id/tool_name/arguments/result/success/cost_ms），全项目 0 处 Java 引用——本包是「**接线 + 补列**」，不是新建表
- `ALTER TABLE agent_tool_log ADD COLUMN trace_id VARCHAR(64) NULL, ADD KEY idx_trace (trace_id)`（现有表无 trace_id）
- `AgentToolLogMapper` + ToolRuntime 统一埋点；利用已有 `message_id` 列串联工具调用与答复
- 验收：每次工具调用有审计记录；traceId/messageId 非空可查

### T6 知识库域（依赖 T1，摩擦最小放一期最后）

**T6.1 DocumentIndex**（v1.3 按 P2-14/P1-11 修正）
- `modules/knowledge/domain/port/DocumentIndex.java`：幂等 `replace(docId, chunks)` / `delete(docId)`；MySQL/ES/Milvus 三存储组合为其 implementation
- 收编：`KbIngestService:70-73/107-110`、`KbService.delete:220-227`；`KbFailureService:44-50` 是重试编排而非存储清理，**移至 T6.2**（审查归类修正）
- 一致性语义（v1.3 升级，R5 配套）：三存储跨事务双写窗口**无法靠统一顺序消除**（`KbService.delete` 的 @Transactional 内直调 Milvus/ES，回滚不对称）——删路径改「先标记不参与检索 → 异步删外部 → 删元数据」，失败留孤儿清理任务（复用 `MilvusVectorStore.deleteByDocument` 幂等能力）；写路径失败留 PENDING 由 IngestRecovery 重放（与 T6.2 合流）
- 验收：三存储清理只有一处代码；重入测试（内存 adapter）通过；删除中断后重放不残留孤儿
**T6.2 IngestRecovery 收口**
- listener/recoverer/DLQ/失败表/sweep/job 六类职责归一为 IngestRecovery module；错误文案统一（v1.3 修正计数：实为 **2 套**——`KbIngestService:135 friendlyError` 与 `KbIngestRecoverer:50/58 rootMessage`+`trim`；trim 是通用截断工具非文案）；`KbFailureService.retry` 编排一并纳入
- 验收：故障语义单点；"重试耗尽→DLQ→手动重试→再失败"测试通过

## 7. 二期工作包（T7–T10；T10 并行）

### T7 上下文管线（依赖一期 T2/T5 完成）

**T7.1 异步摘要**（v1.3 按 D19 修正）：复用已有 `chat_session.ai_summary JSON`（init.sql:143，现存交接摘要 `{summary, at}`），约定 `{handoff:{...}, rolling:{...}}` 双 key 结构；每轮结束异步生成 rolling 摘要（对标 ConversationSummaryService）——**不新增 summary 列**
**T7.2 滑动窗口**（v1.3 补基线口径）：现状模型实际只见最近 **9 条**/每条 300 字（`AgentReplyEngine:105-114` 截断；`ChatService:90` 取 20 条是 DB 层口径），`history(sessionId, 20)` 改为"摘要 + 窗口"策略；对比压测以 9 条为基线
**T7.3 指代消解**：ConversationReferenceResolver，LLM 改写，失败回退原文
**T7.4 两路分离**：分类/审计用原文（classifierHistory），模型最后一条 user 消息替换为消解后问题
- 验收：含"它/这个"指代的对话正确检索到订单；审计记录保留原话

### T8 图路由 + 多 agent（依赖 T7——分类读消解后问题）

**T8.1 IntentClassifier**：九类 + 置信度 clamp + 失败兜底"其他"；`ChatClient` structured output（`IntentDecision(intent, confidence)`）；提示词含边界案例（按 CarePilot 业务微调：售后=换货/保修类，无维修）
- 九类→五档映射（D13）：物流+订单查询→业务档；退款退货+售后→退款档；投诉+人工→转人工档；闲聊+其他→脚本档；商品咨询→知识档（RAG 为主，商品查询工具兜底）
- 转人工优先级映射（D20）：`PRIORITY` key 换 `IntentLabel`——投诉 100 / 人工 90 / 退款退货+售后 50 / 商品咨询 30 / 其余 10；`reasonCode` 由分类结果映射写入，模型不再自由填；`TransferTools.transfer_human` 参数改 `escalate` 布尔（安抚后判断情绪激动 → 升 100），EMOTION 移出 PRIORITY
- 转人工逃生阀（v1.4 / D25，审查 N3）：`TransferTools` 基座工具挂所有档；脚本档关键词兜底直调转人工；验收含「mock 分类器强制抛异常时，『我要转人工』仍能完成转接」与「按钮转人工的优先级由服务端意图决定——前端 `chatApi.transfer(id)` 现恒传默认 OTHER=10（`api/index.js:121`），D20 生效后自然修复且前端零改动」
**T8.2 StateGraph 装配**（v1.3 补适配方式，审查 P2-16）：`classify_intent` → 五档条件边；启动打印图结构（Mermaid）核对；ReactAgent 挂载用框架自带 `ReactAgent$AgentToSubCompiledGraphNodeAdapter`（已验证 jar 内存在）——「agent 不是 NodeAction」的适配是本包主要工作量，不是一行 addNode
**T8.3 四个专家 agent 挂载**
- 查询 Agent ← OrderTools（查订单/物流/翻订单）
- 售后 Agent ← TicketTools + ApprovalService（挂起走审批单，不引入 checkpoint）
- 知识 Agent ← PolicyTools → RetrievalService（强证据回答 / 弱证据入池）
- 转人工 Agent ← TransferTools
- 各自独立 system prompt + 工具子集；模型可独立配置
**T8.4 脚本档**（v1.4 按 D25 修订）：闲聊/其他固定话术（零模型）；挂 `TransferTools` 基座 + 关键词兜底（「人工/客服/投诉/转人工」直调转人工逻辑，不走 LLM）；投诉档不在此档——走转人工 Agent：安抚话术 LLM 个性化生成 + transfer_human + 工单草稿（与 5.2 一致）
**T8.5 模型开关**：`afterdesk.agent.classifier-model`（v1.2 修正基名），缺省同款
- 验收（v1.3 修正，审查 P1-12）：全帧类型手测——按 `WsFrameType` 18 个常量列勾选表，覆盖 `ChatView.vue`（帧分发主战场，:209-295 共 15 个 case 分支）、`AgentDesk.vue`、`components/ChatStream.vue`（渲染组件）；闲聊消息零模型调用（看日志与审计）

### T9 低置信池闭环（依赖 T8 知识档）

**T9.1** 新表 `low_confidence_question`（问题、来源、证据置信度、信号、快照、会话）；弱证据落池
**T9.2** 审核 API + 管理页（复用 KbAdminController 风格）
**T9.3** 审核通过 → 生成知识文档 → 走既有摄取管道回写
- 验收：一条弱证据问题从落池到回写全链路走通

### T10 观测（无依赖，随时插队）

**T10.1** micrometer-tracing-bridge-otel + OTLP exporter
**T10.2** Langfuse 对接（自托管 or 云，实施前定）
**T10.3** TraceTagger：intent/confidence 写入 span attributes
- 验收：Langfuse 可见完整 trace 与成本

## 8. 里程碑与总验收

| 里程碑 | 内容 | 总验收 |
| --- | --- | --- |
| M1 一期完成 | T0–T6 | 基名统一（白名单外 grep 清零，D18）；会话状态机 10 边/6 事件三值语义 + 三层枚举拆分（D17/D21/D24）；accept/endByUser/requestHuman/approve/transit/pay CAS 化（R15/T3.2/T4.2/R17）；ThreadLocal 清零；ArchUnit 五条规则 + 负向演练红过一次（D22）；首批测试 ≥4 套；全站手测通过 |
| M2 二期完成 | T7–T10 | 图路由上线；闲聊零模型；弱证据闭环走通；Langfuse 可观测 |

## 9. 风险清单

| # | 风险 | 缓解 |
| --- | --- | --- |
| R1 | ~~ReactAgent 是否透传 ToolContext 未验证~~ | **已关闭（v1.2）**：字节码验证透传成立，主路径见 T5.1 / D16，退路作废 |
| R2 | 图路由后帧序列与前端兼容 | T8 上线前全帧类型手测；只新增帧类型不改语义 |
| R3 | 状态机收口遗漏隐藏写入点 | grep 口径按 D21 三层拆分：会话状态 29 处 / 6 文件（收编清单见 T2.1）+ 消息角色 4 处 + 身份角色 3 处（v1.4 修正原「33 处」混计口径）；ArchUnit R1 间接卡残留 |
| R4 | 迁移期新旧结构并存 | ArchUnit 按包前缀渐进生效，迁完一域锁一域 |
| R5 | 知识库三存储双写窗口 | 统一顺序只解决可读性，一致性靠**可补偿**（v1.3）：删路径先标记后异步删外部 + 孤儿清理任务；写路径失败留 PENDING 重放（T6.1/T6.2） |
| R6 | 意图分类增加一轮 LLM 调用的延迟 | 先观测（T10 提前），必要时分类与消解合并为单次调用 |
| R7 | 多 agent 并发消费同一审批单 | ~~requirePending 已有守卫~~（v1.3 审查证伪：读-判-写无 CAS，且 EXPIRED 写库随事务回滚）→ 按 T4.2 改造：条件更新 CAS + 过期落库独立事务 + 两条必红用例 |
| R8 | Langfuse 部署形态未定 | T10 实施前决策，不阻塞一期 |
| R9 | 更名波及外部存储标识（v1.1 新增）：Milvus collection 改名需重建集合并重灌向量（或旧数据迁移）；Redis 旧 key 在 TTL 内失效（幂等键窗口期内重复提交可能放行）；默认库名变更需新建库 | 当前无部署实例，T0 阶段执行零风险；若有环境存量数据：Milvus 走重灌、MySQL 保留原库名仅改默认值、Redis 等待 TTL 过期或手动清理 |
| R10 | T0 更名触动 OSS 实体资源与 SQL 初始化脚本（v1.3 新增）：demo-data.sql 10 处 Bucket URL、init.sql:4-5 库名、OssStorage prefix | init.sql / example yml / OssStorage 配置键纳入 T0.3；Bucket 域名入白名单（D18），Bucket 迁移另立项 |
| R11 | 构建卡点环境不一致：JAVA_HOME=JDK17 与 release 21 冲突，终端 mvn compile 实测失败（v1.3 新增） | T1.3 前置锁定 JDK 21；§11 checklist 第一条 |
| R12 | 审批单并发与过期事务回滚（v1.3 新增） | 见 R7 / T4.2 |
| R13 | conversation↔agent 模块双向依赖（v1.3 新增） | FrameSinkPort 下沉 domain（D23）+ slices 无环（D22 R0） |
| R14 | 意图九类与转人工五码双轨，投诉优先级可能静默降级为 OTHER=10（v1.3 新增） | D20 映射表 + 分类驱动 reasonCode |
| R15 | 状态写入的事务边界失配：accept/endByUser/requestHuman/approve/transit/pay 无 CAS、并发接管可双成功、并发退款/支付可双扣（v1.3 新增；审查发现 accept，回应补 endByUser/requestHuman，v1.4 并入 transit/approve，v1.6 自查补 pay） | 一律改条件更新，以影响行数判定成败（`cancelTransfer:97-102` 范式）；资金路径并发用例进 T3.2/T4.2 |
| R16 | 脚本档失能：分类器故障兜底"其他"全落脚本档、零工具 → 全站失去转人工能力（v1.4 新增，N3） | D25：TransferTools 基座工具挂所有档 + 脚本档关键词兜底；T8 验收含「分类器强制失败仍能转人工」 |
| R17 | 退款幂等缺口：RefundService 读-判-写 + refund_record 无 ticket_no 唯一键 + transit 无 CAS → 并发退款双加钱（v1.4 新增，N4，资金路径） | 并入 T4.2：uk_ticket 唯一键 + transit 条件更新 + 并发退款用例 |

## 10. 术语表（建议同步建 `GLOSSARY.md`）

会话状态机 · 档位（五档） · 专家 agent · 审批单 · 低置信池 · 上下文管线 · TurnOrchestrator · ToolRuntime · FrameRouter · DocumentIndex · IngestRecovery · 两路分离 · seam · deep module

## 11. 开工前 checklist（v1.9 拆两段：前置项 vs 随票完成项——拆分评审 D4：原版把「archunit 进 pom」列为 T0 前置，但 archunit 规则依赖 04 的骨架、pom 会被 03 改名，按字面执行 T0 永远开不了工）

**前置段（动 T0.1 前必须完成）**：

- [ ] 终端 `mvn -B -DskipTests compile` 通过（先修 JDK 21 环境，R11）——当前实测失败
- [ ] **测试基建就位（T1.4，前置到 02 票）**：Testcontainers MySQL + RabbitMQ + application-test.yml 显式覆盖数据源 + test-schema.sql 派生（无库级语句）+ 慢用例隔离；验收 = 干净机器 verify 一次跑通且开发库行数不变
- [ ] T0 白名单成文（D18）：`sql/`、`index.html`、`application-local.example.yml` 补入 T0 清单；验收命令用 `git grep`（对未跟踪目录免疫）并排除 demo-data 存量 URL
- [ ] T2.1 转移表定版 10 条边 / 6 事件三值语义（D17/D24，v1.5 修正原「9 条边」M3）——本文档已定版
- [ ] `agent_tool_log` 按「已有表接线 + 补 trace_id」处理（T5.3）——本文档已定版
- [ ] 转人工优先级映射表定版（D20）——本文档已定版

**随票完成段（不阻塞 T0，对应票面验收）**：

- [ ] `archunit-junit5` 进 pom + 故意违规演练见过一次红灯（D22）→ **随 04 票**
- [ ] approve/transit/pay CAS + 三条必红用例（状态与提示语双断言）→ **随 09 票**；pay CAS → **随 08 票**（v1.6 自查补漏）

**v1.4 增补（审查 v1.1 二轮 N1–N4，本文档层已定版，实施时对照）**：

- [x] N1 转移表三值语义（D24：MOVED/UNCHANGED/REJECTED）——已定版，实施按 T2.1/T2.2（24 组合 = 10+5+9）
- [x] N2 关闭事件合并（D17：SESSION_CLOSED 单事件 + WAITING 自环，10 边/6 事件）——已定版
- [x] N3 转人工逃生阀（D25：TransferTools 基座 + 关键词兜底；兜底改落知识档不采纳，理由见 D25）——已定版，实施按 T8.1/T8.4
- [x] N4 退款幂等（R17：uk_ticket + transit 条件更新 + 并发用例）——已列入 T4.2，随 T4 实施
