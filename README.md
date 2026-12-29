# zhx-ai-projects

AI 示例项目集合。各模块的用途、主要功能和技术版本统一记录在本文件中。

### [spring-ai-chat](./spring-ai-prompt/)

通过spring ai对接大模型实现聊天功能

## 环境准备

| 项目 | 版本 | 环境准备 |
| --- | --- | --- |
| JDK | 25 | 安装 JDK 25，并将 `JAVA_HOME` 指向该版本。 |
| Apache Maven | 3.10.0 | 使用项目自带的 Maven Wrapper。 |
| Spring Boot | 4.2.1 | 由 `pom.xml` 中的 Spring Boot 父 POM 指定。 |
| Spring AI | 2.1.1 | 由 `pom.xml` 中的 Spring AI BOM 统一管理。 |
| DeepSeek | `deepseek-flash` | 在 [DeepSeek 开放平台](https://platform.deepseek.com/) 创建 API Key，启动时通过 `DEEPSEEK_API_KEY` 环境变量传入。 |

在项目根目录运行 `./mvnw --version`，确认 Maven 为 3.10.0、Java 为 25。Windows 下使用 `mvnw.cmd`。

设置 `DEEPSEEK_API_KEY` 后，运行 `./mvnw spring-boot:run`。浏览器打开 `http://127.0.0.1:8080/` 即可试用 VPN 报障助手。

执行 `./mvnw clean verify` 可完成编译、集成测试和打包。集成测试使用本地模拟 DeepSeek 服务，可直接运行。

## 项目结构

```text
spring-ai-chat/
├── .gitignore
├── .mvn/
│   └── wrapper/
│       └── maven-wrapper.properties   # 锁定 Maven 3.10.0
├── mvnw
├── mvnw.cmd
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/com/example/itdesk/
    │   │   ├── ItDeskApplication.java # Spring Boot 启动类
    │   │   └── ChatController.java    # 同步聊天与 SSE 接口
    │   └── resources/
    │       ├── application.yml        # DeepSeek 和服务配置
    │       └── static/
    │           └── index.html         # VPN 报障聊天页
    └── test/
        └── java/com/example/itdesk/
            └── ChatHttpTest.java      # 聊天接口集成测试
```

## 模块介绍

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
