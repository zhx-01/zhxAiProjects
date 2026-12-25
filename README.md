# zhx-ai-projects

AI 示例项目集合。各模块的用途、主要功能和技术版本统一记录在本文件中。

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
