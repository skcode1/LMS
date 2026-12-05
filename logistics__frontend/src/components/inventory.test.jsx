import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Inventory from '../components/inventory';

vi.mock('../api/client', () => ({
  api: { get: vi.fn(), post: vi.fn(), patch: vi.fn(), del: vi.fn() },
}));

import { api } from '../api/client';

const inventoryData = {
  content: [
    { id: 1, version: 3, sku: 'SKU-001', name: 'iPhone', variant: '128GB', brand: 'Apple', category: 'ELECTRONICS', stock: 247, availableQuantity: 240, reservedQuantity: 7, price: 999.00, warehouse: 'Chennai DC', location: 'Zone A-1', stockStatus: 'IN_STOCK' },
    { id: 2, version: 1, sku: 'SKU-002', name: 'T-Shirt', variant: 'Black XL', brand: 'Roadster', category: 'APPAREL', stock: 10, availableQuantity: 10, reservedQuantity: 0, price: 599.00, warehouse: 'Mumbai DC', location: 'Zone B-2', stockStatus: 'LOW_STOCK' },
  ],
  totalElements: 2,
};

describe('Inventory', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.get.mockResolvedValue(inventoryData);
  });

  it('renders inventory items from API', async () => {
    render(
      <MemoryRouter initialEntries={['/inventory']}>
        <Inventory />
      </MemoryRouter>
    );
    expect(await screen.findByText('iPhone')).toBeInTheDocument();
    expect(await screen.findByText('SKU-001')).toBeInTheDocument();
    expect(api.get).toHaveBeenCalledWith(
      expect.stringContaining('/api/inventory'),
    );
  });

  it('displays 409 conflict banner when saving stock with a stale version', async () => {
    const conflictErr = new Error('Resource was modified concurrently');
    conflictErr.status = 409;
    api.patch.mockRejectedValueOnce(conflictErr);

    render(
      <MemoryRouter initialEntries={['/inventory']}>
        <Inventory />
      </MemoryRouter>
    );
    await screen.findByText('SKU-001');

    const editButtons = screen.getAllByTitle('Edit');
    fireEvent.click(editButtons[0]);

    const saveBtn = screen.getByTitle('Save');
    fireEvent.click(saveBtn);

    expect(await screen.findByRole('alert')).toHaveTextContent(/Concurrent Modification Conflict/i);
    expect(api.patch).toHaveBeenCalledWith('/api/inventory/1/stock', null, {
      params: expect.objectContaining({ version: 3 }),
    });
  });
});
