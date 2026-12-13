import { Client, ReconnectionTimeMode } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { ensureValidToken, notifyAuthExpired, onTokenUpdated } from '../api/client';

const ALLOWED_SOCKJS_TRANSPORTS = ['websocket', 'xhr-streaming', 'xhr-polling'];
const INITIAL_RECONNECT_DELAY_MS = 1000;
const MAX_RECONNECT_DELAY_MS = 30000;
const HEARTBEAT_INTERVAL_MS = 10000;
const CONNECTION_TIMEOUT_MS = 10000;

export function resolveWsUrl() {
  const configured = import.meta.env.VITE_WS_URL;
  if (configured && configured.trim()) {
    return configured.trim();
  }
  const apiBase = import.meta.env.VITE_API_BASE_URL;
  if (apiBase && apiBase.trim()) {
    return `${apiBase.trim().replace(/\/+$/, '')}/ws`;
  }
  if (typeof window !== 'undefined' && window.location?.origin) {
    return `${window.location.origin}/ws`;
  }
  return '/ws';
}

function isNativeWebSocketUrl(url) {
  return /^wss?:\/\//i.test(url);
}

/**
 * Auto-reconnecting STOMP client with exponential backoff, heartbeats,
 * pre-connect JWT injection, and subscription recovery.
 */
export function createStompService({
  url = resolveWsUrl(),
  tokenProvider = ensureValidToken,
  tokenUpdatesSubscribe = onTokenUpdated,
  onAuthFailure,
  clientFactory,
} = {}) {
  let status = 'disconnected';
  const statusListeners = new Set();
  const topicCallbacks = new Map();
  const activeStompSubs = new Map();

  const setStatus = (nextStatus) => {
    status = nextStatus;
    statusListeners.forEach((listener) => {
      try {
        listener(nextStatus);
      } catch {
        // Ignore subscriber listener errors
      }
    });
  };

  const subscribeDestinationOnClient = (client, destination) => {
    if (!client.connected || activeStompSubs.has(destination)) {
      return;
    }
    const stompSub = client.subscribe(destination, (frame) => {
      let parsedBody = frame.body;
      try {
        parsedBody = frame.body ? JSON.parse(frame.body) : null;
      } catch {
        // Deliver raw text body when payload is not JSON
      }
      const callbacks = topicCallbacks.get(destination);
      if (callbacks) {
        callbacks.forEach((cb) => {
          try {
            cb(parsedBody, frame);
          } catch {
            // Isolate consumer callback failures
          }
        });
      }
    });
    activeStompSubs.set(destination, stompSub);
  };

  const buildConfig = () => {
    const config = {
      reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
      reconnectDelay: INITIAL_RECONNECT_DELAY_MS,
      maxReconnectDelay: MAX_RECONNECT_DELAY_MS,
      heartbeatIncoming: HEARTBEAT_INTERVAL_MS,
      heartbeatOutgoing: HEARTBEAT_INTERVAL_MS,
      heartbeatToleranceMultiplier: 2,
      connectionTimeout: CONNECTION_TIMEOUT_MS,
      beforeConnect: async (stompClient) => {
        const token = await tokenProvider();
        if (!token) {
          setStatus('auth_error');
          onAuthFailure?.();
          await stompClient.deactivate();
          return;
        }
        stompClient.connectHeaders = {
          Authorization: `Bearer ${token}`,
        };
        setStatus('connecting');
      },
      onConnect: () => {
        setStatus('connected');
        activeStompSubs.clear();
        topicCallbacks.forEach((_callbacks, destination) => {
          subscribeDestinationOnClient(client, destination);
        });
      },
      onDisconnect: () => {
        activeStompSubs.clear();
        setStatus('disconnected');
      },
      onWebSocketClose: () => {
        activeStompSubs.clear();
        setStatus(client.active ? 'reconnecting' : 'disconnected');
      },
      onWebSocketError: () => {
        setStatus(client.active ? 'reconnecting' : 'error');
      },
      onStompError: (frame) => {
        const msg = frame?.headers?.message || frame?.body || '';
        const isAuthError = /access denied|unauthorized|invalid|expired|jwt/i.test(msg);
        if (isAuthError) {
          setStatus('auth_error');
          onAuthFailure?.(msg);
        } else {
          setStatus('error');
        }
      },
    };

    if (isNativeWebSocketUrl(url)) {
      config.brokerURL = url;
    } else {
      config.webSocketFactory = () =>
        new SockJS(url, null, { transports: ALLOWED_SOCKJS_TRANSPORTS });
    }
    return config;
  };

  const client = clientFactory ? clientFactory(buildConfig()) : new Client(buildConfig());

  if (typeof tokenUpdatesSubscribe === 'function') {
    tokenUpdatesSubscribe((nextToken) => {
      if (nextToken && client) {
        client.connectHeaders = {
          Authorization: `Bearer ${nextToken}`,
        };
      }
    });
  }

  return {
    getClient: () => client,
    getStatus: () => status,
    activate: () => {
      if (!client.active) {
        setStatus('connecting');
        client.activate();
      }
    },
    deactivate: async () => {
      activeStompSubs.clear();
      if (client.active) {
        await client.deactivate();
      }
      setStatus('disconnected');
    },
    subscribe: (destination, callback) => {
      if (!topicCallbacks.has(destination)) {
        topicCallbacks.set(destination, new Set());
      }
      topicCallbacks.get(destination).add(callback);

      if (client.connected) {
        subscribeDestinationOnClient(client, destination);
      } else if (!client.active) {
        setStatus('connecting');
        client.activate();
      }

      return () => {
        const callbacks = topicCallbacks.get(destination);
        if (!callbacks) return;
        callbacks.delete(callback);
        if (callbacks.size === 0) {
          topicCallbacks.delete(destination);
          const sub = activeStompSubs.get(destination);
          if (sub) {
            try {
              sub.unsubscribe();
            } catch {
              // Ignore unsubscribe when socket is already closed
            }
            activeStompSubs.delete(destination);
          }
        }
      };
    },
    publish: (destination, body = {}, headers = {}) => {
      if (!client.connected) {
        return false;
      }
      client.publish({
        destination,
        headers,
        body: typeof body === 'string' ? body : JSON.stringify(body),
      });
      return true;
    },
    onStatusChange: (listener) => {
      statusListeners.add(listener);
      listener(status);
      return () => {
        statusListeners.delete(listener);
      };
    },
  };
}

let sharedService = null;

export function getSharedStompService() {
  if (!sharedService) {
    sharedService = createStompService({ onAuthFailure: () => notifyAuthExpired() });
  }
  return sharedService;
}

export async function disconnectSharedStompService() {
  if (sharedService) {
    await sharedService.deactivate();
  }
}
