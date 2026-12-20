import { afterEach, describe, it, expect, vi, beforeEach } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { LandingPage } from './pages/LandingPage';
import { PublicVenueFeedPage } from './pages/PublicVenueFeedPage';
import { janSignalApi } from './services/janSignalApi';

describe('JanSignal Frontend MVP', () => {
  afterEach(() => {
    cleanup();
  });

  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('renders LandingPage with tagline and six domains', () => {
    render(
      <MemoryRouter>
        <LandingPage />
      </MemoryRouter>,
    );
    expect(screen.getByText(/Every Voice\. Every Language\. Every Person\./i)).toBeTruthy();
    expect(screen.getByText('Railway')).toBeTruthy();
    expect(screen.getByText('Airport')).toBeTruthy();
    expect(screen.getByText('Hospital')).toBeTruthy();
    expect(screen.getByText('University')).toBeTruthy();
    expect(screen.getByText('Wedding')).toBeTruthy();
    expect(screen.getByText('Festival')).toBeTruthy();
  });

  it('renders PublicVenueFeedPage with verified announcement and accessibility controls', async () => {
    vi.spyOn(janSignalApi, 'getPublicVenue').mockResolvedValue({
      venueName: 'JanSignal Dev Rail Hub',
      domainType: 'RAILWAY',
      qrSlug: 'dev-rail-hub',
      supportedLanguages: ['en', 'hi'],
    });
    vi.spyOn(janSignalApi, 'getPublicFeed').mockResolvedValue({
      items: [
        {
          announcementId: 'ann-1',
          category: 'PLATFORM_CHANGE',
          title: 'Train 12855 Platform Update',
          message: 'Train 12855 will arrive at Platform 4.',
          location: 'Platform 4',
          scheduledTime: null,
          requiredAction: 'Proceed to Platform 4',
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
    });

    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter initialEntries={['/venue/dev-rail-hub']}>
          <Routes>
            <Route path="/venue/:publicVenueId" element={<PublicVenueFeedPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('Train 12855 Platform Update')).toBeTruthy();
    expect(screen.getByText('Platform 4')).toBeTruthy();
    expect(screen.getByText('Large Text')).toBeTruthy();
    expect(screen.getByText('High Contrast')).toBeTruthy();
  });
});
