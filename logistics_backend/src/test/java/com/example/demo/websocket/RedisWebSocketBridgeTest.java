package com.example.demo.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RedisWebSocketBridgeTest {

    private StringRedisTemplate redisTemplate;
    private SimpMessagingTemplate messagingTemplateA;
    private SimpMessagingTemplate messagingTemplateB;
    private ChannelTopic topic;
    private ObjectMapper objectMapper;
    private ObjectProvider<RedisConnectionFactory> emptyFactoryProvider;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        messagingTemplateA = mock(SimpMessagingTemplate.class);
        messagingTemplateB = mock(SimpMessagingTemplate.class);
        topic = new ChannelTopic("lms:websocket:broadcast:test");
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        emptyFactoryProvider = mock(ObjectProvider.class);
        when(emptyFactoryProvider.getIfAvailable()).thenReturn(null);
    }

    @Test
    void broadcastFansOutAcrossMultipleInstancesViaRedisPubSub() {
        RedisWebSocketBridge nodeA = new RedisWebSocketBridge(
                emptyFactoryProvider, redisTemplate, messagingTemplateA, topic, objectMapper);
        RedisWebSocketBridge nodeB = new RedisWebSocketBridge(
                emptyFactoryProvider, redisTemplate, messagingTemplateB, topic, objectMapper);

        Map<String, Object> payload = Map.of("type", "TELEMETRY_RECV", "entityId", "SHP-100");
        nodeA.broadcast("/topic/telemetry", payload);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisTemplate).convertAndSend(eq(topic.getTopic()), jsonCaptor.capture());

        // Neither node receives local duplicate before Redis delivers Pub/Sub event
        verifyNoInteractions(messagingTemplateA);
        verifyNoInteractions(messagingTemplateB);

        // Simulate Redis Pub/Sub delivering the published message to both Node A and Node B
        byte[] raw = jsonCaptor.getValue().getBytes(StandardCharsets.UTF_8);
        byte[] channelBytes = topic.getTopic().getBytes(StandardCharsets.UTF_8);
        nodeA.onMessage(new DefaultMessage(channelBytes, raw), channelBytes);
        nodeB.onMessage(new DefaultMessage(channelBytes, raw), channelBytes);

        verify(messagingTemplateA).convertAndSend(eq("/topic/telemetry"), eq(payload));
        verify(messagingTemplateB).convertAndSend(eq("/topic/telemetry"), eq(payload));
    }

    @Test
    void sendToUserRoutesToTargetUserAcrossNodes() {
        RedisWebSocketBridge nodeA = new RedisWebSocketBridge(
                emptyFactoryProvider, redisTemplate, messagingTemplateA, topic, objectMapper);
        RedisWebSocketBridge nodeB = new RedisWebSocketBridge(
                emptyFactoryProvider, redisTemplate, messagingTemplateB, topic, objectMapper);

        Map<String, Object> payload = Map.of("type", "PONG");
        nodeA.sendToUser("op@virex.com", "/queue/notifications", payload);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(redisTemplate).convertAndSend(eq(topic.getTopic()), jsonCaptor.capture());

        byte[] raw = jsonCaptor.getValue().getBytes(StandardCharsets.UTF_8);
        byte[] channelBytes = topic.getTopic().getBytes(StandardCharsets.UTF_8);
        nodeB.onMessage(new DefaultMessage(channelBytes, raw), channelBytes);

        verify(messagingTemplateB).convertAndSendToUser(
                eq("op@virex.com"), eq("/queue/notifications"), eq(payload));
    }

    @Test
    void broadcastFallsBackToLocalDeliveryWhenRedisIsUnavailable() {
        RedisWebSocketBridge nodeA = new RedisWebSocketBridge(
                emptyFactoryProvider, redisTemplate, messagingTemplateA, topic, objectMapper);
        doThrow(new RedisConnectionFailureException("Redis down"))
                .when(redisTemplate).convertAndSend(anyString(), anyString());

        Map<String, Object> payload = Map.of("type", "SLA_BREACH");
        assertDoesNotThrow(() -> nodeA.broadcast("/topic/telemetry", payload));

        verify(messagingTemplateA).convertAndSend(eq("/topic/telemetry"), eq(payload));
    }
}
