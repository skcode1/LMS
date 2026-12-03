package com.example.demo.websocket;

import java.time.Instant;

/**
 * Envelope published to Redis Pub/Sub so every backend instance fans out
 * STOMP events to its locally connected WebSocket sessions.
 */
public record WebSocketBroadcastMessage(
        String destination,
        Object payload,
        String targetUser,
        String sourceNodeId,
        Instant timestamp
) {
}
