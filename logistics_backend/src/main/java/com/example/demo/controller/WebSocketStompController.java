package com.example.demo.controller;

import com.example.demo.websocket.RedisWebSocketBridge;
import java.security.Principal;
import java.time.Instant;
import java.util.Map;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

/**
 * STOMP message controller for authenticated real-time telemetry and user queue acknowledgements.
 */
@Controller
public class WebSocketStompController {

    private final RedisWebSocketBridge webSocketBridge;

    public WebSocketStompController(RedisWebSocketBridge webSocketBridge) {
        this.webSocketBridge = webSocketBridge;
    }

    @MessageMapping("/telemetry.ping")
    public void ping(Principal principal) {
        if (principal == null) {
            return;
        }
        webSocketBridge.sendToUser(
                principal.getName(),
                "/queue/notifications",
                Map.of(
                        "type", "PONG",
                        "user", principal.getName(),
                        "timestamp", Instant.now().toString()
                )
        );
    }

    @MessageMapping("/telemetry.broadcast")
    public void broadcastTelemetry(@Payload Map<String, Object> payload, Principal principal) {
        if (principal == null || payload == null) {
            return;
        }
        webSocketBridge.broadcast(
                "/topic/telemetry",
                Map.of(
                        "type", payload.getOrDefault("type", "TELEMETRY_RECV"),
                        "description", payload.getOrDefault("description", ""),
                        "entityId", payload.getOrDefault("entityId", ""),
                        "sender", principal.getName(),
                        "timestamp", Instant.now().toString()
                )
        );
    }
}
