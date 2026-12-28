# Spring AI RAG · Mac 更新后 VPN 连不上

本工程是《Spring AI RAG 检索增强生成》，单独运行即可。准备 JDK 25、Docker Compose、DeepSeek 和阿里云百炼的 API Key。手册是虚构案例，只使用可发送给云服务的测试资料。百炼接收片段和问题，DeepSeek 接收问题和命中的原文。示例没有用户认证，服务和 Milvus 仅绑定本机，不能直接开放给其他用户。

## 启动

在本目录执行。下例使用百炼北京地域的业务空间地址，按[百炼文档](https://help.aliyun.com/zh/model-studio/embedding-interfaces-compatible-with-openai/)替换业务空间 ID 并使用同地域密钥。如果本机已有服务占用 19530，可复用运行中的 Milvus，跳过第一行。如需切换地址可设置 MILVUS_HOST 和 MILVUS_PORT。示例使用独立集合 vpn_rag_demo，默认应用端口 8086 可用 SERVER_PORT 调整。

```bash
docker compose up -d --wait
export DEEPSEEK_API_KEY='你的 DeepSeek API Key'
export DASHSCOPE_API_KEY='你的百炼 API Key'
export DASHSCOPE_BASE_URL='https://你的业务空间ID.cn-beijing.maas.aliyuncs.com/compatible-mode/v1'
./mvnw spring-boot:run
```

## 跟着第 01～09 节观察数据

如果已经启动普通模式，先用 Ctrl+C 停止应用。Milvus 保持运行。以下三种方式任选其一，同时只启动一个应用。

- 普通模式执行上面的启动命令，使用 vpn_rag_demo 集合，手动上传资料，适合第 10～13 节。
- 云端演示模式在配置好两把密钥和百炼地址后执行 `./mvnw spring-boot:run -Dspring-boot.run.profiles=walkthrough`。它会替换 vpn_rag_walkthrough 集合中名为 vpn-handbook 的示例文档，并额外调用模型演示普通问答、单条与批量向量化、阈值对比和带来源的问答，会消耗云端额度。真实分数、命中顺序和回答随模型而变。
- 固定数据模式用于复现文内分数。先启动 Docker Compose 中的 Milvus，在一个新终端运行 `python3 tools/mock_models.py`，在第二个终端运行 `./mvnw spring-boot:run -Dspring-boot.run.profiles=walkthrough,fixture`。终端均从项目根目录进入，不需要 API Key，也不部署本地模型。保持 fixture 在最后，测试集合为 vpn_rag_fixture。请勿自行覆盖集合名或将测试向量与真实向量混用。

两个演示模式都会执行 VpnWalkthrough.java。看到 `VPN walkthrough complete` 后应用继续提供 HTTP 服务，可在另一个终端运行下列命令。手册已经存在，再上传会替换它。以下 Milvus 原文查询命令里的集合名需与所选模式一致。演示只用于随工程附带的虚构手册，切勿将打印原文的演示模式用于真实业务。

tools/mock_models.py 是 Python 3 标准库实现的固定响应测试接口，监听 127.0.0.1:18446。它为示例手册和问题指定单位向量，按示例问题给出固定文字，未调用真实模型。向量相似度、筛选、引用解析和 SSE 输出仍由 Milvus 与 Java 应用执行。测试数据仅验证程序行为，不反映模型效果。

## 在浏览器体验

应用启动后打开 [VPN 手册问答](http://127.0.0.1:8086/)。首页由 Spring Boot 提供，可直接试用。

1. 普通模式下，在「上传手册」中选择 [`vpn-handbook.md`](src/main/resources/kb/vpn-handbook.md)，点击「上传并索引」。两个演示模式已经预载了手册。
2. 选择示例问题或输入自己的问题，再选「同步」或「流式 SSE」并点击「查看解答」。
3. 点击回答中的 `[S1]` 等编号可展开对应的手册片段。流式草稿单独标记，最终解答使用服务端返回的核验结果。

页面可删除本次打开页面后最后上传的手册。页面会在删除前显示文件名，确认后调用删除接口。

## 上传手册

另开终端进入同一目录。文件名主干和来源只接受小写英文、数字和连字符，分别最长 60 和 40 字符。只支持带二级标题的 UTF-8 Markdown，单文件最多 256 KB。文档 ID 为文件名去掉 .md，同名上传会先删除原有片段再写入新片段。这个示例操作没有事务保护，更新中断需要重新上传。

```bash
curl -sS http://127.0.0.1:8086/api/knowledge/documents \
  -F 'file=@src/main/resources/kb/vpn-handbook.md' \
  -F 'category=vpn' -F 'source=itdesk'
```

预期返回 indexed，文档 ID 为 vpn-handbook，chunkCount 为 3。可查询实际保存的片段。

```bash
curl -sS http://127.0.0.1:19530/v2/vectordb/entities/query \
  -H 'Content-Type: application/json' \
  --data '{"collectionName":"vpn_rag_demo","outputFields":["doc_id","metadata","content"],"limit":10}'
```

## 同步与流式问答

```bash
curl -sS http://127.0.0.1:8086/api/rag/chat \
  -H 'Content-Type: application/json' \
  --data '{
    "category": "vpn",
    "question": "Mac 更新后 VPN 连不上，影响今晚值班。在家用 Wi-Fi，提示认证失败。先查什么？还连不上，工单要附什么？"
  }'
```

```bash
curl -N http://127.0.0.1:8086/api/rag/chat/stream \
  -H 'Accept: text/event-stream' \
  -H 'Content-Type: application/json' \
  --data '{
    "category": "vpn",
    "question": "Mac 更新后 VPN 连不上，影响今晚值班。在家用 Wi-Fi，提示认证失败。先查什么？还连不上，工单要附什么？"
  }'
```

检查是否给出企业账号与多因素认证通知两项检查，以及工单所需的客户端错误码、发生时间、设备类型。来源应指向「VPN 认证失败」。每轮单独回答，问题长度为 1 到 500 个字符，分类固定为 vpn。

SSE 的 delta 是未核验草稿，可能包含 NO_EVIDENCE。前端应以 sources 和 done 为准，收到 error 或未收到 done 就断开时丢弃草稿。对未审核内容敏感的页面请用同步接口。模型输出无法保证，服务端校验编号属于本次候选集，仍需核对原文是否支持结论。

再把 question 换为「Mac 更新后 VPN 提示认证失败，公司指定回退到哪个 macOS 版本？」。手册未规定版本，预期返回 no_evidence 和空来源。

## 删除与验证

下面的操作会删除本例 vpn-handbook 的全部片段。再次问答应找不到资料。需要继续演示时，重新执行上传命令。

```bash
curl -i -X DELETE http://127.0.0.1:8086/api/knowledge/documents/vpn-handbook
```

运行 `./mvnw clean verify` 执行离线单元测试。用 `docker compose down` 停止本项目的容器并保留卷。
