package com.example.demo.websocket;

import java.time.Instant;

public record WebSocketBroadcastMessage(
        String destination,
        Object payload,
        String targetUser,
        String sourceNodeId,
        Instant timestamp
) {
}
