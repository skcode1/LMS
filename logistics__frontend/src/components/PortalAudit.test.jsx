import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import PortalDashboard from './PortalDashboard';
import { api } from '../api/client';

let mockRole = 'OPERATOR';

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: { email: 'ops@virex.com', role: mockRole } }),
}));

vi.mock('./dashboard', () => ({
  default: () => <div data-testid="mock-dashboard">Dashboard Body</div>,
}));

vi.mock('../api/client', () => ({
  api: { get: vi.fn(), post: vi.fn(), put: vi.fn(), patch: vi.fn(), del: vi.fn() },
}));

describe('PortalDashboard operational audit drawer visibility', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockRole = 'OPERATOR';
    api.get.mockResolvedValue({
      content: [
        {
          id: 1,
          entityType: 'INVENTORY',
          entityId: '10',
          action: 'STOCK_RESERVED',
          actorEmail: 'ops@virex.com',
          actorRole: 'OPERATOR',
          previousVersion: 0,
          newVersion: 1,
          deltaSummary: 'available: 10 -> 7, reserved: 0 -> 3',
          referenceCode: 'ORD-100',
          summary: 'Reserved 3 units',
          createdAt: '2026-12-05T08:00:00Z',
        },
      ],
      totalPages: 1,
    });
  });

  it('allows OPERATOR and ADMIN to open Audit History modal backed by /api/audit/operations', async () => {
    render(<PortalDashboard portalRole="OPERATOR" />);

    const trigger = screen.getByRole('button', { name: /audit history/i });
    fireEvent.click(trigger);

    expect(await screen.findByRole('dialog', { name: /operational audit history/i })).toBeInTheDocument();
    expect(await screen.findByText(/available: 10 -> 7, reserved: 0 -> 3/i)).toBeInTheDocument();
    await waitFor(() => {
      expect(api.get).toHaveBeenCalledWith('/api/audit/operations', expect.any(Object));
    });
  });

  it('hides Audit History button from CUSTOMER portal', () => {
    mockRole = 'CUSTOMER';
    render(<PortalDashboard portalRole="CUSTOMER" />);
    expect(screen.queryByRole('button', { name: /audit history/i })).not.toBeInTheDocument();
  });
});
