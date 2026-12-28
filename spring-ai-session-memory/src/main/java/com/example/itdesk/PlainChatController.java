package com.example.itdesk;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionAttributes;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/chat-sessions")
class PlainChatController {

    // 普通聊天使用单独的租户元数据，工单接口不会把它识别为自己的会话。
    private static final String CHAT_TENANT = "plain_chat_tenant";
    private final SessionService sessions;
    private final ChatClient client;
    private final Set<String> running = ConcurrentHashMap.newKeySet();

    PlainChatController(ChatModel model, SessionService sessions) {
        this.sessions = sessions;
        this.client = ChatClient.builder(model)
                .defaultSystem("你是普通聊天助手。结合本会话里用户明确提供的信息，用简短中文回答。")
                .defaultAdvisors(SessionAdvisors.builder(sessions)
                        .compaction(new TurnCountTrigger(20),
                                WindowCompactionStrategy.builder().lastTurns(10).build())
                        .build())
                .build();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ChatSession create(Authentication authentication) {
        var owner = ConversationOwner.from(authentication);
        var session = sessions.create(CreateSessionRequest.builder()
                .metadata(CHAT_TENANT, owner.tenantId())
                .metadata(SessionAttributes.PRINCIPAL_NAME, owner.userId())
                .build());
        return new ChatSession(session.id(), List.of());
    }

    @GetMapping("/{id}")
    ChatSession read(@PathVariable String id, Authentication authentication) {
        requireOwnedChat(id, authentication);
        var messages = sessions.getMessages(id).stream()
                .map(message -> new ChatMessage(message.getMessageType().getValue(), message.getText()))
                .toList();
        return new ChatSession(id, messages);
    }

    @PostMapping("/{id}/messages")
    Reply send(@PathVariable String id, Authentication authentication, @Valid @RequestBody Input input) {
        requireOwnedChat(id, authentication);
        if (!running.add(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "上一条消息还在生成，请稍后再试。");
        }

        String answer;
        try {
            // Advisor 读取同一会话的上下文，并在本轮结束后保存消息和执行窗口策略。
            answer = client.prompt()
                    .user(input.message().strip())
                    .advisors(SessionAdvisors.session(id))
                    .call()
                    .content();
        }
        catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "生成回复失败，请重试。", ex);
        }
        finally {
            running.remove(id);
        }
        if (answer == null || answer.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "模型没有返回文本，请重试。");
        }
        return new Reply(answer);
    }

    private void requireOwnedChat(String id, Authentication authentication) {
        var owner = ConversationOwner.from(authentication);
        Session session = sessions.findById(id);
        if (session == null || !session.expiresAt().isAfter(Instant.now())
                || !owner.tenantId().equals(session.metadata().get(CHAT_TENANT))
                || !owner.userId().equals(session.metadata().get(SessionAttributes.PRINCIPAL_NAME))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "聊天会话不存在或已过期。");
        }
    }

    record ChatSession(String id, List<ChatMessage> messages) {
    }

    record ChatMessage(String role, String text) {
    }

    record Input(@NotBlank @Size(max = 2000) String message) {
    }

    record Reply(String answer) {
    }
}
