import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import SecuritySettings from './SecuritySettings';

vi.mock('../api/client', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
  },
}));

vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(),
}));

import { api } from '../api/client';
import { useAuth } from '../context/AuthContext';

describe('SecuritySettings', () => {
  const logout = vi.fn().mockResolvedValue(undefined);
  const logoutAll = vi.fn().mockResolvedValue(undefined);

  beforeEach(() => {
    vi.clearAllMocks();
    api.get.mockResolvedValue({ enabled: false, remainingRecoveryCodes: 0 });
  });

  it('displays passwordExpired banner and rotates password via /api/auth/change-password', async () => {
    useAuth.mockReturnValue({
      user: { email: 'op@acme.org', role: 'OPERATOR', passwordExpired: true },
      logout,
      logoutAll,
    });
    api.post.mockResolvedValueOnce(null);

    render(<SecuritySettings />);

    expect(screen.getByRole('alert')).toHaveTextContent(/requires mandatory rotation before accessing/i);
    expect(api.get).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/current password/i), {
      target: { value: 'Temp!Pass#2026' },
    });
    fireEvent.change(screen.getByLabelText(/^new password$/i), {
      target: { value: 'Rotated!Strong#99' },
    });
    fireEvent.change(screen.getByLabelText(/confirm new password/i), {
      target: { value: 'Rotated!Strong#99' },
    });
    fireEvent.click(screen.getByRole('button', { name: /update password/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/api/auth/change-password', {
        currentPassword: 'Temp!Pass#2026',
        newPassword: 'Rotated!Strong#99',
      });
      expect(logout).toHaveBeenCalled();
    });
  });

  it('validates password confirmation match client-side before submitting', async () => {
    useAuth.mockReturnValue({
      user: { email: 'cust@acme.org', role: 'CUSTOMER' },
      logout,
      logoutAll,
    });

    render(<SecuritySettings />);

    fireEvent.change(screen.getByLabelText(/current password/i), {
      target: { value: 'Old!Pass#2026' },
    });
    fireEvent.change(screen.getByLabelText(/^new password$/i), {
      target: { value: 'New!Pass#2026A' },
    });
    fireEvent.change(screen.getByLabelText(/confirm new password/i), {
      target: { value: 'Different!Pass#2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: /update password/i }));

    expect(screen.getByText(/do not match/i)).toBeInTheDocument();
    expect(api.post).not.toHaveBeenCalled();
  });
});
