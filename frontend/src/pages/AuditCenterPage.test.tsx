import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AuditCenterPage } from './AuditCenterPage';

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
    listVenueAudit: vi.fn().mockResolvedValue([
      {
        eventId: 'evt-1',
        announcementId: 'ann-101',
        eventType: 'PUBLISHED',
        actorSubject: 'op-manish',
        actorRole: 'OPERATOR',
        details: 'Verified Train 12855',
        createdAt: '2026-12-19T11:30:00Z',
      },
      {
        eventId: 'evt-2',
        announcementId: 'ann-102',
        eventType: 'SUPERSEDED',
        actorSubject: 'op-manish',
        actorRole: 'OPERATOR',
        details: 'Platform 4 update',
        createdAt: '2026-12-19T11:45:00Z',
      },
    ]),
  },
}));

describe('AuditCenterPage', () => {
  it('renders immutable venue audit events and supports search filtering', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter>
          <AuditCenterPage />
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(screen.getByText('Audit Center')).toBeTruthy();
    expect(await screen.findByText('ann-101')).toBeTruthy();
    expect(await screen.findByText('ann-102')).toBeTruthy();

    const searchInput = screen.getByLabelText('Filter audit events');
    fireEvent.change(searchInput, { target: { value: 'Platform 4' } });

    expect(screen.queryByText('ann-101')).toBeNull();
    expect(screen.getByText('ann-102')).toBeTruthy();
  });
});
