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
    { id: 1, sku: 'SKU-001', name: 'iPhone', variant: '128GB', brand: 'Apple', category: 'ELECTRONICS', stock: 247, price: 999.00, warehouse: 'Chennai DC', location: 'Zone A-1', stockStatus: 'IN_STOCK' },
    { id: 2, sku: 'SKU-002', name: 'T-Shirt', variant: 'Black XL', brand: 'Roadster', category: 'APPAREL', stock: 10, price: 599.00, warehouse: 'Mumbai DC', location: 'Zone B-2', stockStatus: 'LOW_STOCK' },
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
});
