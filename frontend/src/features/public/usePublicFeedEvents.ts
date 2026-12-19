import { useEffect, useRef, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { env } from '../../lib/env';

export type SseConnectionState = 'connecting' | 'connected' | 'reconnecting' | 'offline';

export function usePublicFeedEvents(publicVenueId: string, enabled = true) {
  const queryClient = useQueryClient();
  const [connectionState, setConnectionState] = useState<SseConnectionState>(() =>
    typeof navigator !== 'undefined' && navigator.onLine === false ? 'offline' : 'connecting',
  );
  const [lastEventAt, setLastEventAt] = useState<string | null>(null);
  const retryTimerRef = useRef<number | null>(null);

  useEffect(() => {
    if (!enabled || !publicVenueId) {
      return;
    }

    let cancelled = false;
    let source: EventSource | null = null;
    let attempt = 0;

    const clearRetry = () => {
      if (retryTimerRef.current !== null) {
        window.clearTimeout(retryTimerRef.current);
        retryTimerRef.current = null;
      }
    };

    const closeSource = () => {
      if (source) {
        source.close();
        source = null;
      }
    };

    const connect = () => {
      if (cancelled) return;
      if (typeof navigator !== 'undefined' && navigator.onLine === false) {
        setConnectionState('offline');
        return;
      }
      if (typeof EventSource === 'undefined') {
        setConnectionState('reconnecting');
        return;
      }

      closeSource();
      setConnectionState(attempt === 0 ? 'connecting' : 'reconnecting');

      const url = `${env.apiBaseUrl}/api/v1/public/venues/${encodeURIComponent(publicVenueId)}/events`;
      const es = new EventSource(url);
      source = es;

      es.addEventListener('connected', () => {
        if (cancelled) return;
        attempt = 0;
        setConnectionState('connected');
      });

      es.addEventListener('heartbeat', () => {
        if (cancelled) return;
        setConnectionState('connected');
      });

      es.addEventListener('feed-updated', () => {
        if (cancelled) return;
        setLastEventAt(new Date().toISOString());
        void queryClient.invalidateQueries({ queryKey: ['public-feed', publicVenueId] });
        void queryClient.invalidateQueries({ queryKey: ['public-announcement', publicVenueId] });
      });

      es.onopen = () => {
        if (cancelled) return;
        attempt = 0;
        setConnectionState('connected');
      };

      es.onerror = () => {
        if (cancelled) return;
        closeSource();
        if (typeof navigator !== 'undefined' && navigator.onLine === false) {
          setConnectionState('offline');
          return;
        }
        setConnectionState('reconnecting');
        const delayMs = Math.min(30_000, 2000 * Math.pow(2, attempt));
        attempt = Math.min(attempt + 1, 4);
        clearRetry();
        retryTimerRef.current = window.setTimeout(connect, delayMs);
      };
    };

    const handleOffline = () => {
      clearRetry();
      closeSource();
      setConnectionState('offline');
    };

    const handleOnline = () => {
      attempt = 0;
      connect();
      void queryClient.invalidateQueries({ queryKey: ['public-feed', publicVenueId] });
    };

    window.addEventListener('offline', handleOffline);
    window.addEventListener('online', handleOnline);
    connect();

    return () => {
      cancelled = true;
      clearRetry();
      closeSource();
      window.removeEventListener('offline', handleOffline);
      window.removeEventListener('online', handleOnline);
    };
  }, [enabled, publicVenueId, queryClient]);

  return { connectionState, lastEventAt };
}
