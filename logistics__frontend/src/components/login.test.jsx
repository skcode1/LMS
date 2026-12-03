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
}));

import { api } from '../api/client';

describe('Login', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  const renderLogin = () =>
    render(
      <MemoryRouter initialEntries={['/login']}>
        <AuthProvider>
          <Login />
        </AuthProvider>
      </MemoryRouter>
    );

  it('renders login form', () => {
    renderLogin();
    expect(screen.getByPlaceholderText(/e.g. admin@virex.com/i)).toBeInTheDocument();
    expect(screen.getByPlaceholderText(/••••/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /authorize access/i })).toBeInTheDocument();
  });

  it('calls login API on submit', async () => {
    api.post.mockResolvedValue({ token: 'abc-token', role: 'ADMIN' });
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
      role: 'CUSTOMER',
    });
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

  it('calls register API when toggled to Create Account mode', async () => {
    api.post.mockResolvedValue({ token: 'reg-token', role: 'OPERATOR' });
    renderLogin();
    fireEvent.click(screen.getByRole('button', { name: /need an account\? create account/i }));

    fireEvent.change(screen.getByPlaceholderText(/e.g. admin@virex.com/i), {
      target: { value: 'op@virex.com' },
    });
    fireEvent.change(screen.getByPlaceholderText(/••••/), {
      target: { value: 'secret123' },
    });
    fireEvent.click(screen.getByRole('button', { name: /create account/i }));

    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(api.post).toHaveBeenCalledWith('/api/auth/register', {
      email: 'op@virex.com',
      password: 'secret123',
      role: 'CUSTOMER',
    });
  });
});
