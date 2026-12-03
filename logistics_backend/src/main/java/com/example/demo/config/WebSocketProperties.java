package com.example.demo.config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Externalized configuration for STOMP/SockJS WebSocket endpoints,
 * transport limits, heartbeats, and Redis Pub/Sub fan-out.
 */
@Configuration
@ConfigurationProperties(prefix = "app.websocket")
public class WebSocketProperties {

    private List<String> allowedOrigins = new ArrayList<>(List.of("http://localhost:5173"));
    private List<String> endpoints = new ArrayList<>(List.of("/ws", "/telemetry"));
    private String redisChannel = "lms:websocket:broadcast";
    private int messageSizeLimitBytes = 65536;
    private int sendBufferSizeLimitBytes = 524288;
    private int sendTimeLimitMs = 15000;
    private int timeToFirstMessageMs = 10000;
    private long heartbeatServerIntervalMs = 10000L;
    private long heartbeatClientIntervalMs = 10000L;
    private long sockJsHeartbeatTimeMs = 25000L;
    private long sockJsDisconnectDelayMs = 5000L;
    private int sockJsStreamBytesLimit = 131072;
    private int sockJsHttpMessageCacheSize = 100;

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        if (allowedOrigins == null) {
            this.allowedOrigins = new ArrayList<>();
            return;
        }
        this.allowedOrigins = allowedOrigins.stream()
                .flatMap(entry -> Arrays.stream(entry.split(",")))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public List<String> getEndpoints() {
        return endpoints;
    }

    public void setEndpoints(List<String> endpoints) {
        if (endpoints == null || endpoints.isEmpty()) {
            this.endpoints = new ArrayList<>(List.of("/ws"));
            return;
        }
        this.endpoints = endpoints.stream()
                .flatMap(entry -> Arrays.stream(entry.split(",")))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    public String getRedisChannel() {
        return redisChannel;
    }

    public void setRedisChannel(String redisChannel) {
        this.redisChannel = redisChannel;
    }

    public int getMessageSizeLimitBytes() {
        return messageSizeLimitBytes;
    }

    public void setMessageSizeLimitBytes(int messageSizeLimitBytes) {
        this.messageSizeLimitBytes = messageSizeLimitBytes;
    }

    public int getSendBufferSizeLimitBytes() {
        return sendBufferSizeLimitBytes;
    }

    public void setSendBufferSizeLimitBytes(int sendBufferSizeLimitBytes) {
        this.sendBufferSizeLimitBytes = sendBufferSizeLimitBytes;
    }

    public int getSendTimeLimitMs() {
        return sendTimeLimitMs;
    }

    public void setSendTimeLimitMs(int sendTimeLimitMs) {
        this.sendTimeLimitMs = sendTimeLimitMs;
    }

    public int getTimeToFirstMessageMs() {
        return timeToFirstMessageMs;
    }

    public void setTimeToFirstMessageMs(int timeToFirstMessageMs) {
        this.timeToFirstMessageMs = timeToFirstMessageMs;
    }

    public long getHeartbeatServerIntervalMs() {
        return heartbeatServerIntervalMs;
    }

    public void setHeartbeatServerIntervalMs(long heartbeatServerIntervalMs) {
        this.heartbeatServerIntervalMs = heartbeatServerIntervalMs;
    }

    public long getHeartbeatClientIntervalMs() {
        return heartbeatClientIntervalMs;
    }

    public void setHeartbeatClientIntervalMs(long heartbeatClientIntervalMs) {
        this.heartbeatClientIntervalMs = heartbeatClientIntervalMs;
    }

    public long getSockJsHeartbeatTimeMs() {
        return sockJsHeartbeatTimeMs;
    }

    public void setSockJsHeartbeatTimeMs(long sockJsHeartbeatTimeMs) {
        this.sockJsHeartbeatTimeMs = sockJsHeartbeatTimeMs;
    }

    public long getSockJsDisconnectDelayMs() {
        return sockJsDisconnectDelayMs;
    }

    public void setSockJsDisconnectDelayMs(long sockJsDisconnectDelayMs) {
        this.sockJsDisconnectDelayMs = sockJsDisconnectDelayMs;
    }

    public int getSockJsStreamBytesLimit() {
        return sockJsStreamBytesLimit;
    }

    public void setSockJsStreamBytesLimit(int sockJsStreamBytesLimit) {
        this.sockJsStreamBytesLimit = sockJsStreamBytesLimit;
    }

    public int getSockJsHttpMessageCacheSize() {
        return sockJsHttpMessageCacheSize;
    }

    public void setSockJsHttpMessageCacheSize(int sockJsHttpMessageCacheSize) {
        this.sockJsHttpMessageCacheSize = sockJsHttpMessageCacheSize;
    }
}
