import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import Navbar from './navbar';

let mockUser = null;
const mockLogout = vi.fn();

vi.mock('../context/AuthContext', () => ({
  useAuth: () => ({ user: mockUser, logout: mockLogout }),
}));

describe('Navbar cross-portal layout and responsive visibility', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockUser = null;
  });

  it('renders logged-out CTAs and hides mobile toggle on >=960px viewports', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <Navbar />
      </MemoryRouter>
    );

    expect(screen.getByRole('button', { name: 'Track Shipment' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Dispatch Order' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Portal Login' })).toBeInTheDocument();

    const toggle = screen.getByRole('button', { name: /open navigation menu/i });
    expect(toggle.className).toContain('min-[960px]:hidden');
    expect(toggle.className).toContain('flex');
  });

  it('renders ADMIN links and ADMIN PORTAL identity card with Logout', () => {
    mockUser = { email: 'admin@virex.com', role: 'ADMIN' };
    render(
      <MemoryRouter initialEntries={['/admin/dashboard']}>
        <Navbar />
      </MemoryRouter>
    );

    expect(screen.getByRole('link', { name: 'Home' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Inventory' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Hubs & Fleet' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Orders' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Shipments' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Security' })).toBeInTheDocument();
    expect(screen.getByText('ADMIN PORTAL')).toBeInTheDocument();
    expect(screen.getByText('admin@virex.com')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Logout' })).toBeInTheDocument();
  });

  it('renders OPERATOR links without Hubs & Fleet and shows OPERATOR PORTAL badge', () => {
    mockUser = { email: 'operator@virex.com', role: 'OPERATOR' };
    render(
      <MemoryRouter initialEntries={['/operator/dashboard']}>
        <Navbar />
      </MemoryRouter>
    );

    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Inventory' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Hubs & Fleet' })).toBeNull();
    expect(screen.getByText('OPERATOR PORTAL')).toBeInTheDocument();
  });

  it('renders CUSTOMER links cleanly without Inventory/Hubs & Fleet and toggles mobile drawer', () => {
    mockUser = { email: 'buyer@virex.com', role: 'CUSTOMER' };
    render(
      <MemoryRouter initialEntries={['/customer/dashboard']}>
        <Navbar />
      </MemoryRouter>
    );

    expect(screen.getByRole('link', { name: 'Customer Portal' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'My Orders' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Track Shipment' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Inventory' })).toBeNull();
    expect(screen.queryByRole('link', { name: 'Hubs & Fleet' })).toBeNull();
    expect(screen.getByText('CUSTOMER PORTAL')).toBeInTheDocument();

    const toggle = screen.getByRole('button', { name: /open navigation menu/i });
    fireEvent.click(toggle);

    const drawer = screen.getByTestId('mobile-nav-drawer');
    expect(drawer).toBeInTheDocument();
    expect(drawer.className).toContain('min-[960px]:hidden');
  });
});
