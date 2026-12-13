package com.example.demo.websocket;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record WebSocketBroadcastMessage(
        String destination,
        Object payload,
        String targetUser,
        String sourceNodeId,
        Instant timestamp,
        String organizationId
) {
    public WebSocketBroadcastMessage(
            String destination,
            Object payload,
            String targetUser,
            String sourceNodeId,
            Instant timestamp
    ) {
        this(destination, payload, targetUser, sourceNodeId, timestamp, null);
    }
}
