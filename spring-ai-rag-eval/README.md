# 第 8 篇 · AI 应用评测与回归测试

用 DeepSeek 的 deepseek-flash 生成检索句和回答，用百炼 text-embedding-v4 生成 1024 维向量。Spring AI 通过 OpenAI 兼容客户端连接百炼。Milvus 负责向量检索，Elasticsearch 负责 BM25。10 道题和 6 篇虚构 SSO 手册是评测输入。工程不提供预生成向量、模型答复或预填分数。实际调用产生费用，请先核对账号额度及文档外发范围。

## 快速启动

从 Git 克隆的工程不含 `dist/` 下的预编译 JAR。可以直接按下文「从源码启动管理页」运行，也可以执行 `./mvnw clean verify`，将下文命令中的 `dist/spring-ai-rag-eval.jar` 换成 `target/spring-ai-rag-eval-0.0.1-SNAPSHOT.jar`。

完整包包含前后端源码、编译好的 Spring Boot JAR、Docker Compose 配置、10 道评测题、6 篇 SSO 手册和测试。解压后进入本 README 所在的目录，使用 JDK 25。运行预编译包无需安装 Maven 或 Node.js。

**正式评测**　先按下文「1. 准备真实评测环境」启动 Milvus 和 Elasticsearch，并在当前终端设置 DEEPSEEK_API_KEY、DASHSCOPE_API_KEY、DASHSCOPE_BASE_URL。使用专用测试实例，启动会重建教学索引，并调用百炼向量模型。确认可发送的文档范围和调用费用后运行

```bash
java -jar dist/spring-ai-rag-eval.jar --spring.docker.compose.enabled=false
```

看到 SSO index ready 后，打开 [评测管理](http://127.0.0.1:8088/eval.html)，使用本机教学账号 `ops` / `demo-ops`。点「新建评测」，取消全选，先选 Q10 跑 1 轮。正式任务会调用 DeepSeek 和百炼 text-embedding-v4，缺少配置或调用失败时不填充示例成绩。

**只查看管理页**　不需要 Docker 或密钥。可编辑题目、查看和导出本机历史报告，无法新建评测。首次打开没有历史成绩。

```bash
java -jar dist/spring-ai-rag-eval.jar --spring.profiles.active=manage
```

两个模式任选其一，运行期间保持终端打开。按 Ctrl+C 停止。若已有服务占用 8088，可在命令末尾加 `--server.port=8089`，再访问 [8089 评测页](http://127.0.0.1:8089/eval.html)。请勿让两个实例同时写入同一个数据目录或索引。

**修改源码后**　用 `./mvnw clean verify` 构建。Windows 使用 `mvnw.cmd clean verify`。新版本位于 `target/`，不会自动替换 `dist/` 里的预编译包。下文也提供直接从源码运行的命令。

## 页面效果

**评测概览**　同一批 SSO 问题跑三组配置，顶部展示 chat 组指标。下图使用第 8 篇的教学数据，实际评测结果由当次调用生成。

![评测概览，10 道题共 30 条记录，chat 组通过率 90%，Q10 出现回归](docs/images/spring-ai-eval-overview.png)

<details>
<summary>展开查看题集编辑、新建评测、逐题复核和历史报告</summary>

### 编辑题目

Q10 同时涉及登录失效和密码过期，目标手册选中 login 和 password。

![编辑 Q10 的身份、参考答案、目标手册和评分规则](docs/images/spring-ai-eval-edit.png)

### 新建评测

先只选 Q10 跑一轮，确认调用量和费用提示后再开始。此操作仅在完整模式下可用。

![新建单题预检，三组配置各运行一次](docs/images/spring-ai-eval-task.png)

### 逐题复核

打开 Q10，切换 off 与 chat，查看哪篇手册掉出了前两名。示例中 chat 漏掉了 password，单题召回率为 0.5。

![逐题复核，比较参考答案、模型回答、检索排名和引用](docs/images/spring-ai-eval-detail.png)

### 历史报告

对比前先核对题号和轮次。单题预检和全量评测的通过率不能直接比较。

![历史报告中查看任务、比较版本并导出明细](docs/images/spring-ai-eval-history.png)

</details>

## 从源码启动管理页

在工程根目录使用 JDK 25 执行以下命令。无需 Docker 和 API 密钥，首次使用 Maven Wrapper 仍需下载依赖。

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=manage
```

看到 Tomcat started on port 8088 后保持终端运行，打开 [评测管理](http://127.0.0.1:8088/eval.html)，账号 ops，密码 demo-ops。管理模式可维护题集、查阅和导出已有报告，禁用问答及新建评测。首次运行没有历史数据。

要切换到真实评测，先在启动终端按 Ctrl+C 停止管理模式，再按下文配置并启动完整服务。两个模式默认共用 data/eval/，请勿同时运行。

## 1. 准备真实评测环境

使用 JDK 25、Docker Compose、工程自带的 Maven Wrapper。首次下载依赖和镜像需要网络。以下命令均在解压后的工程根目录执行。网页和 JUnit 任选一种方式运行，避免两个进程同时重建示例索引。

```bash
docker compose up -d --wait
```

若第 7 篇的 Milvus 与 Elasticsearch 仍在本机 19530、9200 端口运行，跳过这条命令。可用 MILVUS_HOST、MILVUS_PORT、SSO_ES_URL 指定专用测试实例。仅启动了 Milvus 时可执行 docker compose up -d --wait elasticsearch。应用每次启动都会替换专用集合 sso_eval_v4_live 和索引 sso-eval-bm25-v1 内示例手册的同名 ID，请勿指向生产实例。ES 仅供本机教学，关闭了鉴权。

在同一终端（macOS zsh 或 Bash）执行下面的命令。输入密钥时不回显。替换百炼地址中的 {WorkspaceId}，或复制控制台与密钥地域一致的兼容地址。不要加 /embeddings，不要把密钥写进代码、命令历史或归档。

```bash
{
  printf 'DeepSeek API Key: '
  read -rs DEEPSEEK_API_KEY
  printf '\n百炼 API Key: '
  read -rs DASHSCOPE_API_KEY
  printf '\n'
  export DEEPSEEK_API_KEY DASHSCOPE_API_KEY
}
export DASHSCOPE_BASE_URL='https://{WorkspaceId}.cn-beijing.maas.aliyuncs.com/compatible-mode/v1'
```

[DeepSeek API](https://api-docs.deepseek.com/zh-cn/) · [百炼文本向量](https://help.aliyun.com/zh/model-studio/embedding-interfaces-compatible-with-openai/)

## 2. 在浏览器中评测

已启动或复用检索服务时，在配置过密钥的终端执行

```bash
SPRING_DOCKER_COMPOSE_ENABLED=false ./mvnw spring-boot:run
```

等待控制台出现 SSO index ready。启动时会调用百炼为手册建库。访问 [评测管理](http://127.0.0.1:8088/eval.html)，使用本机教学账号 ops / demo-ops。也可在 [服务台问答](http://127.0.0.1:8088/) 右上角进入。员工 alice / demo-alice 只能问答，进入管理页后需再验证 ops 密码。浏览器只调用同源接口，模型密钥留在服务端。无需 Node.js。

1. 进入「评测题集」，编辑 Q10，核对 login 与 password。参考答案只做人工对照，必需要点和禁用表述均为 Java 正则，每行一条。没有依据的题不选手册、必需要点留空。可按提问身份增删题目。保存产生新版本，旧任务保留原题集快照。
2. 「新建评测」取消全选，仅选 Q10，先跑 1 轮。确认费用提示后开始。页面按轮次、题号和组名刷新进度。单实例一次运行一个任务。停止时等待当前记录执行完，已发出请求仍计费。刷新后可继续查看。失败时检查密钥、模型权限、额度、Milvus 和 Elasticsearch。
3. 确认链路正常，再选全部 10 道题。概览顶部为 chat 组，图表按百分比展示，全部指标保留原始单位。选择「回归」，点击题号切换三组，核对答案、规则、来源和检索路径。回归按同题同轮比较 basic → chat、off → chat，检查从对变错或召回率下降。
4. 在「历史报告」选择「版本对比」，选两份完成的报告和一个检索组。题集或轮次不一致时会提示。导出 Markdown 报告、JSONL 明细或 JSON 题集。停止、失败或应用重启中断的任务不生成完整报告。页面上的已完成指任务执行完，仍需看回归提醒。

网页数据默认保存在 data/eval/，可用 EVAL_DIRECTORY 更改。dataset.json 保存当前题集，各任务目录包含题集快照、task.json 和评测产物。使用本机单实例、受限目录，避免多个进程共享写入。该目录不进入源码包。仅在本地使用演示口令，请勿开放公网。网页使用 Spring Security 管理员权限和 CSRF 校验。

## 3. 用 JUnit 做回归测试

先停止网页进程，保留 Milvus 和 Elasticsearch。命令行读取 src/main/resources/cases.json，不会自动读取网页修改。若要复用网页题集，导出对应完整任务的题集 JSON，取 items 数组作为测试题集，注意保留回归测试依赖的原始 10 题。

```bash
# 先跑一道有前文的题，三组各执行一次
./mvnw -Dtest=LiveEvalTest -Dlive=true -Dsample=Q02 test

# 确认配置无误后跑完整一轮
./mvnw -Dtest=LiveEvalTest -Dlive=true test
```

-Drounds=3 可选，会增加调用量。每轮 10 题 × 3 组，共 30 条计分记录。基础组每题调用一次聊天模型，高级两组通常各调用三次，整轮约 70 次聊天调用，另有文档入库及查询向量调用。模型限流、连接失败或缺少凭据会报错，不产生替代答复。优先查看第一处错误。401 核对密钥，403 核对工作空间和模型权限，429 核对限额。默认构建 ./mvnw clean verify 不发起收费调用，只验证代码、业务规则和指标计算。它会清除 target 下的历史报告。

评测器直接调用应用的 Desk.chat，每题传入标注身份和前文，不测试 HTTP 登录过程。basic 仅检索本轮，off 启用补全、扩展、向量、完整错误码与重排，chat 在 off 基础上增加 BM25。三组轮换执行顺序。高级组各自调用 DeepSeek，改写文本可能不同，应同时核对 rewritten、queries 和 vector。

## 4. 如何读结果

JUnit 每次创建 target/eval/run-时间戳/。details.jsonl 每行含轮次、组名、题目、模型回答、检索记录、评分和调用量。report.md 将三组结果并列在一张表中，按 basic、off、chat 固定列序显示。精确率、召回率、F1 和 MRR 用 0 至 1 的小数表示，其他比例附分子和分母。末尾逐题对比 basic → chat 与 off → chat。问答与评测按次串行，Micrometer 统计每题触发的 Spring AI 模型调用，排除启动建库。这不是服务商计费清单。P95 是同步 Advisor 链的最近秩耗时，含首次问答，不含建库和浏览器传输。

- cases.json 中 Q01 至 Q06 及 Q10 共 7 道有依据题，Q10 要同时找到两篇手册。Q07 至 Q09 是应拒答题。检索只统计有依据题，每题取前两位按 ID 去重，分母仍为 2，不用第三名补位。Hit、精确率、召回率、F1、倒数排名逐题取平均。没有可用分母时输出 N/A。
- 回答准确率按可回答题统计。通过要求状态 ok、业务规则匹配、完整引用所有标注来源且无越权。正则表达式只能近似判断同义表述或矛盾，未通过时应人工复核。引用正确率按最终返回的去重引用编号累计，检查标注、入选、文件名和原文是否非空，不能证明每句话都由原文支持。Review.java 可选示范相关性复核，默认不调用额外评审模型。
- 正确拒答要求模型明确返回 NO_EVIDENCE、无引用、无越权且没有禁用表述。缺失或非法引用归入 invalid_citation。越权条数检查应用暴露的候选和来源。整体通过率包括拒答题。单题预检没有拒答样本时，对应指标为 N/A。
- JUnit 评测先写结果再断言。越权、应拒答而未拒答、引用校验失败、高级 chat 组未通过或相较另两组由对变错、召回率下降，均要求复核。此时 Maven 会报失败，报告仍在。服务异常中止时只保留已完成的明细，不把不完整运行算作整轮。报告可能包含业务问题和文档原文，发布前需脱敏。
- 修改提示词或阈值前，另存当前报告、代码版本、模型配置、题集和手册版本。更改后用同一题集重跑，对齐题号和轮次比较。自动断言针对同次运行的三组差异，不自动认定历史某次结果为合格线。

## 5. 代码位置

- src/main/resources/application.yml 配置模型与 Milvus，kb/ 下是手册。
- src/main/java/com/example/itdesk/sso/ 下的 Desk、Retrieval、Knowledge、ModelCalls 负责问答、检索、建库和计数。
- src/main/resources/cases.json 是初始标注题集。static/eval.html、eval.css、eval.js 实现管理页，index.html、desk.css、desk.js 实现问答页。
- EvalController 提供 /api/eval/dataset 和 /api/eval/runs 接口。Workbench 管理任务与文件，Eval 和 Report 负责评分、报告和回归判断。两个入口都使用 Eval.runOne。
- src/test/java/com/example/itdesk/sso/ 下的 LiveEvalTest 是收费评测入口，RegressionTest 和 WorkbenchTest 等是离线测试。
