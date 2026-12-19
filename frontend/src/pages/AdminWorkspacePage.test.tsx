import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AdminWorkspacePage } from './AdminWorkspacePage';

vi.mock('../features/auth/AuthContext', () => ({
  useAuth: () => ({
    selectedTenantId: 'ten-demo-01',
    me: { issuer: 'https://cognito-idp.ap-south-1.amazonaws.com/pool', subject: 'admin-1' },
  }),
}));

vi.mock('../services/janSignalApi', () => ({
  janSignalApi: {
    getAdminTenant: vi.fn().mockResolvedValue({
      tenantId: 'ten-demo-01',
      name: 'JanSignal Demo Workspace',
      status: 'ACTIVE',
      revision: 1,
      createdAt: null,
      updatedAt: null,
    }),
    listAdminVenues: vi.fn().mockResolvedValue([
      {
        tenantId: 'ten-demo-01',
        venueId: 'ven-demo-rail-01',
        name: 'Simulated Central Railway Hub',
        domainType: 'RAILWAY',
        timezone: 'Asia/Kolkata',
        defaultLanguage: 'en',
        supportedLanguages: ['en', 'hi'],
        qrOrSlug: 'demo-rail-hub',
        status: 'ACTIVE',
        revision: 1,
        createdAt: null,
        updatedAt: null,
      },
    ]),
    listAdminOperators: vi.fn().mockResolvedValue([
      {
        tenantId: 'ten-demo-01',
        issuer: 'https://cognito-idp.ap-south-1.amazonaws.com/pool',
        subject: 'admin-1',
        roles: ['OPERATOR', 'VERIFIER', 'TENANT_ADMIN'],
        venueIds: ['ven-demo-rail-01'],
        status: 'ACTIVE',
        membershipRevision: 1,
        createdAt: null,
        updatedAt: null,
      },
    ]),
  },
}));

describe('AdminWorkspacePage', () => {
  it('renders venues and switches to operators tab', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <AdminWorkspacePage />
      </QueryClientProvider>,
    );

    expect(screen.getByText('Tenant Administration')).toBeTruthy();
    expect(await screen.findByText('Simulated Central Railway Hub')).toBeTruthy();

    fireEvent.click(screen.getByRole('tab', { name: /operators/i }));
    expect(await screen.findByText('admin-1')).toBeTruthy();
  });
});
