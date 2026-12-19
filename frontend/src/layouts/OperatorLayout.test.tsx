import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { OperatorLayout } from '../layouts/OperatorLayout';

let mockRoles = ['OPERATOR', 'TENANT_ADMIN'];

vi.mock('../features/auth/AuthContext', () => ({
  useAuth: () => ({
    me: { subject: 'op-1', email: null },
    tenants: [{ tenantId: 'ten-demo-01', name: 'JanSignal Demo Workspace', status: 'ACTIVE' }],
    venues: [{ venueId: 'ven-demo-rail-01', name: 'Simulated Central Railway Hub', domainType: 'RAILWAY', qrSlug: 'demo-rail-hub' }],
    roles: mockRoles,
    selectedTenantId: 'ten-demo-01',
    selectedVenue: { venueId: 'ven-demo-rail-01', name: 'Simulated Central Railway Hub', domainType: 'RAILWAY', qrSlug: 'demo-rail-hub' },
    setSelectedTenantId: vi.fn(),
    setSelectedVenueId: vi.fn(),
    logout: vi.fn(),
  }),
}));

describe('OperatorLayout role-aware navigation', () => {
  it('shows Administration link for TENANT_ADMIN and hides it for OPERATOR-only', () => {
    mockRoles = ['OPERATOR', 'TENANT_ADMIN'];
    const { rerender } = render(
      <MemoryRouter>
        <OperatorLayout />
      </MemoryRouter>,
    );
    expect(screen.getByText('Administration')).toBeTruthy();

    mockRoles = ['OPERATOR'];
    rerender(
      <MemoryRouter>
        <OperatorLayout />
      </MemoryRouter>,
    );
    expect(screen.queryByText('Administration')).toBeNull();
  });
});
