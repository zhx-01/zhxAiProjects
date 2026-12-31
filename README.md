<p align="center">
  <img src="./docs/images/spring-ai-desk.svg" width="88" height="88" alt="Spring AI 服务台">
</p>

<h1 align="center">Spring AI 实战系列 · 企业 IT 服务台</h1>

<p align="center">
  <a href="#文章与模块">文章与模块</a> ·
  <a href="#快速开始">快速开始</a> ·
  <a href="#模块介绍">模块介绍</a>
</p>

<p align="center">以 VPN 报障和单点登录排障为例，每篇文章配套一个可独立运行的 Maven 工程。</p>

<p align="center">
  <img src="./docs/images/spring-ai-stack.svg" alt="Spring Boot 4.2.1 · Spring AI 2.1.1 · JDK 25 · Maven 3.10.0">
  <img src="./docs/images/spring-ai-data.svg" alt="MySQL 8.4 · Redis 7.4 · Milvus 2.6.28 · Elasticsearch 9.2.5">
</p>

## 文章与模块

点击文章主题查看本页的运行说明，点击模块名进入源码目录。

| 篇次 | 文章主题 | 模块源码 | 主要功能 |
| :---: | --- | --- | --- |
| 01 | [从零搭建第一个 AI 聊天功能](#spring-ai-chat) | [spring-ai-chat](./spring-ai-chat/) | 用 DeepSeek 回答 VPN 问题，支持同步和 SSE 流式回复。 |
| 02 | [Prompt 工程与系统人设](#spring-ai-prompt) | [spring-ai-prompt](./spring-ai-prompt/) | 切换三种客服角色，对比零样本和单样本提示词。 |
| 03 | [Tool 工具调用实战](#spring-ai-tool-calling) | [spring-ai-tool-calling](./spring-ai-tool-calling/) | 查工单和人工支持时间，核对草稿后确认建单。 |
| 04 | [结构化输出与 JSON 解析](#spring-ai-structured-output) | [spring-ai-structured-output](./spring-ai-structured-output/) | 将报障描述转为 Java 工单对象，校验并提示缺失字段。 |
| 05 | [对话记忆与会话管理](#spring-ai-session-memory) | [spring-ai-session-memory](./spring-ai-session-memory/) | 多轮补全工单，按用户保存对话并恢复历史。 |
| 06 | [RAG 检索增强生成](#spring-ai-rag-demo) | [spring-ai-rag-demo](./spring-ai-rag-demo/) | 上传 Markdown 手册，流式回答并展示引用原文。 |
| 07 | [高级检索与 Advisor 管道](#spring-ai-sso-advisor) | [spring-ai-sso-advisor](./spring-ai-sso-advisor/) | 对比基础与高级 RAG，查看查询改写、混合检索和重排。 |
| 08 | [AI 应用评测与回归测试](#spring-ai-rag-eval) | [spring-ai-rag-eval](./spring-ai-rag-eval/) | 用 10 道题对比三组配置，通过 16 项指标定位回归问题。 |
| 09 | [从图片理解到多模态问答](#spring-ai-multimodal) | [spring-ai-multimodal](./spring-ai-multimodal/) | 对比截图、转写录音，结合 PDF 回答并标注页码。 |

## 快速开始

从第 1 篇开始只需 JDK 25 和 [DeepSeek API Key](https://platform.deepseek.com/)。在终端或 IDEA 运行配置中设置 `DEEPSEEK_API_KEY`，再从仓库根目录执行以下命令。

```bash
cd spring-ai-chat
./mvnw spring-boot:run
```

启动后打开 [VPN 报障助手](http://127.0.0.1:8080/)，点击「发送」查看排查建议。Windows 下用 `mvnw.cmd` 替代 `./mvnw`。

第 1 至 5 篇默认共用 `8080` 端口，切换模块前请先停止上一个应用。第 6 至 9 篇分别使用 `8086`、`8087`、`8088` 和 `8089`。各模块所需的数据库、模型和演示账号见下方说明。

## 模块介绍

### [spring-ai-chat](./spring-ai-chat/)

使用 Spring AI 的 `ChatClient` 调用 DeepSeek `deepseek-flash`。同步接口 `POST /api/chat` 返回完整回答，流式接口 `POST /api/chat/stream` 通过 SSE 逐段返回排查建议。

按[快速开始](#快速开始)运行。进入模块目录执行 `./mvnw clean verify` 可使用本地模拟模型完成集成测试和打包。环境配置与项目结构见 [模块 README](./spring-ai-chat/README.md)。

### [spring-ai-prompt](./spring-ai-prompt/)

以企业 IT 服务台为例，演示如何用 Spring AI 的 `ChatClient` 和 `SystemPromptTemplate` 组织提示词，并接入 DeepSeek 的 `deepseek-flash` 模型。

#### 主要功能

- **IT 服务台页面**：通过浏览器选择支持角色、切换同步或流式回复，并试用两种提示词版本。
- **同步与流式对话**：`POST /api/chat` 返回完整答复，`POST /api/chat/stream` 通过 SSE 逐段返回答复。
- **按角色选择提示词**：两个接口均支持通过 `role` 选择 `triage`（报障受理）、`network`（网络排障）或 `account`（账号支持）。角色规则和通用规则可在 `application.yml` 中配置。
- **零样本与单样本对照**：省略 `role` 时，`promptVersion` 可选 `v1`（零样本）或 `v2`（单样本，默认）。

#### 技术版本

| 技术 | 版本 |
| --- | --- |
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| Apache Maven | 3.10.0（由 Maven Wrapper 指定） |

#### 本地运行

在 IntelliJ IDEA 中打开 `spring-ai-prompt`，在运行配置中设置 `DEEPSEEK_API_KEY`，然后运行 `ItDeskApplication`。启动后访问 [企业 IT 服务台](http://127.0.0.1:8080/)。

### [spring-ai-tool-calling](./spring-ai-tool-calling/)

以企业 IT 工单为例，演示如何用 Spring AI 的 `@Tool` 和 `ChatClient` 将 Java 方法提供给 DeepSeek `deepseek-flash`，并将生成草稿和确认建单分成两步。

#### 主要功能

- **工单工作台**：登录后在聊天窗口查询本人工单、人工支持时间或描述故障。模型返回草稿后，用户在同一条消息中核对并点击「确认提交」，随后可按新工单编号回查。
- `POST /api/chat` 支持查询当前员工自己的工单、生成待确认的工单草稿，以及查询人工支持时间。
- `.tools(ticketTools)` 可注册同一对象上的多个 `@Tool` 方法。模块用 `.tools(ticketTools, deskInfo)` 同时注册工单和服务台信息工具。
- `POST /api/ticket-drafts/{draftId}/confirm` 由草稿所有者确认后创建正式工单。同一草稿重复确认返回同一张工单。

#### 技术版本

| 技术 | 版本 |
| --- | --- |
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| Spring Security | 7.2.1（由 Spring Boot 管理） |
| Apache Maven | 3.10.0（由 Maven Wrapper 指定） |

#### 本地运行

在 IntelliJ IDEA 中打开 `spring-ai-tool-calling`，设置 `DEEPSEEK_API_KEY` 后运行 `ItDeskApplication`。服务默认监听 `127.0.0.1:8080`。如需和 `spring-ai-prompt` 同时运行，可为其中一个启动配置添加 `--server.port=8081`。

启动后打开 [工单工作台](http://127.0.0.1:8080/)，在浏览器登录窗口填写演示账号 `alice`、密码 `alice-demo`，即可查询 `IT-1001`。另一个演示账号 `bob` 的密码为 `bob-demo`，可查询自己的 `IT-1002`。

使用演示账号 `alice:alice-demo` 发送一次同时查询工单和人工支持时间的请求。

```bash
curl -sS -u 'alice:alice-demo' http://127.0.0.1:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"message":"查一下 IT-1001，再告诉我服务台几点下班"}'
```

在模块目录运行 `./mvnw test` 可通过本地模拟模型验证工具调用和工单确认流程，无需配置模型密钥。

### [spring-ai-structured-output](./spring-ai-structured-output/)

以 VPN 报障为例，演示如何将自然语言转换成 Java `TicketDraft`，提取故障分类、设备、影响范围、网络环境、报错信息和待补字段。

#### 主要功能

- **工单草稿页面**：输入报障描述后生成草稿，预览已提取的业务字段、待补信息和原始 JSON 响应。
- **自动转换**：`POST /api/ticket-drafts/entity` 通过 `ChatClient.entity()` 将模型回复转换为 `TicketDraft`，供页面调用。
- **手动解析**：`POST /api/ticket-drafts/json` 使用 `BeanOutputConverter` 生成格式提示，由 Jackson 严格解析模型原文，区分 JSON 语法和字段映射错误。两个接口均检查字段约束和待补字段的一致性。

#### 技术版本

| 技术 | 版本 |
| --- | --- |
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| Apache Maven | 3.10.0（由 Maven Wrapper 指定） |

#### 本地运行

在模块目录设置 `DEEPSEEK_API_KEY` 后运行 `./mvnw spring-boot:run`，再打开 [VPN 工单草稿页面](http://127.0.0.1:8080/)。项目使用 DeepSeek `deepseek-flash`，运行 `./mvnw clean verify` 时使用本地模拟模型。

### [spring-ai-session-memory](./spring-ai-session-memory/)

以 VPN 报障和普通聊天为例，演示如何在同一会话中保留上下文、恢复历史，并按登录身份隔离会话。

#### 主要功能

- **VPN 工单页**（`/`）：分多轮补充报障信息，根据当前会话的历史生成和完善结构化工单草稿。
- **普通多轮聊天页**（`/chat.html`）：支持基于前文追问、刷新后恢复会话，以及开启新会话。
- **会话存储**：MySQL 保存完整历史，Redis 缓存工单的近期历史。Redis 不可用时，工单上下文从 MySQL 读取。

#### 技术版本

| 技术 | 版本 |
| --- | --- |
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| Spring Security | 7.2.1（由 Spring Boot 管理） |
| Apache Maven | 3.10.0（由 Maven Wrapper 指定） |
| MySQL | 8.4（配套 Compose） |
| Redis | 7.4（配套 Compose） |

#### 本地运行

在模块目录使用 `docker compose up -d --wait` 启动 MySQL 和 Redis。在 IDEA 中打开模块的 `pom.xml`，选择 JDK 25 和 Maven Wrapper，把 `DEEPSEEK_API_KEY` 填入本地运行配置后启动 `ItDeskApplication`。两个页面随 Spring Boot 一起提供。

应用默认监听 `127.0.0.1:8080`，演示账号为 `alice`，密码为 `demo-alice`。完整的启动步骤、端口配置和接口说明见 [模块 README](./spring-ai-session-memory/README.md)。

### [spring-ai-rag-demo](./spring-ai-rag-demo/)

以 VPN 故障排查为例，演示如何将 Markdown 手册切分并存入 Milvus，检索相关片段，再由模型生成带来源的回答。

#### 主要功能

- **VPN 手册问答页面**：上传手册、切换同步或流式问答，点击答案中的引用编号查看出处和相似度。
- **知识库管理**：上传 Markdown 手册，按二级标题切分并向量化，支持替换同名手册和按文档 ID 删除。
- **带来源的问答**：提供同步 `POST /api/rag/chat` 和 SSE `POST /api/rag/chat/stream`。服务端校验引用编号，无有效引用时返回 `no_evidence`。
- **固定数据演示**：`walkthrough,fixture` 配合本地模拟模型复现示例的向量检索和引用结果，使用独立的 Milvus 集合。

#### 技术版本

| 技术 | 版本或模型 |
| --- | --- |
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| Apache Maven | 3.10.0（由 Maven Wrapper 指定） |
| Milvus | 2.6.28（配套 Compose） |
| 生成模型 | DeepSeek `deepseek-flash` |
| 向量模型 | 阿里云百炼 `text-embedding-v4`（1024 维） |

#### 本地运行

在模块目录运行 `docker compose up -d --wait` 启动 Milvus。普通模式需配置 `DEEPSEEK_API_KEY`、`DASHSCOPE_API_KEY` 和 `DASHSCOPE_BASE_URL`，然后运行 `./mvnw spring-boot:run`。固定数据模式和接口示例见 [模块 README](./spring-ai-rag-demo/README.md)。

#### 页面访问与操作

应用启动后，打开 [VPN 手册问答](http://127.0.0.1:8086/)。

1. 在「上传手册」中选择配套的 [vpn-handbook.md](./spring-ai-rag-demo/src/main/resources/kb/vpn-handbook.md)，保留默认资料来源 `itdesk`，点击「上传并索引」。如果演示模式已预载手册，可直接提问。
2. 点击「认证失败怎么排查」填入示例问题，或输入自己的问题。选择「同步」或「流式 SSE」，再点击「查看解答」。
3. 点击回答中的 `[S1]` 等编号，在「引用来源」查看手册原文和相似度。可用「手册是否规定回退版本」试验资料不足时的提示。

### [spring-ai-sso-advisor](./spring-ai-sso-advisor/)

以虚构的 SSO 服务台手册为例，演示如何对比基础与高级 RAG，并在页面上追踪 Spring AI Advisor 调用链。

#### 主要功能

- **问答对照**：同一句问题可切换基础检索和高级检索。高级 RAG 支持多轮追问，页面可开启新对话。
- **检索过程**：展示查询改写与扩展、Milvus 向量命中、Elasticsearch BM25、错误码匹配、RRF 融合和重排序结果。点击来源编号可查看引用原文。
- **权限与 Advisor 观测**：使用员工和管理员演示账号比较可见资料，查看 Advisor 执行顺序和总耗时。

#### 技术版本

| 技术 | 版本或模型 |
| --- | --- |
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| Spring Security | 7.2.1（由 Spring Boot 管理） |
| Apache Maven | 3.10.0（由 Maven Wrapper 指定） |
| Milvus | 2.6.28（配套 Compose） |
| Elasticsearch | 9.2.5（配套 Compose） |
| 生成模型 | DeepSeek `deepseek-flash` |
| 向量模型 | 阿里云百炼 `text-embedding-v4`（1024 维） |

#### 本地运行

1. 在模块目录执行 `docker compose up -d --wait` 启动 Milvus 和 Elasticsearch。如果已启动上一篇的 Milvus，只需执行 `docker compose up -d --wait elasticsearch`。
   也可让 Spring Boot 自动调用 Compose。请先启动 Docker 引擎，将工作目录设为包含 `compose.yaml` 的模块目录。退出应用后容器继续运行，结束练习时执行 `docker compose stop`。
2. 在当前终端或 IDEA 运行配置里设置 `DEEPSEEK_API_KEY`、`DASHSCOPE_API_KEY` 和 `DASHSCOPE_BASE_URL`。百炼地址需与密钥地域一致，包含 `/compatible-mode/v1`。
3. 使用 JDK 25 运行 `./mvnw spring-boot:run`，或在 IDEA 中启动 `SsoApplication`。应用会调用百炼为六篇手册生成向量，云端调用会消耗额度。网页随应用启动，无需安装 Python 或 Node.js。可选的固定数据测试见 [模块 README](./spring-ai-sso-advisor/README.md)。

#### 页面访问与操作

启动日志出现 `SSO index ready: 6` 后，打开 [SSO 问答工作台](http://127.0.0.1:8087/)。页面由 Spring Boot 提供，首次访问使用 HTTP Basic 登录。

| 身份 | 演示账号 | 演示密码 |
| --- | --- | --- |
| 普通员工 | `alice` | `demo-alice` |
| 管理员 | `ops` | `demo-ops` |

1. 用员工账号登录，选择「高级 RAG」，点击「SSO 登录过期」，依次追问「提示登录状态已失效。」「那需要重置密码吗？」
2. 在第三轮回答下点击「用基础 RAG 再问」。分别打开两条回答的「检索过程」，对比高级模式补全的查询和基础模式使用的原话，点击来源编号核对手册原文。
3. 切回「高级 RAG」，追问「重新登录还是不行，提示 SSO-401。」查看 ES BM25 和错误码匹配结果，核对重排后的手册和最终引用。
4. 用右上角头像切换账号，分别询问「管理员如何核对 SSO-900？」观察权限差异。点击「新对话」可清空当前账号的历史。

### [spring-ai-rag-eval](./spring-ai-rag-eval/)

第 8 篇沿用 SSO 服务台的 6 篇手册，用 10 道题检验检索、回答、引用和权限。每轮用同一批题对比三组配置，找出改动后由对变错或召回率下降的题目。

| 组名 | 检索方式 |
| --- | --- |
| `basic` | 仅用本轮问题进行向量检索 |
| `off` | 结合历史补全问题，扩展查询，融合向量和完整错误码匹配结果后重排 |
| `chat` | 在 `off` 的基础上增加 Elasticsearch BM25 全文检索 |

#### 主要功能

- **服务台问答**　切换基础和高级 RAG，查看改写后的查询、检索排名和手册原文。
- **评测管理**　维护题集和评分规则，选择题目和轮次，查看任务进度，按题复核三组回答。
- **回归分析**　展示 16 项统计，包括 Hit@2、召回率、MRR@2、回答准确率、引用正确率、越权条数、P95 耗时和模型调用次数。支持对比历史版本，导出 Markdown 报告、JSONL 明细和 JSON 题集。

#### 技术版本

| 技术 | 版本或模型 |
| --- | --- |
| Java / Maven Wrapper 指定的 Maven | 25 / 3.10.0 |
| Spring Boot / Spring AI | 4.2.1 / 2.1.1 |
| Milvus / Elasticsearch | 2.6.28 / 9.2.5 |
| 生成模型 | DeepSeek `deepseek-flash` |
| 向量模型 | 阿里云百炼 `text-embedding-v4`（1024 维） |

#### 本地运行

以下命令在 `spring-ai-rag-eval` 目录执行。两种模式默认都用 8088 端口，切换前先停止原实例。

**只看管理页**　运行 `./mvnw spring-boot:run -Dspring-boot.run.profiles=manage`，无需 Docker 和 API Key。可以编辑题集、查看和导出已有报告。首次启动没有历史成绩，问答和新建评测均不可用。

**正式问答与评测**

1. 执行 `docker compose up -d --wait` 启动 Milvus 和 Elasticsearch。如果第 7 篇的两项服务已在本机 19530 和 9200 端口运行，可直接复用。请使用专用测试实例。
2. 设置 `DEEPSEEK_API_KEY`、`DASHSCOPE_API_KEY` 和 `DASHSCOPE_BASE_URL`。百炼地址需与密钥地域一致，以 `/compatible-mode/v1` 结尾。
3. 执行 `SPRING_DOCKER_COMPOSE_ENABLED=false ./mvnw spring-boot:run`，等待日志出现 `SSO index ready`。启动建库、问答和评测都会消耗云端额度。

#### 页面访问与操作

| 页面 | 账号 / 密码 | 可用模式 |
| --- | --- | --- |
| [评测管理](http://127.0.0.1:8088/eval.html) | `ops` / `demo-ops` | 管理模式、完整模式 |
| [服务台问答](http://127.0.0.1:8088/) | `alice` / `demo-alice` 或管理员账号 | 完整模式 |

1. 打开「评测题集」，查看 Q10 的参考答案和目标手册 `login`、`password`。这道题要求同时区分登录失效和密码过期。
2. 在完整模式下点击「新建评测」，取消全选，只选 Q10 跑 1 轮。核对费用提示后开始，再根据结果决定是否跑完整题集。
3. 在「评测概览」中查看「全部指标」和「回归」，点击题号复核三组检索结果及引用。进入「历史报告」可对比版本或导出明细。

执行 `./mvnw clean verify` 可运行离线测试。网页题集和报告默认保存在 `data/eval/`，JUnit 评测读取 [cases.json](./spring-ai-rag-eval/src/main/resources/cases.json)。预编译包启动方式、真实评测命令和 5 张页面截图见 [模块 README](./spring-ai-rag-eval/README.md)。

### [spring-ai-multimodal](./spring-ai-multimodal/)

第 9 篇用一次 SSO 登录故障演示多模态问答。员工可以把报错截图、PDF 手册、录音和文字放在同一条消息里，追问时还能继续引用本次会话上传的手册。

#### 主要功能

- **截图识别与对比**　预览并按顺序分析最多 3 张 PNG 或 JPEG，用最新截图定位故障。文字、语音与最新截图的错误码不一致时，提示用户核对。
- **PDF 问答**　按页解析手册，对无文字页调用视觉模型识别。点击引用编号可查看原文和 PDF 页码。
- **语音交互**　支持上传 WAV、麦克风录音和语音转写。回答朗读使用浏览器的语音合成功能。
- **检索与追问**　查看改写后的问题、Milvus 和 ES BM25 命中结果、错误码匹配、PDF 片段及重排结果。点击「新对话」清除当前对话记录和临时手册。

#### 技术版本

| 技术 | 版本或模型 |
| --- | --- |
| Java / Maven Wrapper 指定的 Maven | 25 / 3.10.0 |
| Spring Boot / Spring AI | 4.2.1 / 2.1.1 |
| Milvus / Elasticsearch | 2.6.28 / 9.2.5 |
| 问题改写与回答 | DeepSeek `deepseek-flash` |
| 图片理解与扫描页识别 | 百炼 `qwen3-vl-plus` |
| 语音转写 | 百炼 `qwen3-asr-flash` |
| 向量检索 | 百炼 `text-embedding-v4`（1024 维） |

#### 本地运行

1. 进入 `spring-ai-multimodal` 目录，使用 JDK 25。在同一终端设置 `DEEPSEEK_API_KEY`、`DASHSCOPE_API_KEY` 和 `DASHSCOPE_BASE_URL`。百炼地址需与已开通模型的工作空间和地域匹配，保留末尾的 `/compatible-mode/v1`。
2. 启动 Docker，执行 `./mvnw spring-boot:run`。Spring Boot 会调用 Compose 启动 Milvus 和 Elasticsearch。若两项测试服务已在本机 19530 和 9200 端口运行，可改用 `SPRING_DOCKER_COMPOSE_ENABLED=false ./mvnw spring-boot:run` 复用它们。
3. 看到 `SSO index ready: 6` 后打开 [多模态服务台](http://127.0.0.1:8089/)，用 `alice` / `demo-alice` 登录。前端随应用启动，无需安装 Node.js。

**模型与费用**　仓库源码默认使用云端模型，建库和问答会消耗额度。若页面标有「本地演示」，该实例使用单独配置的模拟模型，仅供体验预设问题。请只上传已获授权的脱敏资料。

#### 页面访问与操作

1. 选择「截图识别」或「前后对比」，查看 [首次登录截图](./spring-ai-multimodal/samples/before.png) 和 [重试截图](./spring-ai-multimodal/samples/after.png)。选择样例只会填充输入区，点击「发送」才会提问。
2. 点击「新对话」，选择「综合排障」。页面会载入重试截图、[SSO 手册](./spring-ai-multimodal/samples/SSO-guide.pdf) 和 [示例录音](./spring-ai-multimodal/samples/question.wav)。发送后，在「排障详情」核对语音转写和错误码 `SSO-401`，点击回答中的引用编号查看手册第 2 页。
3. 不再上传附件，直接追问「需要附上密码吗？」。点击「检索过程」查看本轮引用。也可以允许浏览器访问麦克风录音，或上传 30 秒以内的单声道 WAV。

运行 `./mvnw clean verify` 可执行离线测试，无需模型密钥或 Docker。IDEA 配置、上传限制和接口说明见 [模块 README](./spring-ai-multimodal/README.md)。
