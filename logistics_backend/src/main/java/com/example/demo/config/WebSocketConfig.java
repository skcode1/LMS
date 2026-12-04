package com.example.demo.config;

import com.example.demo.security.JwtUtil;
import com.example.demo.security.StompSecurityChannelInterceptor;
import com.example.demo.security.TokenRevocationService;
import com.example.demo.security.UserDetailsServiceImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;
import org.springframework.web.socket.sockjs.transport.handler.WebSocketTransportHandler;
import org.springframework.web.socket.sockjs.transport.handler.XhrPollingTransportHandler;
import org.springframework.web.socket.sockjs.transport.handler.XhrReceivingTransportHandler;
import org.springframework.web.socket.sockjs.transport.handler.XhrStreamingTransportHandler;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketProperties properties;
    private final JwtUtil jwtUtil;
    private final UserDetailsServiceImpl userDetailsService;
    private final ObjectProvider<TokenRevocationService> tokenRevocationServiceProvider;

    public WebSocketConfig(WebSocketProperties properties,
                           JwtUtil jwtUtil,
                           UserDetailsServiceImpl userDetailsService,
                           ObjectProvider<TokenRevocationService> tokenRevocationServiceProvider) {
        this.properties = properties;
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
        this.tokenRevocationServiceProvider = tokenRevocationServiceProvider;
    }

    @Bean
    public ThreadPoolTaskScheduler webSocketBrokerTaskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("ws-heartbeat-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(5);
        scheduler.initialize();
        return scheduler;
    }

    @Bean
    public StompSecurityChannelInterceptor stompSecurityChannelInterceptor() {
        return new StompSecurityChannelInterceptor(
                jwtUtil,
                userDetailsService,
                tokenRevocationServiceProvider.getIfAvailable());
    }

    @Override
    public void registerStompEndpoints(@NonNull StompEndpointRegistry registry) {
        String[] allowedOriginPatterns = properties.getAllowedOrigins().toArray(String[]::new);
        String[] endpoints = properties.getEndpoints().toArray(String[]::new);

        registry.addEndpoint(endpoints)
                .setAllowedOriginPatterns(allowedOriginPatterns)
                .withSockJS()
                .setTaskScheduler(webSocketBrokerTaskScheduler())
                .setSessionCookieNeeded(false)
                .setWebSocketEnabled(true)
                .setHeartbeatTime(properties.getSockJsHeartbeatTimeMs())
                .setDisconnectDelay(properties.getSockJsDisconnectDelayMs())
                .setStreamBytesLimit(properties.getSockJsStreamBytesLimit())
                .setHttpMessageCacheSize(properties.getSockJsHttpMessageCacheSize())
                .setTransportHandlers(
                        new WebSocketTransportHandler(new DefaultHandshakeHandler()),
                        new XhrStreamingTransportHandler(),
                        new XhrPollingTransportHandler(),
                        new XhrReceivingTransportHandler()
                );
    }

    @Override
    public void configureMessageBroker(@NonNull MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue")
                .setTaskScheduler(webSocketBrokerTaskScheduler())
                .setHeartbeatValue(new long[]{
                        properties.getHeartbeatServerIntervalMs(),
                        properties.getHeartbeatClientIntervalMs()
                });
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureWebSocketTransport(@NonNull WebSocketTransportRegistration registry) {
        registry.setMessageSizeLimit(properties.getMessageSizeLimitBytes())
                .setSendBufferSizeLimit(properties.getSendBufferSizeLimitBytes())
                .setSendTimeLimit(properties.getSendTimeLimitMs())
                .setTimeToFirstMessage(properties.getTimeToFirstMessageMs());
    }

    @Override
    public void configureClientInboundChannel(@NonNull ChannelRegistration registration) {
        registration.interceptors(stompSecurityChannelInterceptor());
    }
}
