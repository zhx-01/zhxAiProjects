package com.example.itdesk.sso;

import org.springframework.context.annotation.Profile;

import java.util.*;
import java.nio.charset.StandardCharsets;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
@Profile("!manage")
class Knowledge implements ApplicationRunner {
    private final VectorStore store;
    List<Document> docs = List.of();
    final Bm25 bm25;

    Knowledge(VectorStore store, Bm25 bm25) {
        this.store = store;
        this.bm25 = bm25;
    }

    public void run(ApplicationArguments args) throws Exception {
        var data = new ArrayList<Document>();
        for (String id : List.of("login","password","account","troubleshooting","admin","login-old")) {
            String file = "sso-" + id + ".md";
            String text = new ClassPathResource("kb/" + file)
                .getContentAsString(StandardCharsets.UTF_8).strip();
            boolean old = id.equals("login-old");
            // 正文中的 [id] 给模型引用，元数据留给程序过滤和定位原文件。
            var metadata = Map.<String, Object>of(
                "file", file,
                "category", "SSO",
                "version", old ? "1" : "2",
                "state", old ? "RETIRED" : "ACTIVE",
                "audience", id.equals("admin") ? "ADMIN" : "EMPLOYEE");
            String content = "[" + id + "] " + text;
            data.add(new Document(id, content, metadata));
        }
        docs = List.copyOf(data);
        // 独立教学集合，只替换本章的六个固定 ID。
        store.delete(docs.stream().map(Document::getId).toList());
        store.add(docs);
        // 同一批手册、同一套元数据、同一组 ID，后面才能跨库合并。
        bm25.index(docs);
        System.out.println("SSO index ready: " + docs.size());
    }
}
