import { useEffect, useRef, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Pause, Play, RotateCcw, Volume2 } from 'lucide-react';
import { janSignalApi } from '../services/janSignalApi';
import { getLanguageByCode } from '../lib/languages';

interface PublicAudioPlayerProps {
  publicVenueId: string;
  announcementId: string;
  versionNumber: number;
  lang: string;
  highContrast?: boolean;
}

export function PublicAudioPlayer({
  publicVenueId,
  announcementId,
  versionNumber,
  lang,
  highContrast = false,
}: PublicAudioPlayerProps) {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const [isPlaying, setIsPlaying] = useState(false);
  const [playbackRate, setPlaybackRate] = useState<number>(1);
  const [playbackError, setPlaybackError] = useState<string | null>(null);

  const langMeta = getLanguageByCode(lang);

  const statusQuery = useQuery({
    queryKey: ['public-audio-status', publicVenueId, announcementId, versionNumber, lang],
    queryFn: () => janSignalApi.getPublicAudioStatus(publicVenueId, announcementId, lang),
    enabled: Boolean(publicVenueId && announcementId && langMeta.pollySupported),
  });

  // Reset audio playback whenever authoritative version or selected language changes
  useEffect(() => {
    const el = audioRef.current;
    if (el) {
      el.pause();
      el.currentTime = 0;
    }
    setIsPlaying(false);
    setPlaybackError(null);
  }, [versionNumber, lang, announcementId]);

  if (!langMeta.pollySupported) {
    return (
      <p className={`text-xs ${highContrast ? 'text-yellow-200/80' : 'text-slate-500'}`}>
        Audio playback is not supported for {langMeta.englishName} ({langMeta.nativeName}); verified text is displayed.
      </p>
    );
  }

  if (statusQuery.isLoading) {
    return <p className="text-xs text-slate-500">Checking audio availability…</p>;
  }

  const audioStatus = statusQuery.data?.status ?? 'UNAVAILABLE';
  if (audioStatus !== 'READY') {
    return (
      <p className={`text-xs ${highContrast ? 'text-yellow-200/80' : 'text-slate-500'}`}>
        Audio not yet generated for {langMeta.englishName} v{versionNumber}.
      </p>
    );
  }

  const audioUrl = janSignalApi.getPublicAudioUrl(publicVenueId, announcementId, lang);

  const togglePlay = async () => {
    const el = audioRef.current;
    if (!el) return;
    setPlaybackError(null);
    if (isPlaying) {
      el.pause();
      setIsPlaying(false);
    } else {
      try {
        el.playbackRate = playbackRate;
        await el.play();
        setIsPlaying(true);
      } catch {
        setPlaybackError('Unable to play audio in this browser.');
      }
    }
  };

  const restart = () => {
    const el = audioRef.current;
    if (!el) return;
    el.currentTime = 0;
    el.playbackRate = playbackRate;
    void el.play().then(() => setIsPlaying(true)).catch(() => setPlaybackError('Unable to restart audio.'));
  };

  const cycleSpeed = () => {
    const next = playbackRate === 1 ? 1.25 : playbackRate === 1.25 ? 0.85 : 1;
    setPlaybackRate(next);
    if (audioRef.current) {
      audioRef.current.playbackRate = next;
    }
  };

  return (
    <div
      dir="ltr"
      lang="en"
      className={`rounded-lg border p-2.5 flex flex-wrap items-center gap-2 ${
        highContrast ? 'border-yellow-400 bg-black text-white' : 'border-slate-200 bg-slate-50 text-[#0F172A]'
      }`}
    >
      <audio
        ref={audioRef}
        src={audioUrl}
        preload="none"
        onEnded={() => setIsPlaying(false)}
        onError={() => {
          setIsPlaying(false);
          setPlaybackError('Audio stream unavailable.');
        }}
      />
      <Volume2 className="h-4 w-4 text-[#0D9488] shrink-0" aria-hidden="true" />
      <button
        type="button"
        onClick={() => void togglePlay()}
        aria-label={isPlaying ? 'Pause announcement audio' : 'Listen to announcement'}
        className="inline-flex items-center gap-1 rounded-md bg-[#0D9488] px-2.5 py-1 text-xs font-semibold text-white"
      >
        {isPlaying ? <Pause className="h-3 w-3" aria-hidden="true" /> : <Play className="h-3 w-3" aria-hidden="true" />}
        {isPlaying ? 'Pause' : 'Listen'}
      </button>
      <button
        type="button"
        onClick={restart}
        aria-label="Restart announcement audio"
        className="inline-flex items-center gap-1 rounded-md border border-slate-300 bg-white px-2 py-1 text-xs font-semibold text-slate-700"
      >
        <RotateCcw className="h-3 w-3" aria-hidden="true" />
        Restart
      </button>
      <button
        type="button"
        onClick={cycleSpeed}
        aria-label="Change audio playback speed"
        className="rounded-md border border-slate-300 bg-white px-2 py-1 text-xs font-semibold text-slate-700"
      >
        {playbackRate}x
      </button>
      {playbackError && <span className="text-xs text-[#DC2626]">{playbackError}</span>}
    </div>
  );
}
