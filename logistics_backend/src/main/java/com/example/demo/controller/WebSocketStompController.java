package com.example.demo.controller;

import com.example.demo.security.CustomUserDetails;
import com.example.demo.security.TenantContext;
import com.example.demo.websocket.RedisWebSocketBridge;
import java.security.Principal;
import java.time.Instant;
import java.util.Map;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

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
        String orgId = TenantContext.DEFAULT_ORGANIZATION_ID;
        if (principal instanceof Authentication auth
                && auth.getPrincipal() instanceof CustomUserDetails customUser) {
            orgId = customUser.getOrganizationId();
        }
        webSocketBridge.broadcastToOrganization(
                orgId,
                "/topic/org/" + orgId + "/telemetry",
                Map.of(
                        "type", payload.getOrDefault("type", "TELEMETRY_RECV"),
                        "description", payload.getOrDefault("description", ""),
                        "entityId", payload.getOrDefault("entityId", ""),
                        "organizationId", orgId,
                        "sender", principal.getName(),
                        "timestamp", Instant.now().toString()
                )
        );
    }
}
