package com.example.itdesk.sso;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.evaluation.RelevancyEvaluator;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.evaluation.EvaluationRequest;

// 可选语义复核。需传入已配置且获准处理这些材料的模型，默认回归不调用它。
final class Review {
    static boolean relevant(ChatModel judge, Eval.Case c, Desk.Reply r) {
        var docs = r.trace().references.values().stream().map(Document::new).toList();
        if (docs.isEmpty()) throw new IllegalArgumentException("缺少引用原文");
        String question = String.join("\n", c.history()) + "\n" + c.question();
        var request = new EvaluationRequest(question, docs, r.answer());
        return new RelevancyEvaluator(ChatClient.builder(judge)).evaluate(request).isPass();
    }
}
