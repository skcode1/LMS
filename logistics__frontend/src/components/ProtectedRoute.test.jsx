import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, Navigate } from 'react-router-dom';
import { ProtectedRoute } from '../components/ProtectedRoute';

vi.mock('../context/AuthContext', () => ({
  useAuth: vi.fn(),
}));

import { useAuth } from '../context/AuthContext';

const TestComponent = () => <div data-testid="protected">Protected Content</div>;

describe('ProtectedRoute', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders children when authenticated', () => {
    (useAuth).mockReturnValue({ user: { email: 'a@b.com', role: 'USER' }, loading: false });
    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route path="/" element={<ProtectedRoute><TestComponent /></ProtectedRoute>} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.getByTestId('protected')).toBeInTheDocument();
  });

  it('redirects to login when not authenticated', () => {
    (useAuth).mockReturnValue({ user: null, loading: false });
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <Routes>
          <Route path="/dashboard" element={<ProtectedRoute><TestComponent /></ProtectedRoute>} />
          <Route path="/" element={<Navigate to="/login" replace />} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByTestId('protected')).toBeNull();
  });

  it('renders Outlet when used as a layout route wrapper', () => {
    (useAuth).mockReturnValue({ user: { email: 'a@b.com', role: 'ADMIN' }, loading: false });
    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <Routes>
          <Route element={<ProtectedRoute />}>
            <Route path="/dashboard" element={<TestComponent />} />
          </Route>
        </Routes>
      </MemoryRouter>
    );
    expect(screen.getByTestId('protected')).toBeInTheDocument();
  });

  it('renders null while loading', () => {
    (useAuth).mockReturnValue({ user: null, loading: true });
    render(
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route path="/" element={<ProtectedRoute><TestComponent /></ProtectedRoute>} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByTestId('protected')).toBeNull();
  });

  it('blocks cross-portal URL navigation and redirects to the user portal dashboard', () => {
    (useAuth).mockReturnValue({ user: { email: 'cust@virex.com', role: 'CUSTOMER' }, loading: false });
    render(
      <MemoryRouter initialEntries={['/admin/dashboard']}>
        <Routes>
          <Route element={<ProtectedRoute allowedRoles={['ADMIN']} />}>
            <Route path="/admin/dashboard" element={<TestComponent />} />
          </Route>
          <Route path="/customer/dashboard" element={<div data-testid="customer-portal">Customer</div>} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByTestId('protected')).toBeNull();
    expect(screen.getByTestId('customer-portal')).toBeInTheDocument();
  });

  it('blocks ADMIN from manually opening CUSTOMER or OPERATOR portal routes', () => {
    (useAuth).mockReturnValue({ user: { email: 'admin@virex.com', role: 'ADMIN' }, loading: false });
    render(
      <MemoryRouter initialEntries={['/operator/dashboard']}>
        <Routes>
          <Route element={<ProtectedRoute allowedRoles={['OPERATOR']} />}>
            <Route path="/operator/dashboard" element={<TestComponent />} />
          </Route>
          <Route path="/admin/dashboard" element={<div data-testid="admin-portal">Admin</div>} />
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByTestId('protected')).toBeNull();
    expect(screen.getByTestId('admin-portal')).toBeInTheDocument();
  });

  it('redirects passwordExpired sessions away from portal dashboards to /security', () => {
    (useAuth).mockReturnValue({
      user: { email: 'op@virex.com', role: 'OPERATOR', passwordExpired: true },
      loading: false,
    });
    render(
      <MemoryRouter initialEntries={['/operator/dashboard']}>
        <Routes>
          <Route element={<ProtectedRoute allowedRoles={['OPERATOR']} />}>
            <Route path="/operator/dashboard" element={<TestComponent />} />
          </Route>
          <Route element={<ProtectedRoute allowWhenPasswordExpired />}>
            <Route path="/security" element={<div data-testid="security-page">Security</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );
    expect(screen.queryByTestId('protected')).toBeNull();
    expect(screen.getByTestId('security-page')).toBeInTheDocument();
  });
});
