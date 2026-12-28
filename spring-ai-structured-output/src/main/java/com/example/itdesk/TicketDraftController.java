package com.example.itdesk;

import java.util.EnumSet;

import com.example.itdesk.TicketDraft.MissingField;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping(path = "/api/ticket-drafts", consumes = MediaType.APPLICATION_JSON_VALUE)
public class TicketDraftController {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(EnumFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
            .build();

    private final ChatClient client;
    private final Validator validator;
    private final BeanOutputConverter<TicketDraft> format = new BeanOutputConverter<>(TicketDraft.class);

    public TicketDraftController(ChatClient.Builder builder, Validator validator) {
        this.client = builder.defaultSystem("""
                你是企业 IT 服务台的工单信息提取助手。根据员工报障生成 JSON 工单草稿。
                只记录报障中有依据的事实。保留故障现象和影响范围，不要推测原因。
                category 可选 NETWORK（网络或 VPN）、ACCOUNT（账号）、DEVICE（设备）或 OTHER。
                description 写明故障现象，device 写明已知设备或操作系统，impact 写明对工作的影响。
                networkEnvironment 写明使用的网络环境，errorMessage 填写明确的报错。
                未知的 device、impact、networkEnvironment、errorMessage 使用空字符串。
                missingFields 列出这些空字段对应的枚举 DEVICE、IMPACT、NETWORK_ENVIRONMENT、ERROR_MESSAGE。
                这些字段都已知时返回空数组。
                """).build();
        this.validator = validator;
    }

    @PostMapping("/entity")
    public TicketDraft entity(@Valid @RequestBody DraftRequest request) {
        TicketDraft draft;
        try {
            draft = client.prompt()
                    .messages(new UserMessage(request.message()))
                    .call()
                    .entity(TicketDraft.class);
        }
        catch (RuntimeException exception) {
            throw invalid("MODEL_CONVERSION_FAILED", "模型调用或结构化转换失败", exception);
        }
        return validate(draft);
    }

    @PostMapping("/json")
    public TicketDraft json(@Valid @RequestBody DraftRequest request) {
        String raw;
        try {
            raw = client.prompt()
                    .messages(new UserMessage(request.message() + "\n\n" + format.getFormat()))
                    .call()
                    .content();
        }
        catch (RuntimeException exception) {
            throw invalid("MODEL_CALL_FAILED", "模型调用失败", exception);
        }
        return validate(parse(raw));
    }

    private TicketDraft parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw invalid("MODEL_INVALID_JSON", "模型没有返回 JSON", null);
        }

        JsonNode json;
        try {
            json = JSON.readTree(raw);
        }
        catch (JacksonException exception) {
            throw invalid("MODEL_INVALID_JSON", "模型输出不是可解析的单个 JSON", exception);
        }

        if (!json.isObject()) {
            throw invalid("MODEL_INVALID_FIELDS", "工单草稿需要是一个 JSON 对象", null);
        }
        try {
            return JSON.treeToValue(json, TicketDraft.class);
        }
        catch (JacksonException exception) {
            throw invalid("MODEL_INVALID_FIELDS", "模型输出的字段不符合工单类型", exception);
        }
    }

    private TicketDraft validate(TicketDraft draft) {
        if (draft == null || !validator.validate(draft).isEmpty()) {
            throw invalid("MODEL_INVALID_FIELDS", "工单草稿的必填字段或长度校验失败", null);
        }

        var required = EnumSet.noneOf(MissingField.class);
        if (draft.device().isBlank()) {
            required.add(MissingField.DEVICE);
        }
        if (draft.impact().isBlank()) {
            required.add(MissingField.IMPACT);
        }
        if (draft.networkEnvironment().isBlank()) {
            required.add(MissingField.NETWORK_ENVIRONMENT);
        }
        if (draft.errorMessage().isBlank()) {
            required.add(MissingField.ERROR_MESSAGE);
        }
        var reported = draft.missingFields();
        if (reported.size() != required.size() || !reported.containsAll(required)) {
            throw invalid("MODEL_INCONSISTENT_DRAFT", "待补字段清单与工单内容不一致", null);
        }
        return draft;
    }

    private static ErrorResponseException invalid(String code, String detail, Throwable cause) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, detail);
        problem.setProperty("code", code);
        return new ErrorResponseException(HttpStatus.BAD_GATEWAY, problem, cause);
    }

    public record DraftRequest(@NotBlank @Size(max = 2000) String message) {
    }
}
