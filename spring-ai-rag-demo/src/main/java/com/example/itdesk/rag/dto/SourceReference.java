package com.example.itdesk.rag.dto;

public record SourceReference(String ref, String documentId, String fileName, String section,
        String chunkId, Double score, String content) {}
