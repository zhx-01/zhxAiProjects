package com.example.itdesk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping(path = "/api/chat", consumes = MediaType.APPLICATION_JSON_VALUE)
public class ChatController {

    private static final String MODEL_ERROR = "模型调用失败，请稍后重试。";

    private final ChatClient chatClient;
    private final ItDeskPrompt prompts;
    private final ItDeskAgentProfiles profiles;

    public ChatController(
            ChatClient.Builder builder, ItDeskPrompt prompts, ItDeskAgentProfiles profiles) {
        this.chatClient = builder.build();
        this.prompts = prompts;
        this.profiles = profiles;
    }

    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ChatResult chat(@Valid @RequestBody ChatRequest request) {
        Prompt prompt = createPrompt(request);
        try {
            String answer = chatClient.prompt(prompt)
                    .call()
                    .content();
            if (answer == null || answer.isBlank()) {
                throw new IllegalStateException("Model returned no answer");
            }
            return new ChatResult(answer);
        }
        catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, MODEL_ERROR, exception);
        }
    }

    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<ChatEvent>> stream(@Valid @RequestBody ChatRequest request) {
        Prompt prompt = createPrompt(request);
        return Flux.defer(() -> chatClient.prompt(prompt)
                        .stream()
                        .content())
                .filter(text -> !text.isEmpty())
                .map(text -> event("delta", text))
                .switchIfEmpty(Flux.error(new IllegalStateException("Model returned no answer")))
                .concatWithValues(event("done", ""))
                .onErrorResume(exception -> Flux.just(event("chat-error", MODEL_ERROR)));
    }

    private Prompt createPrompt(ChatRequest request) {
        String role = request.role();
        if (role == null) {
            return prompts.create(request.message(), request.promptVersion());
        }
        if (!profiles.roles().containsKey(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知的 IT 支持角色");
        }
        return profiles.createPrompt(role, request.message());
    }

    private static ServerSentEvent<ChatEvent> event(String name, String text) {
        return ServerSentEvent.builder(new ChatEvent(text))
                .event(name)
                .build();
    }

    public record ChatRequest(
            @NotBlank @Size(max = 2000) String message,
            @Pattern(regexp = "v[12]") String promptVersion,
            String role) {
    }

    public record ChatResult(String answer) {
    }

    public record ChatEvent(String text) {
    }
}
