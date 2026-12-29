package com.example.itdesk.sso;

import org.springframework.context.annotation.Profile;

import java.io.IOException;
import java.util.*;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

// 仅面向本机演示用的独立索引。向量检索与全文检索共用 Document ID。
@Component
@Profile("!manage")
class Bm25 {
    private final RestClient es;
    private final boolean enabled;

    Bm25(@Value("${sso.es.url}") String url,
         @Value("${sso.es.enabled}") boolean enabled) {
        this.enabled = enabled;
        var http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(3000);
        http.setReadTimeout(10000);
        es = RestClient.builder().requestFactory(http)
            .baseUrl(url + "/sso-eval-bm25-v1").build();
    }

    void index(List<Document> docs) throws IOException {
        if (!enabled) return;
        try {
            es.head().retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound missing) {
            // 只在首次启动时建索引。已有索引不删除，六篇手册按固定 ID 更新。
            var mapping = new ClassPathResource("es-mapping.json");
            es.put().contentType(MediaType.APPLICATION_JSON)
                .body(mapping.getContentAsByteArray()).retrieve().toBodilessEntity();
        }
        for (Document doc : docs) {
            var meta = doc.getMetadata();
            // 去掉给模型引用的 [id] 前缀，避免把文件编号当作检索词。
            String text = doc.getText().substring(doc.getId().length() + 3);
            var body = Map.of("content", text, "category", meta.get("category"),
                "state", meta.get("state"), "audience", meta.get("audience"));
            es.put().uri("/_doc/{id}", doc.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().toBodilessEntity();
        }
        // 六篇全部写完再刷新一次，确保启动后的第一次查询就能读到。
        es.post().uri("/_refresh").retrieve().toBodilessEntity();
    }

    static Map<String, Object> request(String text, Scope scope) {
        var audience = scope == Scope.ADMIN
            ? List.of("EMPLOYEE", "ADMIN") : List.of("EMPLOYEE");
        // filter 限制可见范围，不参与 BM25 计分。
        var filters = List.of(
            Map.of("term", Map.of("category", "SSO")),
            Map.of("term", Map.of("state", "ACTIVE")),
            Map.of("terms", Map.of("audience", audience)));
        // 对正文分词后匹配。60% 是本例的最低匹配比例，不是相似度分数。
        var match = Map.of("match", Map.of("content",
            Map.of("query", text, "minimum_should_match", "60%")));
        return Map.of("size", 3, "_source", false,
            "query", Map.of("bool", Map.of("must", match, "filter", filters)));
    }

    // ES 只返回 ID 和分数。按 _score 降序读取，RRF 只使用名次。
    record Hit(String _id, double _score) {}
    record Hits(List<Hit> hits) {}
    record Result(Hits hits) {}

    List<Document> search(String text, Scope scope, List<Document> docs) {
        if (!enabled) return List.of();
        var result = es.post().uri("/_search")
            .contentType(MediaType.APPLICATION_JSON)
            .body(request(text, scope)).retrieve().body(Result.class);
        return resolve(Objects.requireNonNull(result).hits().hits(), docs, scope);
    }

    static List<Document> resolve(List<Hit> hits, List<Document> docs, Scope scope) {
        // 使用本次已加载且有权访问的正文。忽略索引里不属于本批手册的 ID。
        var visible = new HashMap<String, Document>();
        for (Document doc : docs) {
            if (scope.allows(doc)) visible.put(doc.getId(), doc);
        }
        return hits.stream().map(hit -> visible.get(hit._id()))
            .filter(Objects::nonNull).toList();
    }
}
