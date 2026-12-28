# Spring AI 对话记忆与会话管理

该工程包含 [VPN 工单页](src/main/resources/static/index.html) 和 [普通多轮聊天页](src/main/resources/static/chat.html)。两页由同一个 Spring Boot 应用提供。应用使用 DeepSeek 生成回复，MySQL 保存会话，Redis 缓存工单的近期历史。

## 1. 前置条件

| 项目 | 要求 |
| --- | --- |
| IntelliJ IDEA | 选择支持 Java 25 的版本，例如 [2025.3](https://www.jetbrains.com/idea/whatsnew/2025-3/) 或更高版本。用普通 Java Application 运行配置启动 |
| JDK | 安装 JDK 25，终端执行 `java -version` 确认版本 |
| Maven | 工程自带 Maven Wrapper 3.10.0，首次导入需能访问 Maven Central 下载依赖 |
| MySQL 和 Redis | 本地演示用 Docker Engine 和 Docker Compose v2，首次需能拉取 MySQL 8.4 和 Redis 7.4 镜像。也可连接已运行的 MySQL 与 Redis |
| DeepSeek | 在 [DeepSeek 开放平台](https://platform.deepseek.com/) 创建可用的 API Key，确保本机能访问 API。项目使用 `deepseek-flash` |
| 本地端口 | 应用使用 `8080`。用配套 Compose 时，MySQL 使用 `3306`，Redis 使用 `6379` |

Spring Boot 4.2.1 和 Spring AI 2.1.1 由 [pom.xml](pom.xml) 统一管理。前端资源位于 `src/main/resources/static/`，随应用一起构建和启动。

## 2. 从源码在 IDEA 启动

1. **打开 Maven 项目。** 克隆仓库或解压配套源码包后，在 IDEA 选择 **File → Open**，打开 `spring-ai-session-memory/pom.xml` 所在的工程，等待 Maven 导入。 [JetBrains Maven 导入说明](https://www.jetbrains.com/help/idea/maven-support.html)
2. **设置 JDK 和 Maven。** 在 **File → Project Structure → Project** 将 **SDK** 设为 JDK 25。在 **Settings → Build, Execution, Deployment → Build Tools → Maven** 让 **Maven home path** 使用 Maven Wrapper，并在 **Maven → Runner** 将 **JRE** 设为项目的 JDK 25。 [JetBrains JDK 与 Maven Runner 配置说明](https://support.jetbrains.com/hc/en-us/articles/40252201177618-Which-JDK-is-IntelliJ-IDEA-using-for-your-project)
3. **启动数据库和缓存。** 在 IDEA 的 Terminal 中进入有 `compose.yaml` 的工程根目录，执行下面的命令。确认 MySQL 和 Redis 都显示 `healthy`。如果已有这两个服务，按第 4 节填写其连接参数即可。

```bash
docker compose up -d --wait
docker compose ps
```

4. **设置 DeepSeek 密钥。** 工程已附带共享运行配置 [ItDeskApplication](.run/ItDeskApplication.run.xml)。打开 **Run → Edit Configurations**，复制一份 `ItDeskApplication` 作为本地配置，取消勾选 **Store as project file**，在 **Environment variables** 中添加变量 `DEEPSEEK_API_KEY`，值填自己的密钥。密钥只填在本地配置里。 [JetBrains Application 配置说明](https://www.jetbrains.com/help/idea/run-debug-configuration-java-application.html)
5. **运行应用。** 选择刚配置的运行项，点击 **Run**。启动类是 `com.example.itdesk.ItDeskApplication`，工作目录为工程根目录。若运行列表里还没看到共享配置，也可以先打开该类，用 `main` 方法旁的绿色箭头创建本地配置，再按上一步填写密钥。

## 3. 打开页面验证

| 页面 | 试跑步骤 |
| --- | --- |
| [VPN 工单页](http://127.0.0.1:8080/) | 用 `alice` / `demo-alice` 登录。发送预填的「Mac 更新后 VPN 连不上，影响今晚值班。」，再点「填入追问示例」发送第二轮。草稿保留 Mac 和影响范围，并补齐网络环境与报错 |
| [普通多轮聊天页](http://127.0.0.1:8080/chat.html) | 登录后打开页面，先发送「我用的是 Mac，VPN 连不上。」，再发送「我刚才说用的是什么设备？」。助手通过同一会话的前文回答 Mac |

刷新后可以恢复当前会话，点击「新会话」可以从空历史开始。另有同租户的 `bob` / `demo-bob` 和另一租户的 `ops-alice` / `demo-ops-alice` 两个演示账号，两者访问 Alice 的会话都会收到 HTTP 404。

工单接口用最近最多六轮和 12,000 字符预算组装上下文。普通聊天通过 `SessionAdvisors` 在活跃历史超过 20 轮后的本轮结束时裁剪到 10 轮。完整历史都保存在 MySQL。

## 4. 使用已有 MySQL 和 Redis

配置项由 [application.yml](src/main/resources/application.yml) 读取。使用配套 Compose 时，下面的默认参数和容器配置相配。连接已有服务时，把所需变量填到同一个 IDEA 本地运行配置中。

| 环境变量 | 默认值或用途 |
| --- | --- |
| `DEEPSEEK_API_KEY` | 必填，DeepSeek 开放平台发放的密钥 |
| `DEEPSEEK_BASE_URL` | `https://api.deepseek.com` |
| `ITDESK_DB_URL` | `jdbc:mysql://127.0.0.1:3306/itdesk?connectionTimeZone=UTC` |
| `ITDESK_DB_USER` | `itdesk` |
| `ITDESK_DB_PASSWORD` | `itdesk-local`，供本地 Compose 演示 |
| `ITDESK_DB_INIT_SCHEMA` | `always`，启动时初始化会话表。已由迁移工具建表时设为 `never` |
| `ITDESK_REDIS_HOST` | `127.0.0.1` |
| `ITDESK_REDIS_PORT` | `6379` |
| `ITDESK_REDIS_PASSWORD` | 默认空，连接启用认证的 Redis 时填写 |

连接已有 MySQL 时，先准备一个采用 `utf8mb4` 的数据库。默认自动建表需要数据库账号有建表权限。需要手动部署表结构时，先执行 [db/schema-mysql.sql](db/schema-mysql.sql)，再配置 `ITDESK_DB_INIT_SCHEMA=never`。Redis 不可用时，近期上下文从 MySQL 读取。

## 5. 终端启动和测试

先启动 MySQL 与 Redis。在项目根目录运行下面的命令。用 `mvnw -v` 核对终端实际使用的 Maven 和 JDK。

**macOS / Linux**

```bash
./mvnw -v
export DEEPSEEK_API_KEY='替换成自己的 API Key'
./mvnw spring-boot:run
```

**Windows PowerShell**

```powershell
.\mvnw.cmd -v
$env:DEEPSEEK_API_KEY = '替换成自己的 API Key'
.\mvnw.cmd spring-boot:run
```

执行全量构建与测试：

```bash
./mvnw clean verify
```

Windows 对应 `.\mvnw.cmd clean verify`。自动化测试使用内存 H2、本地模拟 DeepSeek 和 Redis 测试替身，可以独立于 MySQL、Redis 和真实 API Key 执行。

## 6. 启动排查

| 现象 | 检查方式 |
| --- | --- |
| `release version 25 not supported` | 检查 IDEA 项目 SDK、Maven Runner 的 JRE。终端路径可用 `./mvnw -v` 核对 |
| 缺少 `DEEPSEEK_API_KEY` 或生成时返回 502 | 查看当前运行配置的环境变量、密钥权限和 API 网络连通性 |
| MySQL 连接失败或表初始化失败 | 用 `docker compose ps` 检查服务，再核对 JDBC 地址、用户、密码和建表权限 |
| 应用端口 8080 已被占用 | 在运行配置设置 `SERVER_PORT=8081`，浏览器改用对应端口 |
| 普通聊天页打开后跳到登录或工单页 | 先在工单首页登录，再打开 `/chat.html` |

结束演示时，先停止 IDEA 中的应用，再执行 `docker compose down` 停止依赖服务。MySQL 命名卷保留已保存的会话。

## 7. 接口速查

| 方法和路径 | 用途 |
| --- | --- |
| `GET /api/viewer` | 读取登录身份和页面使用的 CSRF token |
| `POST /api/conversations` | 创建工单会话 |
| `GET /api/conversations/{id}` | 恢复工单会话 |
| `POST /api/conversations/{id}/turns` | 提交 `{"message":"本轮报障文字"}` 并返回工单草稿 |
| `POST /api/chat-sessions` | 创建普通聊天会话 |
| `GET /api/chat-sessions/{id}` | 恢复普通聊天历史 |
| `POST /api/chat-sessions/{id}/messages` | 提交 `{"message":"本轮消息"}` 并返回助手回复 |
