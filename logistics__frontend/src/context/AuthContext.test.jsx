import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { AuthProvider, useAuth } from './AuthContext';
import { clearToken, getToken } from '../api/client';

vi.mock('../websocket/stompClient', () => ({
  disconnectSharedStompService: vi.fn().mockResolvedValue(undefined),
}));

import { disconnectSharedStompService } from '../websocket/stompClient';

function SessionProbe() {
  const { user, loading, logout } = useAuth();
  if (loading) return <div>loading</div>;
  return (
    <div>
      <span data-testid="user">{user ? `${user.email}:${user.role}` : 'anonymous'}</span>
      <button onClick={logout}>Logout</button>
    </div>
  );
}

function installMemoryWebStorage() {
  const createStorage = () => {
    const store = new Map();
    return {
      getItem: (k) => (store.has(k) ? store.get(k) : null),
      setItem: (k, v) => store.set(k, String(v)),
      removeItem: (k) => store.delete(k),
      clear: () => store.clear(),
      get length() {
        return store.size;
      },
    };
  };
  Object.defineProperty(window, 'localStorage', { configurable: true, value: createStorage() });
  Object.defineProperty(window, 'sessionStorage', { configurable: true, value: createStorage() });
}

describe('AuthContext silent hydration and logout', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    installMemoryWebStorage();
    clearToken();
  });

  it('purges legacy storage and hydrates user silently from /api/auth/refresh on mount', async () => {
    window.localStorage.setItem('virex_token', 'old-token');

    globalThis.fetch = vi.fn().mockImplementation((url) => {
      if (String(url).includes('/api/auth/refresh')) {
        return Promise.resolve({
          ok: true,
          status: 200,
          json: async () => ({
            accessToken: 'restored-access-jwt',
            expiresInMs: 900000,
            email: 'admin@virex.com',
            role: 'ADMIN',
          }),
        });
      }
      return Promise.resolve({ ok: true, status: 204 });
    });

    render(
      <AuthProvider>
        <SessionProbe />
      </AuthProvider>
    );

    await waitFor(() => {
      expect(screen.getByTestId('user')).toHaveTextContent('admin@virex.com:ADMIN');
    });
    expect(getToken()).toBe('restored-access-jwt');
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);

    fireEvent.click(screen.getByRole('button', { name: /logout/i }));

    await waitFor(() => {
      expect(screen.getByTestId('user')).toHaveTextContent('anonymous');
    });
    expect(disconnectSharedStompService).toHaveBeenCalled();
    expect(getToken()).toBeNull();
    expect(
      globalThis.fetch.mock.calls.some(([u]) => String(u).includes('/api/auth/logout'))
    ).toBe(true);
  });
});
