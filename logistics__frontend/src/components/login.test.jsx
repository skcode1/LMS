import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Login from '../components/login';
import { AuthProvider } from '../context/AuthContext';

vi.mock('../api/client', () => ({
  api: { post: vi.fn() },
  getToken: vi.fn(() => null),
  setToken: vi.fn(),
  clearToken: vi.fn(),
  hydrateSession: vi.fn().mockResolvedValue(null),
  logoutSession: vi.fn().mockResolvedValue(undefined),
  onAuthExpired: vi.fn(() => () => {}),
  purgeLegacyStorage: vi.fn(),
}));

import { api, setToken } from '../api/client';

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

describe('Login', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    installMemoryWebStorage();
  });

  const renderLogin = () =>
    render(
      <MemoryRouter initialEntries={['/login']}>
        <AuthProvider>
          <Login />
        </AuthProvider>
      </MemoryRouter>
    );

  it('renders login form without self-selectable role dropdown', async () => {
    renderLogin();
    expect(screen.getByPlaceholderText(/e.g. admin@virex.com/i)).toBeInTheDocument();
    expect(screen.getByPlaceholderText(/••••/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /authorize access/i })).toBeInTheDocument();
    expect(screen.queryByRole('combobox')).toBeNull();
  });

  it('calls login API on submit with email and password without writing tokens to Web Storage', async () => {
    api.post.mockResolvedValue({
      accessToken: 'abc-token',
      token: 'abc-token',
      email: 'a@b.com',
      role: 'ADMIN',
      expiresInMs: 900000,
    });
    renderLogin();
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'a@b.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'secret123' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(api.post).toHaveBeenCalledWith('/api/auth/login', {
      email: 'a@b.com',
      password: 'secret123',
    });
    expect(setToken).toHaveBeenCalledWith('abc-token', 900000, {
      email: 'a@b.com',
      role: 'ADMIN',
    });
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('shows error on failed login', async () => {
    api.post.mockRejectedValue(new Error('Invalid credentials'));
    renderLogin();
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'a@b.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'wrong' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(screen.getByText(/invalid credentials/i)).toBeInTheDocument();
  });

  it('calls register API without role field when toggled to Create Account mode', async () => {
    api.post.mockResolvedValue({
      accessToken: 'reg-token',
      token: 'reg-token',
      email: 'cust@virex.com',
      role: 'CUSTOMER',
      expiresInMs: 900000,
    });
    renderLogin();
    fireEvent.click(screen.getByRole('button', { name: /need an account\? create account/i }));

    expect(screen.queryByRole('combobox')).toBeNull();
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'cust@virex.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'secret123' },
    });
    fireEvent.click(screen.getByRole('button', { name: /create account/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(api.post).toHaveBeenCalledWith('/api/auth/register', {
      email: 'cust@virex.com',
      password: 'secret123',
    });
  });
});
