import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import CustomerPortal from './CustomerPortal';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    patch: vi.fn(),
    del: vi.fn(),
  },
}));

vi.mock('../context/AuthContext', () => ({
  useOptionalAuth: () => ({ user: { role: 'CUSTOMER', email: 'buyer@virex.com', organizationId: 'DEFAULT' } }),
}));

vi.mock('../hooks/useStompSubscription', () => ({
  useStompSubscription: () => ({ status: 'disconnected', publish: vi.fn() }),
}));

describe('CustomerPortal', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.get.mockImplementation((path) => {
      if (path === '/api/customer/catalog') {
        return Promise.resolve([
          {
            id: 1,
            sku: 'SKU-IND-101',
            name: 'Industrial IoT Telemetry Gateway',
            category: 'ELECTRONICS',
            warehouse: 'Mumbai Central Hub',
            warehouseCode: 'MUM-HUB-01',
            warehouseLocation: 'Mumbai Central Hub (Mumbai)',
            unitPrice: 12500,
            currency: 'INR',
            availableQuantity: 45,
            inStock: true,
          },
          {
            id: 2,
            sku: 'SKU-OOS-000',
            name: 'Depleted Telemetry Kit',
            category: 'ELECTRONICS',
            warehouse: 'Delhi North Hub',
            warehouseLocation: 'Delhi North Hub (Delhi)',
            unitPrice: 5000,
            currency: 'INR',
            availableQuantity: 0,
            inStock: false,
          },
        ]);
      }
      if (path === '/api/customer/hubs') {
        return Promise.resolve([{ id: 1, code: 'DEL-HUB-01', city: 'Delhi' }]);
      }
      if (path === '/api/orders') {
        return Promise.resolve({
          content: [
            {
              id: 301,
              version: 1,
              orderReference: 'ORD-301',
              itemSku: 'SKU-IND-101',
              itemName: 'Industrial IoT Telemetry Gateway',
              quantity: 2,
              originHub: 'MUM-HUB-01',
              destinationCity: 'Delhi',
              recipientName: 'Priya Nair',
              status: 'IN_TRANSIT',
              shipmentId: 701,
              shipmentCode: 'SHP-ORD-301',
              publicTrackingToken: '550e8400-e29b-41d4-a716-446655440000',
            },
          ],
        });
      }
      if (path === '/api/shipments') {
        return Promise.resolve({
          content: [
            {
              id: 701,
              version: 2,
              orderId: 301,
              shipmentCode: 'SHP-ORD-301',
              origin: 'Mumbai',
              destination: 'Delhi',
              status: 'IN_TRANSIT',
              progress: 35,
              deliveryPartnerName: 'BlueDart Express',
              publicTrackingToken: '550e8400-e29b-41d4-a716-446655440000',
            },
          ],
        });
      }
      if (path === '/api/shipments/701/eta') {
        return Promise.resolve({ p50Hours: 4.2, p95Hours: 6.1 });
      }
      return Promise.resolve([]);
    });
  });

  it('renders live catalog with out-of-stock guard and places catalog order', async () => {
    api.post.mockResolvedValueOnce({ id: 302, orderReference: 'ORD-302', status: 'PENDING' });

    render(<CustomerPortal />);

    expect(await screen.findByText('SKU-IND-101')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Out of Stock' })).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: 'Place Order' }));

    expect(screen.getByRole('dialog', { name: 'Place Customer Order' })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Quantity/i), { target: { value: '3' } });
    fireEvent.change(screen.getByLabelText(/Recipient Name/i), { target: { value: 'Priya Nair' } });
    fireEvent.click(screen.getByRole('button', { name: /Submit Order/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/customer/orders',
        expect.objectContaining({
          itemSku: 'SKU-IND-101',
          quantity: 3,
          destinationCity: 'Delhi',
          recipientName: 'Priya Nair',
        })
      );
    });
  });

  it('submits customer cancellation and delivery confirmation via PATCH /api/customer/shipments/:id/status', async () => {
    api.patch.mockResolvedValue({ id: 701, status: 'DELIVERED' });

    render(<CustomerPortal />);

    expect(await screen.findByText(/ETA P50 4.2h – P95 6.1h/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Confirm Delivery/i }));
    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith('/api/customer/shipments/701/status', {
        status: 'DELIVERED',
        version: 2,
      });
    });

    fireEvent.click(screen.getByRole('button', { name: /Request Return \(RTO\)/i }));
    expect(screen.getByRole('dialog', { name: 'Order Cancellation Modal' })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Detailed Explanation/i), {
      target: { value: 'Receiving dock closed today' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Confirm Cancellation/i }));

    await waitFor(() => {
      expect(api.patch).toHaveBeenCalledWith(
        '/api/customer/shipments/701/status',
        expect.objectContaining({
          status: 'CANCELLED',
          itemConfirmation: true,
          version: 2,
        })
      );
    });
  });
});
