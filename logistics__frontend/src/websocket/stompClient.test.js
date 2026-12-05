import { describe, it, expect, vi, beforeEach } from 'vitest';
import { ReconnectionTimeMode } from '@stomp/stompjs';
import { createStompService, resolveWsUrl } from './stompClient';

describe('stompClient', () => {
  beforeEach(() => {
    vi.unstubAllEnvs();
  });

  it('resolves WebSocket URL from VITE_WS_URL without hardcoded localhost', () => {
    vi.stubEnv('VITE_WS_URL', 'https://ws.virex.example.com/ws');
    expect(resolveWsUrl()).toBe('https://ws.virex.example.com/ws');
  });

  it('configures exponential backoff, heartbeats, JWT auth injection, and subscription recovery', async () => {
    let capturedConfig;
    const mockSubscribe = vi.fn().mockReturnValue({ unsubscribe: vi.fn() });
    const mockClient = {
      active: false,
      connected: false,
      connectHeaders: {},
      activate: vi.fn(() => {
        mockClient.active = true;
      }),
      deactivate: vi.fn(async () => {
        mockClient.active = false;
        mockClient.connected = false;
      }),
      subscribe: mockSubscribe,
      publish: vi.fn(),
    };

    const tokenProvider = vi.fn().mockResolvedValue('jwt-token-123');
    const service = createStompService({
      url: 'https://ws.virex.example.com/ws',
      tokenProvider,
      clientFactory: (cfg) => {
        capturedConfig = cfg;
        return mockClient;
      },
    });

    expect(capturedConfig.reconnectTimeMode).toBe(ReconnectionTimeMode.EXPONENTIAL);
    expect(capturedConfig.reconnectDelay).toBe(1000);
    expect(capturedConfig.maxReconnectDelay).toBe(30000);
    expect(capturedConfig.heartbeatIncoming).toBe(10000);
    expect(capturedConfig.heartbeatOutgoing).toBe(10000);
    expect(typeof capturedConfig.webSocketFactory).toBe('function');

    const received = [];
    const unsubscribe = service.subscribe('/topic/telemetry', (payload) => received.push(payload));
    expect(mockClient.activate).toHaveBeenCalledTimes(1);

    // beforeConnect dynamically injects Bearer JWT
    await capturedConfig.beforeConnect(mockClient);
    expect(tokenProvider).toHaveBeenCalledTimes(1);
    expect(mockClient.connectHeaders).toEqual({ Authorization: 'Bearer jwt-token-123' });

    // Simulate successful connect -> restores subscriptions
    mockClient.connected = true;
    capturedConfig.onConnect();
    expect(mockSubscribe).toHaveBeenCalledTimes(1);
    expect(mockSubscribe.mock.calls[0][0]).toBe('/topic/telemetry');

    // Simulate incoming STOMP message
    const stompFrameHandler = mockSubscribe.mock.calls[0][1];
    stompFrameHandler({ body: JSON.stringify({ type: 'TELEMETRY_RECV', entityId: 'SHP-42' }) });
    expect(received).toEqual([{ type: 'TELEMETRY_RECV', entityId: 'SHP-42' }]);

    // Simulate socket drop followed by reconnect with refreshed token
    capturedConfig.onWebSocketClose({});
    expect(service.getStatus()).toBe('reconnecting');

    tokenProvider.mockResolvedValue('refreshed-jwt-456');
    await capturedConfig.beforeConnect(mockClient);
    expect(mockClient.connectHeaders).toEqual({ Authorization: 'Bearer refreshed-jwt-456' });

    capturedConfig.onConnect();
    expect(mockSubscribe).toHaveBeenCalledTimes(2);

    unsubscribe();
  });

  it('deactivates cleanly and triggers onAuthFailure when token is missing or expired', async () => {
    let capturedConfig;
    const mockClient = {
      active: true,
      connected: false,
      connectHeaders: {},
      activate: vi.fn(),
      deactivate: vi.fn(async () => {
        mockClient.active = false;
      }),
      subscribe: vi.fn(),
      publish: vi.fn(),
    };

    const onAuthFailure = vi.fn();
    createStompService({
      url: 'wss://ws.virex.example.com/ws',
      tokenProvider: vi.fn().mockResolvedValue(null),
      onAuthFailure,
      clientFactory: (cfg) => {
        capturedConfig = cfg;
        return mockClient;
      },
    });

    expect(capturedConfig.brokerURL).toBe('wss://ws.virex.example.com/ws');
    await capturedConfig.beforeConnect(mockClient);

    expect(onAuthFailure).toHaveBeenCalledTimes(1);
    expect(mockClient.deactivate).toHaveBeenCalledTimes(1);
  });

  it('updates STOMP connectHeaders immediately when an access token rotates silently', () => {
    const mockClient = {
      active: true,
      connected: true,
      connectHeaders: { Authorization: 'Bearer old-jwt' },
      activate: vi.fn(),
      deactivate: vi.fn(),
      subscribe: vi.fn(),
      publish: vi.fn(),
    };

    let notifyRotation;
    createStompService({
      url: 'wss://ws.virex.example.com/ws',
      tokenProvider: vi.fn().mockResolvedValue('old-jwt'),
      tokenUpdatesSubscribe: (listener) => {
        notifyRotation = listener;
        return () => {};
      },
      clientFactory: () => mockClient,
    });

    notifyRotation('rotated-fresh-jwt');
    expect(mockClient.connectHeaders).toEqual({
      Authorization: 'Bearer rotated-fresh-jwt',
    });
  });
});
