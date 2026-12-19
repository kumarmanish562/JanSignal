import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCircle2, Languages, Send, XCircle } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import { LanguageSelector } from '../components/LanguageSelector';
import { getLanguageByCode } from '../lib/languages';

export function VerificationQueuePage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const queryClient = useQueryClient();
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [targetLang, setTargetLang] = useState<string>('hi');

  const queueQuery = useQuery({
    queryKey: ['verification-queue', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.listPendingVerification(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const handleVerify = async (announcementId: string, versionNumber: number, fingerprint: string) => {
    if (!selectedVenue) return;
    setErrorMsg(null);
    setFeedback(null);
    try {
      const res = await janSignalApi.verifyVersion(
        selectedTenantId,
        selectedVenue.venueId,
        announcementId,
        versionNumber,
        fingerprint,
      );
      setFeedback(`Verified ${announcementId} v${versionNumber} (${res.verificationStatus}).`);
      await queryClient.invalidateQueries({ queryKey: ['verification-queue'] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Verification failed.');
    }
  };

  const handleReject = async (announcementId: string, versionNumber: number) => {
    if (!selectedVenue) return;
    setErrorMsg(null);
    setFeedback(null);
    try {
      await janSignalApi.rejectVersion(
        selectedTenantId,
        selectedVenue.venueId,
        announcementId,
        versionNumber,
        'Rejected by operator during verification',
      );
      setFeedback(`Rejected ${announcementId} v${versionNumber}.`);
      await queryClient.invalidateQueries({ queryKey: ['verification-queue'] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Rejection failed.');
    }
  };

  const handlePublish = async (announcementId: string, versionNumber: number) => {
    if (!selectedVenue) return;
    setErrorMsg(null);
    setFeedback(null);
    try {
      await janSignalApi.publishVersion(selectedTenantId, selectedVenue.venueId, announcementId, versionNumber, 1);
      setFeedback(`Published ${announcementId} v${versionNumber} as authoritative CURRENT.`);
      await queryClient.invalidateQueries({ queryKey: ['verification-queue'] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Publication failed.');
    }
  };

  const handleTranslate = async (announcementId: string, versionNumber: number) => {
    if (!selectedVenue) return;
    setErrorMsg(null);
    setFeedback(null);
    const langMeta = getLanguageByCode(targetLang);
    try {
      const res = await janSignalApi.translateVersion(
        selectedTenantId,
        selectedVenue.venueId,
        announcementId,
        versionNumber,
        targetLang,
      );
      if (res.status === 'TRANSLATED') {
        setFeedback(`${langMeta.englishName} (${langMeta.nativeName}) translation AVAILABLE for ${announcementId} v${versionNumber}.`);
      } else {
        setFeedback(`${langMeta.englishName} translation ${res.status} for ${announcementId} v${versionNumber}${res.failureReason ? `: ${res.failureReason}` : '.'}`);
      }
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Translation failed.');
    }
  };

  const items = queueQuery.data?.items ?? [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#0F172A]">Verification Queue</h1>
          <p className="text-sm text-slate-600 mt-1">
            Verify, reject, translate into operator-selected languages, and publish pending announcements. Verification never auto-publishes.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <span className="text-xs font-medium text-slate-600">Translation target:</span>
          <LanguageSelector
            value={targetLang}
            onChange={setTargetLang}
            label="Select target translation language"
          />
        </div>
      </div>

      {errorMsg && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626]">{errorMsg}</div>}
      {feedback && <div role="status" className="rounded-lg border border-teal-200 bg-teal-50 p-3 text-sm text-[#0D9488]">{feedback}</div>}

      {queueQuery.isLoading ? (
        <p className="text-sm text-slate-500">Loading pending submissions…</p>
      ) : items.length === 0 ? (
        <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-sm text-slate-500">
          No pending verification items for {selectedVenue?.name ?? 'this venue'}.
        </div>
      ) : (
        <div className="space-y-4">
          {items.map((item) => (
            <div key={`${item.announcementId}-v${item.versionNumber}`} className="bg-white rounded-xl border border-slate-200 p-5 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="font-bold text-base text-[#0F172A]">{item.content.title}</h2>
                  <p className="text-xs text-slate-500">
                    ID: {item.announcementId} | v{item.versionNumber} | {item.subjectReference.subjectType} {item.subjectReference.subjectIdentifier}
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <StatusBadge label={item.verificationStatus} tone={toneForStatus(item.verificationStatus)} />
                  <StatusBadge label={item.content.priority} tone={toneForStatus(item.content.priority)} />
                </div>
              </div>

              <p className="text-sm text-slate-700">{item.content.message}</p>
              <div className="text-xs text-slate-600 flex flex-wrap gap-4">
                <span>Location: <strong>{item.content.location ?? 'Not specified'}</strong></span>
                <span>Category: <strong>{item.category}</strong></span>
              </div>

              <div className="flex flex-wrap gap-2 pt-2">
                <button
                  type="button"
                  onClick={() => void handleVerify(item.announcementId, item.versionNumber, item.contentFingerprint)}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#16A34A] px-3.5 py-2 text-xs font-semibold text-white"
                >
                  <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                  Verify
                </button>
                <button
                  type="button"
                  onClick={() => void handlePublish(item.announcementId, item.versionNumber)}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-3.5 py-2 text-xs font-semibold text-white"
                >
                  <Send className="h-3.5 w-3.5" aria-hidden="true" />
                  Publish
                </button>
                <button
                  type="button"
                  onClick={() => void handleTranslate(item.announcementId, item.versionNumber)}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3.5 py-2 text-xs font-semibold text-[#0F172A]"
                >
                  <Languages className="h-3.5 w-3.5" aria-hidden="true" />
                  Translate ({getLanguageByCode(targetLang).nativeName})
                </button>
                <button
                  type="button"
                  onClick={() => void handleReject(item.announcementId, item.versionNumber)}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-red-300 px-3.5 py-2 text-xs font-semibold text-[#DC2626]"
                >
                  <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
                  Reject
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
