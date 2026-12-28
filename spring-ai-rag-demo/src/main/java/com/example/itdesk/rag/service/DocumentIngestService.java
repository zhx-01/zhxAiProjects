package com.example.itdesk.rag.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import com.example.itdesk.rag.dto.DocumentUploadResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentReader;
import org.springframework.ai.reader.TextReader;
import org.springframework.core.io.Resource;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentIngestService {
    private final VectorStore vectorStore;

    public DocumentIngestService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public static Document read(Resource resource) {
        var textReader = new TextReader(resource);
        textReader.setCharset(StandardCharsets.UTF_8);
        DocumentReader reader = textReader;
        return reader.read().getFirst();
    }

    public DocumentUploadResponse replace(String fileName, String category,
            String source, String markdown) {
        String documentId = fileName.substring(0, fileName.length() - 3);
        List<Document> chunks = split(documentId, fileName, category, source, markdown);
        write(documentId, chunks);
        return new DocumentUploadResponse(documentId, fileName, chunks.size(), "indexed");
    }

    synchronized void write(String documentId, List<Document> chunks) {
        if (chunks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供带二级标题和正文的手册");
        }
        delete(documentId);
        for (int i = 0; i < chunks.size(); i += 10) {
            vectorStore.add(chunks.subList(i, Math.min(i + 10, chunks.size())));
        }
    }

    public synchronized void delete(String documentId) {
        if (!documentId.matches("[a-z0-9-]{1,60}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "无效文档 ID");
        }
        vectorStore.delete("documentId == '" + documentId + "'");
    }

    static List<Document> split(String documentId, String fileName,
            String category, String source, String markdown) {
        var splitter = TokenTextSplitter.builder()
                .withChunkSize(240)
                .withMinChunkSizeChars(1)
                .withMinChunkLengthToEmbed(1)
                .build();
        var chunks = new ArrayList<Document>();
        String uploadTime = Instant.now().toString();
        for (String block : markdown.split("\\R(?=## )")) {
            if (!block.startsWith("## ")) continue;
            String[] lines = block.split("\\R", 2);
            if (lines.length < 2 || lines[1].isBlank()) continue;
            String section = lines[0].substring(3).strip();
            if (section.isEmpty()) continue;
            for (Document part : splitter.split(new Document(lines[1].strip()))) {
                var metadata = Map.<String, Object>of(
                        "documentId", documentId, "fileName", fileName,
                        "category", category, "source", source, "section", section,
                        "chunkIndex", chunks.size() + 1, "uploadTime", uploadTime);
                chunks.add(new Document(section + "\n" + part.getText(), metadata));
            }
        }
        return chunks;
    }
}
