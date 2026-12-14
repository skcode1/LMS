import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import Orders from './orders';
import { api } from '../api/client';

let mockRole = 'CUSTOMER';

vi.mock('../api/client', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    patch: vi.fn(),
    del: vi.fn(),
  },
  ensureValidToken: vi.fn(() => Promise.resolve('mock-token')),
  notifyAuthExpired: vi.fn(),
  onTokenUpdated: vi.fn(),
}));

vi.mock('../context/AuthContext', () => ({
  useOptionalAuth: () => ({ user: { role: mockRole, email: 'buyer@virex.com' } }),
}));

describe('Orders end-to-end lifecycle UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockRole = 'CUSTOMER';
  });

  it('displays customer catalog, places catalog order, confirms delivery, and submits cancellation', async () => {
    api.get.mockImplementation((path) => {
      if (path.startsWith('/api/orders')) {
        return Promise.resolve({
          content: [
            {
              id: 101,
              version: 1,
              orderReference: 'ORD-2001',
              customer: 'Acme Buyer',
              location: 'Delhi',
              destinationCity: 'Delhi',
              itemSku: 'SKU-IND-101',
              itemName: 'Industrial IoT Telemetry Gateway',
              quantity: 2,
              status: 'IN_TRANSIT',
              reservationState: 'COMMITTED',
              shipmentId: 501,
              shipmentCode: 'SHP-ORD-2001',
              deliveryPartnerName: 'BlueDart Express',
              publicTrackingToken: '550e8400-e29b-41d4-a716-446655440000',
              dispatchDate: '2026-12-13T00:00:00Z',
            },
          ],
        });
      }
      if (path === '/api/customer/catalog') {
        return Promise.resolve([
          {
            id: 11,
            sku: 'SKU-IND-101',
            name: 'Industrial IoT Telemetry Gateway',
            brand: 'VirexSense',
            variant: '5G LoRaWAN',
            warehouse: 'Mumbai Central Hub',
            location: 'Mumbai',
            price: 12500,
            currency: 'INR',
            availableQuantity: 45,
          },
        ]);
      }
      if (path === '/api/customer/hubs') {
        return Promise.resolve([{ code: 'DEL-HUB-01', city: 'Delhi' }]);
      }
      return Promise.resolve([]);
    });

    api.post.mockResolvedValue({ id: 102, status: 'PENDING' });

    render(<Orders />);

    expect(await screen.findByText('Available Catalog & Instant Ordering')).toBeInTheDocument();
    expect(screen.getAllByText('Industrial IoT Telemetry Gateway').length).toBeGreaterThanOrEqual(1);

    // Order from catalog card
    fireEvent.click(screen.getByRole('button', { name: /Order Item/i }));
    fireEvent.click(screen.getByRole('button', { name: /Deploy Transaction/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/customer/orders',
        expect.objectContaining({
          inventoryItemId: 11,
          itemSku: 'SKU-IND-101',
          destinationCity: 'Delhi',
        })
      );
    });

    // Confirm delivery for in-transit order
    fireEvent.click(screen.getByRole('button', { name: /Confirm Delivery/i }));
    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/customer/orders/101/confirm-delivery',
        null,
        { params: { version: 1 } }
      );
    });

    // Cancel order with reason
    fireEvent.click(screen.getByRole('button', { name: /^Cancel$/i }));
    fireEvent.change(
      screen.getByPlaceholderText(/Provide reason for cancellation/i),
      { target: { value: 'Customer requested hold' } }
    );
    fireEvent.click(screen.getByRole('button', { name: /Confirm Cancellation/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith('/api/customer/orders/101/cancel', {
        reason: 'Customer requested hold',
        version: 1,
      });
    });
  });

  it('allows operator to dispatch a pending order with truck and delivery partner', async () => {
    mockRole = 'OPERATOR';
    api.get.mockImplementation((path) => {
      if (path.startsWith('/api/orders')) {
        return Promise.resolve({
          content: [
            {
              id: 205,
              version: 0,
              orderReference: 'ORD-PEND-5',
              customer: 'MedCore Clinic',
              location: 'Delhi',
              destinationCity: 'Delhi',
              itemSku: 'SKU-CLD-204',
              itemName: 'Cryo-Insulated Pharma Transit Crate',
              quantity: 4,
              status: 'PENDING',
              reservationState: 'RESERVED',
              dispatchDate: '2026-12-13T00:00:00Z',
            },
          ],
        });
      }
      if (path.startsWith('/api/inventory')) return Promise.resolve({ content: [] });
      if (path === '/api/vehicles') {
        return Promise.resolve([{ vehicleCode: 'TRUCK-001', driverName: 'Vikram Rao', status: 'AVAILABLE' }]);
      }
      if (path.startsWith('/api/delivery-partners')) {
        return Promise.resolve([{ id: 7, name: 'BlueDart Express', serviceTier: 'EXPRESS' }]);
      }
      return Promise.resolve([]);
    });

    api.post.mockResolvedValue({ id: 205, status: 'IN_TRANSIT', shipmentCode: 'SHP-ORD-PEND-5' });

    render(<Orders />);

    const dispatchBtn = await screen.findByRole('button', { name: /^Dispatch$/i });
    fireEvent.click(dispatchBtn);

    fireEvent.click(screen.getByRole('button', { name: /Confirm Dispatch/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/orders/205/dispatch',
        expect.objectContaining({
          vehicleCode: 'TRUCK-001',
          deliveryPartnerId: 7,
          shipmentCode: 'SHP-ORD-PEND-5',
          version: 0,
        })
      );
    });
  });

  it('renders OrderRadialTelemetry backed by /api/orders/telemetry for admin and operator portals', async () => {
    mockRole = 'ADMIN';
    api.get.mockImplementation((path) => {
      if (path === '/api/orders/telemetry') {
        return Promise.resolve({
          totalOrders: 10,
          deliveredCount: 6,
          deliveredPct: 60.0,
          inTransitCount: 2,
          inTransitPct: 20.0,
          pendingCount: 1,
          pendingPct: 10.0,
          rtoOrCancelledCount: 1,
          rtoOrCancelledPct: 10.0,
          fulfillmentCompletionRate: 85.7,
          activeReserveUnits: 14,
        });
      }
      if (path.startsWith('/api/orders')) return Promise.resolve({ content: [] });
      if (path.startsWith('/api/inventory')) return Promise.resolve({ content: [] });
      return Promise.resolve([]);
    });

    render(<Orders />);

    expect(await screen.findByLabelText('Order Radial Telemetry')).toBeInTheDocument();
    expect(screen.getByText('Total Volume')).toBeInTheDocument();
    expect(screen.getByText('85.7%')).toBeInTheDocument();
    expect(screen.getByText('14 units reserved')).toBeInTheDocument();
  });
});
