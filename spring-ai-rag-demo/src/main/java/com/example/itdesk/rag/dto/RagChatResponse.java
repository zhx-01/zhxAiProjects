package com.example.itdesk.rag.dto;

import java.util.List;

public record RagChatResponse(String status, String answer, List<SourceReference> sources) {}
