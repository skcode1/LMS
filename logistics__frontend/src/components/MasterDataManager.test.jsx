import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import MasterDataManager from './MasterDataManager';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    get: vi.fn(),
    post: vi.fn(),
    postMultipart: vi.fn(),
  },
}));

vi.mock('../context/AuthContext', () => ({
  useOptionalAuth: () => ({ user: { role: 'ADMIN', email: 'admin@virex.com' } }),
}));

describe('MasterDataManager', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.get.mockImplementation((path) => {
      if (path === '/api/locations') {
        return Promise.resolve([
          {
            code: 'MUM-HUB-01',
            name: 'Mumbai Central Hub',
            city: 'Mumbai',
            state: 'Maharashtra',
            country: 'IN',
            hubType: 'DISTRIBUTION_CENTER',
            latitude: 19.076,
            longitude: 72.8777,
          },
        ]);
      }
      if (path === '/api/vehicles') {
        return Promise.resolve([
          {
            vehicleCode: 'TRUCK-001',
            registrationNumber: 'MH-01-AB-1234',
            driverName: 'Arjun Mehta',
            vehicleClass: 'HEAVY_TRUCK',
            capacityKg: 12000,
            homeHubCode: 'MUM-HUB-01',
            status: 'AVAILABLE',
          },
        ]);
      }
      if (path === '/api/delivery-partners') {
        return Promise.resolve([
          {
            id: 1,
            partnerCode: 'PARTNER-BLUE',
            name: 'BlueDart Express',
            serviceTier: 'EXPRESS',
            contactEmail: 'ops@bluedart.example.com',
            version: 0,
          },
        ]);
      }
      return Promise.resolve([]);
    });
  });

  it('renders existing hubs, auto-uppercases hub code, and submits single hub to /api/admin/master-data/locations/import', async () => {
    api.post.mockResolvedValueOnce({ processedCount: 1, createdCount: 1, updatedCount: 0 });

    render(<MasterDataManager />);

    expect(await screen.findByText('MUM-HUB-01')).toBeInTheDocument();
    expect(screen.getByText('Mumbai Central Hub')).toBeInTheDocument();
    expect(screen.queryByText(/POST \/api\//i)).not.toBeInTheDocument();

    const bulkButton = screen.getByRole('button', { name: /Bulk JSON\/CSV/i });
    const refreshButton = screen.getByRole('button', { name: /Refresh master data/i });
    expect(bulkButton.parentElement).toBe(refreshButton.parentElement);
    expect(bulkButton.parentElement.className).toContain('flex-nowrap');

    fireEvent.change(screen.getByLabelText(/City \*/i), { target: { value: 'Delhi' } });
    fireEvent.change(screen.getByLabelText(/Hub Code \*/i), { target: { value: 'del-hub-01' } });
    fireEvent.change(screen.getByLabelText(/Facility Name/i), { target: { value: 'Delhi North Hub' } });
    fireEvent.change(screen.getByLabelText(/Region \/ State \*/i), { target: { value: 'Delhi' } });
    fireEvent.change(screen.getByLabelText(/Latitude \*/i), { target: { value: '28.6139' } });
    fireEvent.change(screen.getByLabelText(/Longitude \*/i), { target: { value: '77.2090' } });

    fireEvent.click(screen.getByRole('button', { name: /Add Hub Location/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/admin/master-data/locations/import',
        [
          expect.objectContaining({
            code: 'DEL-HUB-01',
            name: 'Delhi North Hub',
            city: 'Delhi',
            region: 'Delhi',
            country: 'IN',
            latitude: 28.6139,
            longitude: 77.209,
            hubType: 'DISTRIBUTION_CENTER',
          }),
        ]
      );
    });
  });

  it('switches to Fleet Trucks tab, renders ledger, and submits single truck to /api/admin/master-data/vehicles/import', async () => {
    api.post.mockResolvedValueOnce({ processedCount: 1, createdCount: 1, updatedCount: 0 });

    render(<MasterDataManager />);

    const fleetTab = await screen.findByRole('button', { name: /Fleet Trucks/i });
    fireEvent.click(fleetTab);

    expect(await screen.findByText('TRUCK-001')).toBeInTheDocument();
    expect(screen.getByText('MH-01-AB-1234')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Vehicle Code \*/i), { target: { value: 'truck-002' } });
    fireEvent.change(screen.getByLabelText(/Registration No\. \*/i), { target: { value: 'dl-01-cd-5678' } });
    fireEvent.change(screen.getByLabelText(/Driver Name \*/i), { target: { value: 'Rohan Sharma' } });
    fireEvent.change(screen.getByLabelText(/Home Hub Code \*/i), { target: { value: 'MUM-HUB-01' } });

    fireEvent.click(screen.getByRole('button', { name: /Register Truck/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/admin/master-data/vehicles/import',
        [
          expect.objectContaining({
            vehicleCode: 'TRUCK-002',
            registrationNumber: 'DL-01-CD-5678',
            driverName: 'Rohan Sharma',
            homeHubCode: 'MUM-HUB-01',
            vehicleClass: 'HEAVY_TRUCK',
            capacityKg: 12000,
            status: 'AVAILABLE',
          }),
        ]
      );
    });
  });

  it('switches to Delivery Partners tab, renders carriers, and creates new partner', async () => {
    api.post.mockResolvedValueOnce({ id: 2, partnerCode: 'PARTNER-DELHIVERY', name: 'Delhivery Freight' });

    render(<MasterDataManager />);

    const partnerTab = await screen.findByRole('button', { name: /Delivery Partners/i });
    fireEvent.click(partnerTab);

    expect(await screen.findByText('PARTNER-BLUE')).toBeInTheDocument();
    expect(screen.getByText('BlueDart Express')).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Partner Code \*/i), { target: { value: 'partner-delhivery' } });
    fireEvent.change(screen.getByLabelText(/Partner Name \*/i), { target: { value: 'Delhivery Freight' } });
    fireEvent.click(screen.getByRole('button', { name: /Register Partner/i }));

    await waitFor(() => {
      expect(api.post).toHaveBeenCalledWith(
        '/api/delivery-partners',
        expect.objectContaining({
          partnerCode: 'PARTNER-DELHIVERY',
          name: 'Delhivery Freight',
          serviceTier: 'EXPRESS',
          active: true,
        })
      );
    });
  });
});
