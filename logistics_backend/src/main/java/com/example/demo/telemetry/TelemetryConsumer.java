package com.example.demo.telemetry;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

@Slf4j
@Component
@RequiredArgsConstructor
public class TelemetryConsumer {

    private static final String STREAM_KEY = "logistics:telemetry";
    private static final String CONSUMER_GROUP = "logistics-webui";

    private final StringRedisTemplate redisTemplate;
    private final SimpMessagingTemplate messagingTemplate;

    @PostConstruct
    public void init() {
        try {
            redisTemplate.opsForStream().createGroup(STREAM_KEY, CONSUMER_GROUP);
        } catch (Exception e) {
            log.debug("Consumer group may already exist: {}", e.getMessage());
        }
    }

    @Async
    @Scheduled(fixedDelayString = "${logistics.telemetry.poll.delay.ms:2000}")
    public void consumeOnce() {
        try {
            List<MapRecord<String, Object, Object>> records = redisTemplate.opsForStream()
                    .read(Consumer.from(STREAM_KEY, CONSUMER_GROUP),
                            StreamReadOptions.empty().count(10)
                                    .block(Duration.ofMillis(500)));
            for (MapRecord<String, Object, Object> record : records) {
                Map<Object, Object> raw = record.getValue();
                Map<String, String> value = new HashMap<>();
                raw.forEach((k, v) -> value.put(String.valueOf(k), String.valueOf(v)));
                messagingTemplate.convertAndSend("/topic/telemetry", Map.of(
                        "type", value.get("type"),
                        "description", value.get("description"),
                        "entityId", value.get("entityId"),
                        "timestamp", value.get("timestamp")
                ));
                redisTemplate.opsForStream().acknowledge(STREAM_KEY, CONSUMER_GROUP, record.getId());
            }
        } catch (Exception e) {
            log.debug("Telemetry poll skipped: {}", e.getMessage());
        }
    }
}
