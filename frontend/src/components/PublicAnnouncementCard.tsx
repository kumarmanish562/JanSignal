import { Link } from 'react-router-dom';
import { ArrowRight, Clock, MapPin, RefreshCw } from 'lucide-react';
import { StatusBadge, toneForStatus } from './StatusBadge';
import { PublicAudioPlayer } from './PublicAudioPlayer';
import { getLanguageByCode } from '../lib/languages';
import type { PublicAnnouncementResponse } from '../types/api';

interface PublicAnnouncementCardProps {
  publicVenueId: string;
  item: PublicAnnouncementResponse;
  requestedLang: string;
  largeText: boolean;
  highContrast: boolean;
}

export function PublicAnnouncementCard({
  publicVenueId,
  item,
  requestedLang,
  largeText,
  highContrast,
}: PublicAnnouncementCardProps) {
  const langMeta = getLanguageByCode(requestedLang);
  const isTranslatedMatch = item.language.toLowerCase() === langMeta.code.toLowerCase();
  const isUpdated = item.publishedVersionNumber > 1;

  return (
    <article
      className={`rounded-xl border p-5 space-y-3 transition-colors ${
        highContrast ? 'bg-black border-yellow-400 text-white' : 'bg-white border-slate-200 shadow-xs'
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-2">
          <StatusBadge label={item.priority} tone={toneForStatus(item.priority)} />
          <StatusBadge label={item.category} tone="teal" />
          {isUpdated && (
            <span
              className={`inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                highContrast ? 'bg-yellow-400 text-black' : 'bg-teal-50 text-[#0D9488]'
              }`}
            >
              <RefreshCw className="h-3 w-3" aria-hidden="true" />
              Updated operational information
            </span>
          )}
        </div>
        <span className={`text-xs ${highContrast ? 'text-yellow-300' : 'text-slate-500'}`}>
          v{item.publishedVersionNumber} · {new Date(item.publishedAt).toLocaleTimeString()}
        </span>
      </div>

      <h2 className={`font-bold ${largeText ? 'text-2xl' : 'text-lg'}`}>{item.title}</h2>
      <p className={largeText ? 'text-lg leading-relaxed' : 'text-sm leading-relaxed'}>{item.message}</p>

      {requestedLang !== 'en' && !isTranslatedMatch && (
        <p
          dir="ltr"
          lang="en"
          className={`text-xs italic ${highContrast ? 'text-yellow-300' : 'text-[#D97706]'}`}
        >
          {langMeta.englishName} ({langMeta.nativeName}) translation is UNAVAILABLE for v{item.publishedVersionNumber}; showing verified source ({item.language.toUpperCase()}).
        </p>
      )}

      <div className={`flex flex-wrap items-center justify-between gap-3 pt-1 ${largeText ? 'text-base' : 'text-xs'}`}>
        <div className="flex flex-wrap gap-4">
          {item.location && (
            <span className="inline-flex items-center gap-1 font-semibold">
              <MapPin className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
              {item.location}
            </span>
          )}
          {item.scheduledTime && (
            <span className="inline-flex items-center gap-1">
              <Clock className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
              {item.scheduledTime}
            </span>
          )}
          {item.requiredAction && (
            <span>
              Action: <strong>{item.requiredAction}</strong>
            </span>
          )}
        </div>

        <Link
          to={`/venue/${encodeURIComponent(publicVenueId)}/announcements/${encodeURIComponent(item.announcementId)}`}
          className={`inline-flex items-center gap-1 font-semibold hover:underline ${
            highContrast ? 'text-yellow-300' : 'text-[#0D9488]'
          }`}
        >
          Details
          <ArrowRight className="h-3.5 w-3.5" aria-hidden="true" />
        </Link>
      </div>

      <PublicAudioPlayer
        publicVenueId={publicVenueId}
        announcementId={item.announcementId}
        versionNumber={item.publishedVersionNumber}
        lang={requestedLang}
        highContrast={highContrast}
      />
    </article>
  );
}
