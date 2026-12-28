package com.example.itdesk;

import java.io.IOException;
import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConversationHttpTest {

    private static final String FIRST = "Mac 更新后 VPN 连不上，影响今晚值班。";
    private static final String FOLLOW_UP = "在家用 Wi-Fi，提示认证失败。";
    private static final String LONG_FOLLOW_UP = "窗口巡检末轮 " + "x".repeat(1900);
    private static final String CHAT_FIRST = "我用的是 Mac，VPN 连不上。";
    private static final String CHAT_FOLLOW_UP = "我刚才说用的是什么设备？";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final CountDownLatch CONCURRENT_REQUESTS = new CountDownLatch(2);
    private static final ModelStub MODEL = startModel();

    @LocalServerPort
    private int port;

    @MockitoBean
    private StringRedisTemplate redis;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.deepseek.api-key", () -> "local-test-key");
        registry.add("spring.ai.deepseek.chat.base-url",
                () -> "http://127.0.0.1:" + MODEL.server().getAddress().getPort());
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:conversation-test;DB_CLOSE_DELAY=-1");
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "");
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void cacheMissesInTheHttpFixture() {
        when(redis.opsForValue()).thenReturn(mock(org.springframework.data.redis.core.ValueOperations.class));
    }

    @AfterAll
    static void stopModel() {
        MODEL.server().stop(0);
        MODEL.executor().close();
    }

    @Test
    void followingUpPreservesEarlierFactsAndRestoresBothTurns() throws Exception {
        try (var alice = new Account("alice")) {
            String id = alice.createConversation();

            var first = alice.sendTurn(id, FIRST);
            assertThat(first.statusCode()).isEqualTo(200);
            assertThat(body(first).path("draft").path("missingFields").toString())
                    .isEqualTo("[\"NETWORK_ENVIRONMENT\",\"ERROR_MESSAGE\"]");

            var second = alice.sendTurn(id, FOLLOW_UP);
            assertThat(second.statusCode()).isEqualTo(200);
            var draft = body(second).path("draft");
            assertThat(draft.path("device").asString()).isEqualTo("Mac");
            assertThat(draft.path("impact").asString()).isEqualTo("影响今晚值班");
            assertThat(draft.path("networkEnvironment").asString()).isEqualTo("家里 Wi-Fi");
            assertThat(draft.path("errorMessage").asString()).isEqualTo("认证失败");
            assertThat(draft.path("missingFields").isEmpty()).isTrue();

            var history = body(alice.get("/api/conversations/" + id)).path("turns");
            assertThat(history.size()).isEqualTo(2);
            assertThat(history.get(0).path("message").asString()).isEqualTo(FIRST);
            assertThat(history.get(1).path("draft")).isEqualTo(draft);
        }
    }

    @Test
    void anotherAccountCannotReadOrContinueTheSameConversation() throws Exception {
        try (var alice = new Account("alice"); var bob = new Account("bob")) {
            String id = alice.createConversation();
            assertThat(alice.sendTurn(id, FIRST).statusCode()).isEqualTo(200);
            assertThat(bob.get("/api/conversations/" + id).statusCode()).isEqualTo(404);
            assertThat(bob.sendTurn(id, FOLLOW_UP).statusCode()).isEqualTo(404);

            String newId = bob.createConversation();
            var isolated = body(bob.sendTurn(newId, FOLLOW_UP)).path("draft");
            assertThat(isolated.path("device").asString()).isEmpty();
            assertThat(isolated.path("impact").asString()).isEmpty();
        }
    }

    @Test
    void anotherTenantCannotReadOrContinueAConversationEvenWithTheSameUserId() throws Exception {
        try (var alice = new Account("alice"); var otherAlice = new Account("ops-alice")) {
            String id = alice.createConversation();
            assertThat(alice.sendTurn(id, FIRST).statusCode()).isEqualTo(200);
            assertThat(otherAlice.csrf.path("tenantId").asString()).isEqualTo("ops");
            assertThat(otherAlice.csrf.path("userId").asString()).isEqualTo("alice");

            var spoofed = otherAlice.request("/api/conversations/" + id)
                    .header("X-Tenant-Id", "it").header("X-User-Id", "alice").GET().build();
            assertThat(otherAlice.send(spoofed).statusCode()).isEqualTo(404);
            assertThat(otherAlice.sendTurn(id, FOLLOW_UP).statusCode()).isEqualTo(404);
        }
    }

    @Test
    void longTurnsShrinkThePromptWithoutDeletingStoredMessages() throws Exception {
        try (var alice = new Account("alice")) {
            String id = alice.createConversation();
            String oldest = "窗口巡检第 1 轮 " + "x".repeat(1900);
            assertThat(alice.sendTurn(id, oldest).statusCode()).isEqualTo(200);
            for (int index = 2; index <= 6; index++) {
                String report = "窗口巡检第 " + index + " 轮 " + "x".repeat(1900);
                assertThat(alice.sendTurn(id, report).statusCode()).isEqualTo(200);
            }
            assertThat(alice.sendTurn(id, LONG_FOLLOW_UP).statusCode()).isEqualTo(200);

            var stored = body(alice.get("/api/conversations/" + id)).path("turns");
            assertThat(stored.size()).isEqualTo(7);
            assertThat(stored.get(0).path("message").asString()).isEqualTo(oldest);
        }
    }

    @Test
    void malformedDraftDoesNotBecomePartOfTheNextPrompt() throws Exception {
        try (var alice = new Account("alice")) {
            String id = alice.createConversation();
            assertThat(alice.sendTurn(id, FIRST).statusCode()).isEqualTo(200);
            assertThat(alice.sendTurn(id, "破损回复").statusCode()).isEqualTo(502);
            assertThat(body(alice.get("/api/conversations/" + id)).path("turns").size()).isEqualTo(1);
            assertThat(alice.sendTurn(id, FOLLOW_UP).statusCode()).isEqualTo(200);
        }
    }

    @Test
    void aWriteWithoutCsrfTokenIsRejected() throws Exception {
        try (var alice = new Account("alice")) {
            String token = URLEncoder.encode(alice.csrf.path("csrfToken").asString(), StandardCharsets.UTF_8);
            var login = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/login"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("username=alice&password=demo-alice&_csrf=" + token))
                    .build();
            assertThat(alice.send(login).statusCode()).isEqualTo(302);
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/conversations"))
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            assertThat(alice.send(request).statusCode()).isEqualTo(403);
        }
    }

    @Test
    void simultaneousTurnsCannotBothCommitAgainstTheSameHistory() throws Exception {
        try (var alice = new Account("alice"); var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            String id = alice.createConversation();
            var left = executor.submit(() -> alice.sendTurn(id, "并发补充 A"));
            var right = executor.submit(() -> alice.sendTurn(id, "并发补充 B"));
            assertThat(List.of(left.get(15, TimeUnit.SECONDS).statusCode(),
                    right.get(15, TimeUnit.SECONDS).statusCode())).containsExactlyInAnyOrder(200, 409);
            assertThat(body(alice.get("/api/conversations/" + id)).path("turns").size()).isEqualTo(1);
        }
    }

    @Test
    void plainChatPageRetainsHistoryAndCanStartAnotherSession() throws Exception {
        try (var alice = new Account("alice")) {
            var page = alice.get("/chat.html");
            assertThat(page.statusCode()).isEqualTo(200);
            assertThat(page.headers().firstValue("Content-Type").orElse("")).startsWith("text/html");

            String id = alice.createChat();
            assertThat(alice.chat(id, CHAT_FIRST).statusCode()).isEqualTo(200);
            var reply = alice.chat(id, CHAT_FOLLOW_UP);
            assertThat(reply.statusCode()).isEqualTo(200);
            assertThat(body(reply).path("answer").asString()).isEqualTo("你用的是 Mac。");
            var messages = body(alice.get("/api/chat-sessions/" + id)).path("messages");
            assertThat(messages.size()).isEqualTo(4);
            assertThat(messages.get(0).path("text").asString()).isEqualTo(CHAT_FIRST);
            assertThat(messages.get(3).path("role").asString()).isEqualTo("assistant");

            String another = alice.createChat();
            assertThat(another).isNotEqualTo(id);
            assertThat(body(alice.chat(another, CHAT_FOLLOW_UP)).path("answer").asString())
                    .isEqualTo("你还没有提供设备信息。");
        }
    }

    @Test
    void plainChatRejectsOtherOwnersAndWorkOrderSessions() throws Exception {
        try (var alice = new Account("alice"); var bob = new Account("bob");
                var otherAlice = new Account("ops-alice")) {
            String chat = alice.createChat();
            assertThat(alice.chat(chat, CHAT_FIRST).statusCode()).isEqualTo(200);
            assertThat(bob.get("/api/chat-sessions/" + chat).statusCode()).isEqualTo(404);
            assertThat(otherAlice.chat(chat, CHAT_FOLLOW_UP).statusCode()).isEqualTo(404);
            assertThat(alice.get("/api/conversations/" + chat).statusCode()).isEqualTo(404);
            String ticket = alice.createConversation();
            assertThat(alice.chat(ticket, CHAT_FIRST).statusCode()).isEqualTo(404);
        }
    }

    @Test
    void plainChatCompactsAfterTheTwentyFirstTurnButKeepsFullHistory() throws Exception {
        try (var alice = new Account("alice")) {
            String id = alice.createChat();
            for (int turn = 1; turn <= 21; turn++) {
                assertThat(alice.chat(id, "普通聊天轮次 " + turn).statusCode()).isEqualTo(200);
            }
            var reply = alice.chat(id, "普通聊天轮次 22");
            assertThat(reply.statusCode()).isEqualTo(200);
            assertThat(body(reply).path("answer").asString()).isEqualTo("模型收到第 12 至 21 轮和本轮消息。");
            var messages = body(alice.get("/api/chat-sessions/" + id)).path("messages");
            assertThat(messages.size()).isEqualTo(44);
            assertThat(messages.get(0).path("text").asString()).isEqualTo("普通聊天轮次 1");
        }
    }

    private static JsonNode body(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    private class Account implements AutoCloseable {
        private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        private final String authorization;
        private final JsonNode csrf;

        Account(String name) throws Exception {
            authorization = "Basic " + Base64.getEncoder().encodeToString(
                    (name + ":demo-" + name).getBytes(StandardCharsets.UTF_8));
            var viewer = get("/api/viewer");
            assertThat(viewer.statusCode()).as(viewer.body()).isEqualTo(200);
            csrf = body(viewer);
        }

        String createConversation() throws Exception {
            var reply = post("/api/conversations", "");
            assertThat(reply.statusCode()).as(reply.body()).isEqualTo(201);
            return body(reply).path("id").asString();
        }

        HttpResponse<String> sendTurn(String id, String message) throws Exception {
            return post("/api/conversations/" + id + "/turns", JSON.writeValueAsString(Map.of("message", message)));
        }

        String createChat() throws Exception {
            var response = post("/api/chat-sessions", "");
            assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
            return body(response).path("id").asString();
        }

        HttpResponse<String> chat(String id, String message) throws Exception {
            return post("/api/chat-sessions/" + id + "/messages", JSON.writeValueAsString(Map.of("message", message)));
        }

        HttpResponse<String> post(String path, String json) throws Exception {
            return send(request(path)
                    .header(csrf.path("csrfHeader").asString(), csrf.path("csrfToken").asString())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build());
        }

        HttpResponse<String> get(String path) throws Exception {
            return send(request(path).GET().build());
        }

        HttpRequest.Builder request(String path) {
            return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofSeconds(12)).header("Authorization", authorization)
                    .header("Accept", "application/json");
        }

        HttpResponse<String> send(HttpRequest request) throws Exception {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }

        @Override
        public void close() {
            http.close();
        }
    }

    private static ModelStub startModel() {
        try {
            var executor = Executors.newVirtualThreadPerTaskExecutor();
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(executor);
            server.createContext("/chat/completions", ConversationHttpTest::reply);
            server.start();
            return new ModelStub(server, executor);
        }
        catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void reply(HttpExchange exchange) throws IOException {
        try (exchange) {
            var request = JSON.readTree(exchange.getRequestBody().readAllBytes());
            var messages = request.path("messages");
            var last = messages.get(messages.size() - 1);
            String user = last.path("content").asString();
            if ("deepseek-flash".equals(request.path("model").asString())
                    && messages.path(0).path("content").asString().startsWith("你是普通聊天助手")) {
                sendCompletion(exchange, plainChatReply(messages, user));
                return;
            }
            if (!"deepseek-flash".equals(request.path("model").asString())
                    || !user.contains("missingFields") || messages.toString().contains("破损回复") && !user.contains("破损回复")) {
                exchange.sendResponseHeaders(400, -1);
                return;
            }
            if (user.contains(LONG_FOLLOW_UP) && !withinWindow(messages)) {
                exchange.sendResponseHeaders(400, -1);
                return;
            }

            if (user.contains("并发补充")) {
                CONCURRENT_REQUESTS.countDown();
                try {
                    if (!CONCURRENT_REQUESTS.await(5, TimeUnit.SECONDS)) {
                        exchange.sendResponseHeaders(500, -1);
                        return;
                    }
                }
                catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IOException(ex);
                }
            }

            boolean followUp = user.contains(FOLLOW_UP);
            boolean remembered = !followUp || messages.size() == 4
                    && "user".equals(messages.get(1).path("role").asString())
                    && FIRST.equals(messages.get(1).path("content").asString())
                    && "assistant".equals(messages.get(2).path("role").asString())
                    && messages.get(2).path("content").asString().contains("影响今晚值班");
            var draft = new TicketDraft("VPN 无法连接", TicketDraft.Category.NETWORK, "VPN 连不上。",
                    remembered ? "Mac" : "", remembered ? "影响今晚值班" : "",
                    followUp ? "家里 Wi-Fi" : "", followUp ? "认证失败" : "",
                    followUp ? (remembered ? List.of() : List.of(
                            TicketDraft.MissingField.DEVICE, TicketDraft.MissingField.IMPACT))
                            : List.of(TicketDraft.MissingField.NETWORK_ENVIRONMENT, TicketDraft.MissingField.ERROR_MESSAGE));
            String content = user.contains("破损回复") ? "{\"title\":" : JSON.writeValueAsString(draft);
            sendCompletion(exchange, content);
        }
    }

    private static String plainChatReply(JsonNode messages, String user) {
        if (CHAT_FOLLOW_UP.equals(user)) {
            boolean hasContext = messages.size() == 4
                    && CHAT_FIRST.equals(messages.path(1).path("content").asString())
                    && "assistant".equals(messages.path(2).path("role").asString());
            return hasContext ? "你用的是 Mac。" : "你还没有提供设备信息。";
        }
        if ("普通聊天轮次 22".equals(user) && messages.size() == 22
                && "普通聊天轮次 12".equals(messages.path(1).path("content").asString())
                && "普通聊天轮次 21".equals(messages.path(19).path("content").asString())) {
            return "模型收到第 12 至 21 轮和本轮消息。";
        }
        return "收到。";
    }

    private static void sendCompletion(HttpExchange exchange, String content) throws IOException {
        var completion = Map.of("id", "local-draft", "object", "chat.completion", "created", 1,
                    "model", "deepseek-flash", "choices", List.of(Map.of("index", 0, "finish_reason", "stop",
                            "message", Map.of("role", "assistant", "content", content))));
        byte[] bytes = JSON.writeValueAsBytes(completion);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static boolean withinWindow(JsonNode messages) {
        int characters = LONG_FOLLOW_UP.length();
        for (int index = 1; index < messages.size() - 1; index++) {
            var message = messages.get(index);
            String role = index % 2 == 0 ? "assistant" : "user";
            if (!role.equals(message.path("role").asString())) {
                return false;
            }
            characters += message.path("content").asString().length();
        }
        return characters <= 12_000 && messages.size() > 2 && messages.size() % 2 == 0
                && messages.get(messages.size() - 3).path("content").asString().startsWith("窗口巡检第 6 轮");
    }

    private record ModelStub(HttpServer server, java.util.concurrent.ExecutorService executor) {
    }
}
