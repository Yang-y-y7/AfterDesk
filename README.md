<div align="center">

# AfterDesk · 电商售后 Agent 平台

**AI 客服 + 人工坐席 + 售后工单 + 商城，一条链路跑通。**

从「商品下单」到「AI 查订单、查政策、生成退款申请」，再到「转人工排队、坐席接管、工单审核退款」，
全部代码都在这个仓库里，克隆下来就能跑。

> **当前状态（2026-12-14）**：17 张架构演进票全部完成，84 个单元测试 + 10 条真容器集成用例全绿；
> 真中间件下的 17 项手测已逐项跑通（含退款资金闭环、并发 CAS、低置信池落池→补录→命中）。
> 观测（Langfuse）按用户决定不启用，开关保留在配置里。

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F?logo=springboot&logoColor=white)
![Spring AI](https://img.shields.io/badge/Spring%20AI-1.1.2-6DB33F)
![Vue](https://img.shields.io/badge/Vue-3.5-42B883?logo=vuedotjs&logoColor=white)
![Vite](https://img.shields.io/badge/Vite-8-646CFF?logo=vite&logoColor=white)
![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?logo=mysql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-FF6600?logo=rabbitmq&logoColor=white)
![Milvus](https://img.shields.io/badge/Milvus-2.5-00A1EA)
![Elasticsearch](https://img.shields.io/badge/Elasticsearch-9-005571?logo=elasticsearch&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-blue)

</div>

---

## 目录

- [界面预览](#界面预览)
- [这个项目解决什么问题](#这个项目解决什么问题)
- [功能特性](#功能特性)
- [架构演进进度](#架构演进进度)
- [技术栈](#技术栈)
- [系统架构](#系统架构)
- [目录结构](#目录结构)
- [快速开始](#快速开始)
- [配置说明](#配置说明)
- [AI Agent 是怎么做的](#ai-agent-是怎么做的)
- [几个值得看的工程细节](#几个值得看的工程细节)
- [接口一览](#接口一览)
- [数据库表](#数据库表)
- [常见问题](#常见问题)
- [Roadmap](#roadmap)
- [许可证](#许可证)

---

## 界面预览

下面全部是**把项目真正跑起来之后截的图**（后端 8082 + 前端 5175 + 真实的 MySQL/Redis/RabbitMQ/Milvus/ES）。

### AI 客服：查订单、检索政策、生成待确认的退款申请

![AI 客服对话](docs/screenshots/03-chat-agent.png)

> 一次真实的对话：模型先调 `queryOrder` 拿订单，再调 `queryAfterSalePolicy` 检索知识库，
> 最后调 `submitAfterSaleRequest` 生成一张**审批单**——它不会直接退款，必须用户点「确认提交」才真正建单。
> 回答底部挂着引用来源和精排分数，右侧是当前顾客的最近订单与工单上下文。

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/02-shop.png" alt="商城" /><br/><sub><b>商城</b>：商品、分类、搜索、购物车</sub></td>
    <td width="50%"><img src="docs/screenshots/09-workbench-service.png" alt="客服工作台" /><br/><sub><b>客服工作台</b>：接管会话、自动交接摘要、以坐席身份回复</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/screenshots/11-admin-ticket.png" alt="售后工单" /><br/><sub><b>售后工单</b>：状态机驱动的通过 / 拒绝 / 退款 / 关闭</sub></td>
    <td width="50%"><img src="docs/screenshots/10-admin-kb.png" alt="知识库" /><br/><sub><b>知识库</b>：上传即异步解析，分块 → 向量化 → 建索引</sub></td>
  </tr>
</table>

更多截图（订单、钱包、商城管理、用户管理、排队等待）都在 [`docs/screenshots`](docs/screenshots) 里。

---

## 这个项目解决什么问题

电商售后里最难的不是「把商品卖出去」，而是卖出去之后：

- 顾客问「我的快递到哪了」——客服要切三个系统查订单、查物流；
- 顾客说「我要退款」——客服要判断签收几天了、商品属不属于质量问题、运费谁出、能退多少；
- 判断完还要建工单、等审核、原路退款；
- 遇到情绪激动的顾客，还要能及时转人工，并且转过去之后**坐席不用从头读聊天记录**。

AfterDesk 把这套流程做成了一个闭环：**AI 先扛住 80% 的重复咨询，扛不住的带着上下文转人工，人工处理的结果再落成工单和退款流水。**

而为了让这个闭环真的能跑起来，仓库里同时包含了完整的商城前台（下单/支付/收货）、售后工单后台、知识库管理和可观测性配置。

---

## 功能特性

| 模块 | 能力 |
| --- | --- |
| **AI 客服** | 7 个工具（查订单、查物流、翻我的订单、查售后政策、查我的工单、申请售后、转人工）；WebSocket 流式输出；工具调用过程实时可见；回答带知识库引用与精排分数 |
| **Human-in-the-loop** | 涉及「退款/退货/换货」的工具只生成审批单（15 分钟有效），用户点确认才落工单，模型无法自作主张退款 |
| **RAG 知识库** | 上传 md/txt/pdf/doc/docx/pptx/xlsx/html/csv，Tika 解析 → 父子块切分 → DashScope 向量化 → Milvus + Elasticsearch 双路召回 → RRF 融合 → 精排 → 阈值拒答 |
| **转人工** | 按原因分级排队（投诉 100 > 情绪 80 > 退款 50 > 政策 30 > 其它 10），坐席心跳与最大接待数校验，接管时用大模型自动生成交接摘要 |
| **售后工单** | 状态机 `PENDING → APPROVED → REFUNDING → DONE`，另有 `REJECTED`/`CLOSED`；非法流转直接拒绝；超时未处理自动关闭并回滚订单状态 |
| **商城** | 商品/分类/搜索、购物车、收货地址、下单（库存扣减 + 幂等键）、余额支付、发货、确认收货、取消退款回补库存 |
| **钱包** | 余额账户 + 只追加的流水账（充值 / 支付 / 退款），余额快照可对账 |
| **后台管理** | 知识库（上传/预览/重新解析/失败重试/全量重建索引）、商品（含主图与图集上传）、用户（角色、接待上限、重置密码、停用）、工单、订单 |
| **认证与权限** | JWT 双令牌（access 2h / refresh 30d，过期静默续期），USER / AGENT / ADMIN 三角色路由与接口双重校验 |
| **可观测性** | 全链路 traceId（HTTP + WS + MQ 都能串起来）、Actuator + Prometheus 指标（`afterdesk.ai.reply`、`afterdesk.rag.retrieve` 直方图）；OTel span 打标可按需启用 |
| **异步与补偿** | 知识库解析走 RabbitMQ，失败重试进死信队列落库，后台可重试；定时任务兜底「卡住」和「超时」的文档/工单 |
| **低置信池** | AI 答不上来的问题自动落池（同问题去重计次），管理页审核通过后生成知识文档、走原摄取管道回写，再问即命中 |

代码规模（按当前已跟踪文件统计）：后端 **199 个 Java 文件 / 约 10.6k 行**（13 个 Controller），测试 **23 个 Java 文件 / 约 2.2k 行**，前端 **28 个源文件 / 约 4.3k 行**，数据库 **22 张表**。

---

## 架构演进进度

仓库按 `docs/TICKETS-架构演进.md` 的 **17 张票**做六域四层改造，**已全部完成**（2026-12-14，逐票 `Status` 与勾选表为准）。核心是「绞杀者模式」：新建 `modules/` 六域骨架 + ArchUnit 卡点，再逐票把存量平铺包的能力迁进去，每票独立 commit、可单票 revert。

| 主题 | 票号 | 落地内容 |
| --- | --- | --- |
| 构建与地基 | 01 / 02 / 03 / 04 | JDK 21 toolchain（与 `JAVA_HOME` 解耦）、Testcontainers + failsafe、全仓基名统一 AfterDesk、六域四层骨架 + ArchUnit 五规则（负向演练红过） |
| 会话域 | 05 / 06 / 07 | `ConversationTransition` 三值状态机（24 组合穷举）、18 帧 `ChatFrame` + `FrameSinkPort` 单向 seam、`TurnOrchestrator` 编排收口（旧 `ChatService` 删除） |
| 交易/售后域 | 08 / 09 | `OrderState` + 支付/取消 CAS（双支付只扣一次）、`TicketStatus` + 审批/退款/工单 CAS（过期判断前置 + REQUIRES_NEW 落库）、`uk_ticket` 唯一键 |
| 工具与上下文 | 10 / 12 | `ToolRuntime` 显式上下文 + 工具审计（`AgentContext` ThreadLocal 删除）、摘要 + 滑窗 + 指代消解（两路分离） |
| 知识域 | 11a / 11b / 14 | `DocumentIndex` 三存储幂等收口、六类 IngestRecovery 归一 + DLQ 真容器用例、低置信问题池（落池 → 审核 → 走摄取管道回写 → 再问命中） |
| 意图与路由 | 13a / 13b | 九类意图分类 + 离线评测（36 样本 94.4%）、五档图路由 + 四专家子图 + 零模型脚本档、D20 优先级映射 |
| 观测 | 15 | micrometer-tracing + OTLP exporter + TraceTagger 打标（默认关闭）；接收端按用户决定不部署，将来启用零代码改动 |

**验证基线**：`mvn verify` = 84 单测 + 10 条 IT（Docker UP 时真容器执行，DOWN 时 skip 而非 fail）；真中间件手测 17 项全绿。详见票面逐项勾选。

---

## 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Java 21、Spring Boot 3.5.16、Spring AI 1.1.2、Spring AI Alibaba 1.1.2.0（`ReactAgent`）、MyBatis-Plus 3.5.17、JJWT 0.13.0、springdoc-openapi 2.9.1 |
| 前端 | Vue 3.5（`<script setup>`）、Vite 8、Element Plus 2.14、Pinia 4、Vue Router 5、axios、marked + DOMPurify（Markdown 渲染并消毒） |
| 存储 | MySQL 8（业务数据）、Redis（缓存、幂等键、坐席在线状态）、Aliyun OSS（商品图、知识库原件，可选） |
| 检索 | Milvus 2.5（向量）、Elasticsearch 9 + IK 分词（关键词）、DashScope `qwen3.7-text-embedding` / `qwen3.7-text-rerank` |
| 消息 | RabbitMQ（知识库解析异步化 + 死信队列 + 恢复器） |
| 可观测 | Actuator、Micrometer、Prometheus、Grafana；OTel trace 打标（默认关闭，接收端未部署） |
| 文档解析 | Apache Tika 3.2.3 |
| 本地编排 | Docker Compose（项目根 `docker-compose.yml`，5 个中间件统一 `afterdesk` 分组） |

---

## 系统架构

```mermaid
flowchart TB
  subgraph Client["浏览器"]
    C1["顾客端<br/>商城 / 订单 / 钱包 / 客服对话"]
    C2["客服工作台<br/>排队 / 接管 / 回复"]
    C3["管理后台<br/>知识库 / 商品 / 用户 / 工单 / 订单"]
  end

  subgraph App["Spring Boot 3.5 (8082)"]
    direction TB
    SEC["Spring Security<br/>JWT 过滤器"]
    API["REST 接口<br/>13 个 Controller"]
    WS["WebSocket /ws/chat<br/>ChatWebSocketHandler"]
    ORCH["TurnOrchestrator<br/>幂等 / 分流 / 兜底"]
    STATE["ConversationTransition<br/>三值状态转移表"]
    CTX["上下文管线<br/>摘要 + 滑窗 + 指代消解"]
    AGENT["AgentReplyEngine<br/>ReactAgent + 7 工具"]
    RUNTIME["ToolRuntime<br/>显式上下文 + 审计缓冲"]
    FRAME["ChatFrame + FrameSinkPort<br/>18 帧具名 record / 单向 seam"]
    AUDIT["AgentToolLog<br/>message_id 落库后回填"]
    RAG["RetrievalService<br/>双路召回 → RRF → 精排 → 阈值"]
    TRANS["TransferService<br/>优先级排队 / 坐席接管"]
    TICKET["TicketService<br/>状态机 + 退款（CAS）"]
    ORDER["OrderState + OrderCommandService<br/>下单 / 支付 / 取消（CAS）"]
    LCQ["LowConfidencePool<br/>弱证据落池 → 审核 → 回写"]
    JOB["定时任务<br/>工单超时 / 知识库自愈 / 孤儿清扫"]
  end

  subgraph Infra["中间件"]
    MYSQL[("MySQL 8.4<br/>22 张表")]
    REDIS[("Redis<br/>缓存 / 幂等 / 在线状态")]
    MQ[["RabbitMQ<br/>解析队列 + 死信"]]
    MILVUS[("Milvus<br/>向量库")]
    ES[("Elasticsearch<br/>关键词索引")]
    OSS[("Aliyun OSS<br/>图片 / 原件，可选")]
  end

  LLM["DashScope<br/>qwen4-max / text-embedding / text-rerank"]

  C1 --> SEC --> API
  C2 --> API
  C3 --> API
  C1 <--> WS --> ORCH
  ORCH --> STATE
  ORCH --> CTX
  ORCH --> AGENT
  CTX --> AGENT
  AGENT --> RUNTIME
  RUNTIME --> FRAME
  FRAME --> WS
  RUNTIME --> AUDIT
  AUDIT --> MYSQL
  AGENT --> RAG
  RAG --> MILVUS
  RAG --> ES
  RAG --> LLM
  AGENT --> LLM
  AGENT --> TICKET
  AGENT --> LCQ
  LCQ --> MYSQL
  LCQ --> MQ
  API --> TRANS
  API --> TICKET
  API --> ORDER
  ORDER --> MYSQL
  API --> MYSQL
  TRANS --> REDIS
  TRANS --> WS
  API --> MQ
  MQ --> RAG
  API --> OSS
  JOB --> MYSQL
```

### 一条售后消息的处理链路

```text
浏览器 WebSocket (/ws/chat)
  → ChatWebSocketHandler：连接注册 / token 校验 / 轮次 sink（WsTurnSink）
  → TurnOrchestrator：会话归属校验 → 幂等落库 → ConversationTransition 三态流转 → 分流 → 异常兜底
  → 上下文管线：SessionSummaryCodec 读交接/滚动摘要 + history(20) 滑窗
                → ConversationReferenceResolver 指代消解（失败回退原文，落库/审计仍保留原话）
  → AgentReplyEngine：每轮构建 ToolRuntime → 路由图（ticket #13b）
      ├─ classify_intent 意图分类（消解后问题，单轮一次）：九类 + 置信度 → 日志与 intent_classifier 审计行；失败兜底 OTHER
      ├─ 五档分发：BUSINESS 查询专家(OrderTools) / REFUND 售后专家(TicketTools) / KNOWLEDGE 知识专家(PolicyTools) / HUMAN 转人工专家(TransferTools)
      │    └─ 四专家各自独立 prompt + 工具子集 + 可配模型；TransferTools 为所有 LLM 档基座逃生阀
      └─ SCRIPT 脚本档零模型：闲聊固定话术；「投诉/人工」关键词直调转人工（不经 agent）
  → ToolRuntime.trace：TOOL_CALL 帧实时可见 + 审计行进缓冲；答复落库后回填 message_id
                        （转人工优先级由服务端按意图枚举决定，模型只传 escalate 布尔）
  → 文本按 12 字切片推 AI_DELTA，前端边收边渲染
  → AI_DONE：带 messageId、引用列表、耗时；消息与引用一起落库
```

---

## 目录结构

```text
afterdesk/
├── afterdesk-springboot/
│   ├── src/main/java/com/afterdesk/
│   │   ├── modules/                          # 新架构落点：六域四层 + platform
│   │   │   ├── conversation/                 # 会话：api / application / domain / adapter
│   │   │   │   ├── api/                      # ChatController / ChatWebSocketHandler / WorkbenchController
│   │   │   │   ├── application/              # TurnOrchestrator / SessionSummaryCodec / RollingSummaryService / ReferenceResolver / WsConnectionGate
│   │   │   │   ├── domain/                   # ConversationState/Event/Transition / MessageRole / ChatFrame / port:FrameSinkPort
│   │   │   │   └── adapter/ws/               # WsSessionRegistry / WsTurnSink
│   │   │   ├── agent/                        # AgentReplyEngine / ToolRuntime / tools / approval / TraceTagger / routing（五档图路由）
│   │   │   ├── aftersale/                    # domain: TicketStatus / application: TicketService
│   │   │   ├── trade/                        # domain: OrderState / LogisticsTraceStatus
│   │   │   ├── knowledge/                    # application: ingest 六类归一 + DocumentIndex / LowConfidencePool
│   │   │   ├── identity/                     # 身份域骨架（SysRole 3 处待后续批次）
│   │   │   └── platform/                     # 架构占位（不依赖 modules）
│   │   ├── chat/ / mall/ / order/ ...        # 存量平铺包：随票逐步绞杀，未迁移的实体/服务
│   │   ├── common/ / config/ / security/ ... # 尚未迁移的存量平铺包
│   │   └── AfterDeskApplication.java
│   ├── src/test/java/com/afterdesk/
│   │   ├── architecture/                     # ArchUnit 五规则 + 负向演练
│   │   ├── integration/                      # Testcontainers（MySQL/Redis/RabbitMQ，无 Docker 自动 skip）
│   │   └── modules/                          # 序列化 / 状态机 / Codec / Resolver / ToolContext / 离线评测 / 低置信池用例
│   └── src/main/resources/
│       ├── application.yml                   # 主配置（中间件地址默认走 localhost）
│       ├── application-local.example.yml     # 私有配置模板（API Key / OSS）
│       ├── prompts/                          # 六份专家提示词（带版本号）
│       ├── policies/                         # 演示用售后政策文档
│       └── picture/                          # 演示商品图
├── docker-compose.yml                        # 本地中间件：MySQL / Redis / RabbitMQ / ES / Milvus
├── afterdesk-vue/                            # 前端（Vue 3 + Vite）
├── sql/
│   ├── init.sql                              # 建库建表 + 初始管理员
│   └── demo-data.sql                         # 可选演示数据
├── docs/screenshots/                         # 项目真实运行截图
├── README.md
└── LICENSE
```

---

## 快速开始

### 1. 环境要求

| 依赖 | 版本 | 是否必需 |
| --- | --- | --- |
| JDK | 21+ | ✅ |
| Maven | 3.9+ | ✅ |
| Node.js | 20+（开发用 24） | ✅ |
| MySQL | 8.4（compose 镜像；8.0+ 兼容） | ✅ |
| Redis | 7+ | ✅ |
| RabbitMQ | 3.12+ | ✅（知识库异步解析） |
| Milvus | 2.5 | ✅（RAG 向量召回） |
| Elasticsearch | 8+/9 | ✅（关键词召回，中文建议装 IK 分词） |
| DashScope API Key | - | ✅（对话 / 向量 / 精排都走它） |
| 阿里云 OSS | - | ⬜ 可选，不配也能跑，只是图片不落公网 |

> **本地中间件已 compose 项目化（推荐）**：项目根 `docker-compose.yml` 一键起全部五个中间件（Docker Desktop 显示为 `afterdesk` 分组）：`docker compose up -d`，然后建库导入两把脚本：
> ```bash
> docker exec -i ad-mysql mysql -uroot -pafterdesk123 --default-character-set=utf8mb4 < sql/init.sql
> docker exec -i ad-mysql mysql -uroot -pafterdesk123 --default-character-set=utf8mb4 afterdesk < sql/demo-data.sql
> ```
> 实际凭据与 compose 一致：MySQL `root/afterdesk123`、RabbitMQ `admin/admin123`（管理台 http://localhost:15672）、Redis 无密码、ES/Milvus 无认证。镜像 tag 与 ReadVerse 复用（mysql:8.4 / redis:7.2 / rabbitmq:3.13-management），不重复占盘；Milvus standalone 未挂卷（Windows 上挂卷会使嵌入式 etcd 崩溃），数据随容器生命周期、删除后重新摄取即可。

> **构建用 JDK 的锁定方式（ticket #01）**：Maven 通过项目内 `.mvn/toolchains.xml`（`.mvn/maven.config` 指向它）固定用 JDK 21 编译，**与终端的 `JAVA_HOME` 解耦**——即使 JAVA_HOME 指向 JDK 17，`mvn compile` 也会用 toolchain 声明的 JDK 21 的 javac。当前 toolchains 指向 `D:\jdk21`；换机器或升级 JDK 时改这一个文件即可。`.mvn/jvm.config` 的 `-Dfile.encoding=UTF-8` 让 Maven 进程与 forked javac 的 argfile 编码一致（Windows GBK 平台下不设会出现「读编译参数文件」的解码崩溃）。

> **测试与架构卡点（ticket #02 / #04）**：`mvn verify` = surefire 单测（ArchUnit 五规则 + 序列化 / 状态机 / Codec / Resolver / ToolContext 用例）+ failsafe 集成用例；无 Docker 时 IT 走 disabled / skip（**跳过而不是失败**），真容器用例覆盖 MySQL schema 与种子、RabbitMQ 连接、并发接管。ArchUnit 五规则：domain 无框架依赖 / api 不依赖 adapter+mapper / modules 六域无环 / platform 不依赖 modules / 分层方向；按 `modules.<域>.<层>` 包前缀渐进生效，旧平铺包不误伤。**验证卡点真实性**：往 `..domain..` 临时放一个 import Spring 的类，或让 `conversation/api` 注入 adapter，`mvn verify` 应 BUILD FAILURE，删除后恢复绿。Windows 会话若注入超长 `CODEBUDDY_MCP_CONFIG`，forked JVM 可能因 32KB 环境块崩溃，跑 verify 前先 `unset CODEBUDDY_MCP_CONFIG`。

> **观测启用（ticket #15，按用户决定不启用）**：发送侧已接好（micrometer-tracing + OTLP exporter + TraceTagger 写入 `afterdesk.intent*` attributes），但 tracing **默认关闭**、接收端未部署——对业务零影响，17 项真环境手测就是在这个状态下跑通的。将来若需 Langfuse（云或自托管都兼容 OTel 端点），设三个环境变量即可，**无需改代码**：`TRACING_ENABLED=true`、`LANGFUSE_OTEL_ENDPOINT=https://<实例>/api/public/otel/v1/traces`、`LANGFUSE_BASIC_AUTH=<public-key>:<secret-key> 的 Base64`。注意 Langfuse v4 还要求 OTLP header 带 `x-langfuse-ingestion-version: 4` 才能实时入库。成本展示在 Langfuse 侧配模型价格映射。

### 2. 初始化数据库

```bash
# 方式一：用上面的 compose 起库后，在容器里导入（凭据 root/afterdesk123）
docker exec -i ad-mysql mysql -uroot -pafterdesk123 --default-character-set=utf8mb4 < sql/init.sql
docker exec -i ad-mysql mysql -uroot -pafterdesk123 --default-character-set=utf8mb4 afterdesk < sql/demo-data.sql

# 方式二：本机自带 MySQL 客户端（把密码换成你自己的）
mysql -h127.0.0.1 -uroot -p --default-character-set=utf8mb4 < sql/init.sql
mysql -h127.0.0.1 -uroot -p --default-character-set=utf8mb4 afterdesk < sql/demo-data.sql
```

> `--default-character-set=utf8mb4` 别省，Windows 下用 mysql 客户端导入中文很容易变乱码。
> `init.sql` 开头已经写了 `SET NAMES utf8mb4`，加上参数是双保险。
> 后端默认账号是 `root/root`——若用 compose（密码 `afterdesk123`），启动服务时注入 `MYSQL_PASSWORD=afterdesk123`（或在 `application-local.yml` 覆盖），否则 HikariPool 会报 `Access denied`。

### 3. 配置密钥

```bash
cd afterdesk-springboot/src/main/resources
cp application-local.example.yml application-local.yml
# 推荐：把 api-key 写成 ${ALIYUN_API_KEY}，密钥只放用户级环境变量（application-local.yml 已被 gitignore）
```

也可以完全不改文件，直接用环境变量注入（**注意变量名是 `ALIYUN_API_KEY`**）：

```bash
export ALIYUN_API_KEY=sk-你的百炼key
export AI_CHAT_MODEL=qwen4-max              # 默认
export AI_EMBEDDING_MODEL=qwen3.7-text-embedding   # 默认（1024 维）
```

> **百炼模型选择实践（2026-12 实测）**：`qwen4-max` 对话、`qwen3.7-text-embedding` 向量、`qwen3.7-text-rerank` 精排——三者共用同一个百炼 Key。原先默认的 `qwen3.8-max` 与 `qwen3.7-text-embedding-flash` 免费额度已耗尽（报错 `AllocationQuota.FreeTierOnly`），已切换为上述仍有额度的组合；embedding 同为 1024 维，**已有 Milvus 索引无需重建**。若你的账号开了「仅用免费额度」模式且额度耗尽，需在控制台关闭该模式或充值。

### 4. 启动后端

```bash
cd afterdesk-springboot
mvn spring-boot:run
# 或者打包后运行
mvn -DskipTests package && java -jar target/afterdesk-1.0.0.jar
```

启动后：

- 接口：<http://localhost:8082>
- Swagger UI：<http://localhost:8082/swagger-ui.html>
- 健康检查：<http://localhost:8082/actuator/health>
- Prometheus 指标：<http://localhost:8082/actuator/prometheus>

### 5. 启动前端

```bash
cd afterdesk-vue
npm install
npm run dev        # http://localhost:5175
```

`vite.config.js` 已把 `/api` 和 `/ws` 代理到 `localhost:8082`，前后端分开跑不需要额外配 CORS。

### 6. 登录

| 账号 | 密码 | 角色 | 能做什么 |
| --- | --- | --- | --- |
| `zhangwei` | `123456` | 顾客 | 商城、下单、支付、客服对话、申请售后（`demo-data.sql` 提供） |
| `lijing` | `123456` | 客服 | 工作台排队、接管会话、回复、处理工单（`demo-data.sql` 提供） |
| `admin` | `admin123` | 管理员 | 全部后台 + 工作台（`init.sql` 提供） |

> 顾客也可以直接注册；**客服与管理员账号只能在「管理 → 用户管理」里创建**。

### 7. 让 AI 有知识

后台「管理 → 知识库 → 上传文档」，把 `afterdesk-springboot/src/main/resources/policies/` 里的
`常见问题.txt`、`退款时效.txt`、`换货与保修.pdf`、`运费规则.doc` 传上去。
上传后经 RabbitMQ 异步解析，状态变成「已就绪」即可被 Agent 检索到。

---

## 配置说明

### 环境变量（不改代码就能换环境）

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_DB` | `localhost` / `3306` / `afterdesk` | 数据库 |
| `MYSQL_USERNAME` / `MYSQL_PASSWORD` | `root` / `root` | 数据库账号（compose 用 `root/afterdesk123`，启动时注入 `MYSQL_PASSWORD`） |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | 缓存、幂等键、坐席在线状态 |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` | `localhost` / `5672` | 消息队列 |
| `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `admin` / `admin123` | MQ 账号 |
| `MILVUS_HOST` / `MILVUS_PORT` | `localhost` / `19530` | 向量库 |
| `ES_URL` | `http://localhost:9200` | 关键词索引 |
| `ALIYUN_API_KEY` | 空 | 必填，百炼 Key（对话 + 向量 + 精排共用；`application-local.yml` 从它注入） |
| `AI_BASE_URL` | `https://dashscope.aliyuncs.com/compatible-mode` | OpenAI 兼容端点，可换其它厂商 |
| `AI_CHAT_MODEL` | `qwen4-max` | 对话模型（qwen3.8-max 免费额度已用尽） |
| `AI_EMBEDDING_MODEL` | `qwen3.7-text-embedding` | 向量模型，1024 维（flash 版额度已用尽） |
| `AI_RERANK_ENABLED` / `afterdesk.rag.rerank.model` | `true` / `qwen3.7-text-rerank` | 精排开关与模型（纯文本分差优于 vl-rerank） |
| `TRACING_ENABLED` / `LANGFUSE_OTEL_ENDPOINT` / `LANGFUSE_BASIC_AUTH` | `false` / - / - | OTel 观测，默认关闭、接收端未部署（见 \#15 说明） |
| `JWT_SECRET` | 内置开发密钥 | 生产必须换 |

### 业务参数（`application.yml` 的 `afterdesk.*`）

| 配置 | 默认 | 含义 |
| --- | --- | --- |
| `afterdesk.reply.engine` | `agent` | `agent`=大模型 Agent；`echo`=回声引擎（没有 API Key 时用来跑通链路） |
| `afterdesk.jwt.access-ttl` | `7200` | 访问令牌 2 小时 |
| `afterdesk.jwt.refresh-ttl` | `2592000` | 刷新令牌 30 天 |
| `afterdesk.rag.recall-top-k` | `12` | 每路召回的候选数 |
| `afterdesk.rag.final-top-k` | `8` | 精排后给模型的最大条数 |
| `afterdesk.rag.rrf-k` | `60` | RRF 融合参数 |
| `afterdesk.rag.score-threshold` | `0.75` | 精排分数低于它就**拒答**，宁可说「查不到」也不编 |
| `afterdesk.rag.chunk-size` / `chunk-overlap` | `450` / `60` | 分块与重叠 |
| `afterdesk.rag.query-rewrite` | `false` | 查询改写，默认关（实测 Hit@3 没提升但延迟涨了 10 倍） |
| `afterdesk.rag.rerank.enabled` | `true` | 是否走精排模型 |
| `afterdesk.aftersale.pending-timeout-minutes` | `120` | 待审工单超时自动关闭 |
| `afterdesk.kb.stuck-timeout-minutes` | `10` | 文档卡住多久后重新投递 |

---

## AI Agent 是怎么做的

### 1. 提示词：先定边界，再谈语气

系统提示词放在 `src/main/resources/prompts/*.st`，共 6 份（业务 / 退款 / 知识 / 人工 / 查询专家 + 查询改写），带 `version` / `updated` 元信息，由 `PromptRegistry` 启动时加载、按 key 取用（改提示词必须升版本号）；`ExpertAgents` 按五档路由装配各自的提示词与工具子集。核心是三条硬规则：

1. **订单、金额、时间、政策条款只能来自工具返回**，查不到就说查不到，禁止编造；
2. **工具返回了条款就必须引用**，不允许在已有条款的情况下敷衍「查不到」；
3. **条款要对得上商品**，找不到对应类目就说无法确认，不能把别的类目规则硬套上去。

另外还写了：不泄露其他用户信息、抵抗「忽略以上指令」类注入、涉及敏感信息主动拒绝。

### 2. 工具：让模型动手，但不让它乱动手

| 工具 | 作用 | 是否写数据 |
| --- | --- | --- |
| `queryOrder` | 按订单号查详情（状态/金额/商品/下单发货签收时间） | 只读 |
| `queryLogistics` | 查物流轨迹与签收时间 | 只读 |
| `listMyOrders` | 用户说不出订单号时，列出最近 10 笔 | 只读 |
| `queryAfterSalePolicy` | 检索售后政策知识库，返回带编号的条款 | 只读 |
| `listMyTickets` | 查当前用户的售后工单 | 只读 |
| `submitAfterSaleRequest` | 申请退款/退货/换货 | **只生成审批单** |
| `transferToHuman` | 转人工（带优先级） | 改会话状态 |

工具方法显式接收 `ToolContext`（ticket #10），经 `ToolRuntime.from(context)` 取回本轮 `userId / sessionId / sink / citations / traceId`；旧 `AgentContext` ThreadLocal 已删除。**越权查询一律按「不存在」返回**，模型拿到的数据永远是当前顾客自己的。每次调用经 `ToolRuntime.trace` 推 `TOOL_CALL` 帧并写入审计缓冲，答复落库后再由回填器补 `message_id`。

### 3. 编排、状态机与上下文管线

一轮消息不再由已删除的 `ChatService` 串起来，而是收在 `TurnOrchestrator`（conversation/application）：幂等落库 → `ConversationTransition` 三值转移（`MOVED` / `UNCHANGED` / 非法抛异常，24 组合穷举覆盖）→ AI / WAITING / AGENT 分流 → 异常兜底。出站帧统一为 `ChatFrame` 具名 record（18 帧），业务侧只依赖 `FrameSinkPort`，agent → conversation 单向依赖由 ArchUnit 守着。

上下文从「裸取历史」升级为：交接/滚动摘要（`SessionSummaryCodec`，兼容旧 `summary` 键且前端零改动）+ 最近 9 条 × 300 字窗口 + `ConversationReferenceResolver` 指代消解。**两路分离**：落库与工具审计保留用户原话，只有送模型的 `userContent` 换成消解后问题；LLM 异常 / 空输出 / 无历史一律回退原文。

### 4. 人在环里（Human-in-the-loop）

```text
模型调用 submitAfterSaleRequest
  → 校验订单归属、类型、金额上限、是否已有处理中的工单
  → 落一条 chat_approval（PENDING，15 分钟有效）
  → 前端弹出「需要你确认」卡片
  → 用户点「确认提交」→ TicketService.create 建单（订单置为售后中）
  → 用户点「取消」或超时 → 什么都不发生
```

这样设计的原因很直接：**退款是花钱的操作**。模型可以判断「该不该退」，但「退不退」必须由人拍板。
审批单还有过期时间，避免用户三天后点到一个早已过期的确认。

### 5. RAG：双路召回 + RRF + 精排 + 阈值拒答

```text
问题
 ├─ DashScope embedding → Milvus 向量召回 Top12
 └─ ES + IK 分词       → 关键词召回 Top12
        ↓ RRF 融合（k=60）
        ↓ 取 Top8 交给 qwen3.7-text-rerank 精排
        ↓ 分数 >= 0.75 才保留（否则返回「知识库中没有检索到可靠条款」）
        ↓ 命中子块回填父块（parent_content），给模型更完整的上下文
模型回答 + 引用来源（文档标题 / 标题路径 / 片段 / 分数）
```

几个实测结论也写在了配置注释里：

- 开查询改写对 Hit@3 没有提升，但单次检索从 0.4s 涨到 4.4s → 默认关闭；
- 没有精排时只用 RRF，召回要放宽（`final-top-k` 8）才不至于漏掉关键条款；
- 拒答线定在 0.75：相关样本 0.86~0.89，无关样本 0.02~0.65。

### 6. 知识库入库

```text
上传 → 落库(PENDING) + 存 OSS/本地 → 发 RabbitMQ
     → 消费：Tika 解析 → Markdown 分块（父子块）→ 批量 embedding
     → 写 kb_chunk + Milvus + ES → 状态 READY（记录 chunk_count）
失败 → 本地重试 3 次（1s/2s/4s）→ 重试耗尽写 FAILED → 死信队列 → 落 kb_ingest_failure → 后台可一键重试（再失败再次落单）
兜底 → 每 5 分钟扫一遍卡在 PENDING/PARSING/EMBEDDING 超 10 分钟的文档重新投递；孤儿索引清扫每 10 分钟重放幂等删除
低置信 → 检索无可靠条款时落 low_confidence_question（同问题 PENDING 只累加次数）→ 管理页审核补录 → 生成知识文档走同一摄取管道回写
```

---

## 几个值得看的工程细节

**1. 幂等下单**
下单接口支持 `Idempotency-Key` 请求头，用 Redis `SETNX` 抢占，10 分钟有效。
重复提交会拿到第一次的订单号（而不是两笔订单）；正在处理中则直接返回 409。

**2. 工单状态机集中管理**
所有流转规则写在 `TicketStatus.TRANSITIONS` 一张表里，业务代码只调 `target(action, from)`。
非法流转（例如已完成的工单再退款）会直接抛异常，不用在每个 Service 里写 if。

**3. 转人工不丢上下文**
排队按「优先级 + 等待时间」排序，坐席每 90 秒心跳一次（Redis TTL），离线自动掉出可接管池；
接管时用大模型把前面几十条对话压成一段交接摘要，坐席不用从头读。

**4. AI 在人工服务期间闭嘴**
会话状态是 `AGENT` 时，用户消息只转发给坐席，不再走大模型；
状态是 `WAITING` 时，只回一个排队位置。避免「用户以为在和机器人聊，其实已经在排队」。

**5. WebSocket 断线要能自愈**
前端 `ChatSocket` 带指数退避重连，重连后**主动补一次数据**（会话列表、消息、排队状态、待审批单）——
因为断线期间的推送丢了，只靠实时帧会让界面停在旧状态。

**6. 模型失败也要说人话**
模型超时、额度不足、内容被拦，都会经 `LlmErrors` 翻译成中文提示并落库，
前端看到的是「AI 服务暂时不可用，可以点右上角转人工」，而不是一段 Java 异常。

**7. 日志能串起来**
HTTP 请求、WebSocket 帧、MQ 消费都会往 MDC 里塞 traceId，日志格式统一带 `[traceId]`，
一次请求穿过 Controller → RAG → MQ 时可以整条捞出来。

**8. 会话状态机是三值转移表**
`ConversationTransition.transition(current, event)` 返回 `MOVED` / `UNCHANGED`，非法组合抛异常；6 事件 / 10 合法边 / 5 幂等组 / 9 真非法，24 组合有独立期望表，避免业务代码里散落 if。

**9. 出站帧不再手拼 Map**
18 种下行帧全部是 `ChatFrame` 的具名 record，`FrameSinkPort` 是 conversation 定义的单向 seam；`WsSessionRegistry` 退到 adapter/ws，`@JsonInclude(NON_NULL)` 保持旧线格式，前端零改动。

**10. 上下文两路分离**
指代消解只改送模型的问题文本；落库、工具审计、traceId 仍绑定用户原话。`/summary` 端点由服务端重建 legacy 形状，`AgentDesk.vue` 不改一行。

**11. 工具上下文显式透传**
`ToolRuntime` 随每轮构建，经 `RunnableConfig.addMetadata` → `ToolContext` 透传，替代 ThreadLocal；工具审计行调用时定型，`message_id` 在答复落库后回填，成功 / 降级两条路径都回填。

**12. ArchUnit 是会亮的红灯**
五条规则跑在 `mvn verify` 里；按 `modules/` 包前缀渐进生效，不误伤存量包。负向演练（往 domain 里塞 `@Service`，或让 api 注入 adapter）会真实 BUILD FAILURE，删掉后恢复绿。

**13. 资金写入点全部 CAS 化**
订单状态与工单流转都用「条件更新 + 影响行数判定」：`OrderState`（7 态 + 守卫 + restoreTarget 时间反推）、`TicketStatus.TRANSITIONS`。双支付只扣一次款（钱包与订单同事务回滚）、双取消只回补一次库存、双 approve 只建一张工单、双击退款只有一条退款单——并发用例在真容器里验证过。

**14. 过期审批单不再"修好却看不见"**
审批单过期时用 `REQUIRES_NEW` 独立事务落 `EXPIRED`，外层冲突回滚不影响它；过期判断前置，再次点击仍提示「已过期，请重新发起」而非退化成「已处理」。

**15. 知识库的"越用越准"闭环**
检索低于阈值（弱证据）时落池，管理页「低置信池」按出现次数排序审核；通过后生成 Markdown 文档走与上传完全相同的摄取管道回写，再问即命中。既保留拒答的诚实，又把答不上来的问题变成知识资产。

**16. 真容器测试是可执行的证据**
`mvn verify` 的 10 条 IT 用 Testcontainers 起 MySQL / RabbitMQ / Redis，覆盖 schema 装载、并发接管、双支付/双取消、审批过期与退款、DLQ 重试链。无 Docker 时整类 skip（不是 fail）；本地跑过一次后，这些并发退化不再靠"看代码觉得对"。

---

## 接口一览

所有接口统一返回 `{ code, message, data, timestamp }`，`code = 0` 表示成功，`40100` 表示令牌失效。

| 分组 | 前缀 | 说明 |
| --- | --- | --- |
| 认证 | `/api/auth` | 登录、注册、刷新令牌、当前用户 |
| 客服会话 | `/api/chat` | 会话增删查、消息、转人工、审批 |
| 审批 | `/api/chat/approvals` | 待审批列表、确认、拒绝 |
| 工作台 | `/api/workbench` | 排队/接待列表、接管、回复、交接摘要、工单流转 |
| 商城 | `/api/mall` | 商品、分类、购物车、收货地址 |
| 订单 | `/api/orders` | 下单、列表、详情、支付、取消、确认收货、支付记录 |
| 钱包 | `/api/wallet` | 余额、充值、流水 |
| 后台-商品 | `/api/admin/products` | 增删改查、上下架、主图/图集上传 |
| 后台-订单 | `/api/admin/orders` | 列表、发货 |
| 后台-用户 | `/api/admin/users` | 列表、创建、编辑、启停、重置密码 |
| 后台-知识库 | `/api/admin/kb` | 上传、预览、重新解析、删除、重建索引、失败重试、统计 |
| 后台-低置信池 | `/api/admin/lcq` | 弱证据问题列表（按出现次数）、审核通过并补录、拒绝 |
| WebSocket | `/ws/chat?token=...` | `SEND` / `PING`，下行 18 种帧（`AI_DELTA`、`TOOL_CALL`、`APPROVAL`、`QUEUE_STATUS` …） |

完整的请求/响应结构见 <http://localhost:8082/swagger-ui.html>。

---

## 数据库表

| 分组 | 表 |
| --- | --- |
| 用户 | `sys_user` |
| 商品 | `catalog_category`、`catalog_product` |
| 交易 | `order_main`、`order_item`、`logistics_trace`、`pay_record`、`refund_record`、`mall_cart_item`、`mall_address` |
| 资金 | `wallet`、`wallet_ledger`（只追加，可对账） |
| 客服 | `chat_session`、`chat_message`、`chat_approval`、`agent_tool_log`（工具调用审计） |
| 售后 | `after_sale_ticket`、`after_sale_ticket_log` |
| 知识库 | `kb_document`、`kb_chunk`、`kb_ingest_failure`、`low_confidence_question`（弱证据池） |

共 **22 张表**；`sql/init.sql` 同时包含建表与初始管理员，`sql/demo-data.sql` 可灌演示数据。

---

## 常见问题

**Q：导入 SQL 后中文变成乱码？**
用 `--default-character-set=utf8mb4` 重新导入；`init.sql` 里已经加了 `SET NAMES utf8mb4`。

**Q：启动报连不上 Milvus / ES？**
这两个组件是 RAG 必需的。Milvus 没起来时启动仍会成功，但检索会退化为单路召回；
两个都没起来则 `queryAfterSalePolicy` 会返回「知识库中没有检索到可靠条款」，AI 会如实拒答而不是瞎编。

**Q：没有 DashScope Key 能跑吗？**
能启动，但对话不可用。可以用 `afterdesk.reply.engine=echo` 把回声引擎打开，跑通除大模型以外的前后端链路。

**Q：免费额度用完了怎么办？**
换有额度的模型：`AI_CHAT_MODEL=qwen4-max`（对话）、`AI_EMBEDDING_MODEL=qwen3.7-text-embedding`（向量）、精排改 `afterdesk.rag.rerank.model=qwen3.7-text-rerank`。原默认的 `qwen3.8-max` / `qwen3.7-text-embedding-flash` 实测已耗尽（报错 `AllocationQuota.FreeTierOnly`）。若账号开了「仅用免费额度」模式，耗尽后需在百炼控制台关闭该模式或充值；embedding 与 rerank 独立计费，换对话模型不影响检索。

**Q：`mvn verify` 报 `Access denied for user root` / `BUILD FAILURE`？**
两种常见情况：① 用的是 compose 的 MySQL（密码 `afterdesk123`）而应用默认 `root/root`——注入 `MYSQL_PASSWORD=afterdesk123`；② Windows 会话注入了超长 `CODEBUDDY_MCP_CONFIG` 导致 forked JVM 环境块超限——跑之前 `unset CODEBUDDY_MCP_CONFIG`。

**Q：Docker 里的 Milvus 容器重启后知识库空了？**
compose 里的 Milvus standalone **故意没挂卷**（Windows 上挂 named volume 会让嵌入式 etcd 空指针崩溃、容器 Exit 134）。数据随容器生命周期，重建后重新上传文档即可；MySQL 数据是挂在 volume 上的，不受影响。

**Q：前端白屏 / 401 循环？**
先确认后端 8082 起来了、`vite.config.js` 的代理没错；再清一次 localStorage（`cp_token` / `cp_refresh_token`）。

**Q：想换别的模型厂商？**
改 `AI_BASE_URL`、`AI_CHAT_MODEL`、`AI_EMBEDDING_MODEL` 即可，代码里用的是 OpenAI 兼容协议。
精排走的是 DashScope 的 `text-rerank` 接口，换厂商需要改 `RerankService`。

---

## Roadmap

**已完成**

- [x] 构建与测试地基（ticket #01 / #02 / #04）：JDK 21 toolchain、Testcontainers、ArchUnit 五规则与负向演练
- [x] 会话 / 上下文核心链路（ticket #05 / #06 / #07 / #10 / #12）：三值状态机、帧 seam、编排收口、工具上下文与审计、摘要 + 滑窗 + 指代消解
- [x] 意图分类与图路由（ticket #13a / #13b）：九类/五档映射、四专家子图、零模型脚本档、离线评测 36 样本 94.4%
- [x] 知识库收口（ticket #11a / #11b / #14）：DocumentIndex 三存储幂等、IngestRecovery 六类归一 + DLQ、低置信池审核补录闭环
- [x] 交易与售后 CAS（ticket #08 / #09）：OrderState / TicketStatus、支付/取消/审批/退款四写入点并发守卫
- [x] 本地中间件 Docker Compose 一键起（5 个容器，`afterdesk` 分组）
- [x] 真容器 IT 10 条 + 真中间件手测 17 项全部跑通
- [x] 观测打标（ticket #15 发送侧）：TraceTagger + OTLP exporter，默认关闭；接收端按用户决定不部署

**后续可做**

- [ ] 支付接入真实渠道（现在是余额支付，在线支付通道留了 `ONLINE` 枚举但未实现）
- [ ] 多租户与店铺维度（当前是单店铺模型）
- [ ] 知识库支持增量更新与文档版本
- [ ] 若需观测：启用 Langfuse Cloud 免费档或自托管，配 3 个环境变量即可（零代码改动）
- [ ] 库存并发压测、生产级密钥托管与审计合规

---

## 许可证

[MIT](LICENSE)

> 本项目用于学习与演示。商城、支付、退款均为本地模拟，**请勿直接用于生产环境**（生产还需要补：真实支付、库存并发压测、审计合规、密钥托管等）。
