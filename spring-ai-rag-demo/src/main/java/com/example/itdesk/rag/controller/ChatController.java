package com.example.itdesk.rag.controller;

import com.example.itdesk.rag.dto.*;
import com.example.itdesk.rag.service.RagChatService;
import jakarta.validation.Valid;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/rag/chat")
public class ChatController {
    private final RagChatService service;

    public ChatController(RagChatService service) {
        this.service = service;
    }

    @PostMapping
    public RagChatResponse chat(@Valid @RequestBody ChatRequest request) {
        return service.chat(request.question().strip());
    }

    @PostMapping(value = "/stream", produces = "text/event-stream")
    public Flux<ServerSentEvent<Object>> stream(@Valid @RequestBody ChatRequest request) {
        return service.stream(request.question().strip());
    }
}
