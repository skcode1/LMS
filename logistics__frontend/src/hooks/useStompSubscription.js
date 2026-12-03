import { useEffect, useRef, useState, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { getSharedStompService } from '../websocket/stompClient';

/**
 * React hook that subscribes to a STOMP destination while authenticated and
 * automatically recovers subscriptions across exponential-backoff reconnects.
 */
export function useStompSubscription(destination, onMessage, { enabled = true } = {}) {
  const { user } = useAuth();
  const [rawStatus, setRawStatus] = useState('disconnected');
  const messageHandlerRef = useRef(onMessage);

  useEffect(() => {
    messageHandlerRef.current = onMessage;
  }, [onMessage]);

  const isActive = Boolean(enabled && user && destination);

  useEffect(() => {
    if (!isActive) {
      return undefined;
    }

    const service = getSharedStompService();
    const removeStatusListener = service.onStatusChange(setRawStatus);
    const unsubscribe = service.subscribe(destination, (payload, frame) => {
      messageHandlerRef.current?.(payload, frame);
    });

    return () => {
      unsubscribe();
      removeStatusListener();
    };
  }, [destination, isActive]);

  const publish = useCallback((targetDestination, body, headers) => {
    return getSharedStompService().publish(targetDestination, body, headers);
  }, []);

  const status = isActive ? rawStatus : 'disconnected';

  return { status, publish };
}
