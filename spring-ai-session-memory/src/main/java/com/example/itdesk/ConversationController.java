package com.example.itdesk;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionAttributes;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/api")
class ConversationController {

    private final SessionService sessions;
    private final ConversationContext context;
    private final ChatClient client;
    private final Validator validator;
    private final JsonMapper json;

    ConversationController(SessionService sessions, ConversationContext context,
            ChatClient.Builder builder, Validator validator, JsonMapper json) {
        this.sessions = sessions;
        this.context = context;
        this.validator = validator;
        this.json = json;
        this.client = builder.defaultSystem("""
                你是 IT 服务台的 VPN 工单助手。根据本会话中的用户消息更新一份完整工单草稿。
                保留前文已经确认的事实。用户明确更正旧信息时，使用更正后的值。
                只提取用户报告中的事实，不推断故障原因。故障描述有依据时沿用前文。
                网络或 VPN 故障使用 NETWORK。未知的 device、impact、networkEnvironment、errorMessage 使用空字符串。
                使用 DEVICE、IMPACT、NETWORK_ENVIRONMENT、ERROR_MESSAGE 列出对应的待补字段。
                都已知时 missingFields 返回空数组。
                """).build();
    }

    @GetMapping("/viewer")
    Viewer viewer(Authentication authentication, CsrfToken csrf) {
        var owner = ConversationOwner.from(authentication);
        return new Viewer(owner.tenantId(), owner.userId(),
                csrf.getHeaderName(), csrf.getParameterName(), csrf.getToken());
    }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    Conversation create(Authentication authentication) {
        var owner = ConversationOwner.from(authentication);
        Session session = sessions.create(CreateSessionRequest.builder()
                .metadata(ConversationOwner.TENANT_METADATA, owner.tenantId())
                .metadata(SessionAttributes.PRINCIPAL_NAME, owner.userId())
                .build());
        return new Conversation(session.id(), List.of());
    }

    @GetMapping("/conversations/{id}")
    Conversation read(@PathVariable String id, Authentication authentication) {
        requireOwnedSession(id, ConversationOwner.from(authentication));
        List<Message> messages = sessions.getMessages(id);
        List<Turn> turns = new ArrayList<>();
        for (int i = 0; i < messages.size(); i += 2) {
            String report = messages.get(i).getText();
            TicketDraft draft = json.readValue(messages.get(i + 1).getText(), TicketDraft.class);
            turns.add(new Turn(report, draft));
        }
        return new Conversation(id, turns);
    }

    @PostMapping("/conversations/{id}/turns")
    Turn reply(@PathVariable String id, Authentication authentication, @Valid @RequestBody Report request) {
        var owner = ConversationOwner.from(authentication);
        requireOwnedSession(id, owner);
        long version = sessions.getEventVersion(id);
        var key = new ConversationContext.Key(owner, id, version);
        List<Message> recent = context.recent(key);
        UserMessage user = new UserMessage(request.message().strip());

        TicketDraft draft;
        try {
            draft = client.prompt().messages(context.prompt(recent, user)).call().entity(TicketDraft.class);
        }
        catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "生成工单草稿失败，请重试。", ex);
        }
        if (draft == null || !validator.validate(draft).isEmpty() || !draft.hasConsistentMissingFields()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "工单字段不完整或待补清单不一致，请重试。");
        }

        // 只有结构化转换和校验通过后，才将这一问一答一起写入。
        var assistant = new AssistantMessage(json.writeValueAsString(draft));
        var events = List.of(SessionEvent.builder().sessionId(id).message(user).build(),
                SessionEvent.builder().sessionId(id).message(assistant).build());
        if (!sessions.appendEvents(id, events, version)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "会话已有新消息，请查看更新后再提交。");
        }
        context.afterCommit(key, recent, user, assistant);
        return new Turn(user.getText(), draft);
    }

    private void requireOwnedSession(String id, ConversationOwner owner) {
        Session session = sessions.findById(id);
        if (session == null || !session.expiresAt().isAfter(Instant.now())
                || !owner.tenantId().equals(session.metadata().get(ConversationOwner.TENANT_METADATA))
                || !owner.userId().equals(session.metadata().get(SessionAttributes.PRINCIPAL_NAME))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "会话不存在或已过期。");
        }
    }

    record Viewer(String tenantId, String userId, String csrfHeader, String csrfParameter, String csrfToken) {
    }

    record Conversation(String id, List<Turn> turns) {
    }

    record Turn(String message, TicketDraft draft) {
    }

    record Report(@NotBlank @Size(max = 2000) String message) {
    }
}
