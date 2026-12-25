package com.example.itdesk;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TicketHttpTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern TICKET_NUMBER = Pattern.compile("IT-[0-9]+");
    private static final HttpServer MODEL = startModel();
    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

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
    void workbenchIsServedToAuthenticatedEmployees() throws Exception {
        var anonymous = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/"))
                .timeout(Duration.ofSeconds(5)).build();
        assertThat(HTTP.send(anonymous, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(401);

        var authenticated = HttpRequest.newBuilder(anonymous, (name, value) -> true)
                .header("Authorization", authorization("alice")).build();
        var response = HTTP.send(authenticated, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/html");
        assertThat(response.body()).contains("<title>工单工作台</title>");
    }

    @Test
    void unauthenticatedChatIsRejected() throws Exception {
        var response = post("/api/chat", null, """
                {"message":"查 IT-1001"}
                """);

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void queryReturnsTheResultFromTheToolLoop() throws Exception {
        var response = chat("alice", "查一下 IT-1001 的处理进度");

        assertThat(response.path("answer").asString()).contains("IT-1001", "处理中", "网络组");
        assertThat(response.path("draft").isNull()).isTrue();
    }

    @Test
    void chatCombinesTicketAndSupportHoursToolResults() throws Exception {
        var response = chat("alice", "查一下 IT-1001，再告诉我服务台几点下班");

        assertThat(response.path("answer").asString()).contains("IT-1001", "网络组", "工作日 09:00–18:00");
        assertThat(response.path("draft").isNull()).isTrue();
    }

    @Test
    void chatCanQuerySupportHoursOnTheirOwn() throws Exception {
        var response = chat("alice", "请查询企业 IT 服务台的人工支持时间。");

        assertThat(response.path("answer").asString()).contains("工作日 09:00–18:00");
        assertThat(response.path("draft").isNull()).isTrue();
    }

    @Test
    void queryForAnotherEmployeesTicketDoesNotRevealIt() throws Exception {
        var response = chat("alice", "查一下 IT-1002 的处理进度");

        assertThat(response.path("answer").asString()).isEqualTo("没有找到你有权查看的工单。");
    }

    @Test
    void draftRequiresOwnerConfirmationAndRepeatedConfirmationReturnsSameTicket() throws Exception {
        var response = chat("alice", "帮我建一个 VPN 工单。Windows 11 提示认证失败。");
        String draftId = response.path("draft").path("draftId").asString("");
        String confirm = "/api/ticket-drafts/" + draftId + "/confirm";

        assertThat(draftId).isNotBlank();
        assertThat(response.path("draft").path("title").asString()).isEqualTo("VPN 认证失败");
        assertThat(chat("alice", "查最近一张工单").path("answer").asString()).contains("IT-1001");
        assertThat(post(confirm, "bob", "{\"confirmed\":true}").statusCode()).isEqualTo(404);
        assertThat(post(confirm, "alice", "{\"confirmed\":false}").statusCode()).isEqualTo(400);
        assertThat(chat("alice", "查最近一张工单").path("answer").asString()).contains("IT-1001");

        var created = post(confirm, "alice", "{\"confirmed\":true}");
        assertThat(created.statusCode()).isEqualTo(200);
        var ticket = JSON.readTree(created.body());
        assertThat(ticket.path("status").asString()).isEqualTo("待受理");
        assertThat(ticket.path("title").asString()).isEqualTo("VPN 认证失败");

        var repeated = post(confirm, "alice", "{\"confirmed\":true}");
        assertThat(repeated.statusCode()).isEqualTo(200);
        assertThat(JSON.readTree(repeated.body())).isEqualTo(ticket);
        assertThat(chat("alice", "查最近一张工单").path("answer").asString())
                .contains(ticket.path("ticketNo").asString());
    }

    private JsonNode chat(String user, String message) throws Exception {
        var response = post("/api/chat", user, JSON.writeValueAsString(Map.of("message", message)));
        assertThat(response.statusCode()).withFailMessage(response.body()).isEqualTo(200);
        return JSON.readTree(response.body());
    }

    private HttpResponse<String> post(String path, String user, String body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (user != null) {
            request.header("Authorization", authorization(user));
        }
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static String authorization(String user) {
        String credentials = user + ":" + user + "-demo";
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private static HttpServer startModel() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/chat/completions", TicketHttpTest::complete);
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
            var last = messages.path(messages.size() - 1);
            if ("tool".equals(last.path("role").asString())) {
                var previous = messages.path(messages.size() - 2);
                if ("tool".equals(previous.path("role").asString())) {
                    replyWithBothToolResults(exchange, previous, last);
                }
                else {
                    replyWithToolResult(exchange, last);
                }
                return;
            }

            if (!hasExpectedTools(request)
                    || !"Bearer local-test-key".equals(exchange.getRequestHeaders().getFirst("Authorization"))
                    || !"deepseek-flash".equals(request.path("model").asString())
                    || !"user".equals(last.path("role").asString())) {
                send(exchange, 400, Map.of("error", Map.of("message", "Unexpected model request")));
                return;
            }

            String question = last.path("content").asString();
            if (question.contains("服务台几点下班")) {
                var calls = List.of(toolCall("call-ticket", "find_my_ticket", Map.of("ticketNo", "IT-1001")),
                        toolCall("call-hours", "get_service_desk_hours", Map.of()));
                sendCompletion(exchange, "tool_calls", Map.of("role", "assistant", "tool_calls", calls));
                return;
            }
            if (question.contains("人工支持时间")) {
                var call = toolCall("call-hours", "get_service_desk_hours", Map.of());
                sendCompletion(exchange, "tool_calls", Map.of("role", "assistant", "tool_calls", List.of(call)));
                return;
            }

            String name = "find_my_ticket";
            Map<String, String> arguments;
            if (question.contains("建一个")) {
                name = "prepare_ticket";
                arguments = Map.of("title", "VPN 认证失败", "description", "Windows 11 提示认证失败");
            }
            else {
                var ticketNumber = TICKET_NUMBER.matcher(question);
                arguments = Map.of("ticketNo", ticketNumber.find() ? ticketNumber.group() : "");
            }
            var call = toolCall("call-1", name, arguments);
            sendCompletion(exchange, "tool_calls", Map.of("role", "assistant", "tool_calls", List.of(call)));
        }
    }

    private static Map<String, ?> toolCall(String id, String name, Map<String, String> arguments) {
        var function = Map.of("name", name, "arguments", JSON.writeValueAsString(arguments));
        return Map.of("id", id, "type", "function", "function", function);
    }

    private static boolean hasExpectedTools(JsonNode request) {
        var names = new HashSet<String>();
        for (var tool : request.path("tools")) {
            var function = tool.path("function");
            names.add(function.path("name").asString());
            var fields = function.path("parameters").path("properties");
            if (fields.has("owner") || fields.has("context") || fields.has("toolContext")) {
                return false;
            }
        }
        return request.path("tools").size() == names.size()
                && names.equals(Set.of("find_my_ticket", "prepare_ticket", "get_service_desk_hours"));
    }

    private static void replyWithBothToolResults(HttpExchange exchange, JsonNode first, JsonNode second)
            throws IOException {
        boolean ticketFirst = "call-ticket".equals(first.path("tool_call_id").asString());
        var lookup = ticketFirst ? first : second;
        var hours = ticketFirst ? second : first;
        if (!"call-ticket".equals(lookup.path("tool_call_id").asString())
                || !"call-hours".equals(hours.path("tool_call_id").asString())) {
            send(exchange, 400, Map.of("error", Map.of("message", "Unexpected tool results")));
            return;
        }

        var ticket = JSON.readTree(lookup.path("content").asString()).path("ticket");
        var supportHours = JSON.readTree(hours.path("content").asString()).asString();
        String answer = "%s 由%s处理。%s".formatted(ticket.path("ticketNo").asString(),
                ticket.path("assignee").asString(), supportHours);
        sendCompletion(exchange, "stop", Map.of("role", "assistant", "content", answer));
    }

    private static void replyWithToolResult(HttpExchange exchange, JsonNode last) throws IOException {
        var toolOutput = JSON.readTree(last.path("content").asString());
        String answer;
        if ("call-hours".equals(last.path("tool_call_id").asString())) {
            answer = toolOutput.asString();
        }
        else if (toolOutput.has("draftId")) {
            answer = "草稿已准备，请核对后确认。";
        }
        else if (toolOutput.path("found").asBoolean()) {
            var ticket = toolOutput.path("ticket");
            answer = "%s %s，处理人：%s。".formatted(ticket.path("ticketNo").asString(),
                    ticket.path("status").asString(), ticket.path("assignee").asString());
        }
        else {
            answer = "没有找到你有权查看的工单。";
        }
        sendCompletion(exchange, "stop", Map.of("role", "assistant", "content", answer));
    }

    private static void sendCompletion(HttpExchange exchange, String reason, Map<String, ?> message)
            throws IOException {
        send(exchange, 200, Map.of("id", "local-completion", "object", "chat.completion",
                "created", 1, "model", "deepseek-flash",
                "choices", List.of(Map.of("index", 0, "finish_reason", reason, "message", message))));
    }

    private static void send(HttpExchange exchange, int status, Map<String, ?> payload) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(payload);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
