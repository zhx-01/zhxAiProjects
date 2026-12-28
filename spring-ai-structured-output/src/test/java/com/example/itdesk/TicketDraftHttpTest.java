package com.example.itdesk;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TicketDraftHttpTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpServer MODEL = startModel();
    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final String VALID = """
            {
              "title": "Mac 更新后 VPN 无法连接",
              "category": "NETWORK",
              "description": "Mac 更新后无法连接公司 VPN。",
              "device": "Mac",
              "impact": "影响今晚值班",
              "networkEnvironment": "",
              "errorMessage": "",
              "missingFields": ["NETWORK_ENVIRONMENT", "ERROR_MESSAGE"]
            }
            """;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void configureModel(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.deepseek.api-key", () -> "local-test-key");
        registry.add("spring.ai.deepseek.chat.base-url",
                () -> "http://127.0.0.1:" + MODEL.getAddress().getPort());
    }

    @AfterAll
    static void closeResources() {
        MODEL.stop(0);
        HTTP.close();
    }

    @Test
    void servesTheTicketDraftPageFromTheApplicationRoot() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        var response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/html");
    }

    @ParameterizedTest
    @ValueSource(strings = {"entity", "json"})
    void validModelOutputReturnsTheSameDraft(String mode) throws Exception {
        var response = extract(mode, "我的 Mac 更新后连不上 VPN，影响今晚值班。{errorCode}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(response.body())).isEqualTo(JSON.readTree(VALID));
    }

    @ParameterizedTest
    @CsvSource({
            "破损的 JSON, MODEL_INVALID_JSON",
            "JSON 后跟说明, MODEL_INVALID_JSON",
            "空响应, MODEL_INVALID_JSON",
            "无效分类, MODEL_INVALID_FIELDS",
            "空标题, MODEL_INVALID_FIELDS",
            "多余属性, MODEL_INVALID_FIELDS",
            "数字分类, MODEL_INVALID_FIELDS"
    })
    void manualParsingDistinguishesSyntaxAndFieldFailures(String message, String code) throws Exception {
        assertError(extract("json", message), code);
    }

    @ParameterizedTest
    @CsvSource({"entity, 遗漏待补信息", "json, 遗漏待补信息", "entity, 重复待补信息", "json, 重复待补信息"})
    void bothModesRejectAnInconsistentMissingFieldList(String mode, String message) throws Exception {
        assertError(extract(mode, message), "MODEL_INCONSISTENT_DRAFT");
    }

    @Test
    void automaticConversionCleansMarkdownFenceWhileStrictManualParserRejectsIt() throws Exception {
        var entity = extract("entity", "带 Markdown 围栏");
        assertThat(entity.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(entity.body())).isEqualTo(JSON.readTree(VALID));
        assertError(extract("json", "带 Markdown 围栏"), "MODEL_INVALID_JSON");
    }

    @ParameterizedTest
    @CsvSource({
            "破损的 JSON, MODEL_CONVERSION_FAILED",
            "无效分类, MODEL_CONVERSION_FAILED",
            "空标题, MODEL_INVALID_FIELDS"
    })
    void entityDistinguishesConversionFromFieldValidation(String message, String code) throws Exception {
        assertError(extract("entity", message), code);
    }

    @Test
    void entityReturnsImpactAsAFieldToConfirmWhenItWasNotReported() throws Exception {
        var response = extract("entity", "Mac 更新后 VPN 连不上，未说明影响范围。");

        assertThat(response.statusCode()).isEqualTo(200);
        var draft = JSON.readTree(response.body());
        assertThat(draft.path("impact").asString()).isEmpty();
        assertThat(draft.path("missingFields").toString()).contains("IMPACT");
    }

    @Test
    void blankUserReportIsRejected() throws Exception {
        assertThat(extract("entity", "   ").statusCode()).isEqualTo(400);
    }

    private static void assertError(HttpResponse<String> response, String code) {
        assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(502);
        assertThat(JSON.readTree(response.body()).path("code").asString()).isEqualTo(code);
    }

    private HttpResponse<String> extract(String mode, String message) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/ticket-drafts/" + mode))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(Map.of("message", message))))
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static HttpServer startModel() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/chat/completions", TicketDraftHttpTest::complete);
            server.start();
            return server;
        }
        catch (IOException exception) {
            throw new IllegalStateException("Cannot start local DeepSeek stub", exception);
        }
    }

    private static void complete(HttpExchange exchange) throws IOException {
        try (exchange) {
            var request = JSON.readTree(exchange.getRequestBody().readAllBytes());
            var messages = request.path("messages");
            String user = messages.path(messages.size() - 1).path("content").asString("");
            if (!"Bearer local-test-key".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    || !"deepseek-flash".equals(request.path("model").asString(""))
                    || !user.contains("missingFields")) {
                byte[] error = "{\"error\":{\"message\":\"Missing model or draft schema\"}}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(400, error.length);
                exchange.getResponseBody().write(error);
                return;
            }
            String answer = outputFor(user);
            var completion = Map.of("id", "local-draft", "object", "chat.completion",
                    "created", 1, "model", "deepseek-flash",
                    "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                            "message", Map.of("role", "assistant", "content", answer))));
            byte[] body = JSON.writeValueAsBytes(completion);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static String outputFor(String user) {
        if (user.contains("破损的 JSON")) {
            return "{\"title\":";
        }
        if (user.contains("JSON 后跟说明")) {
            return VALID + "以上是工单草稿。";
        }
        if (user.contains("空响应")) {
            return "    ";
        }
        if (user.contains("无效分类")) {
            return VALID.replace("\"NETWORK\"", "\"UNKNOWN\"");
        }
        if (user.contains("空标题")) {
            return VALID.replace("Mac 更新后 VPN 无法连接", "");
        }
        if (user.contains("多余属性")) {
            return VALID.replace("\"category\":", "\"unexpected\": true, \"category\":");
        }
        if (user.contains("数字分类")) {
            return VALID.replace("\"NETWORK\"", "0");
        }
        if (user.contains("遗漏待补信息")) {
            return VALID.replace("\"NETWORK_ENVIRONMENT\", \"ERROR_MESSAGE\"", "\"ERROR_MESSAGE\"");
        }
        if (user.contains("重复待补信息")) {
            return VALID.replace("\"ERROR_MESSAGE\"", "\"NETWORK_ENVIRONMENT\"");
        }
        if (user.contains("未说明影响范围")) {
            return VALID.replace("影响今晚值班", "").replace(
                    "\"NETWORK_ENVIRONMENT\", \"ERROR_MESSAGE\"",
                    "\"IMPACT\", \"NETWORK_ENVIRONMENT\", \"ERROR_MESSAGE\"");
        }
        if (user.contains("带 Markdown 围栏")) {
            return "```json\n" + VALID + "```";
        }
        return VALID;
    }
}
