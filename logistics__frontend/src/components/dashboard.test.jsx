import { render, screen, waitFor, act, fireEvent } from '@testing-library/react';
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

describe('Dashboard live STOMP telemetry and dynamic ETA', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    capturedTopic = null;
    capturedHandler = null;
    api.get.mockImplementation((path) => {
      if (path === '/api/dashboard/kpis') {
        return Promise.resolve({
          activeShipments: 2,
          totalInventorySkus: 40,
          deliveredOrders: 18,
          slaRiskShipments: 0,
        });
      }
      if (path === '/api/dashboard/events') {
        return Promise.resolve([]);
      }
      if (path === '/api/shipments') {
        return Promise.resolve({
          content: [
            { id: 1, shipmentCode: 'SHP-101', origin: 'Chennai', destination: 'Bengaluru', status: 'IN_TRANSIT', progress: 25 },
            { id: 2, shipmentCode: 'SHP-202', origin: 'Delhi', destination: 'Mumbai', status: 'PENDING', progress: 0 },
          ],
        });
      }
      if (path === '/api/shipments/1/eta') {
        return Promise.resolve({
          shipmentId: 1,
          shipmentCode: 'SHP-101',
          distanceKm: 262.5,
          averageSpeedKmh: 65.0,
          baseTimeHours: 4.04,
          p50Hours: 4.04,
          p85Hours: 4.88,
          p95Hours: 5.36,
          simulations: 3000,
          seed: 987654321,
          routingSource: 'OSRM',
          fallback: false,
          warning: null,
        });
      }
      if (path === '/api/shipments/2/eta') {
        return Promise.resolve({
          shipmentId: 2,
          shipmentCode: 'SHP-202',
          distanceKm: 1412.0,
          averageSpeedKmh: 55.0,
          baseTimeHours: 25.67,
          p50Hours: 25.67,
          p85Hours: 30.8,
          p95Hours: 33.9,
          simulations: 3000,
          seed: 192837465,
          routingSource: 'HAVERSINE_FALLBACK',
          fallback: true,
          warning: 'OSRM service unavailable; using estimated road distance (1.3x Haversine)',
        });
      }
      return Promise.resolve({});
    });
  });

  it('loads real active shipment ETA without hardcoded demo values and updates on shipment change', async () => {
    render(<Dashboard />);

    await waitFor(() => {
      expect(screen.getByText(/Base ETA \(SHP-101\)/i)).toBeInTheDocument();
    });

    expect(api.post).not.toHaveBeenCalled();
    expect(api.get).toHaveBeenCalledWith('/api/shipments/1/eta');
    expect(screen.getByText(/Remaining: 262\.5 km @ 65\.0 km\/h \| Simulations: 3000/i)).toBeInTheDocument();

    // Switch active shipment to SHP-202
    fireEvent.change(screen.getByLabelText(/active shipment for eta simulation/i), {
      target: { value: '2' },
    });

    await waitFor(() => {
      expect(screen.getByText(/Base ETA \(SHP-202\)/i)).toBeInTheDocument();
    });
    expect(api.get).toHaveBeenCalledWith('/api/shipments/2/eta');
    expect(screen.getByText(/HAVERSINE_FALLBACK \(Est\.\)/i)).toBeInTheDocument();
    expect(screen.getByText(/1\.3x Haversine/i)).toBeInTheDocument();
  });

  it('renders clean empty state when no active shipments exist', async () => {
    api.get.mockImplementation((path) => {
      if (path === '/api/dashboard/kpis') return Promise.resolve({ activeShipments: 0 });
      if (path === '/api/dashboard/events') return Promise.resolve([]);
      if (path === '/api/shipments') return Promise.resolve({ content: [] });
      return Promise.resolve({});
    });

    render(<Dashboard />);

    await waitFor(() => {
      expect(screen.getByText(/No active shipments available for ETA simulation/i)).toBeInTheDocument();
    });

    expect(api.post).not.toHaveBeenCalled();
    expect(api.get).not.toHaveBeenCalledWith(expect.stringMatching(/\/eta$/));
  });

  it('subscribes to org-scoped telemetry topic and prepends incoming live events', async () => {
    render(<Dashboard />);

    await waitFor(() => {
      expect(screen.getByText('Live Event Stream')).toBeInTheDocument();
    });

    expect(capturedTopic).toBe('/topic/org/DEFAULT/telemetry');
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
