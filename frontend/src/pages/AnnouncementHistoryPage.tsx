import { useState } from 'react';
import { History, Languages, Search, ShieldCheck } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import type { AnnouncementVersionResponse, AuditEventSummaryResponse } from '../types/api';

export function AnnouncementHistoryPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const [announcementId, setAnnouncementId] = useState('');
  const [versions, setVersions] = useState<AnnouncementVersionResponse[]>([]);
  const [auditEvents, setAuditEvents] = useState<AuditEventSummaryResponse[]>([]);
  const [hindiStatusMap, setHindiStatusMap] = useState<Record<number, string>>({});
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const handleSearch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedVenue || !announcementId.trim()) return;
    setLoading(true);
    setErrorMsg(null);
    setHindiStatusMap({});
    try {
      const id = announcementId.trim();
      const [verRes, auditRes] = await Promise.all([
        janSignalApi.getAnnouncementVersions(selectedTenantId, selectedVenue.venueId, id),
        janSignalApi.getAnnouncementAudit(selectedTenantId, selectedVenue.venueId, id).catch(() => []),
      ]);
      setVersions(verRes.items);
      setAuditEvents(auditRes);

      const statusEntries = await Promise.all(
        verRes.items.map(async (v) => {
          try {
            const tr = await janSignalApi.getTranslation(selectedTenantId, selectedVenue.venueId, id, v.versionNumber, 'hi');
            return [v.versionNumber, `${tr.status} (Hindi)`] as const;
          } catch {
            return [v.versionNumber, 'UNAVAILABLE (Hindi)'] as const;
          }
        }),
      );
      setHindiStatusMap(Object.fromEntries(statusEntries));
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to load version history.');
      setVersions([]);
      setAuditEvents([]);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Announcement Version Timeline</h1>
        <p className="text-sm text-slate-600 mt-1">
          Inspect persisted versions, CURRENT vs SUPERSEDED state, version-bound translation status, and immutable audit history.
        </p>
      </div>

      <form onSubmit={(e) => void handleSearch(e)} className="flex flex-wrap gap-2">
        <label htmlFor="ann-id-input" className="sr-only">Announcement ID</label>
        <input
          id="ann-id-input"
          type="text"
          value={announcementId}
          onChange={(e) => setAnnouncementId(e.target.value)}
          placeholder="Enter Announcement ID"
          className="flex-1 min-w-[260px] rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-sm font-mono"
        />
        <button
          type="submit"
          disabled={loading || !announcementId.trim()}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
        >
          <Search className="h-4 w-4" aria-hidden="true" />
          Load Timeline
        </button>
      </form>

      {errorMsg && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626]">{errorMsg}</div>}

      {versions.length === 0 ? (
        <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-sm text-slate-500 flex flex-col items-center gap-2">
          <History className="h-6 w-6 text-slate-400" aria-hidden="true" />
          <span>Enter an Announcement ID to view its persisted versions and audit timeline.</span>
        </div>
      ) : (
        <div className="grid gap-6 lg:grid-cols-3">
          <div className="lg:col-span-2 space-y-3">
            <h2 className="font-bold text-base text-[#0F172A]">Persisted Versions ({versions.length})</h2>
            {versions.map((v) => (
              <div
                key={v.versionNumber}
                className={`bg-white rounded-xl border p-5 space-y-2 ${
                  v.publicationStatus === 'PUBLISHED' ? 'border-[#0D9488] ring-1 ring-[#0D9488]/20' : 'border-slate-200'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="font-bold text-[#0F172A]">Version {v.versionNumber}</span>
                    <span className="text-sm text-slate-600">— {v.content.title}</span>
                  </div>
                  <div className="flex flex-wrap items-center gap-2">
                    <StatusBadge
                      label={v.publicationStatus === 'PUBLISHED' ? 'CURRENT (PUBLISHED)' : v.publicationStatus}
                      tone={toneForStatus(v.publicationStatus)}
                    />
                    <StatusBadge label={v.verificationStatus} tone={toneForStatus(v.verificationStatus)} />
                  </div>
                </div>
                <p className="text-sm text-slate-700">{v.content.message}</p>
                <div className="flex flex-wrap items-center gap-4 text-xs text-slate-500">
                  <span>Location: <strong>{v.content.location ?? 'N/A'}</strong></span>
                  <span>Category: <strong>{v.category}</strong></span>
                  <span className="inline-flex items-center gap-1">
                    <Languages className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
                    {hindiStatusMap[v.versionNumber] ?? 'Checking…'}
                  </span>
                  <span>Created: {new Date(v.createdAt).toLocaleString()}</span>
                </div>
              </div>
            ))}
          </div>

          <aside className="bg-white rounded-xl border border-slate-200 p-5 space-y-3 h-fit">
            <h2 className="font-bold text-base text-[#0F172A] flex items-center gap-2">
              <ShieldCheck className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
              Audit Timeline ({auditEvents.length})
            </h2>
            {auditEvents.length === 0 ? (
              <p className="text-xs text-slate-500">No audit events returned for this announcement.</p>
            ) : (
              <ol className="space-y-3 border-l-2 border-slate-200 pl-3">
                {auditEvents.map((ev) => (
                  <li key={ev.eventId} className="text-xs space-y-0.5">
                    <p className="font-bold text-[#0F172A]">{ev.eventType}</p>
                    <p className="text-slate-600">{ev.actorRole} · {ev.actorSubject}</p>
                    {ev.details && <p className="text-slate-500">{ev.details}</p>}
                    <p className="text-slate-400">{new Date(ev.createdAt).toLocaleString()}</p>
                  </li>
                ))}
              </ol>
            )}
          </aside>
        </div>
      )}
    </div>
  );
}
