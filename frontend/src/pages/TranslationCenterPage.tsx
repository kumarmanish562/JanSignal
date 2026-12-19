import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Languages, RefreshCw, Volume2 } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { SUPPORTED_LANGUAGES } from '../lib/languages';
import { StatusBadge } from '../components/StatusBadge';
import { Card, ErrorAlert, PageHeader } from '../components/ui/UiPrimitives';
import type { SpeechStatusResponse, TranslationResponse } from '../types/api';

export function TranslationCenterPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const [selectedAnnId, setSelectedAnnId] = useState('');
  const [versionNum, setVersionNum] = useState<number>(1);
  const [translations, setTranslations] = useState<Record<string, TranslationResponse>>({});
  const [speechMap, setSpeechMap] = useState<Record<string, SpeechStatusResponse>>({});
  const [previewLang, setPreviewLang] = useState<string | null>(null);
  const [busyLang, setBusyLang] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const publishedQuery = useQuery({
    queryKey: ['translation-center-published', selectedVenue?.qrSlug],
    queryFn: () => janSignalApi.getPublicFeed(selectedVenue!.qrSlug, 'en'),
    enabled: Boolean(selectedVenue?.qrSlug),
  });

  const publishedItems = publishedQuery.data?.items ?? [];

  useEffect(() => {
    if (!selectedAnnId && publishedItems.length > 0) {
      setSelectedAnnId(publishedItems[0].announcementId);
      setVersionNum(publishedItems[0].publishedVersionNumber);
    }
  }, [publishedItems, selectedAnnId]);

  const loadPersistedStatuses = async (annId: string, ver: number) => {
    if (!selectedVenue || !annId) return;
    setErrorMsg(null);
    const trEntries = await Promise.all(
      SUPPORTED_LANGUAGES.map(async (lang) => {
        try {
          const res = await janSignalApi.getTranslation(selectedTenantId, selectedVenue.venueId, annId, ver, lang.code);
          return [lang.code, res] as const;
        } catch {
          return null;
        }
      }),
    );
    const spEntries = await Promise.all(
      SUPPORTED_LANGUAGES.filter((l) => l.pollySupported).map(async (lang) => {
        try {
          const res = await janSignalApi.getOperatorSpeechStatus(selectedTenantId, selectedVenue.venueId, annId, ver, lang.code);
          return [lang.code, res] as const;
        } catch {
          return null;
        }
      }),
    );
    setTranslations(Object.fromEntries(trEntries.filter((e): e is readonly [string, TranslationResponse] => e !== null)));
    setSpeechMap(Object.fromEntries(spEntries.filter((e): e is readonly [string, SpeechStatusResponse] => e !== null)));
  };

  useEffect(() => {
    if (selectedAnnId && versionNum > 0) {
      void loadPersistedStatuses(selectedAnnId, versionNum);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedAnnId, versionNum, selectedVenue?.venueId]);

  const handleTranslate = async (langCode: string) => {
    if (!selectedVenue || !selectedAnnId || busyLang) return;
    setBusyLang(langCode);
    setErrorMsg(null);
    setFeedback(null);
    try {
      const res = await janSignalApi.translateVersion(
        selectedTenantId,
        selectedVenue.venueId,
        selectedAnnId,
        versionNum,
        langCode,
      );
      setTranslations((prev) => ({ ...prev, [langCode]: res }));
      setFeedback(`Translation (${langCode}) status: ${res.status}`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Translation request failed.');
    } finally {
      setBusyLang(null);
    }
  };

  const handleGenerateAudio = async (langCode: string) => {
    if (!selectedVenue || !selectedAnnId || busyLang) return;
    setBusyLang(`speech-${langCode}`);
    setErrorMsg(null);
    setFeedback(null);
    try {
      const res = await janSignalApi.synthesizeSpeech(
        selectedTenantId,
        selectedVenue.venueId,
        selectedAnnId,
        versionNum,
        langCode,
      );
      setSpeechMap((prev) => ({ ...prev, [langCode]: res }));
      setFeedback(`Audio synthesis (${langCode}) status: ${res.status}${res.failureReason ? ` — ${res.failureReason}` : ''}`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Audio synthesis request failed.');
    } finally {
      setBusyLang(null);
    }
  };

  const activePreview = previewLang ? translations[previewLang] : null;

  return (
    <div className="space-y-6">
      <PageHeader
        breadcrumb="Multilingual & Audio"
        title="11-Language Translation & Speech Center"
        subtitle="Generate version-bound Amazon Translate text and optional Amazon Polly audio for verified announcements."
      />

      {errorMsg && <ErrorAlert message={errorMsg} />}
      {feedback && (
        <div role="status" className="rounded-xl border border-teal-200 bg-teal-50 p-3 text-sm text-[#0D9488]">
          {feedback}
        </div>
      )}

      <Card className="p-5 flex flex-wrap items-end gap-4">
        <div className="flex-1 min-w-[240px]">
          <label htmlFor="tc-ann-select" className="block text-xs font-semibold text-slate-700 mb-1">
            Published Announcement
          </label>
          <select
            id="tc-ann-select"
            value={selectedAnnId}
            onChange={(e) => {
              const id = e.target.value;
              setSelectedAnnId(id);
              const found = publishedItems.find((i) => i.announcementId === id);
              if (found) setVersionNum(found.publishedVersionNumber);
            }}
            className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
          >
            <option value="">-- Select published announcement --</option>
            {publishedItems.map((item) => (
              <option key={item.announcementId} value={item.announcementId}>
                {item.title} (v{item.publishedVersionNumber})
              </option>
            ))}
          </select>
        </div>
        <div className="w-28">
          <label htmlFor="tc-ver-input" className="block text-xs font-semibold text-slate-700 mb-1">
            Version
          </label>
          <input
            id="tc-ver-input"
            type="number"
            min={1}
            value={versionNum}
            onChange={(e) => setVersionNum(Math.max(1, Number(e.target.value) || 1))}
            className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
          />
        </div>
        <button
          type="button"
          disabled={!selectedAnnId}
          onClick={() => void loadPersistedStatuses(selectedAnnId, versionNum)}
          className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-[#0F172A] disabled:opacity-50"
        >
          <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" />
          Refresh Status
        </button>
      </Card>

      <Card className="overflow-x-auto">
        <table className="w-full text-left text-xs">
          <thead className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase">
            <tr>
              <th className="px-4 py-3">Language</th>
              <th className="px-4 py-3">Translation</th>
              <th className="px-4 py-3">Audio (Polly)</th>
              <th className="px-4 py-3">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {SUPPORTED_LANGUAGES.map((lang) => {
              const tr = translations[lang.code];
              const sp = speechMap[lang.code];
              const trLabel = lang.code === 'en' ? 'SOURCE' : tr?.status ?? 'NOT_GENERATED';
              const audioLabel = !lang.pollySupported
                ? 'UNSUPPORTED_VOICE'
                : sp?.status ?? 'NOT_GENERATED';

              return (
                <tr key={lang.code}>
                  <td className="px-4 py-3">
                    <span lang={lang.code} dir={lang.direction} className="font-bold text-sm text-[#0F172A] block">
                      {lang.nativeName}
                    </span>
                    <span className="text-slate-500">{lang.englishName} ({lang.code})</span>
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge
                      label={trLabel}
                      tone={trLabel === 'TRANSLATED' || trLabel === 'SOURCE' ? 'success' : trLabel === 'UNAVAILABLE' ? 'critical' : 'neutral'}
                    />
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge
                      label={audioLabel}
                      tone={audioLabel === 'READY' ? 'success' : audioLabel === 'UNSUPPORTED_VOICE' ? 'neutral' : 'warning'}
                    />
                  </td>
                  <td className="px-4 py-3">
                    <div className="flex flex-wrap gap-2">
                      {lang.code !== 'en' && (
                        <button
                          type="button"
                          disabled={!selectedAnnId || busyLang !== null}
                          onClick={() => void handleTranslate(lang.code)}
                          className="inline-flex items-center gap-1 rounded-md border border-slate-300 bg-white px-2.5 py-1 font-semibold text-[#0F172A] hover:bg-slate-50 disabled:opacity-50"
                        >
                          <Languages className="h-3 w-3 text-[#0D9488]" aria-hidden="true" />
                          {tr ? 'Retry / Refresh' : 'Translate'}
                        </button>
                      )}
                      {tr?.status === 'TRANSLATED' && (
                        <button
                          type="button"
                          onClick={() => setPreviewLang(lang.code)}
                          className="rounded-md border border-slate-300 bg-white px-2.5 py-1 font-semibold text-[#0D9488]"
                        >
                          Preview Text
                        </button>
                      )}
                      {lang.pollySupported && (
                        <button
                          type="button"
                          disabled={!selectedAnnId || busyLang !== null}
                          onClick={() => void handleGenerateAudio(lang.code)}
                          className="inline-flex items-center gap-1 rounded-md bg-[#0F172A] px-2.5 py-1 font-semibold text-white disabled:opacity-50"
                        >
                          <Volume2 className="h-3 w-3" aria-hidden="true" />
                          Generate Audio
                        </button>
                      )}
                    </div>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </Card>

      {activePreview && (
        <Card className="p-5 space-y-2">
          <div className="flex items-center justify-between">
            <h2 className="font-bold text-sm text-[#0F172A]">
              Translation Preview ({activePreview.targetLanguage.toUpperCase()} · v{activePreview.versionNumber})
            </h2>
            <button type="button" onClick={() => setPreviewLang(null)} className="text-xs text-slate-500 underline">
              Close
            </button>
          </div>
          <div lang={activePreview.targetLanguage} dir={activePreview.targetLanguage === 'ur' ? 'rtl' : 'ltr'} className="space-y-1">
            <p className="font-bold text-base">{activePreview.translatedTitle}</p>
            <p className="text-sm text-slate-700">{activePreview.translatedMessage}</p>
            {activePreview.translatedLocation && (
              <p className="text-xs font-semibold text-[#0D9488]">{activePreview.translatedLocation}</p>
            )}
          </div>
        </Card>
      )}
    </div>
  );
}
