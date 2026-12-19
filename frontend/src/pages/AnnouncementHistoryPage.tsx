import { useState } from 'react';
import { History, Search } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import type { AnnouncementVersionResponse } from '../types/api';

export function AnnouncementHistoryPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const [announcementId, setAnnouncementId] = useState('');
  const [versions, setVersions] = useState<AnnouncementVersionResponse[]>([]);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const handleSearch = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedVenue || !announcementId.trim()) return;
    setLoading(true);
    setErrorMsg(null);
    try {
      const res = await janSignalApi.getAnnouncementVersions(
        selectedTenantId,
        selectedVenue.venueId,
        announcementId.trim(),
      );
      setVersions(res.items);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to load version history.');
      setVersions([]);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Announcement Version History</h1>
        <p className="text-sm text-slate-600 mt-1">
          Inspect preserved historical versions and clearly distinguish CURRENT from SUPERSEDED publications.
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
          className="flex-1 min-w-[260px] rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-sm"
        />
        <button
          type="submit"
          disabled={loading || !announcementId.trim()}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
        >
          <Search className="h-4 w-4" aria-hidden="true" />
          Load Versions
        </button>
      </form>

      {errorMsg && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626]">{errorMsg}</div>}

      {versions.length === 0 ? (
        <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-sm text-slate-500 flex flex-col items-center gap-2">
          <History className="h-6 w-6 text-slate-400" aria-hidden="true" />
          <span>Enter an Announcement ID to view its preserved versions.</span>
        </div>
      ) : (
        <div className="space-y-3">
          {versions.map((v) => (
            <div key={v.versionNumber} className="bg-white rounded-xl border border-slate-200 p-5 space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className="font-bold text-[#0F172A]">Version {v.versionNumber}</span>
                  <span className="text-sm text-slate-600">— {v.content.title}</span>
                </div>
                <div className="flex items-center gap-2">
                  <StatusBadge
                    label={v.publicationStatus === 'PUBLISHED' ? 'CURRENT (PUBLISHED)' : v.publicationStatus}
                    tone={toneForStatus(v.publicationStatus)}
                  />
                  <StatusBadge label={v.verificationStatus} tone={toneForStatus(v.verificationStatus)} />
                </div>
              </div>
              <p className="text-sm text-slate-700">{v.content.message}</p>
              <p className="text-xs text-slate-500">
                Location: <strong>{v.content.location ?? 'N/A'}</strong> | Created: {new Date(v.createdAt).toLocaleString()}
              </p>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
