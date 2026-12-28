package com.example.itdesk;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
class ConversationContext {

    private static final Logger log = LoggerFactory.getLogger(ConversationContext.class);
    private static final int MAX_TURNS = 6;
    private static final int CHAR_BUDGET = 12_000;
    private static final Duration CACHE_TTL = Duration.ofMinutes(1);
    private final SessionService sessions;
    private final StringRedisTemplate redis;
    private final JsonMapper json;

    ConversationContext(SessionService sessions, StringRedisTemplate redis, JsonMapper json) {
        this.sessions = sessions;
        this.redis = redis;
        this.json = json;
    }

    List<Message> recent(Key key) {
        String redisKey = key.redisKey();
        try {
            List<Message> cached = decode(redis.opsForValue().get(redisKey));
            if (cached != null) {
                return cached;
            }
        }
        catch (DataAccessException ex) {
            log.debug("Redis read failed; reading conversation context from MySQL");
            return readDatabase(key.sessionId());
        }
        catch (JacksonException ex) {
            log.debug("Invalid JSON in conversation context cache; reading from MySQL");
        }

        List<Message> recent = readDatabase(key.sessionId());
        try {
            writeCache(redisKey, recent);
        }
        catch (DataAccessException ex) {
            log.debug("Redis context cache fill failed");
        }
        return recent;
    }

    private List<Message> readDatabase(String sessionId) {
        return sessions.getEvents(sessionId, EventFilter.lastN(MAX_TURNS * 2))
                .stream().map(SessionEvent::getMessage).toList();
    }

    private List<Message> decode(String value) {
        if (value == null) {
            return null;
        }
        var texts = json.readTree(value);
        if (texts == null || !texts.isArray() || texts.size() > MAX_TURNS * 2 || texts.size() % 2 != 0) {
            return null;
        }
        List<Message> messages = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i += 2) {
            var user = texts.get(i);
            var assistant = texts.get(i + 1);
            if (!user.isString() || !assistant.isString()) {
                return null;
            }
            messages.add(new UserMessage(user.asString()));
            messages.add(new AssistantMessage(assistant.asString()));
        }
        return messages;
    }

    private void writeCache(String key, List<Message> messages) {
        var texts = messages.stream().map(Message::getText).toList();
        redis.opsForValue().set(key, json.writeValueAsString(texts), CACHE_TTL);
    }

    List<Message> prompt(List<Message> recent, UserMessage user) {
        int remaining = CHAR_BUDGET - user.getText().length();
        int start = recent.size();
        while (start >= 2) {
            int pairSize = recent.get(start - 2).getText().length() + recent.get(start - 1).getText().length();
            if (pairSize > remaining) {
                break;
            }
            remaining -= pairSize;
            start -= 2;
        }

        // 从较旧到较新发送完整轮次，当前的用户输入始终放在末尾。
        var prompt = new ArrayList<>(recent.subList(start, recent.size()));
        prompt.add(user);
        return prompt;
    }

    void afterCommit(Key key, List<Message> recent, UserMessage user, AssistantMessage assistant) {
        var updated = new ArrayList<>(recent);
        updated.add(user);
        updated.add(assistant);
        int start = Math.max(0, updated.size() - MAX_TURNS * 2);
        var next = new Key(key.owner(), key.sessionId(), key.version() + 1);
        // SessionService 的成功批次使日志版本增加 1。
        try {
            writeCache(next.redisKey(), updated.subList(start, updated.size()));
            redis.delete(key.redisKey());
        }
        catch (DataAccessException ex) {
            log.debug("Redis refresh failed after MySQL committed the conversation turn");
        }
    }

    record Key(ConversationOwner owner, String sessionId, long version) {

        String redisKey() {
            return String.join(":", "itdesk:context:v1", segment(owner.tenantId()), segment(owner.userId()),
                    segment(sessionId), Long.toString(version));
        }

        private static String segment(String value) {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
        }
    }
}
