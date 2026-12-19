import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { OperatorDashboardPage } from './OperatorDashboardPage';

vi.mock('../features/auth/AuthContext', () => ({
  useAuth: () => ({
    selectedTenantId: 'ten-demo-01',
    selectedVenue: {
      venueId: 'ven-demo-rail-01',
      name: 'Simulated Central Railway Hub',
      domainType: 'RAILWAY',
      qrSlug: 'demo-rail-hub',
      status: 'ACTIVE',
    },
    venues: [
      {
        venueId: 'ven-demo-rail-01',
        name: 'Simulated Central Railway Hub',
        domainType: 'RAILWAY',
        qrSlug: 'demo-rail-hub',
        status: 'ACTIVE',
      },
    ],
  }),
}));

vi.mock('../services/janSignalApi', () => ({
  janSignalApi: {
    listPendingVerification: vi.fn().mockResolvedValue({ items: [], nextCursor: null }),
    listConflicts: vi.fn().mockResolvedValue({ items: [], nextCursor: null }),
    getPublicFeed: vi.fn().mockResolvedValue({
      items: [
        {
          announcementId: 'ann-1',
          category: 'GENERAL',
          title: 'Train 12855',
          message: 'Train 12855 at Platform 4',
          location: 'Platform 4',
          scheduledTime: null,
          requiredAction: null,
          priority: 'HIGH',
          language: 'en',
          publishedVersionNumber: 2,
          publicationRevision: 2,
          domainAttributes: {},
          publishedAt: '2026-12-19T10:00:00Z',
          expiresAt: null,
        },
      ],
      nextCursor: null,
    }),
  },
}));

describe('OperatorDashboardPage', () => {
  it('renders live API-backed metrics and venue overview', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter>
          <OperatorDashboardPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(screen.getByText('Operational Overview')).toBeTruthy();
    expect(await screen.findByText('Active Publications')).toBeTruthy();
    expect(await screen.findByText('Railway')).toBeTruthy();
    expect(screen.getByText('Available Venues')).toBeTruthy();
  });
});
