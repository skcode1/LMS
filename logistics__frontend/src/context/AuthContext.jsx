import React, { createContext, useContext, useState, useEffect } from 'react';
import {
  setToken,
  hydrateSession,
  logoutSession,
  logoutAllSessions,
  onAuthExpired,
  purgeLegacyStorage,
} from '../api/client';
import { disconnectSharedStompService } from '../websocket/stompClient';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    purgeLegacyStorage();

    const unsubscribe = onAuthExpired(() => {
      if (!cancelled) {
        setUser(null);
      }
      Promise.resolve(disconnectSharedStompService()).catch(() => {});
    });

    (async () => {
      try {
        const restored = await hydrateSession();
        if (!cancelled && restored) {
          setUser(restored);
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    })();

    return () => {
      cancelled = true;
      unsubscribe();
    };
  }, []);

  const login = (email, role, token, expiresInMs, options = {}) => {
    const passwordExpired = Boolean(options?.passwordExpired || options?.mustChangePassword);
    const userInfo = {
      ...(options?.id !== undefined ? { id: options.id } : {}),
      email,
      role,
      ...(options?.mfaEnabled !== undefined ? { mfaEnabled: Boolean(options.mfaEnabled) } : {}),
      ...(options?.mustChangePassword !== undefined
        ? { mustChangePassword: Boolean(options.mustChangePassword) }
        : {}),
      ...(passwordExpired ? { passwordExpired: true } : {}),
    };
    setToken(token, expiresInMs, userInfo);
    setUser(userInfo);
  };

  const logout = async () => {
    await disconnectSharedStompService();
    await logoutSession();
    setUser(null);
  };

  const logoutAll = async () => {
    await disconnectSharedStompService();
    await logoutAllSessions();
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{ user, login, logout, logoutAll, loading }}>
      {children}
    </AuthContext.Provider>
  );
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}

// eslint-disable-next-line react-refresh/only-export-components
export function useOptionalAuth() {
  const ctx = useContext(AuthContext);
  return ctx || { user: null };
}
