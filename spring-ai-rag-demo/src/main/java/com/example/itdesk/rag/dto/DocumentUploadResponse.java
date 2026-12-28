package com.example.itdesk.rag.dto;

public record DocumentUploadResponse(String documentId, String fileName, int chunkCount, String status) {}
