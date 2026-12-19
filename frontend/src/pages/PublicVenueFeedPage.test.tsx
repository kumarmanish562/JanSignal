import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { PublicVenueFeedPage } from './PublicVenueFeedPage';
import { loadPublicFeedCache, savePublicFeedCache } from '../features/public/publicFeedCache';

vi.mock('../services/janSignalApi', () => ({
  janSignalApi: {
    getPublicVenue: vi.fn().mockResolvedValue({
      venueName: 'Simulated Central Railway Hub',
      domainType: 'RAILWAY',
      qrSlug: 'demo-rail-hub',
      supportedLanguages: ['en', 'hi', 'ur'],
    }),
    getPublicFeed: vi.fn().mockResolvedValue({
      items: [
        {
          announcementId: 'ann-1',
          category: 'PLATFORM_CHANGE',
          title: 'Train 12855 Platform Change',
          message: 'Train 12855 will now arrive at Platform 4.',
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
        {
          announcementId: 'ann-2',
          category: 'GENERAL',
          title: 'Waiting Hall Open',
          message: 'North waiting hall is open.',
          location: 'North Hall',
          scheduledTime: null,
          requiredAction: null,
          priority: 'NORMAL',
          language: 'en',
          publishedVersionNumber: 1,
          publicationRevision: 1,
          domainAttributes: {},
          publishedAt: '2026-12-19T09:00:00Z',
          expiresAt: null,
        },
      ],
      nextCursor: null,
    }),
  },
}));

describe('PublicVenueFeedPage and offline cache', () => {
  it('filters announcements by search and renders Urdu RTL', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <MemoryRouter initialEntries={['/venue/demo-rail-hub']}>
          <Routes>
            <Route path="/venue/:publicVenueId" element={<PublicVenueFeedPage />} />
          </Routes>
        </MemoryRouter>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('Train 12855 Platform Change')).toBeTruthy();
    expect(screen.getByText('Updated operational information')).toBeTruthy();

    const search = screen.getByRole('searchbox', { name: /search public announcements/i });
    fireEvent.change(search, { target: { value: '12855' } });
    expect(screen.getByText('Train 12855 Platform Change')).toBeTruthy();
    expect(screen.queryByText('Waiting Hall Open')).toBeNull();

    // Switch to Urdu and verify RTL
    fireEvent.click(screen.getByRole('button', { name: /select display language/i }));
    fireEvent.click(screen.getByText('اردو'));
    const main = document.getElementById('public-feed-main');
    expect(main?.getAttribute('lang')).toBe('ur');
    expect(main?.getAttribute('dir')).toBe('rtl');
  });

  it('filters out expired cached announcements on offline load', () => {
    savePublicFeedCache('demo-rail-hub', 'en', [
      {
        announcementId: 'expired-1',
        category: 'GENERAL',
        title: 'Expired',
        message: 'Old',
        location: null,
        scheduledTime: null,
        requiredAction: null,
        priority: 'NORMAL',
        language: 'en',
        publishedVersionNumber: 1,
        publicationRevision: 1,
        domainAttributes: {},
        publishedAt: '2020-01-01T00:00:00Z',
        expiresAt: '2020-01-02T00:00:00Z',
      },
    ]);
    const loaded = loadPublicFeedCache('demo-rail-hub');
    expect(loaded?.items).toHaveLength(0);
  });
});
