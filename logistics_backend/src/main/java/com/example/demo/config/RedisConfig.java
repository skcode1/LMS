package com.example.demo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.listener.ChannelTopic;

/**
 * Redis Pub/Sub configuration for cross-instance WebSocket message distribution.
 */
@Configuration
public class RedisConfig {

    @Bean
    public ChannelTopic webSocketBroadcastTopic(WebSocketProperties webSocketProperties) {
        return new ChannelTopic(webSocketProperties.getRedisChannel());
    }
}
