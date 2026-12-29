# 可选测试工具（Python 3）

只有运行以下脚本才需要 Python 3。要复现固定样例，请先停止占用 8087 端口的应用，保留按[工程说明](../README.md)启动的 Milvus 和 Elasticsearch，在模块目录依次打开三个终端。此模式无需真实 API Key。

- `tools/mock_models.py` 模拟 DeepSeek 和百炼 Embedding 接口，只支持配套问句。
- `tools/ask.py` 自动发送多轮问题。`--check` 按固定数据验证检索与回答，仅适用于 `fixture` 模式。

```bash
# 终端 1
python3 tools/mock_models.py
```

```bash
# 终端 2
./mvnw spring-boot:run -Dspring-boot.run.profiles=fixture
```

```bash
# 终端 3，看到 SSO index ready: 6 后执行
python3 tools/ask.py --check
```

固定接口在 18447 端口返回预设向量、改写句和答复。搜索、权限过滤、RRF、重排和引用校验由应用、Milvus 与 Elasticsearch 执行。脚本输出 11 个响应，断言不通过会异常退出。tools/fixture-results.json 是本次 Milvus Lite 和 Elasticsearch 9.2.5 实跑记录，向量查询并发执行，映射键排列顺序可能不同。完整 Milvus 使用 compose.yaml 即可。Lite 的同步加载进度接口不兼容，本次在 Lite 创建集合后以 SPRING_AI_VECTORSTORE_MILVUS_INITIALIZE_SCHEMA=false 重启应用复用集合。

## 关闭 BM25 做对照

对比开关时保持固定接口和 Milvus 运行，先停止 Java 应用，再分别在终端 2、3 执行下列命令。

```bash
# 终端 2，关闭 BM25
SSO_BM25_ENABLED=false ./mvnw spring-boot:run -Dspring-boot.run.profiles=fixture

# 终端 3，按关闭 BM25 时的预期检查 11 个响应
python3 tools/ask.py --check --no-bm25
```

第四轮 troubleshooting 的 RRF 得分由关闭时的 1/61 增至开启时的 2/61。两组最终都引用 sso-troubleshooting.md。单独的 --no-bm25 仅调整断言，开关由应用启动参数控制。

