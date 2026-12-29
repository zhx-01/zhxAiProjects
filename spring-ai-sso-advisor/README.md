# 第 7 篇 · Spring AI 高级检索与 Advisor 管道

用虚构的 SSO 服务台手册对比单轮向量检索和带历史、权限、ES BM25、错误码匹配的检索。SSO-401、SSO-900、SSO-099 都是本例内部编码。

## 启动网页实战

准备 JDK 25、Docker Compose，以及 DeepSeek 和百炼的 API Key。以下命令在工程根目录的同一个终端中执行。工程自带 Maven Wrapper 和前端页面。首次下载镜像、Maven 和依赖需要网络。

### 1. 启动 Milvus 和 Elasticsearch

在包含 `compose.yaml` 的模块目录执行以下命令。如果上一篇的 Milvus 已在本机 `19530` 端口运行，只执行 `docker compose up -d --wait elasticsearch`。

```bash
docker compose up -d --wait
```

`docker compose ps` 可查看容器状态。Milvus 依赖 etcd 和 MinIO。Milvus 和 Elasticsearch 分别在本机 `19530` 和 `9200` 端口提供服务，数据写入独立的 Docker 卷。

**也可以由 Spring Boot 启动容器。** 确保 Docker 引擎已运行，工作目录为包含 `compose.yaml` 的模块目录。如果本模块没有正在运行的容器，可以跳过上面的手动命令，完成第 2 步后直接运行应用。Spring Boot 会调用 Compose 并等待服务就绪。已按上面的命令启动服务时，应用会复用现有容器。

- 复用上一篇的 Milvus 时，先按上面的命令单独启动 Elasticsearch。若两项服务都已由外部管理，可设置 `SPRING_DOCKER_COMPOSE_ENABLED=false` 跳过 Compose。外部服务地址通过 `MILVUS_HOST`、`MILVUS_PORT` 和 `SSO_ES_URL` 配置。
- 如果本模块只启动了部分容器且没有复用外部服务，执行 `docker compose up -d --wait` 补齐。应用采用 `start-only`，退出时保留容器。结束练习后，用 `docker compose stop` 停止本模块的服务。

### 2. 配置 DeepSeek 和百炼

DeepSeek 的 `deepseek-flash` 负责改写问题和生成回答，百炼的 `text-embedding-v4` 负责生成 1024 维向量。建索引和问答都会消耗云端额度。 [DeepSeek 文档](https://api-docs.deepseek.com/zh-cn/) · [百炼文档](https://help.aliyun.com/zh/model-studio/embedding-interfaces-compatible-with-openai/)

在 macOS 的 zsh 或 Bash 中执行下面这段命令，按提示依次输入两家的 API Key。输入时不回显。

```bash
{
  printf 'DeepSeek API Key: '
  read -rs DEEPSEEK_API_KEY
  printf '\n百炼 API Key: '
  read -rs DASHSCOPE_API_KEY
  printf '\n'
  export DEEPSEEK_API_KEY DASHSCOPE_API_KEY
}
```

以北京地域为例，将 `{WorkspaceId}` 换成百炼工作空间 ID。其他地域请从控制台复制与密钥匹配的接口地址，保留末尾的 `/compatible-mode/v1`。

```bash
export DASHSCOPE_BASE_URL='https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/compatible-mode/v1'
```

请勿将密钥提交到仓库。只使用可以发送给云端模型的测试资料。可通过 `DEEPSEEK_BASE_URL` 自定义 DeepSeek 地址。

### 3. 启动 Spring Boot

在同一个终端执行以下命令。

```bash
./mvnw spring-boot:run
```

也可在 IDEA 中打开模块的 `pom.xml`，选择 JDK 25，在 `SsoApplication` 的运行配置中设置上述三个环境变量，工作目录选模块根目录，再运行主类。打包后也可在同一目录执行 `java -jar target/spring-ai-sso-advisor-0.0.1-SNAPSHOT.jar`。

### 4. 打开问答页面

日志出现 `SSO index ready: 6` 后，访问 [http://127.0.0.1:8087/](http://127.0.0.1:8087/)。应用仅绑定本机，若设置了 `SERVER_PORT`，请替换链接中的端口。直接双击 HTML 无法调用带认证的接口。

浏览器首次访问会弹出 HTTP Basic 登录框。演示员工为 `alice` / `demo-alice`，管理员为 `ops` / `demo-ops`。点击右上角头像可切换账号，需输入对应演示密码。切换时清空屏幕上的对话，每个账号的历史独立保存在服务器会话中。刷新页面时会使用浏览器缓存的 Basic 身份，切换用的认证头只保留在当前页内存中。演示账户只用于本机测试。

### 5. 对比基础 RAG 和高级 RAG

1. 用 `alice` 登录，确认右上角显示「云端模型」，选择「高级 RAG」，点击「SSO 登录过期」。每次等回答出现后，依次点击快捷追问「提示登录状态已失效。」「那需要重置密码吗？」
2. 在第三轮回答下点「用基础 RAG 再问」。打开两条回答的「检索过程」，比较基础模式的原话和高级模式的改写句，检查后者是否保留了「登录状态已失效」。点击回答里的 `[1]` 展开原文，核对 `sso-login.md` 和 `sso-password.md` 各自的适用条件。云端改写、排名和回答可能与文中示例不同。
3. 切回「高级 RAG」，继续追问「重新登录还是不行，提示 SSO-401」。查看「多路检索」中向量、ES BM25 和错误码的命中结果，再核对 RRF 融合、重排和最终引用。手机上点击「检索过程」进入详情。耗时为服务端同步 Advisor 链总耗时。
4. 点击「新对话」清空当前身份的服务端历史和页面记录。用两个账号分别问「管理员如何核对 SSO-900？」验证权限。普通员工不应收到管理员手册或原文。

切换模式本身不会请求模型，点击示例、追问或「再问」会立即发起请求。基础模式不读写历史，高级模式最多记住最近三条成功的提问。同一浏览器会话的多个标签页共享同一账号的服务端历史。

页面文件位于 src/main/resources/static。GET /api/sso/csrf 返回当前身份、环境标记和 CSRF 令牌，POST /api/sso/reset 只清空当前账号的提问历史。回答中 sources 是已校验的文件名，trace.references 按文档 ID 返回本轮实际引用的正文，未引用的候选不返回正文。

## 单独验证 Elasticsearch BM25

Elasticsearch 9.2.5 仅在本机 9200 端口供教学使用，示例关闭了 ES 鉴权。请勿将测试节点暴露到公网或接入生产集群。用 SSO_ES_URL 可切换独立测试节点。首次启动时 Bm25.java 读取 src/main/resources/es-mapping.json，新建 sso-advisor-bm25-v1 索引。随后按同一批手册 ID 写入六条正文与元数据。向量模型切换不影响这里的纯文本索引。

高级接口每轮只用主检索句查询 ES 一次。bool.filter 限定分类、角色和有效状态，match 在正文中检索，最多取三条。trace.bm25 记录可见的 ES 结果，trace.keywords 单独记录完整错误码匹配。两路向量、一份 BM25 结果和一次精确匹配在 Java 里按 RRF 融合。若员工明确报错但所有候选都不含原码，重排阶段清空资料，接口返回 no_evidence。

在应用完成索引后可单独查看第四轮 BM25 命中。

```bash
curl -sS -X POST 'http://127.0.0.1:9200/sso-advisor-bm25-v1/_search?filter_path=hits.hits._id,hits.hits._score' \
  -H 'Content-Type: application/json' -d '{
  "size": 3, "_source": false,
  "query": {"bool": {
    "must": {"match": {"content": {
      "query": "SSO 重新登录仍提示 SSO-401，怎么办？",
      "minimum_should_match": "60%"
    }}},
    "filter": [
      {"term": {"category": "SSO"}},
      {"term": {"state": "ACTIVE"}},
      {"terms": {"audience": ["EMPLOYEE"]}}
    ]
  }}
}'
```

固定样例、回归测试和 BM25 开关对照见 [tools/README.md](tools/README.md)。

## 代码入口

- 本地演示账户为 alice / demo-alice、ops / demo-ops。GET /api/sso/csrf 后携带同一 Cookie、Basic 身份及 X-CSRF-TOKEN 请求 POST /api/sso/basic 或 /api/sso/chat，JSON 仅需 question。
- Knowledge 启动时替换专用集合中六个同名 ID。真实模式用 sso_advisor_demo，固定模式用 sso_advisor_fixture。请勿指向业务集合。
- Scope、Desk、Retrieval 分别处理权限、调用链、查询和融合。仅对当前问题中第一个符合格式的错误码做精确检索。演示在内存扫描 6 篇文档，未启用 Milvus 原生混合检索。RRF 常数 60，向量每路最多 3 条，阈值 0.48，重排后保留 2 条。
- 生产使用前替换演示账号、权限策略和会话存储，关闭 trace，校准阈值。引用校验只检查编号和来源对应关系。示例不提供真实账号操作。
- `./mvnw clean verify` 可独立运行 11 项测试，无需启动 Docker、模型和数据库。
