package com.example.itdesk.sso;

import java.util.concurrent.atomic.AtomicLong;
import io.micrometer.observation.*;
import org.springframework.ai.chat.observation.ChatModelObservationContext;
import org.springframework.ai.embedding.observation.EmbeddingModelObservationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

// 评测进程只串行发题。每题的两次向量查询可能并发，使用线程安全计数器。
@Component
class ModelCalls implements ObservationHandler<Observation.Context> {
    private final AtomicLong chats = new AtomicLong();
    private final AtomicLong embeddings = new AtomicLong();

    @Bean ObservationRegistry observationRegistry() {
        var registry = ObservationRegistry.create();
        registry.observationConfig().observationHandler(this);
        return registry;
    }

    public boolean supportsContext(Observation.Context c) {
        return c instanceof ChatModelObservationContext || c instanceof EmbeddingModelObservationContext;
    }
    public void onStart(Observation.Context c) {
        if (c instanceof ChatModelObservationContext) chats.incrementAndGet();
        if (c instanceof EmbeddingModelObservationContext) embeddings.incrementAndGet();
    }

    record Counts(long chat, long embedding) {
        Counts minus(Counts earlier) {
            return new Counts(chat - earlier.chat, embedding - earlier.embedding);
        }
    }
    Counts snapshot() { return new Counts(chats.get(), embeddings.get()); }
}
