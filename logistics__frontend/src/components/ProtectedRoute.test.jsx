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
});
