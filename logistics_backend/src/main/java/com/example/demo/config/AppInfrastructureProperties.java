package com.example.demo.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly typed infrastructure bindings (server port and Redis client/pooling settings)
 * replacing scattered @Value fallbacks.
 */
@Configuration
@ConfigurationProperties(prefix = "app.infra")
@Validated
public class AppInfrastructureProperties {

    @Min(1)
    @Max(65535)
    private Integer serverPort;

    @Valid
    @NotNull
    private Redis redis = new Redis();

    public Integer getServerPort() {
        return serverPort;
    }

    public void setServerPort(Integer serverPort) {
        this.serverPort = serverPort;
    }

    public Redis getRedis() {
        return redis;
    }

    public void setRedis(Redis redis) {
        this.redis = redis != null ? redis : new Redis();
    }

    public static class Redis {

        private String host = "";

        @Min(1)
        @Max(65535)
        private Integer port;

        private String password = "";
        private boolean sslEnabled = false;
        private Duration timeout = Duration.ofSeconds(3);
        private int maxActive = 16;
        private int maxIdle = 8;
        private int minIdle = 2;
        private boolean failFastOnStartup = false;

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public Integer getPort() {
            return port;
        }

        public void setPort(Integer port) {
            this.port = port;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public boolean isSslEnabled() {
            return sslEnabled;
        }

        public void setSslEnabled(boolean sslEnabled) {
            this.sslEnabled = sslEnabled;
        }

        public Duration getTimeout() {
            return timeout;
        }

        public void setTimeout(Duration timeout) {
            this.timeout = timeout != null ? timeout : Duration.ofSeconds(3);
        }

        public int getMaxActive() {
            return maxActive;
        }

        public void setMaxActive(int maxActive) {
            this.maxActive = maxActive;
        }

        public int getMaxIdle() {
            return maxIdle;
        }

        public void setMaxIdle(int maxIdle) {
            this.maxIdle = maxIdle;
        }

        public int getMinIdle() {
            return minIdle;
        }

        public void setMinIdle(int minIdle) {
            this.minIdle = minIdle;
        }

        public boolean isFailFastOnStartup() {
            return failFastOnStartup;
        }

        public void setFailFastOnStartup(boolean failFastOnStartup) {
            this.failFastOnStartup = failFastOnStartup;
        }
    }
}
