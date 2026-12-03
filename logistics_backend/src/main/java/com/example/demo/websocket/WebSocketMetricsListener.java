package com.example.demo.websocket;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Exposes active STOMP WebSocket session count as a Micrometer/Prometheus gauge.
 */
@Component
public class WebSocketMetricsListener {

    private final AtomicInteger activeSessions = new AtomicInteger(0);

    public WebSocketMetricsListener(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        MeterRegistry registry = meterRegistryProvider != null ? meterRegistryProvider.getIfAvailable() : null;
        if (registry != null) {
            Gauge.builder("websocket.sessions.active", activeSessions, AtomicInteger::get)
                    .description("Number of currently connected STOMP WebSocket sessions")
                    .register(registry);
        }
    }

    @EventListener
    public void handleSessionConnected(SessionConnectedEvent event) {
        activeSessions.incrementAndGet();
    }

    @EventListener
    public void handleSessionDisconnected(SessionDisconnectEvent event) {
        activeSessions.updateAndGet(current -> Math.max(0, current - 1));
    }

    public int getActiveSessions() {
        return activeSessions.get();
    }
}
