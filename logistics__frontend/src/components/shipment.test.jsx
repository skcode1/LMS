import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import L from 'leaflet';
import Shipments from './shipment';
import { api } from '../api/client';

const mockPolylineInstance = { addTo: vi.fn().mockReturnThis() };
const mockMapInstance = {
  flyToBounds: vi.fn(),
  setView: vi.fn(),
  removeLayer: vi.fn(),
  _cachedRoute: null,
  _backupRoute: null,
};

vi.mock('leaflet', () => {
  const polyline = vi.fn(() => ({ addTo: vi.fn(() => mockPolylineInstance) }));
  const icon = vi.fn(() => ({}));
  const divIcon = vi.fn(() => ({}));
  const latLngBounds = vi.fn(() => ({}));
  return {
    default: {
      polyline,
      icon,
      divIcon,
      latLngBounds,
      Marker: { prototype: { options: {} } },
    },
    polyline,
    icon,
    divIcon,
    latLngBounds,
  };
});

vi.mock('react-leaflet', () => ({
  MapContainer: ({ children }) => <div data-testid="map-container">{children}</div>,
  TileLayer: () => <div data-testid="tile-layer" />,
  Marker: ({ position }) => <div data-testid="marker" data-position={JSON.stringify(position)} />,
  Polyline: () => <div data-testid="polyline" />,
  useMap: () => mockMapInstance,
}));

vi.mock('../api/client', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    del: vi.fn(),
  },
}));

describe('Shipments routing fallback visibility', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockMapInstance._cachedRoute = null;
    mockMapInstance._backupRoute = null;
  });

  const setupShipmentsMock = (routeResponse, shipmentCode, coords) => {
    api.get.mockImplementation((path) => {
      if (path === '/api/locations' || path === '/api/locations/all') {
        return Promise.resolve([
          { code: 'MUM-HUB-01', city: 'Mumbai', latitude: 19.076, longitude: 72.8777 },
          { code: 'DEL-HUB-01', city: 'Delhi', latitude: 28.6139, longitude: 77.209 },
        ]);
      }
      if (path === '/api/vehicles') {
        return Promise.resolve([]);
      }
      if (path.startsWith('/api/shipments')) {
        return Promise.resolve({
          content: [
            {
              id: 1,
              shipmentCode,
              origin: 'Chennai',
              destination: 'Bengaluru',
              status: 'IN_TRANSIT',
              progress: 25,
              sourceLat: coords.sourceLat,
              sourceLng: coords.sourceLng,
              destLat: coords.destLat,
              destLng: coords.destLng,
              driverName: 'Rajesh Kumar',
              vehicleCode: 'TRUCK-001',
            },
          ],
        });
      }
      if (path === '/api/routes') {
        return Promise.resolve(routeResponse);
      }
      return Promise.resolve({});
    });
  };

  it('renders warning banner, estimated metrics, and dashed amber polyline when fallback is true', async () => {
    setupShipmentsMock(
      {
        coordinates: [[80.2707, 13.0827], [77.5946, 12.9716]],
        distanceKm: 377.45,
        durationMinutes: 453,
        fallback: true,
        routingSource: 'HAVERSINE_FALLBACK',
        warning: 'OSRM service unavailable; using estimated road distance (1.3x Haversine)',
      },
      'SHP-FALLBACK-1',
      { sourceLat: 13.0827, sourceLng: 80.2707, destLat: 12.9716, destLng: 77.5946 }
    );

    render(<Shipments />);

    await waitFor(() => {
      expect(screen.getByRole('status', { name: /estimated route warning/i })).toBeInTheDocument();
    });

    expect(screen.getByText(/Estimated route — live road routing unavailable/i)).toBeInTheDocument();
    expect(screen.getByText(/1\.3x Haversine/i)).toBeInTheDocument();
    expect(screen.getByText(/Route: 377\.45 KM Total \(Est\.\)/i)).toBeInTheDocument();
    expect(screen.getByText(/ETA \(Est\.\)/i)).toBeInTheDocument();

    expect(L.polyline).toHaveBeenCalledWith(
      expect.any(Array),
      expect.objectContaining({ color: '#d97706', dashArray: '8, 8' })
    );
  });

  it('does not render fallback warning and uses solid blue polyline for live OSRM routes', async () => {
    setupShipmentsMock(
      {
        coordinates: [[77.209, 28.6139], [72.8777, 19.076]],
        distanceKm: 1410.5,
        durationMinutes: 1200,
        fallback: false,
        routingSource: 'OSRM',
        warning: null,
      },
      'SHP-LIVE-1',
      { sourceLat: 28.6139, sourceLng: 77.209, destLat: 19.076, destLng: 72.8777 }
    );

    render(<Shipments />);

    await waitFor(() => {
      expect(screen.getByText(/Route: 1410\.50 KM Total/i)).toBeInTheDocument();
    });

    expect(screen.queryByRole('status', { name: /estimated route warning/i })).toBeNull();
    expect(screen.queryByText(/\(Est\.\)/i)).toBeNull();

    expect(L.polyline).toHaveBeenCalledWith(
      expect.any(Array),
      expect.objectContaining({ color: '#1e40af' })
    );
  });

  it('populates Vehicle Code dropdown from /api/vehicles, allows unassigned dispatch, and surfaces 404/400 backend errors', async () => {
    api.get.mockImplementation((path) => {
      if (path === '/api/locations') {
        return Promise.resolve([
          { code: 'MUM-HUB-01', city: 'Mumbai', latitude: 19.076, longitude: 72.8777 },
          { code: 'DEL-HUB-01', city: 'Delhi', latitude: 28.6139, longitude: 77.209 },
        ]);
      }
      if (path === '/api/vehicles') {
        return Promise.resolve([
          { vehicleCode: 'TRUCK-001', driverName: 'Arjun Mehta', status: 'AVAILABLE' },
        ]);
      }
      if (path.startsWith('/api/shipments')) {
        return Promise.resolve({ content: [] });
      }
      return Promise.resolve({});
    });

    const err404 = new Error('Vehicle not found');
    err404.status = 404;
    err404.response = {
      status: 404,
      data: {
        message: 'Vehicle not found',
        errors: ['Vehicle TRUCK-404 does not exist in organization'],
      },
    };
    api.post.mockRejectedValueOnce(err404);

    render(<Shipments />);

    const newBtn = await screen.findByRole('button', { name: /New Dispatch/i });
    fireEvent.click(newBtn);

    const vehicleSelect = screen.getByLabelText(/Vehicle Code/i);
    expect(screen.getByRole('option', { name: 'Unassigned / Assign Later' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: /TRUCK-001 — Arjun Mehta/ })).toBeInTheDocument();

    fireEvent.change(screen.getByPlaceholderText('e.g. SHP-900'), { target: { value: 'SHP-127' } });
    fireEvent.change(screen.getByLabelText(/Origin City/i), { target: { value: 'Mumbai' } });
    fireEvent.change(screen.getByLabelText(/Destination City/i), { target: { value: 'Delhi' } });
    fireEvent.change(vehicleSelect, { target: { value: '' } });

    fireEvent.click(screen.getByRole('button', { name: /Confirm & Deploy Dispatch/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/shipments',
        expect.objectContaining({
          shipmentCode: 'SHP-127',
          origin: 'Mumbai',
          destination: 'Delhi',
          vehicleCode: null,
        })
      );
    });

    await waitFor(() => {
      expect(screen.getByText('Vehicle not found')).toBeInTheDocument();
      expect(screen.getByText('Vehicle TRUCK-404 does not exist in organization')).toBeInTheDocument();
    });
    expect(screen.queryByText('Validation Failed')).toBeNull();
  });

  it('shows link to Hubs & Fleet when no vehicles are registered', async () => {
    setupShipmentsMock(
      { coordinates: [[77.209, 28.6139], [72.8777, 19.076]], distanceKm: 1410.5, durationMinutes: 1200, fallback: false },
      'SHP-EMPTY-1',
      { sourceLat: 28.6139, sourceLng: 77.209, destLat: 19.076, destLng: 72.8777 }
    );

    render(<Shipments />);

    const newBtn = await screen.findByRole('button', { name: /New Dispatch/i });
    fireEvent.click(newBtn);

    const link = await screen.findByRole('link', { name: /Register trucks in Hubs & Fleet/i });
    expect(link).toHaveAttribute('href', '/master-data');
  });

  it('renders structured enterprise grid rows without Track or Copy Link controls and triggers POD', async () => {
    api.post.mockResolvedValueOnce({ id: 1, status: 'DELIVERED', progress: 100 });
    setupShipmentsMock(
      { coordinates: [[80.2707, 13.0827], [77.5946, 12.9716]], distanceKm: 350, durationMinutes: 300, fallback: false },
      'SHP-ORD-DC04C680',
      { sourceLat: 13.0827, sourceLng: 80.2707, destLat: 12.9716, destLng: 77.5946 }
    );

    render(<Shipments />);

    const row = await screen.findByTestId('shipment-grid-row-1');
    expect(row).toBeInTheDocument();
    expect(screen.getAllByText('SHP-ORD-DC04C680').length).toBeGreaterThanOrEqual(1);
    expect(row).toHaveTextContent('Chennai → Bengaluru');
    expect(screen.queryByRole('link', { name: /^Track$/i })).toBeNull();
    expect(screen.queryByRole('button', { name: /Copy Link/i })).toBeNull();

    const markDeliveredBtn = screen.getByRole('button', { name: /Mark Delivered/i });
    fireEvent.click(markDeliveredBtn);

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/api/shipments/1/pod', null, { params: {} });
    });
  });

  it('restricts status options to legal transitions, disables terminal status edits, passes valid delete id, and shows distinct 409 state title', async () => {
    const confirmSpy = vi.spyOn(window, 'confirm').mockReturnValue(true);
    api.del.mockResolvedValueOnce(null);
    const stateErr = new Error('Invalid shipment state transition');
    stateErr.status = 409;
    stateErr.code = 'INVALID_STATE_TRANSITION';
    api.patch.mockRejectedValueOnce(stateErr);

    api.get.mockImplementation((path) => {
      if (path === '/api/locations' || path === '/api/locations/all') {
        return Promise.resolve([]);
      }
      if (path === '/api/vehicles' || path.startsWith('/api/delivery-partners')) {
        return Promise.resolve([]);
      }
      if (path.startsWith('/api/orders')) {
        return Promise.resolve({ content: [] });
      }
      if (path.startsWith('/api/shipments')) {
        return Promise.resolve({
          content: [
            {
              id: 1,
              version: 2,
              shipmentCode: 'SHP-ACT-1',
              origin: 'Chennai',
              destination: 'Bengaluru',
              status: 'IN_TRANSIT',
              progress: 40,
            },
            {
              id: 2,
              version: 5,
              shipmentCode: 'SHP-TERM-2',
              origin: 'Delhi',
              destination: 'Mumbai',
              status: 'DELIVERED',
              progress: 100,
            },
          ],
        });
      }
      return Promise.resolve({});
    });

    render(<Shipments />);

    const activeSelect = await screen.findByLabelText('Status for SHP-ACT-1');
    expect(activeSelect).not.toBeDisabled();
    const activeOptionValues = Array.from(activeSelect.options).map((o) => o.value);
    expect(activeOptionValues).toEqual([
      'IN_TRANSIT',
      'OUT_FOR_DELIVERY',
      'DELAYED',
      'RTO_REQUESTED',
      'DELIVERED',
    ]);

    const terminalSelect = screen.getByLabelText('Status for SHP-TERM-2');
    expect(terminalSelect).toBeDisabled();

    fireEvent.change(activeSelect, { target: { value: 'DELAYED' } });
    expect(await screen.findByRole('alert')).toHaveTextContent(/Invalid State Transition \(409\)/i);

    fireEvent.click(screen.getByLabelText('Delete SHP-ACT-1'));
    await waitFor(() => {
      expect(api.del).toHaveBeenCalledWith('/api/shipments/1', { params: { version: 2 } });
    });
    confirmSpy.mockRestore();
  });

  it('mounts safely with same-city dispatch query params (?orderId=2&orderRef=ORD-433075&origin=Bangalore&destination=Bangalore) and rebalanced 12-col ledger grid', async () => {
    const prevUrl = window.location.pathname + window.location.search;
    window.history.replaceState(
      {},
      '',
      '/shipments?orderId=2&orderRef=ORD-433075&origin=Bangalore&destination=Bangalore'
    );

    try {
      api.get.mockImplementation((path) => {
        if (path === '/api/locations' || path === '/api/locations/all') {
          return Promise.resolve([
            { code: 'BLR-HUB-01', city: 'Bangalore', latitude: 12.9716, longitude: 77.5946 },
          ]);
        }
        if (path === '/api/vehicles' || path.startsWith('/api/delivery-partners')) {
          return Promise.resolve([]);
        }
        if (path.startsWith('/api/orders')) {
          return Promise.resolve({ content: [] });
        }
        if (path.startsWith('/api/shipments')) {
          return Promise.resolve({
            content: [
              {
                id: 10,
                version: 0,
                shipmentCode: 'SHP-ORD-433075',
                orderReference: 'ORD-433075',
                origin: 'Bangalore',
                destination: 'Bangalore',
                status: 'IN_TRANSIT',
                progress: 15,
                sourceLat: 12.9716,
                sourceLng: 77.5946,
                destLat: 12.9716,
                destLng: 77.5946,
              },
            ],
          });
        }
        return Promise.resolve({});
      });

      render(<Shipments />);

      const row = await screen.findByTestId('shipment-grid-row-10');
      expect(row).toBeInTheDocument();
      expect(screen.getByDisplayValue('SHP-ORD-433075')).toBeInTheDocument();

      await waitFor(() => {
        expect(mockMapInstance.setView).toHaveBeenCalledWith([12.9716, 77.5946], 11);
      });
      expect(mockMapInstance.flyToBounds).not.toHaveBeenCalled();

      const markers = screen.getAllByTestId('marker');
      markers.forEach((marker) => {
        const pos = JSON.parse(marker.getAttribute('data-position'));
        expect(Number.isFinite(pos[0])).toBe(true);
        expect(Number.isFinite(pos[1])).toBe(true);
      });

      const gridCells = Array.from(row.children);
      expect(gridCells[0].className).toContain('xl:col-span-2');
      expect(gridCells[0].className).toContain('min-w-0');
      expect(gridCells[1].className).toContain('xl:col-span-3');
      expect(gridCells[2].className).toContain('xl:col-span-3');
      expect(gridCells[3].className).toContain('xl:col-span-4');
      expect(gridCells[3].className).toContain('min-w-0');
    } finally {
      window.history.replaceState({}, '', prevUrl || '/');
    }
  });
});
