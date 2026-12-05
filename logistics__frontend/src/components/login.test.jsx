import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import Login from '../components/login';
import { AuthProvider } from '../context/AuthContext';

vi.mock('../api/client', () => ({
  api: { post: vi.fn() },
  getToken: vi.fn(() => null),
  setToken: vi.fn(),
  clearToken: vi.fn(),
  hydrateSession: vi.fn().mockResolvedValue(null),
  logoutSession: vi.fn().mockResolvedValue(undefined),
  logoutAllSessions: vi.fn().mockResolvedValue(undefined),
  onAuthExpired: vi.fn(() => () => {}),
  onTokenUpdated: vi.fn(() => () => {}),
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
          <Routes>
            <Route path="/login" element={<Login />} />
            <Route path="/admin/dashboard" element={<div data-testid="admin-dest">Admin Dashboard</div>} />
            <Route path="/operator/dashboard" element={<div data-testid="operator-dest">Operator Dashboard</div>} />
            <Route path="/customer/dashboard" element={<div data-testid="customer-dest">Customer Dashboard</div>} />
            <Route path="/security" element={<div data-testid="security-dest">Security Settings</div>} />
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    );

  it('defaults to Customer Portal and hides self-registration for Operator and Admin portals', async () => {
    renderLogin();
    const portalSelect = screen.getByLabelText(/login portal/i);
    expect(portalSelect).toHaveValue('CUSTOMER');
    expect(screen.getByPlaceholderText(/e.g. admin@virex.com/i)).toBeInTheDocument();
    expect(screen.getByPlaceholderText(/••••/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /authorize access/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /need an account\? create account/i })).toBeInTheDocument();

    // Toggle to Create Account in Customer Portal, then switch to Operator Portal
    fireEvent.click(screen.getByRole('button', { name: /need an account\? create account/i }));
    expect(screen.getByRole('button', { name: /create account/i })).toBeInTheDocument();

    fireEvent.change(portalSelect, { target: { value: 'OPERATOR' } });
    expect(screen.queryByRole('button', { name: /need an account\? create account/i })).toBeNull();
    expect(screen.queryByRole('button', { name: /create account/i })).toBeNull();
    expect(screen.getByRole('button', { name: /authorize access/i })).toBeInTheDocument();
    expect(screen.getByText(/requires designated credentials provisioned by an administrator/i)).toBeInTheDocument();

    fireEvent.change(portalSelect, { target: { value: 'ADMIN' } });
    expect(screen.queryByRole('button', { name: /need an account\? create account/i })).toBeNull();
    expect(screen.getByText(/Privileged Admin access requires designated credentials/i)).toBeInTheDocument();
  });

  it('calls login API with expectedRole without writing tokens to Web Storage', async () => {
    api.post.mockResolvedValue({
      accessToken: 'abc-token',
      token: 'abc-token',
      email: 'a@b.com',
      role: 'ADMIN',
      expiresInMs: 900000,
    });
    renderLogin();
    fireEvent.change(screen.getByLabelText(/login portal/i), {
      target: { value: 'ADMIN' },
    });
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'a@b.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'VirexAdmin#2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/api/auth/login', {
        email: 'a@b.com',
        password: 'VirexAdmin#2026',
        expectedRole: 'ADMIN',
      });
      expect(setToken).toHaveBeenCalledWith('abc-token', 900000, {
        email: 'a@b.com',
        role: 'ADMIN',
      });
      expect(screen.getByTestId('admin-dest')).toBeInTheDocument();
    });
    expect(window.localStorage.length).toBe(0);
    expect(window.sessionStorage.length).toBe(0);
  });

  it('displays portal credential error alert on 401 unauthorized response', async () => {
    const unauthorizedErr = Object.assign(new Error('Invalid credentials or selected portal'), {
      status: 401,
    });
    api.post.mockRejectedValueOnce(unauthorizedErr);

    renderLogin();
    fireEvent.change(screen.getByLabelText(/login portal/i), {
      target: { value: 'ADMIN' },
    });
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'cust@virex.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'VirexCust#2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(screen.getByRole('alert')).toHaveTextContent(
      /authentication failed: invalid credentials for the selected portal/i
    );
  });

  it('transitions to two-factor verification step when mfaRequired is true', async () => {
    api.post
      .mockResolvedValueOnce({
        mfaRequired: true,
        mfaChallengeToken: 'mfa-chal-jwt',
        email: 'op@virex.com',
        role: 'OPERATOR',
      })
      .mockResolvedValueOnce({
        accessToken: 'full-mfa-jwt',
        email: 'op@virex.com',
        role: 'OPERATOR',
        expiresInMs: 900000,
      });

    renderLogin();
    fireEvent.change(screen.getByLabelText(/login portal/i), {
      target: { value: 'OPERATOR' },
    });
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'op@virex.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'VirexOp#2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(api.post).toHaveBeenNthCalledWith(1, '/api/auth/login', {
      email: 'op@virex.com',
      password: 'VirexOp#2026',
      expectedRole: 'OPERATOR',
    });
    expect(screen.getByText(/two-factor verification/i)).toBeInTheDocument();

    fireEvent.change(screen.getByPlaceholderText(/123456/i), {
      target: { value: '654321' },
    });
    fireEvent.click(screen.getByRole('button', { name: /verify mfa code/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenNthCalledWith(2, '/api/auth/mfa/verify', {
        mfaChallengeToken: 'mfa-chal-jwt',
        code: '654321',
      });
      expect(setToken).toHaveBeenCalledWith('full-mfa-jwt', 900000, {
        email: 'op@virex.com',
        role: 'OPERATOR',
      });
      expect(screen.getByTestId('operator-dest')).toBeInTheDocument();
    });
  });

  it('shows lockout and rate-limit notices with Retry-After feedback', async () => {
    const lockedErr = Object.assign(new Error('Account locked'), {
      status: 423,
      retryAfterSeconds: 900,
    });
    api.post.mockRejectedValueOnce(lockedErr);

    renderLogin();
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'a@b.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'wrong' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(screen.getByRole('alert')).toHaveTextContent(/account temporarily locked/i);
    expect(screen.getByRole('alert')).toHaveTextContent(/900s/i);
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

    expect(screen.getByLabelText(/login portal/i)).toHaveValue('CUSTOMER');
    expect(screen.getByText(/12–128 characters/i)).toBeInTheDocument();
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'cust@virex.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'VirexCust#2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: /create account/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/api/auth/register', {
        email: 'cust@virex.com',
        password: 'VirexCust#2026',
      });
      expect(screen.getByTestId('customer-dest')).toBeInTheDocument();
    });
  });

  it('redirects to /security when login returns passwordExpired=true', async () => {
    api.post.mockResolvedValueOnce({
      accessToken: 'restricted-pwd-jwt',
      email: 'new-op@acme.org',
      role: 'OPERATOR',
      passwordExpired: true,
    });
    renderLogin();
    fireEvent.change(screen.getByLabelText(/login portal/i), {
      target: { value: 'OPERATOR' },
    });
    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'new-op@acme.org' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'Temp!Pass#2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: /authorize access/i }));

    await waitFor(() => {
      expect(setToken).toHaveBeenCalledWith('restricted-pwd-jwt', 900000, {
        email: 'new-op@acme.org',
        role: 'OPERATOR',
        passwordExpired: true,
      });
      expect(screen.getByTestId('security-dest')).toBeInTheDocument();
    });
  });
});
