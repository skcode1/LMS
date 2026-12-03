import React, { createContext, useContext, useState, useEffect } from 'react';
import { getToken, setToken, clearToken } from '../api/client';
import { disconnectSharedStompService } from '../websocket/stompClient';

const AuthContext = createContext(null);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const token = getToken();
    if (token) {
      const payload = JSON.parse(atob(token.split('.')[1]));
      setUser({ email: payload.sub, role: payload.role });
    }
    setLoading(false);
  }, []);

  const login = (email, role, token, expiresInMs) => {
    setToken(token, expiresInMs);
    setUser({ email, role });
  };

  const logout = () => {
    disconnectSharedStompService();
    clearToken();
    setUser(null);
  };

  return (
    <AuthContext.Provider value={{ user, login, logout, loading }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used within AuthProvider');
  return ctx;
}
