package com.example.demo.security;

import com.github.bucket4j.Bandwidth;
import com.github.bucket4j.Bucket;
import com.github.bucket4j.Bucket4j;
import com.github.bucket4j.Refill;
import com.github.bucket4j.redis.Bucket4jRedis;
import com.github.bucket4j.redis.BucketManagerBuilder;
import com.github.bucket4j.redis.jcache.JCacheProxyManagerBuilder;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.StatefulRedisConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Bucket4j rate limiting configuration with isolated Redis buckets.
 *
 * Buckets use strictly isolated Redis key prefixes to prevent cross-contamination:
 *   - rl:global:   - General API protection (300 req / 15 min per IP)
 *   - rl:auth:     - Strict brute-force protection (10 req / 15 min per IP+email)
 *   - rl:oauth:    - OAuth2 authorization endpoint (100 req / 15 min per IP)
 *   - rl:telemetry: - High-throughput bucket for Monte Carlo ETA + live telemetry
 */
@Configuration
public class Bucket4jConfig {

    @Value("${spring.data.redis.host:localhost}")
    private String redisHost;

    @Value("${spring.data.redis.port:6379}")
    private int redisPort;

    @Bean
    public com.github.bucket4j.redis.BucketManager bucketManager(RedisConnectionFactory redisConnectionFactory) {
        // Build a Redis client for Bucket4j's direct Redis access
        RedisURI redisUri = RedisURI.builder()
                .host(redisHost)
                .port(redisPort)
                .build();
        RedisClient redisClient = RedisClient.create(redisUri);
        StatefulRedisConnection<String, String> connection = redisClient.connect();

        Map<String, BucketManagerBuilder.BucketConfiguration> configs = new HashMap<>();

        // rl:global: general API protection - 300 requests per 15 minutes per IP
        configs.put("rl:global:",
                BucketManagerBuilder.bucketConfigurationBuilder()
                        .addLimit(Bandwidth.simple(300, Refill.greedily(300, Duration.ofMinutes(15))))
                        .build());

        // rl:auth: strict brute-force - 10 requests per 15 minutes per IP+email
        configs.put("rl:auth:",
                BucketManagerBuilder.bucketConfigurationBuilder()
                        .addLimit(Bandwidth.simple(10, Refill.greedily(10, Duration.ofMinutes(15))))
                        .build());

        // rl:oauth: OAuth2 authorization - 100 requests per 15 minutes per IP
        configs.put("rl:oauth:",
                BucketManagerBuilder.bucketConfigurationBuilder()
                        .addLimit(Bandwidth.simple(100, Refill.greedily(100, Duration.ofMinutes(15))))
                        .build());

        // rl:telemetry: high-throughput telemetry - 1000 requests per minute per IP
        configs.put("rl:telemetry:",
                BucketManagerBuilder.bucketConfigurationBuilder()
                        .addLimit(Bandwidth.simple(1000, Refill.greedily(1000, Duration.ofMinutes(1))))
                        .build());

        BucketManagerBuilder builder = JCacheProxyManagerBuilder
                .forProxyManager(connection, configs);

        return builder.build();
    }

    /**
     * Resolve a bucket from the manager by tier prefix.
     */
    public Bucket resolveBucket(com.github.bucket4j.redis.BucketManager bucketManager, String tier, String subjectKey) {
        return bucketManager.builder().build(tier + subjectKey);
    }
}
