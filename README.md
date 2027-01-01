# JavaKQA

## 基于 RAG 的编程技术文档问答助手

JavaKQA 是一个面向 Java 后端技术生态的智能问答助手系统，项目目标是基于官方技术文档构建可检索、可追溯、可持续扩展的知识库，并通过 RAG（Retrieval-Augmented Generation，检索增强生成）能力实现高质量编程问答。

本系统聚焦 Spring Boot、Spring Framework、MyBatis、RocketMQ、Redis、MySQL 等常见后端技术，围绕“文档采集与切片、知识检索、智能问答、会话管理、反馈优化、数据分析、系统配置”七大模块完成整体设计与实现。

当前仓库已完成 Spring Boot 多模块骨架搭建，后台管理与普通用户前台可独立启动；配置单轨、问答持久化、知识库上传/切片和知识库管理页已可用，关键词召回与单轮问答主链（阈值门 → DeepSeek → 引用解析 → 落库）已实现，用户前台 Vue 对话壳层（M1–M2）已上线；语义 / 混合检索、多轮对话与前台剩余页面仍按 README 中的设计逐步落地。

> **本轮范围基线（2026-12-21）**：本轮范围、必做、后补和明确不做以 [需求基线与待办清单](document/需求基线与待办清单.md) 及已接受 ADR 为准。最新详细设计包含后续增强，不能把未进入本轮验收的内容写成已完成。

## 项目目标

1. 构建面向 Java 后端技术文档的领域知识库。
2. 支持对官方文档内容进行解析、切片、索引和统一管理。
3. 支持关键词检索、语义检索和混合检索，提高召回质量。
4. 基于检索结果与大模型生成能力，实现可引用知识片段的智能问答。
5. 支持多轮对话与上下文记忆，增强交互连续性。
6. 通过用户反馈和数据分析持续优化知识库与问答效果。

## 适用场景

- 查询 Spring Boot 自动配置、多环境配置、Actuator 等核心概念
- 查询 Spring IoC、AOP、事务传播、事件机制等原理类问题
- 查询 MyBatis 动态 SQL、缓存、懒加载、ResultMap 等实践问题
- 查询 RocketMQ 顺序消息、事务消息、重试机制、死信队列等机制问题
- 查询 Redis 持久化、主从复制、哨兵与集群等架构问题
- 查询 MySQL 索引、隔离级别、锁、Explain、SQL 优化等数据库问题

## 核心功能模块

| 模块 | 核心功能 | 说明 |
| --- | --- | --- |
| 知识库管理 | 文档上传、解析、切片、存储 | 将技术文档炼化为可检索知识片段 |
| 文档检索 | 关键词检索、语义检索、混合召回 | 从知识库中定位与问题最相关的内容 |
| 智能问答 | RAG 问答、查询改写、多轮对话 | 完成“用户问 -> 系统答”的核心链路 |
| 对话管理 | 会话历史、上下文记忆 | 记录用户历史问题并支持连续追问 |
| 用户反馈 | 点赞、点踩、纠错、补充 | 采集反馈数据并反哺系统优化 |
| 数据分析 | 问答统计、热点问题、知识缺口 | 展示系统运行状态与内容薄弱点 |
| 系统配置 | 模型配置、检索参数、用户管理 | 支撑后台管理与运行参数调优 |

## 系统总体架构

```text
官方技术文档
    -> 文档采集
    -> 文档解析与清洗
    -> 文本切片与元数据提取
    -> 知识库存储（PostgreSQL 文档表 / 分片表 / 向量列 / 全文索引）
    -> 检索层（PostgreSQL 全文检索 + pgvector 语义检索 + 重排）
    -> RAG 问答链路（查询改写 + 上下文拼接 + 大模型生成）
    -> Web 前端展示（问答、知识库管理、反馈、数据分析）
```

## 技术路线

### 后端

- Java 17
- Spring Boot
- Spring MVC
- JDBC / MyBatis（可根据实现阶段选择）
- Maven

### 前端

- **普通用户前台：Vue 3 + Vite 单页应用**（2026-11-17 决策，迁移计划见 [document/用户前台模块开发.md](document/用户前台模块开发.md) 第 8 节）
- **管理端 system-config：继续使用 Thymeleaf 服务端渲染**（表格与表单密集，SSR 成本更低）
- 两端按场景选型：管理端表单密集用 SSR，前台流式交互用 SPA；视觉令牌与接口契约单源维护
- 当前 user-portal 的 Thymeleaf 版本为过渡实现，迁移完成后下线

### 数据与检索

- PostgreSQL：业务数据存储、基础全文检索、pgvector 向量检索
- Redis：缓存、会话上下文、热点数据加速
- PostgreSQL Full Text Search：用于关键词检索与混合检索
- pgvector：用于语义召回与相似度计算

### 模型与 RAG

- Embedding 模型：用于文档向量化和查询向量化
- 大语言模型：用于答案生成、查询改写、结果总结
- RAG 流程：检索召回 -> 相关片段筛选 -> 上下文增强 -> 生成答案

## 知识库建设范围

系统面向 Java 后端主流技术官方文档构建知识库，以下为首批重点接入对象：

| 技术 | 官方文档地址 | 可提炼的知识点 |
| --- | --- | --- |
| Spring Boot | https://docs.spring.io/spring-boot | 自动配置原理、日志配置、多环境配置、Actuator 监控、Starter 机制 |
| Spring Framework | https://docs.spring.io/spring-framework | IoC 容器、Bean 生命周期、AOP 原理、事务传播、事件机制 |
| MyBatis | https://mybatis.org | 动态 SQL、一级/二级缓存、懒加载、分页插件、ResultMap |
| RocketMQ | https://rocketmq.apache.org | 消息模型、顺序消息、事务消息、消息重试、死信队列 |
| Redis | https://redis.io | 数据结构使用场景、持久化方案、主从复制、哨兵模式、集群方案 |
| MySQL | https://dev.mysql.com/doc | 索引原理、事务隔离级别、锁机制、SQL 优化、Explain 解读 |

后续可继续扩展至 Kafka、Elasticsearch、Nginx、Dubbo、Netty、JUC、JVM 等技术领域，形成更完整的 Java 后端知识问答体系。

## 关键业务流程

### 1. 文档入库流程

1. 采集官方文档页面或导入文档内容。
2. 对原始文档进行格式清洗、正文抽取和噪声过滤。
3. 按段落、标题、代码块等结构进行切片。
4. 为每个知识片段补充来源、标题、章节、标签等元数据。
5. 将文档及切片存入 PostgreSQL，并建立全文索引和向量索引。

### 2. 问答流程

1. 用户在前端输入问题。
2. 系统执行查询预处理与查询改写。
3. 检索模块基于关键词检索和语义检索召回相关知识片段。
4. 对候选片段进行相关性排序与去重。
5. RAG 模块将高相关片段拼接到提示词上下文中。
6. 大模型生成答案，并返回引用来源或相关文档片段。
7. 用户对答案进行反馈，系统记录用于后续优化。

### 3. 多轮对话流程

1. 保存当前会话问题、答案和引用片段。
2. 结合上下文识别省略问题和连续追问。
3. 根据会话历史补全查询语义，提升多轮问答准确率。

## 建议的数据对象

为支撑系统功能，后续可围绕以下核心对象进行数据库建模：

- 文档表：保存文档来源、标题、技术分类、原始链接、抓取时间、解析状态
- 分片表：保存知识片段文本、所属文档、分片序号、标签、向量字段、全文检索字段
- 会话表：保存会话信息、用户标识、创建时间、最近活跃时间
- 消息表：保存用户问题、系统回答、引用片段、耗时、置信度
- 反馈表：保存点赞点踩、纠错内容、补充说明
- 检索日志表：保存查询词、召回结果、点击情况、问答结果
- 系统配置表：保存模型参数、召回阈值、TopK、提示词模板等配置项

## 推荐页面规划

- 智能问答页：输入问题、展示答案、展示引用片段、支持连续追问
- 知识库管理页：文档导入、解析状态、分片预览、删除与重建索引
- 对话管理页：历史会话查看、上下文回溯、会话清理
- 反馈管理页：查看点赞点踩、人工修订、补充知识内容
- 数据分析页：问答量统计、热点技术、未命中问题、知识缺口分析
- 系统配置页：模型接入、检索参数、账号与权限配置

## 项目特色

1. 面向 Java 后端垂直领域，知识范围明确，便于构建高质量知识库。
2. 以官方文档为主要知识来源，保证知识权威性与可追溯性。
3. 引入 RAG 机制，减少模型幻觉，提高答案可信度。
4. 结合多轮对话、用户反馈、数据分析，形成持续优化闭环。
5. 同时覆盖学习场景与开发排障场景，具备实际应用价值。

## 当前仓库现状

> 截至 2026-12-25：已按需求基线完成**配置单轨**和**问答侧 PostgreSQL 持久化**——26 项固定配置经内部令牌接口供 intelligent-qa 拉取（支持 remote / cached / local 回退）；会话、消息、引用已落库并经重启验证。真实检索、Embedding、DeepSeek 生成、四模式阈值门仍是下一步，聊天接口仍返回占位答案。
>
> 更完整的已完成项、验收证据与遗留项见 [2026-12-25 实施记录](document/实施记录/2026-12-25-配置单轨与问答持久化.md)。
>
> 2026-12-30 已补上**知识库上传与切片**：管理端 `/knowledge` 支持上传 `.md` / `.txt`、查看切片、重建索引、软删；intelligent-qa 提供 `/api/admin/kb/**` 并写入 `kb_document` / `kb_chunk` / `kb_ingest_task`。详见 [2026-12-30 实施记录](document/实施记录/2026-12-30-知识库上传与切片.md)。
>
> 2026-12-31 已完成**关键词召回**：`intelligent-qa` 的 `RetrievalService.searchByKeyword` 基于 `pg_trgm` 返回带 0–1 分数的候选片段。详见 [2026-12-31 实施记录](document/实施记录/2026-12-31-关键词召回.md)。
>
> 2026-12-31 已完成**问答主链接入（关键词阶段）**：`AssistantService.chat` 走检索 → 阈值门 → Prompt → DeepSeek → 引用解析 → `qa_gate_log`，不再返回 `PENDING_IMPLEMENTATION` 占位；响应增加 `answerMode`、`gate`、`usage`、`latency`、`error`，user-portal 展示模式、引用、模型 / 耗时。详见 [2026-12-31 问答主链接入记录](document/实施记录/2026-12-31-问答主链接入.md)。
>
> 2027-01-01 已上线 **Vue 用户前台对话壳层**（`user-portal-ui/`）：新入口 `http://localhost:8081/ui/login` → `/ui/qa`，左侧历史会话，左下角用户菜单含设置 / 退出登录，设置弹窗收纳「我的使用情况 / 我的反馈 / 知识库浏览」等用户入口（未接入部分明确标注）；旧 Thymeleaf 页面暂留。详见 [2027-01-01 实施记录](document/实施记录/2027-01-01-用户前台对话式壳层.md)。
>
> 当前整体进度、逐项对照和下一步见 [开发进度归档](document/开发进度归档.md)（2027-01-01）。

当前仓库已具备以下基础：

- 已重构为 Maven 多模块工程，包含 framework、system-config、user-portal、intelligent-qa 四个模块
- framework 模块承载可复用的基础实体和登录会话常量
- system-config 模块提供浏览器可访问的后台系统，包含登录、26 项固定配置管理、管理员账号管理、操作日志和知识库管理页面；提供带 `X-Internal-Token` 的 `/api/internal/assistant-runtime-config`
- user-portal 模块提供普通用户前台原型，包含独立登录页和前台模块页面骨架（**将迁 Vue 3 + Vite**）
- intelligent-qa 模块承载问答主链路，已提供会话、消息、问答与运行参数的接口骨架；会话、消息、引用已通过 JDBC 落库，运行时配置从 system-config 拉取；知识库上传、解析切片与管理 API 已可用
- system-config 模块已内置 PostgreSQL 连接配置与建表脚本；intelligent-qa 启动时也会幂等初始化问答域表结构（qa_* / kb_* / qa_feedback）

当前仓库尚未完成以下内容：

- **前台 Vue 3 + Vite 工程落地**（已决策，按 M1–M4 迁移，见用户前台模块开发文档第 8 节）
- 管理端：反馈、分析、对话三个业务页与仪表盘、账号生命周期、日志筛选分页
- 首批 12–18 篇六类官方文档节选尚未导入（上传/解析/切片能力已完成）
- 检索模块与向量检索能力
- 真实 RAG 问答服务（DeepSeek 生成、四模式阈值门、引用解析、`qa_gate_log`）

## 当前模块结构

- framework：公共基础模块，放通用实体、登录态对象、会话常量等可复用代码
- system-config：系统配置后台模块，负责页面、登录、配置管理、用户管理与日志管理
- user-portal：普通用户前台模块，负责前台登录、产品概览以及问答、检索、知识库、反馈、分析等页面原型

system-config 模块当前默认数据库配置位于 system-config/src/main/resources/application.properties。
默认管理员账号会在首次启动时自动写入 PostgreSQL：admin / 123456。
user-portal 模块当前默认配置位于 user-portal/src/main/resources/application.properties，默认端口为 8081，演示阶段支持任意用户名 + 密码 123456 登录。

## 启动方式

当前阶段可分别启动三个模块。本地联调前，请给 system-config 与 intelligent-qa 设置同一个内部令牌（只放本机环境变量，不要提交到仓库）：

```bash
export JAVAKQA_INTERNAL_TOKEN=<local-dev-token>
./mvnw -pl system-config -am spring-boot:run
./mvnw -pl intelligent-qa -am spring-boot:run
./mvnw -pl user-portal -am spring-boot:run
```

如果首次导入后本地还没有打过包，也可以直接执行：

```bash
./mvnw -pl system-config,intelligent-qa,user-portal -am package
java -jar system-config/target/system-config-0.0.1-SNAPSHOT.jar
java -jar intelligent-qa/target/intelligent-qa-0.0.1-SNAPSHOT.jar
java -jar user-portal/target/user-portal-0.0.1-SNAPSHOT.jar
```

用户前台源码位于 `user-portal-ui/`（Vue 3 + Vite）；构建产物输出到 `user-portal/src/main/resources/static/ui/`，
所以首次运行前或改过前台源码后先执行：

```bash
cd user-portal-ui
npm install
npm run build
```

启动后在本地浏览器访问：

```text
后台管理员入口：http://localhost:8080/login
普通用户前台入口：http://localhost:8081/ui/login
问答服务：http://localhost:8082
```

旧 Thymeleaf 页面仍暂时保留：`http://localhost:8081/login`（旧登录页）、`/analytics` 等；
新前台不再使用旧的顶部模块导航。

或执行测试：

```bash
./mvnw test
```

后续当前后端与前端模块完成后，可补充完整的联调、部署与演示说明。

## 开发与协作规范

仓库的开发流程与代码要求以以下文档为准：

- [AGENTS.md](AGENTS.md)：项目事实、模块边界、产品约束与本地运行命令，是 AI coding agent 的入口。
- [document/开发规范.md](document/开发规范.md)：协作流程、确认门、验证与完成标准、Git 与文档规则。
- [document/代码规范.md](document/代码规范.md)：Java / Spring / SQL / 前端 / 测试 / 安全约定。
- [document/规范参考来源.md](document/规范参考来源.md)：修订规范时参考的公开资料。
- [document/specs/README.md](document/specs/README.md)：功能规格（SDD-lite）的规则、模板与索引。
- [document/发布前清理清单.md](document/发布前清理清单.md)：对外发布前要清理的演示态、占位文案与默认凭据。

> 除非用户明确确认方案，否则不得改动文件；提交、推送、删除数据需要单独授权（详见《开发规范》§1）。

## 迭代建议

### 第一阶段

- 完成数据库设计与基础实体建模
- 完成 PostgreSQL 表结构设计、文档导入、解析、切片与存储
- 打通基于 PostgreSQL 全文检索的知识片段查询

### 第二阶段

- 引入 Embedding 与 pgvector 语义检索能力
- 接入大模型，完成 RAG 问答主流程
- 实现多轮对话与会话上下文记忆

### 第三阶段

- 完成 Vue 前端页面建设
- 增加用户反馈、统计分析与系统配置后台
- 优化召回效果、提示词模板和回答可解释性

## 说明

本 README 用于明确毕业设计项目的目标、范围、功能划分与后续实现方向。随着项目推进，可继续补充系统设计图、接口文档、数据库表结构、部署文档与测试说明。
