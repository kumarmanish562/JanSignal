import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Contrast, MapPin, Radio, RefreshCw, Type } from 'lucide-react';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import { LanguageSelector } from '../components/LanguageSelector';
import { getLanguageByCode, getStoredPublicLanguage, storePublicLanguage } from '../lib/languages';

export function PublicVenueFeedPage() {
  const { publicVenueId = 'dev-rail-hub' } = useParams();
  const [lang, setLang] = useState<string>(() => getStoredPublicLanguage());
  const [largeText, setLargeText] = useState(false);
  const [highContrast, setHighContrast] = useState(false);

  const selectedLanguage = getLanguageByCode(lang);

  const handleLanguageChange = (nextCode: string) => {
    setLang(nextCode);
    storePublicLanguage(nextCode);
  };

  const venueQuery = useQuery({
    queryKey: ['public-venue', publicVenueId],
    queryFn: () => janSignalApi.getPublicVenue(publicVenueId),
  });

  const feedQuery = useQuery({
    queryKey: ['public-feed', publicVenueId, lang],
    queryFn: () => janSignalApi.getPublicFeed(publicVenueId, lang),
    refetchInterval: 15_000,
  });

  const items = feedQuery.data?.items ?? [];

  return (
    <div
      className={`min-h-screen transition-colors ${
        highContrast ? 'bg-black text-white' : 'bg-[#F8FAFC] text-[#0F172A]'
      }`}
    >
      <header className={highContrast ? 'bg-black border-b border-yellow-400' : 'bg-white border-b border-slate-200'}>
        <div className="max-w-3xl mx-auto px-4 py-4 flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Radio className={highContrast ? 'h-5 w-5 text-yellow-400' : 'h-5 w-5 text-[#0D9488]'} aria-hidden="true" />
            <div>
              <h1 className="font-bold text-lg leading-tight">
                {venueQuery.data?.venueName ?? publicVenueId}
              </h1>
              <p className={`text-xs ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
                JanSignal Verified Public Feed ({venueQuery.data?.domainType ?? 'VENUE'})
              </p>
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
              onClick={() => setLargeText((v) => !v)}
              className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold border ${
                highContrast
                  ? 'border-yellow-400 text-yellow-300'
                  : 'border-slate-300 text-[#0F172A] bg-white'
              }`}
            >
              <Type className="h-3.5 w-3.5" aria-hidden="true" />
              Large Text
            </button>
            <button
              type="button"
              aria-pressed={highContrast}
              onClick={() => setHighContrast((v) => !v)}
              className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold border ${
                highContrast
                  ? 'border-yellow-400 text-yellow-300'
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
                  ? 'border-yellow-400 text-yellow-300'
                  : 'border-slate-300 text-[#0F172A] bg-white'
              }`}
            >
              <RefreshCw className={`h-3.5 w-3.5 ${feedQuery.isFetching ? 'animate-spin' : ''}`} aria-hidden="true" />
            </button>
          </div>
        </div>
      </header>

      <main
        className="max-w-3xl mx-auto px-4 py-6 space-y-4"
        aria-live="polite"
        lang={selectedLanguage.code}
        dir={selectedLanguage.direction}
      >
        {venueQuery.isError && (
          <div role="alert" className="rounded-xl border border-red-300 bg-red-50 p-4 text-sm text-[#DC2626]">
            Public venue "{publicVenueId}" could not be loaded.
          </div>
        )}

        {feedQuery.isLoading ? (
          <p className="text-sm">Loading verified announcements…</p>
        ) : items.length === 0 ? (
          <div className={`rounded-xl border p-8 text-center text-sm ${highContrast ? 'border-yellow-400' : 'bg-white border-slate-200 text-slate-600'}`}>
            No active verified announcements for this venue right now.
          </div>
        ) : (
          items.map((item) => (
            <article
              key={`${item.announcementId}-v${item.publishedVersionNumber}`}
              className={`rounded-xl border p-5 space-y-3 ${
                highContrast ? 'bg-black border-yellow-400 text-white' : 'bg-white border-slate-200 shadow-sm'
              }`}
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <StatusBadge label={item.priority} tone={toneForStatus(item.priority)} />
                  <StatusBadge label={item.category} tone="teal" />
                </div>
                <span className={`text-xs ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
                  v{item.publishedVersionNumber} · {new Date(item.publishedAt).toLocaleTimeString()}
                </span>
              </div>

              <h2 className={`font-bold ${largeText ? 'text-2xl' : 'text-lg'}`}>{item.title}</h2>
              <p className={largeText ? 'text-lg leading-relaxed' : 'text-sm leading-relaxed'}>{item.message}</p>

              {lang !== 'en' && item.language !== lang && (
                <p
                  dir="ltr"
                  lang="en"
                  className={`text-xs italic ${highContrast ? 'text-yellow-300' : 'text-[#D97706]'}`}
                >
                  {selectedLanguage.englishName} ({selectedLanguage.nativeName}) translation is currently UNAVAILABLE for this version; displaying verified source announcement ({item.language.toUpperCase()}).
                </p>
              )}

              <div className={`flex flex-wrap gap-4 pt-1 ${largeText ? 'text-base' : 'text-xs'}`}>
                {item.location && (
                  <span className="inline-flex items-center gap-1 font-semibold">
                    <MapPin className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
                    {item.location}
                  </span>
                )}
                {item.requiredAction && <span>Action: <strong>{item.requiredAction}</strong></span>}
              </div>
            </article>
          ))
        )}

        <div className="pt-4 text-center">
          <Link to="/" className={`text-xs underline ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
            JanSignal — Every Voice. Every Language. Every Person.
          </Link>
        </div>
      </main>
    </div>
  );
}
