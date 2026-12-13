package com.example.demo.integration;

import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;
import com.example.demo.security.JwtUtil;
import com.example.demo.websocket.RedisWebSocketBridge;
import com.example.demo.websocket.WebSocketBroadcastMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.web.socket.sockjs.client.SockJsClient;
import org.springframework.web.socket.sockjs.client.Transport;
import org.springframework.web.socket.sockjs.client.WebSocketTransport;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebSocketStompIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private RedisWebSocketBridge redisWebSocketBridge;

    @Autowired
    private ChannelTopic webSocketBroadcastTopic;

    @Autowired
    private ObjectMapper objectMapper;

    private WebSocketStompClient stompClient;
    private String customerToken;
    private String operatorToken;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        User customer = new User("ws-customer@virex.com", passwordEncoder.encode("secret123"), User.Role.CUSTOMER);
        userRepository.save(customer);
        customerToken = jwtUtil.generateToken("ws-customer@virex.com", "CUSTOMER");

        User operator = new User("ws-operator@virex.com", passwordEncoder.encode("secret123"), User.Role.OPERATOR);
        userRepository.save(operator);
        operatorToken = jwtUtil.generateToken("ws-operator@virex.com", "OPERATOR");

        List<Transport> transports = List.of(new WebSocketTransport(new StandardWebSocketClient()));
        SockJsClient sockJsClient = new SockJsClient(transports);
        stompClient = new WebSocketStompClient(sockJsClient);
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
    }

    @AfterEach
    void tearDown() {
        if (stompClient != null) {
            stompClient.stop();
        }
    }

    private String wsUrl() {
        return "http://localhost:%d/ws".formatted(port);
    }

    @Test
    void unauthenticatedStompConnectIsRejected() {
        StompHeaders connectHeaders = new StompHeaders();
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.add(HttpHeaders.ORIGIN, "http://localhost:5173");

        CompletableFuture<StompSession> future = stompClient.connectAsync(
                wsUrl(), handshakeHeaders, connectHeaders, new StompSessionHandlerAdapter() {});

        assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS));
    }

    @Test
    void disallowedOriginHandshakeIsRejected() {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + customerToken);
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.add(HttpHeaders.ORIGIN, "https://untrusted.example.com");

        CompletableFuture<StompSession> future = stompClient.connectAsync(
                wsUrl(), handshakeHeaders, connectHeaders, new StompSessionHandlerAdapter() {});

        assertThrows(ExecutionException.class, () -> future.get(5, TimeUnit.SECONDS));
    }

    @Test
    void unauthorizedSubscribeToRestrictedTopicIsBlocked() throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + customerToken);
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.add(HttpHeaders.ORIGIN, "http://localhost:5173");

        BlockingQueue<StompCommand> errorCommands = new LinkedBlockingQueue<>();
        CompletableFuture<Throwable> transportFailure = new CompletableFuture<>();

        StompSession session = stompClient.connectAsync(
                wsUrl(),
                handshakeHeaders,
                connectHeaders,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void handleException(@NonNull StompSession s, StompCommand command,
                                                @NonNull StompHeaders headers, @NonNull byte[] payload,
                                                @NonNull Throwable exception) {
                        if (command != null) {
                            errorCommands.add(command);
                        }
                    }

                    @Override
                    public void handleTransportError(@NonNull StompSession s, @NonNull Throwable exception) {
                        transportFailure.complete(exception);
                    }
                }).get(5, TimeUnit.SECONDS);

        assertTrue(session.isConnected());

        session.subscribe("/topic/admin/alerts", new StompFrameHandler() {
            @Override
            public @NonNull Type getPayloadType(@NonNull StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(@NonNull StompHeaders headers, Object payload) {
                fail("Customer must never receive messages from /topic/admin/alerts");
            }
        });

        // StompSecurityChannelInterceptor throws AccessDeniedException -> server closes session with ERROR
        Throwable failure = transportFailure.get(5, TimeUnit.SECONDS);
        assertNotNull(failure);
    }

    @Test
    void authenticatedClientReceivesCrossNodeRedisPubSubBroadcastAndUserQueuePong() throws Exception {
        StompHeaders opConnectHeaders = new StompHeaders();
        opConnectHeaders.add("Authorization", "Bearer " + operatorToken);
        StompHeaders custConnectHeaders = new StompHeaders();
        custConnectHeaders.add("Authorization", "Bearer " + customerToken);
        WebSocketHttpHeaders handshakeHeaders = new WebSocketHttpHeaders();
        handshakeHeaders.add(HttpHeaders.ORIGIN, "http://localhost:5173");

        StompSession opSession = stompClient.connectAsync(
                wsUrl(), handshakeHeaders, opConnectHeaders, new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
        StompSession custSession = stompClient.connectAsync(
                wsUrl(), handshakeHeaders, custConnectHeaders, new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);

        BlockingQueue<Map<?, ?>> telemetryQueue = new LinkedBlockingQueue<>();
        BlockingQueue<Map<?, ?>> userQueue = new LinkedBlockingQueue<>();

        opSession.subscribe("/topic/org/DEFAULT/telemetry", new StompFrameHandler() {
            @Override
            public @NonNull Type getPayloadType(@NonNull StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(@NonNull StompHeaders headers, Object payload) {
                if (payload instanceof Map<?, ?> map) {
                    telemetryQueue.add(map);
                }
            }
        });

        custSession.subscribe("/user/queue/notifications", new StompFrameHandler() {
            @Override
            public @NonNull Type getPayloadType(@NonNull StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(@NonNull StompHeaders headers, Object payload) {
                if (payload instanceof Map<?, ?> map) {
                    userQueue.add(map);
                }
            }
        });

        // Allow subscriptions to settle on SimpleBroker
        Thread.sleep(200);

        // Simulate a Redis Pub/Sub broadcast arriving from another backend instance ("instance-A")
        WebSocketBroadcastMessage remoteEvent = new WebSocketBroadcastMessage(
                "/topic/org/DEFAULT/telemetry",
                Map.of("type", "TELEMETRY_RECV", "description", "Remote node ping", "entityId", "SHP-777"),
                null,
                "instance-A",
                Instant.now(),
                "DEFAULT"
        );
        byte[] serialized = objectMapper.writeValueAsBytes(remoteEvent);
        byte[] channelBytes = webSocketBroadcastTopic.getTopic().getBytes(StandardCharsets.UTF_8);
        redisWebSocketBridge.onMessage(new DefaultMessage(channelBytes, serialized), channelBytes);

        Map<?, ?> received = telemetryQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(received, "Expected operator to receive org-scoped cross-node Redis Pub/Sub broadcast");
        assertEquals("TELEMETRY_RECV", received.get("type"));
        assertEquals("SHP-777", received.get("entityId"));

        // Verify authenticated STOMP SEND to /app/telemetry.ping delivers to /user/queue/notifications
        custSession.send("/app/telemetry.ping", Map.of());
        Map<?, ?> pong = userQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(pong, "Expected client to receive PONG on /user/queue/notifications");
        assertEquals("PONG", pong.get("type"));
        assertEquals("ws-customer@virex.com", pong.get("user"));

        opSession.disconnect();
        custSession.disconnect();
    }
}
