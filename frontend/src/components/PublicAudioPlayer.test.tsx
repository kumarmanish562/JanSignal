import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { PublicAudioPlayer } from './PublicAudioPlayer';

afterEach(() => cleanup());

vi.mock('../services/janSignalApi', () => ({
  janSignalApi: {
    getPublicAudioStatus: vi.fn().mockResolvedValue({
      announcementId: 'ann-1',
      versionNumber: 2,
      language: 'hi',
      voiceId: 'Kajal',
      engine: 'neural',
      status: 'READY',
      failureReason: null,
      updatedAt: '2026-12-19T12:00:00Z',
    }),
    getPublicAudioUrl: vi.fn().mockReturnValue('http://localhost:8080/api/v1/public/venues/demo-rail-hub/announcements/ann-1/audio?lang=hi'),
  },
}));

describe('PublicAudioPlayer', () => {
  it('renders accessible playback controls when audio is READY', async () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <PublicAudioPlayer publicVenueId="demo-rail-hub" announcementId="ann-1" versionNumber={2} lang="hi" />
      </QueryClientProvider>,
    );

    expect(await screen.findByRole('button', { name: /listen to announcement/i })).toBeTruthy();
    expect(screen.getByRole('button', { name: /restart announcement audio/i })).toBeTruthy();
    expect(screen.getByRole('button', { name: /change audio playback speed/i })).toBeTruthy();
  });

  it('displays unsupported voice message for Tamil without playback buttons', () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={qc}>
        <PublicAudioPlayer publicVenueId="demo-rail-hub" announcementId="ann-1" versionNumber={2} lang="ta" />
      </QueryClientProvider>,
    );

    expect(screen.getByText(/audio playback is not supported for tamil/i)).toBeTruthy();
    expect(screen.queryByRole('button', { name: /listen to announcement/i })).toBeNull();
  });
});
