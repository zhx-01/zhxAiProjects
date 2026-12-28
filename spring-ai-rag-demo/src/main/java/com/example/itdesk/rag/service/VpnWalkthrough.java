package com.example.itdesk.rag.service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** 只用教学手册演示。普通启动不会额外调用模型，也不会输出文档内容。 */
@Component
@Profile("walkthrough")
public class VpnWalkthrough implements ApplicationRunner {
    private final ChatClient chatClient;
    private final EmbeddingModel embeddingModel;
    private final DocumentIngestService ingest;
    private final RetrievalService retrieval;
    private final RagChatService rag;

    public VpnWalkthrough(ChatClient.Builder builder, EmbeddingModel embeddingModel,
            DocumentIngestService ingest, RetrievalService retrieval, RagChatService rag) {
        this.chatClient = builder.build();
        this.embeddingModel = embeddingModel;
        this.ingest = ingest;
        this.retrieval = retrieval;
        this.rag = rag;
    }

    @Override
    public void run(ApplicationArguments args) {
        String question = "Mac 更新后 VPN 连不上，影响今晚值班。在家用 Wi-Fi，提示认证失败。先查什么？还连不上，工单要附什么？";
        String plain = chatClient.prompt().user(question).call().content();
        System.out.println("直接问答 = " + plain);

        var file = new ClassPathResource("kb/vpn-handbook.md");
        Document book = DocumentIngestService.read(file);
        String markdown = book.getText();
        System.out.println("文件 = " + file.getFilename());
        System.out.println("标题 = " + markdown.lines().findFirst().orElseThrow());
        System.out.println("二级标题数 = " + markdown.lines().filter(l -> l.startsWith("## ")).count());

        List<Document> chunks = DocumentIngestService.split(
                "vpn-handbook", "vpn-handbook.md", "vpn", "itdesk", markdown);
        for (Document chunk : chunks) {
            var meta = chunk.getMetadata();
            System.out.printf("片段 %s | %s | %d 字符%n",
                    meta.get("chunkIndex"), meta.get("section"), chunk.getText().length());
        }
        System.out.println("片段 3 ID = " + chunks.get(2).getId());
        System.out.println("片段 3 正文 = " + chunks.get(2).getText());

        // 额外调用仅用于观察向量；正常上传时由 VectorStore.add 完成向量化。
        float[] query = embeddingModel.embed(question);
        System.out.println("问题向量维度 = " + query.length);
        System.out.println("问题向量前四维 = " + Arrays.toString(Arrays.copyOf(query, 4)));
        List<String> texts = chunks.stream().map(Document::getText).toList();
        List<float[]> vectors = embeddingModel.embed(texts);
        for (int i = 0; i < vectors.size(); i++) {
            float[] v = vectors.get(i);
            System.out.printf("片段 %d | %d 维 | %s%n",
                    i + 1, v.length, Arrays.toString(Arrays.copyOf(v, 4)));
        }

        ingest.write("vpn-handbook", chunks);
        var rows = retrieval.search(question, 0.0);
        for (var row : rows) {
            System.out.printf(Locale.ROOT, "Milvus | %s | %s | %.2f%n",
                    row.getId(), row.getMetadata().get("section"), row.getScore());
        }
        for (double threshold : new double[]{0.0, 0.55, 0.70, 0.98}) {
            var hits = retrieval.search(question, threshold);
            var titles = hits.stream().map(d -> d.getMetadata().get("section")).toList();
            System.out.printf(Locale.ROOT, "阈值 %.2f | %d 条 | %s%n", threshold, hits.size(), titles);
        }

        var result = rag.chat(question);
        System.out.println("手册问答 = " + result.answer());
        System.out.println("状态 = " + result.status());
        for (var source : result.sources()) {
            System.out.println(source.ref() + " -> " + source.fileName() + " / "
                    + source.section() + " / " + source.chunkId());
        }
        System.out.println("VPN walkthrough complete");
    }
}
