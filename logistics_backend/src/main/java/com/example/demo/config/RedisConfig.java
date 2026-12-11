package com.example.demo.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SslOptions;
import java.io.File;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;

@Slf4j
@Configuration
public class RedisConfig {

    @Bean
    public ChannelTopic webSocketBroadcastTopic(WebSocketProperties webSocketProperties) {
        return new ChannelTopic(webSocketProperties.getRedisChannel());
    }

    @Bean
    @ConditionalOnMissingBean(RedisConnectionFactory.class)
    public LettuceConnectionFactory redisConnectionFactory(AppInfrastructureProperties infraProperties) {
        AppInfrastructureProperties.Redis redis = infraProperties.getRedis();
        RedisStandaloneConfiguration standalone = new RedisStandaloneConfiguration();
        if (redis.getHost() != null && !redis.getHost().isBlank()) {
            standalone.setHostName(redis.getHost().trim());
        }
        if (redis.getPort() != null) {
            standalone.setPort(redis.getPort());
        }
        if (redis.getPassword() != null && !redis.getPassword().isBlank()) {
            standalone.setPassword(RedisPassword.of(redis.getPassword()));
        }

        LettuceClientConfiguration.LettuceClientConfigurationBuilder clientBuilder =
                LettuceClientConfiguration.builder()
                        .commandTimeout(redis.getTimeout());
        if (redis.isSslEnabled()) {
            SslOptions.Builder sslBuilder = SslOptions.builder();
            if (redis.getTrustStorePath() != null && !redis.getTrustStorePath().isBlank()) {
                File trustStoreFile = new File(redis.getTrustStorePath().trim());
                if (redis.getTrustStorePassword() != null && !redis.getTrustStorePassword().isEmpty()) {
                    sslBuilder.truststore(trustStoreFile, redis.getTrustStorePassword());
                } else {
                    sslBuilder.truststore(trustStoreFile);
                }
            }
            ClientOptions clientOptions = ClientOptions.builder()
                    .sslOptions(sslBuilder.build())
                    .build();
            clientBuilder.clientOptions(clientOptions);
            LettuceClientConfiguration.LettuceSslClientConfigurationBuilder sslClientBuilder = clientBuilder.useSsl();
            if (!redis.isVerifyPeer()) {
                sslClientBuilder.disablePeerVerification();
            }
        }

        return new LettuceConnectionFactory(standalone, clientBuilder.build());
    }

    @Bean
    @ConditionalOnMissingBean(StringRedisTemplate.class)
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new StringRedisTemplate(connectionFactory);
    }

    @Bean
    public SmartInitializingSingleton redisStartupConnectivityCheck(
            ObjectProvider<RedisConnectionFactory> connectionFactoryProvider,
            AppInfrastructureProperties infraProperties) {
        return () -> {
            AppInfrastructureProperties.Redis redis = infraProperties.getRedis();
            if (!redis.isFailFastOnStartup()) {
                return;
            }
            if (redis.getHost() == null || redis.getHost().isBlank() || redis.getPort() == null) {
                throw new IllegalStateException(
                        "Redis fail-fast startup check enabled but REDIS_HOST / REDIS_PORT are not configured");
            }
            RedisConnectionFactory factory = connectionFactoryProvider.getIfAvailable();
            if (factory == null) {
                throw new IllegalStateException(
                        "Redis fail-fast startup check enabled but no RedisConnectionFactory is available");
            }
            try (RedisConnection connection = factory.getConnection()) {
                String pong = connection.ping();
                if (pong == null || !"PONG".equalsIgnoreCase(pong.trim())) {
                    throw new IllegalStateException(
                            "Redis startup connectivity check returned unexpected PING response: " + pong);
                }
                log.info("Verified Redis startup connectivity to {}:{} (ssl={})",
                        redis.getHost(), redis.getPort(), redis.isSslEnabled());
            } catch (IllegalStateException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IllegalStateException(
                        "Redis fail-fast startup check failed connecting to "
                                + redis.getHost() + ":" + redis.getPort()
                                + " — verify REDIS_HOST, REDIS_PORT, REDIS_PASSWORD, and REDIS_SSL_ENABLED",
                        ex);
            }
        };
    }
}
