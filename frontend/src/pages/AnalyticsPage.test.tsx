import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AnalyticsPage } from './AnalyticsPage';

afterEach(() => {
  cleanup();
});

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
  }),
}));

vi.mock('../services/janSignalApi', () => ({
  janSignalApi: {
    getVenueAnalytics: vi.fn().mockResolvedValue({
      tenantId: 'ten-demo-01',
      venueId: 'ven-demo-rail-01',
      generatedAt: '2026-12-19T12:00:00Z',
      boundedQueryLimit: 50,
      activePublicationsCount: 3,
      activePublicationsTruncated: false,
      pendingVerificationCount: 1,
      pendingVerificationTruncated: false,
      pendingConflictsCount: 2,
      pendingConflictsTruncated: false,
      liveSseConnections: 5,
      activeByCategory: { ARRIVAL: 2, DELAY: 1 },
      activeByPriority: { HIGH: 2, NORMAL: 1 },
      conflictsByOutcome: { CORRECTION_CANDIDATE: 2 },
      recentAuditActions: { PUBLISHED: 3 },
      recentPublications: [],
      processMetrics: {
        publicationsInProcess: 4,
        supersessionsInProcess: 1,
        withdrawalsInProcess: 0,
      },
    }),
  },
}));

describe('AnalyticsPage', () => {
  it('renders bounded venue metrics and breakdowns', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter>
          <AnalyticsPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(screen.getByText('Venue Operational Analytics')).toBeTruthy();
    expect(await screen.findByText('Active Publications')).toBeTruthy();
    expect(await screen.findByText('ARRIVAL')).toBeTruthy();
    expect(await screen.findByText('CORRECTION_CANDIDATE')).toBeTruthy();
    expect(await screen.findByText('Live SSE Clients')).toBeTruthy();
  });
});
