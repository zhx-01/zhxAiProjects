package com.example.itdesk.sso;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.Query;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.preretrieval.query.expansion.MultiQueryExpander;
import org.springframework.ai.rag.preretrieval.query.transformation.*;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

@Component
class Retrieval {
    final RetrievalAugmentationAdvisor advisor;
    private final Knowledge kb;
    private final CompressionQueryTransformer compression;
    private final RewriteQueryTransformer normalizer;
    private final MultiQueryExpander expander;
    private final VectorStoreDocumentRetriever vector;

    Retrieval(ChatModel model, VectorStore store, Knowledge kb) {
        this.kb = kb;
        // 三个辅助客户端只调用模型。若再挂载本检索 Advisor，会递归进入改写流程。
        compression = CompressionQueryTransformer.builder()
            .chatClientBuilder(ChatClient.builder(model))
            .promptTemplate(new PromptTemplate("""
                补全追问。只用相关历史补全主语和页面提示，保留错误码，不回答，不猜原因。
                历史：{history}
                当前：{query}""")).build();
        normalizer = RewriteQueryTransformer.builder()
            .chatClientBuilder(ChatClient.builder(model))
            .promptTemplate(new PromptTemplate("""
                规范问法。为{target}生成一条简短中文检索句，保留原意、歧义和错误码，不回答。
                当前：{query}""")).build();
        expander = MultiQueryExpander.builder()
            .chatClientBuilder(ChatClient.builder(model))
            .includeOriginal(true)  // 保留传入的检索句
            .numberOfQueries(1)     // 让模型再写一句
            .promptTemplate(new PromptTemplate("""
                扩展问法。给出{number}条同义问句，保留错误码。每行一句，无编号。
                当前：{query}""")).build();
        vector = VectorStoreDocumentRetriever.builder()
            .vectorStore(store)
            .topK(3)                   // 上限按每条查询计算
            .similarityThreshold(0.48) // 与基础接口使用相同阈值
            .build();
        advisor = RetrievalAugmentationAdvisor.builder()
            .queryTransformers(this::rewrite)     // 原话 → 独立检索句
            .queryExpander(this::expand)          // 一句 → 一到两句
            .documentRetriever(this::retrieve)    // 每句分别查 Milvus
            .documentJoiner(this::join)           // 合并向量、BM25 和错误码排名
            .documentPostProcessors(this::rerank) // 先重排，再取前两篇
            .queryAugmenter(this::augment)        // 原问题 + 证据 → 用户消息
            .order(40)
            .build();
    }

    private static Trace trace(Query q) { return (Trace) q.context().get("trace"); }
    private static Scope scope(Query q) { return (Scope) q.context().get("scope"); }
    static List<String> ids(List<Document> docs) { return docs.stream().map(Document::getId).toList(); }

    private Query rewrite(Query q) {
        Trace t = trace(q);
        // 精确检索只信本轮原话里的错误码，避免沿用上一轮的代码。
        t.code = code(q.text());
        @SuppressWarnings("unchecked")
        var history = (List<String>) q.context().get("history");

        Query standalone;
        if (history.isEmpty()) {
            standalone = normalizer.transform(q);
        } else {
            // 把会话里的字符串转换成补全器能读取的用户消息。
            var messages = history.stream()
                .<Message>map(UserMessage::new).toList();
            Query withHistory = q.mutate().history(messages).build();
            standalone = compression.transform(withHistory);
        }

        t.rewritten = standalone.text().strip();
        if (!t.code.isEmpty() && !t.code.equals(code(t.rewritten))) {
            // 如果改写弄丢或改错了原码，就用原句查。
            t.rewritten = q.text();
        }
        // 追问允许沿用历史中确实出现过的错误码，模型新编的编号不能触发精确匹配。
        if (t.code.isEmpty()) {
            String inferred = code(t.rewritten);
            if (!inferred.isEmpty() && history.stream().anyMatch(h -> code(h).equals(inferred))) {
                t.code = inferred;
            } else if (!inferred.isEmpty()) {
                t.rewritten = q.text();
            }
        }
        // 只替换文本，保留当前请求的权限与追踪信息。
        return q.mutate().text(t.rewritten).build();
    }

    private List<Query> expand(Query q) {
        // 按插入顺序去重，第一条始终是改写或补全后的检索句。
        var variants = new LinkedHashSet<String>();
        variants.add(q.text());
        for (Query variant : expander.expand(q)) {
            String text = variant.text().strip();
            if (!text.isEmpty()) {
                variants.add(text);
            }
        }
        // 模型可能多写几行，应用层再限制一次查询次数。
        trace(q).queries = variants.stream().limit(2).toList();
        return trace(q).queries.stream()
            .map(text -> q.mutate().text(text).build())
            .toList();
    }

    private List<Document> retrieve(Query q) {
        // 检索器读取上下文中的过滤式，拿到候选后再核对元数据。
        var hits = vector.retrieve(q).stream()
            .filter(scope(q)::allows)
            .toList();
        trace(q).vector.put(q.text(), ids(hits));
        return hits;
    }

    private List<Document> join(Map<Query, List<List<Document>>> results) {
        // expand 至少返回原检索句。所有分支共享同一次请求的 Trace 和 Scope。
        Query q = results.keySet().iterator().next();
        Trace t = trace(q);
        var routes = new ArrayList<List<Document>>();
        // 每个查询对应一组有序结果。以查询的生成顺序收集，保留各路内部名次。
        for (String text : t.queries) {
            for (var entry : results.entrySet()) {
                if (entry.getKey().text().equals(text)) {
                    routes.addAll(entry.getValue());
                }
            }
        }

        // 每轮只用补全后的主查询查一次 ES，避免同义问法重复给 BM25 加权。
        var lexical = kb.bm25.search(t.rewritten, scope(q), kb.docs);
        t.bm25 = ids(lexical);
        routes.add(lexical);

        // 同一个错误码只查一次，避免因扩展了两句而重复计分。
        var exact = kb.docs.stream()
            .filter(scope(q)::allows)
            .filter(doc -> matches(doc, t.code))
            .toList();
        t.keywords = ids(exact);
        routes.add(exact);

        // ID 用来计分，Document 保留正文和文件名，稍后要交给模型并核对来源。
        var byId = new HashMap<String, Document>();
        for (var route : routes) {
            for (Document doc : route) {
                byId.putIfAbsent(doc.getId(), doc);
            }
        }
        // RRF 分数降序，同分按 ID 排。这里必须保留全部候选供下一步重排。
        fuse(routes).entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed()
                .thenComparing(Map.Entry::getKey))
            .forEach(e -> t.fused.put(e.getKey(), e.getValue()));
        return t.fused.keySet().stream().map(byId::get).toList();
    }

    static Map<String, Double> fuse(List<List<Document>> routes) {
        var scores = new HashMap<String, Double>();
        for (var route : routes) {
            // 每一路单独去重、重新排名，同一篇在不同路可以分别得分。
            var seen = new HashSet<String>();
            int rank = 0;
            for (Document doc : route) {
                String id = doc.getId();
                if (!seen.add(id)) {
                    continue;
                }
                rank++;
                double points = 1.0 / (60 + rank);
                // 第一次出现时保存本次分数，之后把各路贡献相加。
                scores.merge(id, points, Double::sum);
            }
        }
        return scores;
    }

    private static final Pattern CODE = Pattern.compile("(?i)(?<![A-Z0-9-])SSO-[0-9]{3}(?![A-Z0-9-])");
    // 只取本轮第一个完整错误码。SSO-4010 和 SSO-401X 均不能命中 SSO-401。
    static String code(String text) {
        var m = CODE.matcher(text);
        return m.find() ? m.group().toUpperCase(Locale.ROOT) : "";
    }
    static boolean matches(Document d, String code) {
        return !code.isEmpty() && CODE.matcher(d.getText()).results()
            .anyMatch(m -> code.equalsIgnoreCase(m.group()));
    }
    static List<Document> prioritize(List<Document> docs, String code) {
        // 只查到相似词却没有完整错误码时，不能套用其他故障的处理步骤。
        if (!code.isEmpty() && docs.stream().noneMatch(doc -> matches(doc, code))) {
            return List.of();
        }
        // 命中排在第 0 组，其他排第 1 组。稳定排序保留组内的 RRF 顺序。
        return docs.stream()
            .sorted(Comparator.comparingInt(doc -> matches(doc, code) ? 0 : 1))
            .limit(2)
            .toList();
    }
    private List<Document> rerank(Query q, List<Document> docs) {
        var chosen = new ArrayList<>(prioritize(docs, trace(q).code));
        // 附件单独选块，不能按共享手册的 audience 或向量分数过滤。
        @SuppressWarnings("unchecked")
        var pages = (List<Document>) q.context().get("pages");
        var local = Manual.find(pages, trace(q).rewritten);
        trace(q).pdf = ids(local);
        chosen.addAll(local);
        trace(q).ranked = ids(chosen);
        return chosen;
    }
    private Query augment(Query original, List<Document> docs) {
        // 此处收到的是原始 Query。补全后的句子从本轮 Trace 取。
        String context = docs.stream()
            .map(Document::getText)
            .collect(Collectors.joining("\n"));
        String prompt = "原话：" + original.text() + "\n问题：" + trace(original).rewritten
            + "\n资料：\n" + context;
        return original.mutate().text(prompt).build();
    }
}
