# 第 9 篇 · 从图片理解到多模态问答

一个本机运行的 Spring AI 服务台。用截图、PDF 和语音回答同一条 SSO 报障，点击回答编号可核对实际引用的手册段落。错误码、时间、演示账号及手册均为教学数据。

## 1. 准备

- JDK 25、Docker 和 Compose v2。工程自带 Maven Wrapper。首次启动需要下载 Maven 依赖和容器镜像。
- 开通 [DeepSeek](https://api-docs.deepseek.com/zh-cn/) 的 `deepseek-flash`，并在百炼同一地域、同一工作空间开通 [qwen3-vl-plus](https://help.aliyun.com/zh/model-studio/vision)、[qwen3-asr-flash](https://help.aliyun.com/zh/model-studio/recording-file-recognition-qwen) 和 [text-embedding-v4](https://help.aliyun.com/zh/model-studio/embedding-interfaces-compatible-with-openai/)。
- 默认直接调用云端服务。建索引和提问会产生费用。截图和无文字的扫描页、录音会发送给百炼。问题、手册和选中的 PDF 片段会按检索及回答需要交给云端模型。只使用已获授权的脱敏数据。不要上传真实凭证或个人资料。
- 安全检查和校验示例是教学实现。不要改成公网监听，不要直接接入生产环境。

## 2. 启动

进入含 `pom.xml` 的工程根目录，在同一终端设置环境变量。以下命令适用于 Bash 和 macOS zsh。密钥按提示输入，不会回显。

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

以下示例使用北京地域。务必将 `{WorkspaceId}` 替换成工作空间 ID，或从控制台复制与密钥地域匹配的兼容接口地址。保留末尾的 `/compatible-mode/v1`，不要重复追加模型路径。

```bash
export DASHSCOPE_BASE_URL='https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/compatible-mode/v1'
```

启动 Docker 后运行下列命令。没有安装独立 Maven 也可以使用。Windows 可在 IDEA 中用 JDK 25 导入 pom.xml，在 SsoApplication 运行配置中填写上述三个环境变量，工作目录设为工程根目录。使用 IDEA 时先执行 Maven 的 process-resources，让样例进入 classpath。

```bash
./mvnw spring-boot:run
```

- 默认由 Spring Boot 调用 compose.yaml 启动 Milvus 和 Elasticsearch，首次拉镜像请耐心等待。若已有两项服务，先执行 `export SPRING_DOCKER_COMPOSE_ENABLED=false`。已启动其中一项时请先补齐另一项，或停止旧的教学容器再运行本工程。默认端口为 19530 和 9200。可通过 `MILVUS_HOST`、`MILVUS_PORT` 和 `SSO_ES_URL` 指定独立测试实例。
- 使用独立集合 `sso_media_demo` 和索引 `sso-media-bm25-v1`，启动时更新 6 个固定教学 ID。请勿指向业务集合。Milvus 向量维数与百炼输出均为 1024。ES 关闭了认证，只绑定本机。Compose 会占用本机端口，和前面几篇同时运行时请先确认服务复用方式。
- 看到 `SSO index ready: 6` 后打开 [本机服务台](http://127.0.0.1:8089/)。浏览器 HTTP Basic 登录使用 `alice` / `demo-alice`。另一个本机演示身份为 `ops` / `demo-ops`。切换身份可用另一个浏览器配置文件。若已设置 SERVER_PORT，替换访问端口。
- 看到 401 时先区分本机登录、模型密钥和本例业务错误码 SSO-401。云端 403/404 请核对工作空间、地域、权限、模型名和地址。视觉模型可通过 `SSO_VISION` 指定，DeepSeek 地址可通过 `DEEPSEEK_BASE_URL` 调整。
- Ctrl+C 停止应用。默认保留搜索服务，可在工程根目录执行 `docker compose stop` 停止本工程启动的容器。

## 3. 从网页复现

网页使用原生 HTML、CSS、JavaScript，随应用启动。选择教学样例只会填充输入区，点「发送」才调用模型。每次独立验证前先点「新对话」。

| 操作 | 核对点 |
| --- | --- |
| 截图识别 | 选中 before.png。只提示登录状态已失效，无需直接重置密码。 |
| 前后对比 | 按 before.png、after.png 的顺序对比，最新错误码为 SSO-401。 |
| 综合排障 | 使用 after.png、SSO-guide.pdf、question.wav。核对转写、排障手册和 PDF 第 2 页。 |
| 连续追问 | 只发「需要附上密码吗？」。检查独立检索句、引用和保密提示。 |
| PDF 单独问答 | 上传 SSO-guide.pdf，问「仅登录状态失效时需要重置密码吗？」。对照第 1 页。 |
| 冲突 | 选 after.png，文字填「还有 SSO-404」。前端应提示核对编号。 |
| 重新开始 | 新对话后不上传文件，检查已清除旧 PDF 和提问。 |

`samples/` 含两张虚构截图、两页可选中文字的 PDF 和一段中文合成录音。它们会随构建打包到网页可加载的静态资源目录。不要把私人资料放入这个目录。录音内容为「我已经重新登录过了，还是进不去报销系统。请问提交工单要提供什么？」

点击图片预览，点击回答编号展开引用，点「检索过程」查看不同通道的命中情况。手机上点「收起」返回对话。语音录入需要 localhost 或安全上下文与麦克风权限。可改用上传 WAV。朗读使用浏览器 speechSynthesis，设备需有可用语音。不同系统的语音服务可能联网。

## 4. 接口和限制

先 GET `/api/multimodal/csrf`，使用同一登录身份、Cookie 和返回的 token。POST 请求通过 `X-CSRF-TOKEN` 带上 token。前端已实现这些步骤。

- `POST /api/multimodal/chat` 使用 multipart/form-data。必填 conversationId，限 1 到 64 个英文字母、数字、下划线和连字符。question、images、documents、audio 至少有一项。同名 images 字段可重复上传。
- `POST /api/multimodal/reset` 使用表单字段 conversationId，清除当前身份的这组会话记录。每个 HttpSession 最多 8 组，空闲 20 分钟超时。刷新会新建对话 ID，建议点「新对话」释放旧会话。
- 文本限 500 字，截图最多 3 张 PNG/JPEG，每张最多 4 MB、1200 万像素。音频限一段 30 秒内单声道 16 kHz、16 位 PCM WAV。每轮一份 PDF，最多 20 页，其中空文本页最多 2 页。单文件 8 MB，总请求 22 MB。
- 返回 transcript、vision、pages 和 reply。reply.trace 中 vector、bm25、keywords 是共享检索，pdf 是本次会话的临时选块，ranked 是合并后的候选，references 只包含回答实际引用的片段。elapsedMs 只计算同步 Advisor 调用，不含上传、OCR 与 ASR。
- PDF 每块 800 个 UTF-16 代码单元，相邻重叠 80 个。页码是 PDF 的物理页序。无文字页转 PNG 做 OCR，带文字页眉的扫描件可能需要先做完整 OCR。上传新 PDF 替换旧 PDF。每轮不超过 2 个共享候选和 2 个 PDF 块。当前策略适合短手册定位，不能替代长文档全文总结。
- 同一问题只比较各输入的首个规范编号。引用校验可排除未知编号，不保证结论一定正确。生产版还需要凭据管理、并发限制、附件隔离与恶意文件检查、提示注入防护和鉴权后的资料分发。关闭调试追踪，勿将错误原文和密钥回传浏览器。

## 5. 代码入口与测试

`src/main/java/com/example/itdesk/sso/` 下，Inputs 校验媒体，Bailian 调用视觉和语音接口，Manual 解析和选择 PDF 块，MultiController 处理表单与会话，Desk 组装 Advisor 及校验引用，Retrieval、Knowledge、Bm25 和 Scope 负责检索与权限。网页位于 `src/main/resources/static/`。

```bash
./mvnw clean verify
```

单元测试读取 samples 下的真实文件，不需要密钥、Docker 或云端额度。测试覆盖 WAV 和图片校验、PDF 分页与扫描页分支、同页引用、错误码冲突、身份和会话键、BM25 权限过滤和融合排序。真机联调需按前述步骤配置模型与搜索服务。
