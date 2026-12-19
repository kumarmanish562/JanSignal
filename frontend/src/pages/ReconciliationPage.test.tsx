import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ReconciliationPage } from './ReconciliationPage';

vi.mock('../features/auth/AuthContext', () => ({
  useAuth: () => ({
    selectedTenantId: 'ten-demo-01',
    selectedVenue: { venueId: 'ven-demo-rail-01', name: 'Simulated Central Railway Hub', domainType: 'RAILWAY' },
  }),
}));

vi.mock('../services/janSignalApi', () => ({
  janSignalApi: {
    listConflicts: vi.fn().mockResolvedValue({
      items: [
        {
          reconciliationId: 'rec-12855',
          status: 'PENDING',
          matchOutcome: 'CORRECTION_CANDIDATE',
          resolutionType: null,
          selectedAnnouncementId: 'ann-1',
          selectedVersion: 2,
          expectedPublicationRevision: 1,
          candidateAnnouncementIds: ['ann-1'],
          createdAt: '2026-12-19T10:00:00Z',
          resolvedAt: null,
        },
      ],
      nextCursor: null,
    }),
    getConflictComparison: vi.fn().mockResolvedValue({
      reconciliationId: 'rec-12855',
      status: 'PENDING',
      matchOutcome: 'CORRECTION_CANDIDATE',
      expectedPublicationRevision: 1,
      authoritativePublication: {
        announcementId: 'ann-1',
        category: 'GENERAL',
        title: 'Train 12855 Arrival',
        message: 'Train 12855 at Platform 2.',
        location: 'Platform 2',
        scheduledTime: null,
        requiredAction: null,
        priority: 'NORMAL',
        language: 'en',
        publishedVersionNumber: 1,
        publicationRevision: 1,
        domainAttributes: {},
        publishedAt: '2026-12-19T09:50:00Z',
        expiresAt: null,
      },
      candidateVersion: {
        announcementId: 'ann-1',
        versionNumber: 2,
        draftRevision: 1,
        category: 'PLATFORM_CHANGE',
        subjectReference: { subjectType: 'TRAIN', subjectIdentifier: '12855', occurrenceKey: 'DEMO-001', displayLabel: 'TRAIN 12855' },
        content: {
          title: 'Train 12855 Platform Change',
          message: 'Train 12855 will now arrive at Platform 4.',
          location: 'Platform 4',
          scheduledTime: null,
          requiredAction: 'Proceed to Platform 4',
          priority: 'HIGH',
          language: 'en',
          domainAttributes: {},
          expiresAt: null,
        },
        contentFingerprint: 'fp-v2',
        verificationStatus: 'VERIFIED',
        publicationStatus: 'NOT_PUBLISHED',
        createdAt: '2026-12-19T10:00:00Z',
      },
      fieldDifferences: [
        { field: 'location', currentValue: 'Platform 2', candidateValue: 'Platform 4', differenceType: 'CHANGED', requiresReview: true },
      ],
    }),
  },
}));

describe('ReconciliationPage', () => {
  it('displays side-by-side comparison and requires explicit confirmation dialog', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <ReconciliationPage />
      </QueryClientProvider>,
    );

    expect(await screen.findByText('rec-12855')).toBeTruthy();
    expect((await screen.findAllByText('Platform 2')).length).toBeGreaterThan(0);
    expect((await screen.findAllByText('Platform 4')).length).toBeGreaterThan(0);
    expect(await screen.findByText('CHANGED')).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: /approve supersession/i }));
    expect(screen.getByRole('dialog')).toBeTruthy();
    expect(screen.getByText(/Confirm Decision: APPROVE_SUPERSESSION/i)).toBeTruthy();
  });
});
