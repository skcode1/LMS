import { render, screen, waitFor, act } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import Dashboard from './dashboard';
import { api } from '../api/client';

let capturedTopic;
let capturedHandler;

vi.mock('../api/client', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
  },
}));

vi.mock('../hooks/useStompSubscription', () => ({
  useStompSubscription: (destination, onMessage) => {
    capturedTopic = destination;
    capturedHandler = onMessage;
    return { status: 'connected', publish: vi.fn() };
  },
}));

describe('Dashboard live STOMP telemetry', () => {
  beforeEach(() => {
    capturedTopic = null;
    capturedHandler = null;
    api.get.mockImplementation((path) => {
      if (path === '/api/dashboard/kpis') {
        return Promise.resolve({
          activeShipments: 12,
          totalInventorySkus: 40,
          deliveredOrders: 18,
          slaRiskShipments: 0,
        });
      }
      if (path === '/api/dashboard/events') {
        return Promise.resolve([]);
      }
      return Promise.resolve({});
    });
    api.post.mockResolvedValue({
      p50Hours: 24,
      p85Hours: 28,
      p95Hours: 32,
      baseTimeHours: 25,
      simulations: 10000,
      seed: 42,
    });
  });

  it('subscribes to /topic/telemetry and prepends incoming live events', async () => {
    render(<Dashboard />);

    await waitFor(() => {
      expect(screen.getByText('Live Event Stream')).toBeInTheDocument();
    });

    expect(capturedTopic).toBe('/topic/telemetry');
    expect(screen.getByText('LIVE')).toBeInTheDocument();

    act(() => {
      capturedHandler({
        type: 'TELEMETRY_RECV',
        description: 'Vehicle TRUCK-001 entered Bengaluru hub',
        entityId: 'SHP-101',
        timestamp: new Date().toISOString(),
      });
    });

    expect(screen.getByText('Vehicle TRUCK-001 entered Bengaluru hub')).toBeInTheDocument();
  });
});
