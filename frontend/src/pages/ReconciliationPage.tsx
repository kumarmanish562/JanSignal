import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, GitCompare, X } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import type { ReconciliationResponse } from '../types/api';

export function ReconciliationPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const queryClient = useQueryClient();
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const conflictsQuery = useQuery({
    queryKey: ['conflicts', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.listConflicts(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const handleResolveAndSupersede = async (
    conflict: ReconciliationResponse,
    resolutionType: 'APPROVE_SUPERSESSION' | 'KEEP_CURRENT' | 'REJECT_CANDIDATE',
  ) => {
    if (!selectedVenue) return;
    setErrorMsg(null);
    setFeedback(null);
    try {
      await janSignalApi.resolveConflict(selectedTenantId, selectedVenue.venueId, conflict.reconciliationId, {
        resolutionType,
        selectedAnnouncementId: conflict.selectedAnnouncementId,
        selectedVersion: conflict.selectedVersion,
        expectedPublicationRevision: conflict.expectedPublicationRevision,
        reason: `Operator selected ${resolutionType}`,
      });

      if (resolutionType === 'APPROVE_SUPERSESSION') {
        await janSignalApi.supersedeVersion(
          selectedTenantId,
          selectedVenue.venueId,
          conflict.selectedAnnouncementId,
          conflict.selectedVersion,
          conflict.expectedPublicationRevision,
          conflict.reconciliationId,
        );
        setFeedback(`Approved supersession and published ${conflict.selectedAnnouncementId} v${conflict.selectedVersion} as CURRENT.`);
      } else {
        setFeedback(`Conflict ${conflict.reconciliationId} resolved with ${resolutionType}.`);
      }

      await queryClient.invalidateQueries({ queryKey: ['conflicts'] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Conflict resolution failed.');
    }
  };

  const conflicts = conflictsQuery.data?.items ?? [];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Conflict Resolution</h1>
        <p className="text-sm text-slate-600 mt-1">
          Review reconciliation conflicts and explicitly approve atomic supersession (e.g. Platform 2 → Platform 4).
        </p>
      </div>

      {errorMsg && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626]">{errorMsg}</div>}
      {feedback && <div role="status" className="rounded-lg border border-teal-200 bg-teal-50 p-3 text-sm text-[#0D9488]">{feedback}</div>}

      {conflictsQuery.isLoading ? (
        <p className="text-sm text-slate-500">Loading reconciliation conflicts…</p>
      ) : conflicts.length === 0 ? (
        <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-sm text-slate-500">
          No pending reconciliation conflicts for {selectedVenue?.name ?? 'this venue'}.
        </div>
      ) : (
        <div className="space-y-4">
          {conflicts.map((c) => (
            <div key={c.reconciliationId} className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <GitCompare className="h-5 w-5 text-[#D97706]" aria-hidden="true" />
                  <h2 className="font-bold text-base text-[#0F172A]">{c.reconciliationId}</h2>
                </div>
                <div className="flex gap-2">
                  <StatusBadge label={c.matchOutcome} tone={toneForStatus(c.matchOutcome)} />
                  <StatusBadge label={c.status} tone={toneForStatus(c.status)} />
                </div>
              </div>

              <div className="grid sm:grid-cols-2 gap-4 text-sm">
                <div className="rounded-lg bg-slate-50 border border-slate-200 p-3">
                  <span className="text-xs font-semibold uppercase text-slate-500">Authoritative Publication</span>
                  <p className="mt-1 font-medium">Revision {c.expectedPublicationRevision}</p>
                  <p className="text-xs text-slate-500">Candidates: {c.candidateAnnouncementIds.join(', ')}</p>
                </div>
                <div className="rounded-lg bg-teal-50 border border-teal-200 p-3">
                  <span className="text-xs font-semibold uppercase text-[#0D9488]">Incoming Verified Candidate</span>
                  <p className="mt-1 font-medium">
                    {c.selectedAnnouncementId} — Version {c.selectedVersion}
                  </p>
                </div>
              </div>

              <div className="flex flex-wrap gap-2">
                <button
                  type="button"
                  onClick={() => void handleResolveAndSupersede(c, 'APPROVE_SUPERSESSION')}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-xs font-semibold text-white"
                >
                  <Check className="h-3.5 w-3.5" aria-hidden="true" />
                  Approve Supersession & Publish
                </button>
                <button
                  type="button"
                  onClick={() => void handleResolveAndSupersede(c, 'KEEP_CURRENT')}
                  className="rounded-lg border border-slate-300 px-3.5 py-2 text-xs font-semibold text-[#0F172A]"
                >
                  Keep Current
                </button>
                <button
                  type="button"
                  onClick={() => void handleResolveAndSupersede(c, 'REJECT_CANDIDATE')}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-red-300 px-3.5 py-2 text-xs font-semibold text-[#DC2626]"
                >
                  <X className="h-3.5 w-3.5" aria-hidden="true" />
                  Reject Candidate
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
