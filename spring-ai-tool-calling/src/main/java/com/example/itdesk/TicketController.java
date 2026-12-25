package com.example.itdesk;

import java.security.Principal;
import java.util.UUID;

import com.example.itdesk.TicketStore.Ticket;
import com.example.itdesk.TicketStore.TicketDraft;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping(path = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
public class TicketController {

    private final ChatClient chatClient;
    private final TicketStore tickets;
    private final ServiceDeskInfoTools deskInfo = new ServiceDeskInfoTools();

    public TicketController(ChatClient.Builder builder, TicketStore tickets) {
        this.chatClient = builder.defaultSystem("""
                你是企业 IT 服务台的一线支持助手，用简体中文回答。
                查询工单状态、处理人时，先调用查询工具，根据返回结果回答。
                找不到工单就说明未找到；有多个可能条目时请员工提供工单号。
                员工询问人工支持时间时，调用服务台时间工具并根据结果回答。
                员工请求建单且故障信息足够时，调用草稿工具并提示核对确认。
                草稿待确认，只有确认接口成功返回工单编号才代表正式提交。
                不要索要密码、验证码或密钥。
                """).build();
        this.tickets = tickets;
    }

    @PostMapping(path = "/chat", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ChatReply chat(@Valid @RequestBody ChatRequest request, Principal principal) {
        var ticketTools = new TicketTools(principal.getName(), tickets);
        try {
            String answer = chatClient.prompt()
                    .user(request.message())
                    .tools(ticketTools, deskInfo)
                    .call()
                    .content();
            if (answer == null || answer.isBlank()) {
                throw new IllegalStateException("Model returned no answer");
            }
            return new ChatReply(answer, ticketTools.draft());
        }
        catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "助手暂时无法回答，请稍后重试。", exception);
        }
    }

    @PostMapping(path = "/ticket-drafts/{draftId}/confirm", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Ticket confirm(
            @PathVariable UUID draftId, @Valid @RequestBody ConfirmRequest request, Principal principal) {
        return tickets.confirmDraft(principal.getName(), draftId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到可确认的草稿"));
    }

    public record ChatRequest(@NotBlank @Size(max = 2000) String message) {
    }

    public record ChatReply(String answer, TicketDraft draft) {
    }

    public record ConfirmRequest(@AssertTrue boolean confirmed) {
    }
}
