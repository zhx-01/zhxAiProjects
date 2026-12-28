# Spring AI 工单草稿示例

输入一条 VPN 报障描述，DeepSeek 提取故障分类、设备、影响范围和待补字段。Spring Boot 同时提供网页和 API。

## 环境准备

| 项目 | 版本或配置 |
| --- | --- |
| JDK | 25 |
| Maven Wrapper | 3.10.0 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| 模型 | DeepSeek `deepseek-flash` |
| API Key | 运行前设置环境变量 `DEEPSEEK_API_KEY` |

## 运行

在项目根目录执行以下命令。

```bash
export DEEPSEEK_API_KEY='替换成自己的 API Key'
./mvnw spring-boot:run
```

Windows 使用 `mvnw.cmd`，在 PowerShell 中用 `$env:DEEPSEEK_API_KEY` 设置密钥。在 IntelliJ IDEA 中也可以给 `ItDeskApplication` 的运行配置设置该环境变量。

浏览器打开 [http://127.0.0.1:8080/](http://127.0.0.1:8080/)，点击「生成工单草稿」。页面会展示字段和待补信息，展开「查看原始 JSON」可看到接口响应。

## 项目结构

```text
spring-ai-structured-output/
├── pom.xml
├── mvnw / mvnw.cmd
├── .mvn/wrapper/maven-wrapper.properties
└── src/
    ├── main/
    │   ├── java/com/example/itdesk/
    │   │   ├── ItDeskApplication.java
    │   │   ├── TicketDraft.java
    │   │   └── TicketDraftController.java
    │   └── resources/
    │       ├── application.yml
    │       └── static/index.html
    └── test/java/com/example/itdesk/TicketDraftHttpTest.java
```

## 接口与测试

| 路径 | 用途 |
| --- | --- |
| `GET /` | 工单草稿页面 |
| `POST /api/ticket-drafts/entity` | 用 `.entity()` 将模型回复转换为 `TicketDraft`，网页调用此接口 |
| `POST /api/ticket-drafts/json` | 手动解析模型原文，用于观察语法错误和字段映射错误 |

两个 POST 接口都接收包含 `message` 的 JSON 对象。

```bash
./mvnw clean verify
```

测试使用回环地址上的模拟 DeepSeek 服务，可直接运行，无需真实密钥。
