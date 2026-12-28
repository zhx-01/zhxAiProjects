package com.example.itdesk.rag.service;

import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

@Service
public class RetrievalService {
    private final VectorStore vectorStore;

    public RetrievalService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public List<Document> search(String question) {
        return search(question, 0.55);
    }

    List<Document> search(String question, double threshold) {
        var request = SearchRequest.builder()
                .query(question)
                .topK(3)
                .similarityThreshold(threshold)
                .filterExpression("category == 'vpn'")
                .build();
        return vectorStore.similaritySearch(request);
    }
}
