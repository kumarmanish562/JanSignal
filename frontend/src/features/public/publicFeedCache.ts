import type { PublicAnnouncementResponse } from '../../types/api';

const CACHE_PREFIX = 'jansignal_public_cache:';

export interface CachedPublicFeed {
  syncedAt: string;
  lang: string;
  items: PublicAnnouncementResponse[];
}

export function savePublicFeedCache(
  publicVenueId: string,
  lang: string,
  items: PublicAnnouncementResponse[],
): void {
  try {
    const payload: CachedPublicFeed = {
      syncedAt: new Date().toISOString(),
      lang,
      items,
    };
    localStorage.setItem(`${CACHE_PREFIX}${publicVenueId}`, JSON.stringify(payload));
  } catch {
    // ignore storage quota errors
  }
}

export function loadPublicFeedCache(publicVenueId: string): CachedPublicFeed | null {
  try {
    const raw = localStorage.getItem(`${CACHE_PREFIX}${publicVenueId}`);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as CachedPublicFeed;
    const now = Date.now();
    const activeItems = (parsed.items ?? []).filter((item) => {
      if (!item.expiresAt) return true;
      const exp = Date.parse(item.expiresAt);
      return Number.isNaN(exp) || exp > now;
    });
    return { ...parsed, items: activeItems };
  } catch {
    return null;
  }
}
