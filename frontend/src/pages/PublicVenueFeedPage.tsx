import { useEffect, useMemo, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  Contrast,
  Radio,
  RefreshCw,
  Search,
  Type,
  Wifi,
  WifiOff,
} from 'lucide-react';
import { janSignalApi } from '../services/janSignalApi';
import { LanguageSelector } from '../components/LanguageSelector';
import { PublicAnnouncementCard } from '../components/PublicAnnouncementCard';
import { getLanguageByCode, getStoredPublicLanguage, storePublicLanguage } from '../lib/languages';
import { usePublicFeedEvents } from '../features/public/usePublicFeedEvents';
import { loadPublicFeedCache, savePublicFeedCache } from '../features/public/publicFeedCache';
import type { AnnouncementCategory, AnnouncementPriority } from '../types/api';

const LARGE_TEXT_KEY = 'jansignal_a11y_large_text';
const HIGH_CONTRAST_KEY = 'jansignal_a11y_high_contrast';

const CATEGORIES: Array<'ALL' | AnnouncementCategory> = [
  'ALL',
  'GENERAL',
  'PLATFORM_CHANGE',
  'GATE_CHANGE',
  'DELAY',
  'SCHEDULE_UPDATE',
  'CANCELLATION',
  'SAFETY_ADVISORY',
  'QUEUE_UPDATE',
];
const PRIORITIES: Array<'ALL' | AnnouncementPriority> = ['ALL', 'CRITICAL', 'HIGH', 'NORMAL', 'LOW'];

function readBoolPref(key: string): boolean {
  try {
    return localStorage.getItem(key) === 'true';
  } catch {
    return false;
  }
}

export function PublicVenueFeedPage() {
  const { publicVenueId = 'dev-rail-hub' } = useParams();
  const [lang, setLang] = useState<string>(() => getStoredPublicLanguage());
  const [largeText, setLargeText] = useState<boolean>(() => readBoolPref(LARGE_TEXT_KEY));
  const [highContrast, setHighContrast] = useState<boolean>(() => readBoolPref(HIGH_CONTRAST_KEY));
  const [searchQuery, setSearchQuery] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | AnnouncementCategory>('ALL');
  const [priorityFilter, setPriorityFilter] = useState<'ALL' | AnnouncementPriority>('ALL');

  const selectedLanguage = getLanguageByCode(lang);
  const { connectionState } = usePublicFeedEvents(publicVenueId, Boolean(publicVenueId));

  const handleLanguageChange = (nextCode: string) => {
    setLang(nextCode);
    storePublicLanguage(nextCode);
  };

  const toggleLargeText = () => {
    setLargeText((prev) => {
      const next = !prev;
      try {
        localStorage.setItem(LARGE_TEXT_KEY, String(next));
      } catch {
        // ignore
      }
      return next;
    });
  };

  const toggleHighContrast = () => {
    setHighContrast((prev) => {
      const next = !prev;
      try {
        localStorage.setItem(HIGH_CONTRAST_KEY, String(next));
      } catch {
        // ignore
      }
      return next;
    });
  };

  const venueQuery = useQuery({
    queryKey: ['public-venue', publicVenueId],
    queryFn: () => janSignalApi.getPublicVenue(publicVenueId),
  });

  const feedQuery = useQuery({
    queryKey: ['public-feed', publicVenueId, lang],
    queryFn: () => janSignalApi.getPublicFeed(publicVenueId, lang),
    refetchInterval: connectionState === 'connected' ? 30_000 : 12_000,
  });

  useEffect(() => {
    if (feedQuery.data?.items) {
      savePublicFeedCache(publicVenueId, lang, feedQuery.data.items);
    }
  }, [feedQuery.data?.items, publicVenueId, lang]);

  const cachedFallback = useMemo(
    () => (feedQuery.isError || connectionState === 'offline' ? loadPublicFeedCache(publicVenueId) : null),
    [feedQuery.isError, connectionState, publicVenueId],
  );

  const isUsingOfflineCache = Boolean(
    (feedQuery.isError || connectionState === 'offline') && cachedFallback && !feedQuery.data,
  );
  const rawItems = feedQuery.data?.items ?? cachedFallback?.items ?? [];

  const filteredItems = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return rawItems.filter((item) => {
      if (categoryFilter !== 'ALL' && item.category !== categoryFilter) return false;
      if (priorityFilter !== 'ALL' && item.priority !== priorityFilter) return false;
      if (!q) return true;
      return (
        item.title.toLowerCase().includes(q) ||
        item.message.toLowerCase().includes(q) ||
        (item.location ?? '').toLowerCase().includes(q) ||
        item.announcementId.toLowerCase().includes(q) ||
        Object.values(item.domainAttributes ?? {}).some((v) => String(v).toLowerCase().includes(q))
      );
    });
  }, [rawItems, categoryFilter, priorityFilter, searchQuery]);

  const urgentItems = filteredItems.filter((i) => i.priority === 'CRITICAL' || i.priority === 'HIGH');
  const standardItems = filteredItems.filter((i) => i.priority !== 'CRITICAL' && i.priority !== 'HIGH');

  const connectionLabel =
    connectionState === 'connected'
      ? 'Live Updates Connected'
      : connectionState === 'offline'
        ? 'Offline'
        : connectionState === 'reconnecting'
          ? 'Reconnecting…'
          : 'Connecting…';

  return (
    <div
      className={`min-h-screen transition-colors ${
        highContrast ? 'bg-black text-white' : 'bg-[#F8FAFC] text-[#0F172A]'
      }`}
    >
      <a
        href="#public-feed-main"
        className="sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-50 rounded-lg bg-[#0D9488] px-3 py-2 text-xs font-semibold text-white"
      >
        Skip to announcements
      </a>

      <header className={highContrast ? 'bg-black border-b border-yellow-400' : 'bg-white border-b border-slate-200'}>
        <div className="max-w-3xl mx-auto px-4 py-4 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <Radio className={highContrast ? 'h-5 w-5 text-yellow-400' : 'h-5 w-5 text-[#0D9488]'} aria-hidden="true" />
            <div>
              <h1 className="font-bold text-lg leading-tight">
                {venueQuery.data?.venueName ?? publicVenueId}
              </h1>
              <div className={`flex flex-wrap items-center gap-2 text-xs ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
                <span>JanSignal Verified Public Feed ({venueQuery.data?.domainType ?? 'VENUE'})</span>
                <span>·</span>
                <span className="inline-flex items-center gap-1 font-medium">
                  {connectionState === 'offline' ? (
                    <WifiOff className="h-3 w-3" aria-hidden="true" />
                  ) : (
                    <Wifi className="h-3 w-3" aria-hidden="true" />
                  )}
                  {connectionLabel}
                </span>
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <LanguageSelector
              value={lang}
              onChange={handleLanguageChange}
              highContrast={highContrast}
              label="Select display language"
            />
            <button
              type="button"
              aria-pressed={largeText}
              onClick={toggleLargeText}
              className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold border ${
                highContrast
                  ? 'border-yellow-400 text-yellow-300 bg-black'
                  : largeText
                    ? 'border-[#0D9488] text-[#0D9488] bg-teal-50'
                    : 'border-slate-300 text-[#0F172A] bg-white'
              }`}
            >
              <Type className="h-3.5 w-3.5" aria-hidden="true" />
              Large Text
            </button>
            <button
              type="button"
              aria-pressed={highContrast}
              onClick={toggleHighContrast}
              className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold border ${
                highContrast
                  ? 'border-yellow-400 text-yellow-300 bg-black'
                  : 'border-slate-300 text-[#0F172A] bg-white'
              }`}
            >
              <Contrast className="h-3.5 w-3.5" aria-hidden="true" />
              High Contrast
            </button>
            <button
              type="button"
              onClick={() => void feedQuery.refetch()}
              aria-label="Refresh public announcements"
              className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold border ${
                highContrast
                  ? 'border-yellow-400 text-yellow-300 bg-black'
                  : 'border-slate-300 text-[#0F172A] bg-white'
              }`}
            >
              <RefreshCw className={`h-3.5 w-3.5 ${feedQuery.isFetching ? 'animate-spin' : ''}`} aria-hidden="true" />
            </button>
          </div>
        </div>
      </header>

      <main
        id="public-feed-main"
        className="max-w-3xl mx-auto px-4 py-6 space-y-4"
        lang={selectedLanguage.code}
        dir={selectedLanguage.direction}
      >
        {(isUsingOfflineCache || connectionState === 'offline') && (
          <div
            role="alert"
            dir="ltr"
            lang="en"
            className="rounded-xl border border-amber-400 bg-amber-50 p-4 text-xs font-semibold text-amber-900 space-y-1"
          >
            <p>OFFLINE — Information may be outdated. Confirm important instructions with venue staff.</p>
            {cachedFallback?.syncedAt && (
              <p className="font-normal">
                Last successful synchronization: {new Date(cachedFallback.syncedAt).toLocaleString()}
              </p>
            )}
          </div>
        )}

        {venueQuery.isError && !isUsingOfflineCache && (
          <div role="alert" dir="ltr" lang="en" className="rounded-xl border border-red-300 bg-red-50 p-4 text-sm text-[#DC2626]">
            Public venue "{publicVenueId}" could not be loaded.
          </div>
        )}

        <section aria-label="Search and filter announcements" dir="ltr" lang="en" className="flex flex-wrap gap-2">
          <div className="relative flex-1 min-w-[200px]">
            <Search className="h-3.5 w-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" aria-hidden="true" />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search train, flight, location, message…"
              aria-label="Search public announcements"
              className={`w-full rounded-lg border pl-8 pr-3 py-1.5 text-xs ${
                highContrast ? 'bg-black border-yellow-400 text-white' : 'bg-white border-slate-300 text-[#0F172A]'
              }`}
            />
          </div>
          <select
            aria-label="Filter by category"
            value={categoryFilter}
            onChange={(e) => setCategoryFilter(e.target.value as 'ALL' | AnnouncementCategory)}
            className={`rounded-lg border px-2.5 py-1.5 text-xs ${
              highContrast ? 'bg-black border-yellow-400 text-white' : 'bg-white border-slate-300 text-[#0F172A]'
            }`}
          >
            {CATEGORIES.map((c) => <option key={c} value={c}>{c === 'ALL' ? 'All Categories' : c}</option>)}
          </select>
          <select
            aria-label="Filter by priority"
            value={priorityFilter}
            onChange={(e) => setPriorityFilter(e.target.value as 'ALL' | AnnouncementPriority)}
            className={`rounded-lg border px-2.5 py-1.5 text-xs ${
              highContrast ? 'bg-black border-yellow-400 text-white' : 'bg-white border-slate-300 text-[#0F172A]'
            }`}
          >
            {PRIORITIES.map((p) => <option key={p} value={p}>{p === 'ALL' ? 'All Priorities' : p}</option>)}
          </select>
          {(searchQuery || categoryFilter !== 'ALL' || priorityFilter !== 'ALL') && (
            <button
              type="button"
              onClick={() => {
                setSearchQuery('');
                setCategoryFilter('ALL');
                setPriorityFilter('ALL');
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-700"
            >
              Clear
            </button>
          )}
        </section>

        <div className="flex flex-wrap items-center justify-between text-xs opacity-80" dir="ltr" lang="en" aria-live="polite">
          <span>
            Showing <strong>{filteredItems.length}</strong> of {rawItems.length} loaded verified announcements
          </span>
          {feedQuery.dataUpdatedAt > 0 && (
            <span>Last refreshed: {new Date(feedQuery.dataUpdatedAt).toLocaleTimeString()}</span>
          )}
        </div>

        {feedQuery.isLoading && rawItems.length === 0 ? (
          <p className="text-sm">Loading verified announcements…</p>
        ) : filteredItems.length === 0 ? (
          <div className={`rounded-xl border p-8 text-center text-sm ${highContrast ? 'border-yellow-400' : 'bg-white border-slate-200 text-slate-600'}`}>
            No active verified announcements match your current view.
          </div>
        ) : (
          <div className="space-y-4">
            {urgentItems.length > 0 && (
              <section aria-label="Important announcements" className="space-y-3">
                <h2 className={`text-xs font-bold uppercase tracking-wider ${highContrast ? 'text-yellow-300' : 'text-[#DC2626]'}`}>
                  Important Announcements ({urgentItems.length})
                </h2>
                {urgentItems.map((item) => (
                  <PublicAnnouncementCard
                    key={`${item.announcementId}-v${item.publishedVersionNumber}`}
                    publicVenueId={publicVenueId}
                    item={item}
                    requestedLang={lang}
                    largeText={largeText}
                    highContrast={highContrast}
                  />
                ))}
              </section>
            )}

            {standardItems.length > 0 && (
              <section aria-label="Current verified announcements" className="space-y-3">
                {urgentItems.length > 0 && (
                  <h2 className={`text-xs font-bold uppercase tracking-wider ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
                    Current Announcements ({standardItems.length})
                  </h2>
                )}
                {standardItems.map((item) => (
                  <PublicAnnouncementCard
                    key={`${item.announcementId}-v${item.publishedVersionNumber}`}
                    publicVenueId={publicVenueId}
                    item={item}
                    requestedLang={lang}
                    largeText={largeText}
                    highContrast={highContrast}
                  />
                ))}
              </section>
            )}
          </div>
        )}

        <footer className="pt-4 text-center space-y-1" dir="ltr" lang="en">
          <p className={`text-[11px] ${highContrast ? 'text-yellow-200/80' : 'text-slate-400'}`}>
            Simulated venue demonstration feed · Verified announcements only
          </p>
          <Link to="/" className={`text-xs underline ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
            JanSignal — Every Voice. Every Language. Every Person.
          </Link>
        </footer>
      </main>
    </div>
  );
}
