package com.example.demo.websocket;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.lang.NonNull;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Bridges STOMP WebSocket broadcasts across horizontally scaled backend nodes using Redis Pub/Sub.
 * Outbound messages are published to Redis so every node delivers them to its local WebSocket sessions.
 */
@Slf4j
@Service
public class RedisWebSocketBridge implements MessageListener, SmartLifecycle {

    private final ObjectProvider<RedisConnectionFactory> connectionFactoryProvider;
    private final StringRedisTemplate redisTemplate;
    private final SimpMessagingTemplate messagingTemplate;
    private final ChannelTopic broadcastTopic;
    private final ObjectMapper objectMapper;
    private final ObservationRegistry observationRegistry;
    private final String nodeId = UUID.randomUUID().toString();

    private volatile RedisMessageListenerContainer listenerContainer;
    private volatile boolean running = false;
    private MeterRegistry meterRegistry;

    @Autowired(required = false)
    public void setMeterRegistry(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public RedisWebSocketBridge(ObjectProvider<RedisConnectionFactory> connectionFactoryProvider,
                                StringRedisTemplate redisTemplate,
                                SimpMessagingTemplate messagingTemplate,
                                ChannelTopic broadcastTopic,
                                ObjectMapper objectMapper) {
        this(connectionFactoryProvider, redisTemplate, messagingTemplate, broadcastTopic, objectMapper, null);
    }

    @Autowired
    public RedisWebSocketBridge(ObjectProvider<RedisConnectionFactory> connectionFactoryProvider,
                                StringRedisTemplate redisTemplate,
                                SimpMessagingTemplate messagingTemplate,
                                ChannelTopic broadcastTopic,
                                ObjectMapper objectMapper,
                                ObjectProvider<ObservationRegistry> observationRegistryProvider) {
        this.connectionFactoryProvider = connectionFactoryProvider;
        this.redisTemplate = redisTemplate;
        this.messagingTemplate = messagingTemplate;
        this.broadcastTopic = broadcastTopic;
        this.objectMapper = objectMapper;
        this.observationRegistry = observationRegistryProvider != null
                ? observationRegistryProvider.getIfAvailable(() -> ObservationRegistry.NOOP)
                : ObservationRegistry.NOOP;
    }

    @Override
    public void start() {
        if (running) {
            return;
        }
        RedisConnectionFactory connectionFactory = connectionFactoryProvider.getIfAvailable();
        if (connectionFactory == null) {
            log.info("No RedisConnectionFactory available; WebSocket bridge running in local-only mode");
            running = true;
            return;
        }

        try {
            RedisMessageListenerContainer container = new RedisMessageListenerContainer();
            container.setConnectionFactory(connectionFactory);
            container.setErrorHandler(err -> log.warn("Redis WebSocket Pub/Sub error: {}", err.getMessage()));
            container.addMessageListener(this, broadcastTopic);
            container.afterPropertiesSet();
            container.start();
            this.listenerContainer = container;
            log.info("Redis WebSocket Pub/Sub bridge subscribed to channel={} nodeId={}",
                    broadcastTopic.getTopic(), nodeId);
        } catch (Exception ex) {
            log.warn("Redis WebSocket Pub/Sub listener startup degraded to local delivery: {}", ex.getMessage());
        }
        running = true;
    }

    @Override
    public void stop() {
        RedisMessageListenerContainer container = this.listenerContainer;
        this.listenerContainer = null;
        if (container != null) {
            try {
                container.stop();
                container.destroy();
            } catch (Exception ex) {
                log.debug("Ignoring error stopping RedisMessageListenerContainer: {}", ex.getMessage());
            }
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * Broadcasts a payload to all subscribers of a STOMP topic across every backend node.
     */
    public void broadcast(String destination, Object payload) {
        publish(new WebSocketBroadcastMessage(destination, payload, null, nodeId, Instant.now(), null));
    }

    public void broadcastToOrganization(String organizationId, String destination, Object payload) {
        publish(new WebSocketBroadcastMessage(destination, payload, null, nodeId, Instant.now(), organizationId));
    }

    /**
     * Sends a payload to a specific user's STOMP queue across whichever backend node holds their session.
     */
    public void sendToUser(String username, String destination, Object payload) {
        publish(new WebSocketBroadcastMessage(destination, payload, username, nodeId, Instant.now()));
    }

    private void publish(WebSocketBroadcastMessage message) {
        Observation.createNotStarted("websocket.redis.publish", observationRegistry)
                .lowCardinalityKeyValue("destination", message.destination() != null ? message.destination() : "unknown")
                .observe(() -> {
                    try {
                        String serialized = objectMapper.writeValueAsString(message);
                        redisTemplate.convertAndSend(broadcastTopic.getTopic(), serialized);
                    } catch (JsonProcessingException ex) {
                        throw new IllegalArgumentException("Failed to serialize WebSocket broadcast message", ex);
                    } catch (Exception ex) {
                        if (meterRegistry != null) {
                            meterRegistry.counter("redis.degraded.total", "component", "websocket_bridge", "mode", "local_only")
                                    .increment();
                        }
                        // Fall back to local node delivery if Redis is temporarily unreachable
                        log.warn("Redis Pub/Sub publish failed; delivering locally to {}: {}",
                                message.destination(), ex.getMessage());
                        deliverLocally(message);
                    }
                });
    }

    @Override
    public void onMessage(@NonNull Message message, byte[] pattern) {
        Observation.createNotStarted("websocket.redis.deliver", observationRegistry)
                .observe(() -> {
                    try {
                        WebSocketBroadcastMessage event = objectMapper.readValue(
                                message.getBody(), WebSocketBroadcastMessage.class);
                        deliverLocally(event);
                    } catch (IOException ex) {
                        log.warn("Failed to deserialize Redis WebSocket Pub/Sub payload: {}", ex.getMessage());
                    }
                });
    }

    void deliverLocally(WebSocketBroadcastMessage event) {
        if (event.destination() == null || event.destination().isBlank()) {
            return;
        }
        if (event.organizationId() != null && !event.organizationId().isBlank()
                && event.destination().startsWith("/topic/org/")
                && !event.destination().startsWith("/topic/org/" + event.organizationId() + "/")) {
            log.warn("Dropped cross-organization WebSocket delivery org={} destination={}",
                    event.organizationId(), event.destination());
            return;
        }
        if (event.targetUser() != null && !event.targetUser().isBlank()) {
            messagingTemplate.convertAndSendToUser(
                    event.targetUser(), event.destination(), event.payload());
        } else {
            messagingTemplate.convertAndSend(event.destination(), event.payload());
        }
    }
}
