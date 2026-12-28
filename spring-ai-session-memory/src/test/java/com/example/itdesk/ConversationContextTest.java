package com.example.itdesk;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationContextTest {

    private final SessionService sessions = mock(SessionService.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final ConversationOwner owner = new ConversationOwner("it", "alice");
    private final EventFilter window = EventFilter.lastN(12);

    @Test
    void committedTurnWarmsOnlyItsRedisKeyAndExpiresItAfterOneMinute() {
        Map<String, String> keys = new HashMap<>();
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(call -> keys.get(call.getArgument(0)));
        doAnswer(call -> {
            keys.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), eq(Duration.ofMinutes(1)));
        when(redis.delete(anyString())).thenAnswer(call -> keys.remove(call.getArgument(0)) != null);
        when(sessions.getEvents("vpn-1", window)).thenReturn(List.of());
        var context = new ConversationContext(sessions, redis, JsonMapper.builder().build());
        var initial = new ConversationContext.Key(owner, "vpn-1", 0);
        var committed = new ConversationContext.Key(owner, "vpn-1", 1);

        var recent = context.recent(initial);
        assertThat(context.recent(initial)).isEmpty();
        verify(sessions).getEvents("vpn-1", window);

        var user = new UserMessage("Mac 连不上 VPN");
        var assistant = new AssistantMessage("VPN 工单草稿");
        context.afterCommit(initial, recent, user, assistant);

        assertThat(keys).containsOnlyKeys("itdesk:context:v1:aXQ:YWxpY2U:dnBuLTE:1");
        assertThat(context.recent(committed)).containsExactly(user, assistant);
        verify(sessions).getEvents("vpn-1", window);

        var otherTenant = new ConversationContext.Key(new ConversationOwner("ops", "alice"), "vpn-1", 1);
        var otherUser = new ConversationContext.Key(new ConversationOwner("it", "bob"), "vpn-1", 1);
        var laterVersion = new ConversationContext.Key(owner, "vpn-1", 2);
        assertThat(context.recent(otherTenant)).isEmpty();
        assertThat(context.recent(otherUser)).isEmpty();
        assertThat(context.recent(laterVersion)).isEmpty();
        verify(sessions, times(4)).getEvents("vpn-1", window);
    }

    @Test
    void redisConnectionFailureFallsBackToJdbcAndDoesNotBreakTheCommittedTurn() {
        var failure = new RedisConnectionFailureException("Redis unavailable in test");
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenThrow(failure);
        doThrow(failure).when(values).set(anyString(), anyString(), eq(Duration.ofMinutes(1)));
        var user = new UserMessage("Mac 连不上 VPN");
        var assistant = new AssistantMessage("VPN 工单草稿");
        when(sessions.getEvents("vpn-1", window)).thenReturn(List.of(
                SessionEvent.builder().sessionId("vpn-1").message(user).build(),
                SessionEvent.builder().sessionId("vpn-1").message(assistant).build()));

        var context = new ConversationContext(sessions, redis, JsonMapper.builder().build());
        var key = new ConversationContext.Key(owner, "vpn-1", 1);
        var recent = context.recent(key);
        assertThat(recent).containsExactly(user, assistant);
        assertThatCode(() -> context.afterCommit(key, recent, user, assistant)).doesNotThrowAnyException();
    }

    @Test
    void truncatedRedisValueIsReplacedFromJdbc() {
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenReturn("[\"Mac 连不上 VPN\"]");
        when(sessions.getEvents("vpn-1", window)).thenReturn(List.of());

        var context = new ConversationContext(sessions, redis, JsonMapper.builder().build());
        assertThat(context.recent(new ConversationContext.Key(owner, "vpn-1", 1))).isEmpty();

        verify(sessions).getEvents("vpn-1", window);
        verify(values).set("itdesk:context:v1:aXQ:YWxpY2U:dnBuLTE:1", "[]", Duration.ofMinutes(1));
    }
}
