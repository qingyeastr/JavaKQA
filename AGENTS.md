# AGENTS.md

本文件是 JavaKQA 仓库的协作指南，面向后续参与开发的 AI coding agent 和人类开发者。
它以仓库当前代码和 2026-11-17 的最新设计为依据；审阅基线为 `3f783d2`。

开始修改前先区分两件事：**代码描述现在能做什么，设计文档描述准备做成什么**。不要把规划中的类、接口、表或页面当成已经存在。

## 项目定位

JavaKQA 是一个面向 Java 后端技术生态的**编程技术文档问答助手**，不是通用聊天机器人。系统以官方文档为主要知识来源，目标链路是：

> 文档采集与清洗 → 切片与知识库 → 关键词/语义检索 → 相关片段判定 → 带引用的 RAG 回答 → 会话与反馈 → 分析与调优

首批知识范围：Spring Boot、Spring Framework、MyBatis、RocketMQ、Redis、MySQL。它也是毕业设计项目，取舍上优先保证**可运行、可演示、可解释、能写进论文**，不为“看起来像生产系统”引入不必要的中间件或框架。

## 当前实现基线

父工程是 Maven 多模块项目，目标 Java 17（实际用 Java 21 验证通过），Spring Boot 4.0.6，现有测试全部通过（15 个）。请以实际代码和测试为准，不以旧 README 的功能描述为准。

| 模块 | 端口 | 当前职责与状态 |
| --- | --- | --- |
| `framework` | 无 | 只有公共的 `BaseEntity`、`LoginUser` 和登录 Session 常量，不要变成业务大杂烩。 |
| `system-config` | 8080 | Thymeleaf 服务端渲染的管理端原型；PostgreSQL 支撑登录、22 项固定配置、管理员账号启停、操作日志。尚无仪表盘、日志筛选分页、账号生命周期和四个业务管理页。 |
| `user-portal` | 8081 | 过渡期 Thymeleaf 前台原型；任意用户名 + 密码 `123456` 的演示登录；页面骨架和问答页，经 `AssistantGatewayService` 代理到 8082。Vue 工程还未创建。 |
| `intelligent-qa` | 8082 | 独立问答服务。已有会话、消息、运行配置和聊天 API，但会话只在内存，回答、引用和建议追问都是硬编码占位，状态固定为 `PENDING_IMPLEMENTATION`。尚未接数据库、检索或大模型。 |

当前 `intelligent-qa` 的关键缺口：

- `pom.xml` 没有 JDBC 驱动，且没有数据源配置；其 `src/main/resources/sql/schema.sql` 目前不会执行。
- `AssistantService` 用 `ConcurrentHashMap` 保存数据，重启即丢失；它读取的是自己的 `app.assistant.runtime.*`，后台修改配置不会影响它。
- `AssistantRuntimeConfigService` 没有 API Key、模型调用代码，也没有真正的检索、重排、引用解析或 `qa_gate_log`。

## 最新设计文档与阅读顺序

1. [`document/需求基线与待办清单.md`](document/需求基线与待办清单.md)：**本轮范围与验收的第一入口**；汇总已接受 ADR、现状缺口、必做/后补/不做和配置账本。
2. [`README.md`](README.md)：项目目标、范围、总体架构和术语。
3. [`document/智能问答与兜底回答设计.md`](document/智能问答与兜底回答设计.md)：回答模式、检索门、Prompt、引用纪律、目标接口、表结构增量、配置单轨（完整目标设计，部分能力后置）。
4. [`document/管理端详细设计.md`](document/管理端详细设计.md)：管理端完整设计 v1.3；本轮只做基线列出的必须项，四个业务页保留，其余增强后置。
5. [`document/用户前台模块开发.md`](document/用户前台模块开发.md)：前台现状；第 8 节是已接受的 Vue 3 + Vite 迁移方案。
6. [`document/智能问答助手模块开发.md`](document/智能问答助手模块开发.md)：问答模块的职责边界和第一版功能范围。
7. [`document/系统配置模块开发.md`](document/系统配置模块开发.md)、[`document/向量数据库选型说明.md`](document/向量数据库选型说明.md)：较早的基础设计与技术选型。
8. `document/开题报告-*.md`：课题背景和预期成果，属于背景材料，不应当作接口规范。
9. [`document/术语表.md`](document/术语表.md)：Ollama、Embedding、bge-m3、pgvector 等概念在本项目中的分工。
10. [`document/adr/`](document/adr/)：需求与架构决策记录。状态为“提议中”的方案还未定案；确认后改为“已接受”，并同步需求基线。

冲突时按以下规则处理：

- **本轮范围**以需求基线和已接受 ADR 为准；详细设计中未列入本轮或标注后置的内容，不能当作本轮验收依据或已完成功能。
- **基线内的目标行为**以日期更晚、更具体的专项设计为准：问答与兜底设计、管理端详细设计 v1.3、前台文档第 8 节分别覆盖旧文档中的相应规划。
- **当前行为**以可运行代码和测试为准；文档中的“目标”“规划”“将”不代表已实现。
- ADR 记录需求与架构取舍；只有“已接受”的 ADR 才能覆盖前述设计文档中的相应约定。
- 改动接口、表结构、配置键或技术路线时，同步修改对应设计文档和本文件中的现状说明。不要只在代码里偷偷改变约定。

以下内容只在设计里出现，仓库中**尚无这些文件/目录**：`user-portal-ui/`、`document/接口契约.md`、`document/design-tokens.css`。实现时应新建并同步文档，不能假设它们已经存在。

## 模块边界（必须保持）

- `intelligent-qa` 负责问答编排、检索、模型调用、引用、会话消息及后续的知识库、反馈、分析数据逻辑（按管理端设计 §11.0 的方案 C）。它的包边界要能独立演进，不要再次把问答主链路塞回后台或前台。
- `system-config` 是配置源和管理员页面壳：管理自己的三张表，业务管理页通过 HTTP 调 `intelligent-qa` 的 `/api/admin/**`，不要在管理端复制检索或问答业务。
- `user-portal` 是用户交互与 BFF/代理层：做登录态、页面、请求转发和展示；不在这里写 RAG 编排，也不直接访问问答域的表。
- `framework` 只接收确实被多个模块复用的稳定对象。不要为了“统一”把问答 DTO 全搬进去。
- 模块间当前用 `RestClient` 走 HTTP。不要为了一个字段改成跨模块直接依赖另一个业务模块。

## 不可破坏的产品与设计约束

### 问答与引用

- 回答模式采用 `grounded` / `hybrid` / `general` / `refused`。文档优先；文档不足时允许模型自身知识兜底，但必须清楚标注“未引用/未经文档验证”，不能把常识伪装成有出处。
- 引用编号、文档标题、章节和 URL 由**后端**根据实际召回片段注入；模型只允许在正文输出 `[n]`。最终 `citations` 只保留正文真正使用到的编号；越界编号要剥离并记录。`index` 必须与 `[n]` 对应。
- `grounded` 至少要有一条被使用的引用；证据不足走 `hybrid` 或 `general`；领域外才走 `refused`，不要因为检索为空就拒答。
- 检索阈值必须基于同一分数空间；换 embedding、分词或重排模型后要重新标定。灰区默认走 `hybrid`，小模型判活是二期策略插槽。
- 问答响应目标为 `status: SUCCESS / REFUSED / EMPTY_CONTEXT / FAILED`，并包含 `answerMode`、`gate`、`usage`、`latency`；不要继续把 `runtimeConfig` 塞进每条聊天响应。完整契约见问答与兜底设计 §7。
- **不显示假数据，也不伪造“已接通”。** 未接通的指标显示 `—`、未接入或空态；不要把演示数字写死成真实统计分析。

### 配置与数据

- 配置项由 `SystemConfigCatalog` 的固定目录定义，不允许管理员任意新增键。本轮逐键目录以需求基线“配置账本”为准；不得照搬 34 项，也不展示未实现、未读取的开关。当前 22 项里未生效的旧项也要按账本清理。
- 必须打通**配置单轨**：`system-config` 提供带 `X-Internal-Token` 的 `/api/internal/assistant-runtime-config`；`intelligent-qa` 通过 `RuntimeConfigClient` 拉取并定时刷新，失败时才回退缓存/本地配置。当前问答仍只读自己的 properties，这一点必须先改。
- 表结构必须用可重复执行的增量 DDL（`if not exists` 等）；不要删除或清空已有用户数据。问答侧接入数据库前必须先完成依赖、数据源和 schema 初始化，不能只添加实体类或死 SQL。
- 本轮涉及 `qa_conversation`、`qa_message`、`qa_citation`、`qa_gate_log`、`kb_document`、`kb_chunk`、`kb_ingest_task`、`qa_feedback`；`kb_gap_item` 与知识缺口工单后置。当前真正生效的只有 `system-config` 的 `sys_user`、`system_config`、`operation_log`。
- 持久化按设计用 JDBC（当前实际为 `spring-boot-starter-jdbc` / `JdbcTemplate`）；不要擅自引入 JPA 或另一套 ORM。SQL 值一律参数绑定，不拼接用户输入。
- PostgreSQL 是主存储和检索方案；语义检索走 pgvector，不引入 Milvus/Elasticsearch 等额外系统。pgvector/中文分词的可用性与降级方案见两份设计文档。

### 前端技术路线

- 管理端 `system-config` 继续使用 **Thymeleaf SSR + 原生 JS 渐进增强**。不要把它迁到 Vue。没有 JS 时，关键表单、分页和跳转仍应可用；沿用现有青绿视觉令牌和配色，不随意换风格。
- 普通用户前台按最新决策迁到 **Vue 3 + Vite SPA**（文档第 8 节，M1–M4）；当前 `user-portal` 的 Thymeleaf 是过渡实现，M4 前不能提前删除，且新页面与旧页面不要长期双维护同一功能。Vue 不引 Element Plus/Ant Design/Tailwind/TypeScript/SSR；依赖和命令等真正建工程时再确定。
- 登录态用同域 Session cookie，不引 JWT。Cookie 不按端口隔离：管理端是 `ADMIN_SESSION`，前台是 `PORTAL_SESSION`，两者必须保持不同。
- 图表用手写 SVG；不为了三个小图引入 ECharts 或 CDN。
- 角色体系目前**不做**；`role_code` 只是展示/审计字段，不要据此声称已有权限控制。

## 本地运行与验证

前提：JDK 17+、仓库自带 Maven Wrapper、可访问的 PostgreSQL。`system-config` 默认连 `localhost:5432/postgres`，默认数据源账号密码和初始管理员（`admin / 123456`）只用于本地演示。不要提交真实密钥；新增凭证优先走环境变量。

```bash
# 先启动 PostgreSQL，再分别启动三个服务（建议顺序）
./mvnw -pl system-config -am spring-boot:run
./mvnw -pl intelligent-qa -am spring-boot:run
./mvnw -pl user-portal -am spring-boot:run

# 全量测试
./mvnw test

# 单模块测试（连同依赖模块）
./mvnw -pl system-config -am test
./mvnw -pl user-portal -am test
./mvnw -pl intelligent-qa -am test
```

- 入口：管理端 `http://localhost:8080/login`，前台 `http://localhost:8081/login`，问答服务 `http://localhost:8082`。前台 `/api/assistant/**` 会代理到 8082；要体验问答页，三个服务都要启动。
- `system-config` 的测试是 `@SpringBootTest`，会真实连接本地 PostgreSQL 并可能写入登录/操作日志，不是纯内存测试。数据库不可用时应先修复环境，不要通过删断言让测试变绿。
- `user-portal` 的代理测试用 mock 隔离 `AssistantGatewayService`；`intelligent-qa` 的当前测试验证的是占位行为，改造后要连同这些断言一起更新。
- 当前仓库没有 `package.json` 或可运行的 Vue 工程，不要虚构 `npm run build` 已可用。

## 建议的推进顺序

1. **把问答骨架变成真实闭环**：先做 P0.5（JDBC、数据源、问答表、持久化）和配置单轨；再做文档上传/切片、关键词召回、DeepSeek 生成、四模式与阈值门、引用解析和 `qa_gate_log`。随后接 Ollama Embedding 与 pgvector，完成语义召回和加权混合召回。验收以需求基线第 4 节为准。
2. **用户前台迁 Vue M1–M4**：按 ADR-0011 的七类页面做，当前先继续用演示登录；真实 `portal_user` 账号后置。Vue 不重复实现管理端的知识库管理、反馈处理、全局分析、对话清理和系统配置页。
3. **管理端本轮范围**：保留现有登录、配置、管理员新增/启停、最近日志，新增知识库、反馈、分析、对话四个真实业务页；不要按 P1–P8 全量重构，仪表盘、账号生命周期、登录锁定、详细审计、日志筛选分页等属于 backlog。
4. 后续增强（SSE、LLM 查询改写、LLM 判活、重排、知识缺口工单、完整账号体系等）只在核心闭环完成后按剩余时间挑选；用 `qa_gate_log` 和真实反馈决定是否值得做，不要提前堆复杂度。

每次任务尽量交付一个可验证的小闭环：先读相关模块与设计文档，检查 `git status`/现有改动，做最小必要修改，补对应测试，运行受影响模块的测试，最后确认 Diff 只包含本次意图并同步文档。未明确要求时不要提交、推送、重置或清理他人的未提交修改。

## 演示态安全提醒

- 目前前台“任意用户名 + `123456`”是演示登录；`X-Portal-User` 是前台代理传给问答服务的可信演示头，**不是认证机制**。实现真实用户体系前，不要把它当成生产鉴权或据此做敏感授权。
- 当前默认数据库凭据、管理员密码和占位 API Key 都写在配置/目录中，只能用于本机演示；不得把真实 Key、密码日志或完整密钥写进代码、模板、操作日志或测试断言。
- 管理端目前的拦截路径不完整，且没有失败锁定、会话失效和细粒度授权；这些是详细设计中待做的安全项，不应误认为已具备。
