import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { ArrowLeft, Clock, Copy, MapPin, Radio, Share2 } from 'lucide-react';
import { janSignalApi } from '../services/janSignalApi';
import { LanguageSelector } from '../components/LanguageSelector';
import { PublicAudioPlayer } from '../components/PublicAudioPlayer';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import { getLanguageByCode, getStoredPublicLanguage, storePublicLanguage } from '../lib/languages';
import { usePublicFeedEvents } from '../features/public/usePublicFeedEvents';

export function PublicAnnouncementDetailPage() {
  const { publicVenueId = 'demo-rail-hub', announcementId = '' } = useParams();
  const [lang, setLang] = useState<string>(() => getStoredPublicLanguage());
  const [copied, setCopied] = useState(false);

  const selectedLanguage = getLanguageByCode(lang);
  usePublicFeedEvents(publicVenueId, Boolean(publicVenueId));

  const venueQuery = useQuery({
    queryKey: ['public-venue', publicVenueId],
    queryFn: () => janSignalApi.getPublicVenue(publicVenueId),
  });

  const detailQuery = useQuery({
    queryKey: ['public-announcement', publicVenueId, announcementId, lang],
    queryFn: () => janSignalApi.getPublicAnnouncement(publicVenueId, announcementId, lang),
    enabled: Boolean(publicVenueId && announcementId),
  });

  const handleLanguageChange = (nextCode: string) => {
    setLang(nextCode);
    storePublicLanguage(nextCode);
  };

  const handleShare = async () => {
    const shareUrl = window.location.href;
    if (navigator.share) {
      try {
        await navigator.share({
          title: detailQuery.data?.title ?? 'JanSignal Announcement',
          text: detailQuery.data?.message ?? '',
          url: shareUrl,
        });
        return;
      } catch {
        // fallback to clipboard
      }
    }
    void navigator.clipboard?.writeText(shareUrl);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  const item = detailQuery.data;

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-[#0F172A]">
      <header className="bg-white border-b border-slate-200">
        <div className="max-w-3xl mx-auto px-4 py-4 flex flex-wrap items-center justify-between gap-3">
          <Link
            to={`/venue/${encodeURIComponent(publicVenueId)}`}
            className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#0D9488] hover:underline"
          >
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            Back to {venueQuery.data?.venueName ?? publicVenueId}
          </Link>
          <LanguageSelector value={lang} onChange={handleLanguageChange} label="Select display language" />
        </div>
      </header>

      <main className="max-w-3xl mx-auto px-4 py-6 space-y-4" lang={selectedLanguage.code} dir={selectedLanguage.direction}>
        {detailQuery.isLoading ? (
          <p className="text-sm text-slate-600">Loading verified announcement…</p>
        ) : detailQuery.isError || !item ? (
          <div role="alert" className="bg-white rounded-xl border border-red-200 p-6 space-y-2 text-center">
            <h1 className="font-bold text-lg text-[#DC2626]">Announcement Not Active</h1>
            <p className="text-sm text-slate-600">
              This announcement may have been superseded, expired, withdrawn, or is unavailable at this venue.
            </p>
            <Link
              to={`/venue/${encodeURIComponent(publicVenueId)}`}
              className="inline-block rounded-lg bg-[#0D9488] px-4 py-2 text-xs font-semibold text-white"
            >
              View Current Venue Feed
            </Link>
          </div>
        ) : (
          <article className="bg-white rounded-2xl border border-slate-200 p-6 space-y-4 shadow-xs">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <Radio className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
                <StatusBadge label={item.priority} tone={toneForStatus(item.priority)} />
                <StatusBadge label={item.category} tone="teal" />
                <StatusBadge label={`v${item.publishedVersionNumber} CURRENT`} tone="success" />
              </div>
              <span className="text-xs text-slate-500">
                Published {new Date(item.publishedAt).toLocaleString()}
              </span>
            </div>

            <h1 className="text-2xl font-bold text-[#0F172A]">{item.title}</h1>
            <p className="text-base leading-relaxed text-slate-800">{item.message}</p>

            {lang !== 'en' && item.language.toLowerCase() !== lang.toLowerCase() && (
              <p dir="ltr" lang="en" className="text-xs italic text-[#D97706]">
                {selectedLanguage.englishName} ({selectedLanguage.nativeName}) translation is UNAVAILABLE for v{item.publishedVersionNumber}; showing verified source ({item.language.toUpperCase()}).
              </p>
            )}

            <div className="flex flex-wrap gap-4 pt-2 text-sm text-slate-700 border-t border-slate-100">
              {item.location && (
                <span className="inline-flex items-center gap-1.5 font-semibold">
                  <MapPin className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
                  {item.location}
                </span>
              )}
              {item.scheduledTime && (
                <span className="inline-flex items-center gap-1.5">
                  <Clock className="h-4 w-4 text-slate-400" aria-hidden="true" />
                  {item.scheduledTime}
                </span>
              )}
              {item.requiredAction && (
                <span>
                  Required Action: <strong>{item.requiredAction}</strong>
                </span>
              )}
            </div>

            <div className="flex flex-wrap gap-2 pt-2" dir="ltr" lang="en">
              <button
                type="button"
                onClick={() => void handleShare()}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3.5 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
              >
                {copied ? <Copy className="h-3.5 w-3.5 text-[#16A34A]" /> : <Share2 className="h-3.5 w-3.5 text-[#0D9488]" />}
                {copied ? 'Link Copied' : 'Share / Copy Link'}
              </button>
            </div>

            <PublicAudioPlayer
              publicVenueId={publicVenueId}
              announcementId={item.announcementId}
              versionNumber={item.publishedVersionNumber}
              lang={lang}
            />
          </article>
        )}
      </main>
    </div>
  );
}
