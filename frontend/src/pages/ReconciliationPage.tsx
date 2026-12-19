import { useMemo, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, Check, GitCompare, Search, X } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import type { ReconciliationComparisonResponse, ReconciliationResponse } from '../types/api';

type DecisionType = 'APPROVE_SUPERSESSION' | 'KEEP_CURRENT' | 'REJECT_CANDIDATE';

function ConflictComparisonPanel({
  tenantId,
  venueId,
  conflict,
  onSelectDecision,
  busy,
}: {
  tenantId: string;
  venueId: string;
  conflict: ReconciliationResponse;
  onSelectDecision: (conflict: ReconciliationResponse, decision: DecisionType) => void;
  busy: boolean;
}) {
  const compQuery = useQuery({
    queryKey: ['conflict-comparison', tenantId, venueId, conflict.reconciliationId],
    queryFn: () => janSignalApi.getConflictComparison(tenantId, venueId, conflict.reconciliationId),
  });

  const comp: ReconciliationComparisonResponse | undefined = compQuery.data;
  const current = comp?.authoritativePublication;
  const candidate = comp?.candidateVersion;
  const diffs = comp?.fieldDifferences ?? [];

  return (
    <div className="bg-white rounded-xl border border-slate-200 p-5 space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <GitCompare className="h-5 w-5 text-[#D97706]" aria-hidden="true" />
          <div>
            <h2 className="font-bold text-base text-[#0F172A]">{conflict.reconciliationId}</h2>
            <p className="text-xs text-slate-500">
              Candidate: {conflict.selectedAnnouncementId} v{conflict.selectedVersion} · Revision {conflict.expectedPublicationRevision}
            </p>
          </div>
        </div>
        <div className="flex gap-2">
          <StatusBadge label={conflict.matchOutcome} tone={toneForStatus(conflict.matchOutcome)} />
          <StatusBadge label={conflict.status} tone={toneForStatus(conflict.status)} />
        </div>
      </div>

      <div className="grid md:grid-cols-2 gap-4 text-sm">
        <div className="rounded-lg bg-slate-50 border border-slate-200 p-4 space-y-1.5">
          <span className="text-xs font-semibold uppercase text-slate-500">Authoritative Current Publication</span>
          {current ? (
            <>
              <p className="font-bold text-[#0F172A]">{current.title}</p>
              <p className="text-xs text-slate-700">{current.message}</p>
              <p className="text-xs text-slate-600">
                Location: <strong>{current.location ?? 'Not specified'}</strong> · v{current.publishedVersionNumber} (rev {current.publicationRevision})
              </p>
            </>
          ) : (
            <p className="text-xs text-slate-500">
              Revision {conflict.expectedPublicationRevision} · Candidates: {conflict.candidateAnnouncementIds.join(', ')}
            </p>
          )}
        </div>

        <div className="rounded-lg bg-teal-50 border border-teal-200 p-4 space-y-1.5">
          <span className="text-xs font-semibold uppercase text-[#0D9488]">Incoming Verified Candidate</span>
          {candidate ? (
            <>
              <p className="font-bold text-[#0F172A]">{candidate.content.title}</p>
              <p className="text-xs text-slate-700">{candidate.content.message}</p>
              <p className="text-xs text-slate-700">
                Location: <strong>{candidate.content.location ?? 'Not specified'}</strong> · v{candidate.versionNumber} ({candidate.verificationStatus})
              </p>
            </>
          ) : (
            <p className="text-xs text-slate-700">
              {conflict.selectedAnnouncementId} — Version {conflict.selectedVersion}
            </p>
          )}
        </div>
      </div>

      {diffs.length > 0 && (
        <div className="overflow-x-auto rounded-lg border border-slate-200">
          <table className="w-full text-left text-xs">
            <thead className="bg-slate-50 text-slate-600 uppercase">
              <tr>
                <th className="px-3 py-2">Field</th>
                <th className="px-3 py-2">Current</th>
                <th className="px-3 py-2">Candidate</th>
                <th className="px-3 py-2">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {diffs.map((d) => (
                <tr key={d.field} className={d.differenceType !== 'UNCHANGED' ? 'bg-amber-50/40' : ''}>
                  <td className="px-3 py-2 font-semibold text-[#0F172A]">{d.field}</td>
                  <td className="px-3 py-2 text-slate-600">{d.currentValue ?? '—'}</td>
                  <td className="px-3 py-2 font-medium text-[#0F172A]">{d.candidateValue ?? '—'}</td>
                  <td className="px-3 py-2">
                    <StatusBadge
                      label={d.differenceType}
                      tone={d.differenceType === 'UNCHANGED' ? 'neutral' : 'warning'}
                    />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <div className="flex flex-wrap gap-2">
        <button
          type="button"
          disabled={busy}
          onClick={() => onSelectDecision(conflict, 'APPROVE_SUPERSESSION')}
          className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-xs font-semibold text-white disabled:opacity-50"
        >
          <Check className="h-3.5 w-3.5" aria-hidden="true" />
          Approve Supersession &amp; Publish
        </button>
        <button
          type="button"
          disabled={busy}
          onClick={() => onSelectDecision(conflict, 'KEEP_CURRENT')}
          className="rounded-lg border border-slate-300 px-3.5 py-2 text-xs font-semibold text-[#0F172A] disabled:opacity-50"
        >
          Keep Current
        </button>
        <button
          type="button"
          disabled={busy}
          onClick={() => onSelectDecision(conflict, 'REJECT_CANDIDATE')}
          className="inline-flex items-center gap-1.5 rounded-lg border border-red-300 px-3.5 py-2 text-xs font-semibold text-[#DC2626] disabled:opacity-50"
        >
          <X className="h-3.5 w-3.5" aria-hidden="true" />
          Reject Candidate
        </button>
      </div>
    </div>
  );
}

export function ReconciliationPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const queryClient = useQueryClient();
  const [searchQuery, setSearchQuery] = useState('');
  const [outcomeFilter, setOutcomeFilter] = useState('ALL');
  const [reason, setReason] = useState('Verified operational update');
  const [pendingConfirm, setPendingConfirm] = useState<{
    conflict: ReconciliationResponse;
    decision: DecisionType;
  } | null>(null);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const conflictsQuery = useQuery({
    queryKey: ['conflicts', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.listConflicts(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const handleConfirmDecision = async () => {
    if (!selectedVenue || !pendingConfirm || busy) return;
    const { conflict, decision } = pendingConfirm;
    setBusy(true);
    setErrorMsg(null);
    setFeedback(null);
    try {
      await janSignalApi.resolveConflict(selectedTenantId, selectedVenue.venueId, conflict.reconciliationId, {
        resolutionType: decision,
        selectedAnnouncementId: conflict.selectedAnnouncementId,
        selectedVersion: conflict.selectedVersion,
        expectedPublicationRevision: conflict.expectedPublicationRevision,
        reason: reason.trim() || `Operator selected ${decision}`,
      });

      if (decision === 'APPROVE_SUPERSESSION') {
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
        setFeedback(`Conflict ${conflict.reconciliationId} resolved with ${decision}.`);
      }

      setPendingConfirm(null);
      await queryClient.invalidateQueries({ queryKey: ['conflicts'] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Conflict resolution failed. Refreshing latest state.');
      await queryClient.invalidateQueries({ queryKey: ['conflicts'] });
    } finally {
      setBusy(false);
    }
  };

  const filteredConflicts = useMemo(() => {
    const items = conflictsQuery.data?.items ?? [];
    const q = searchQuery.trim().toLowerCase();
    return items.filter((c) => {
      if (outcomeFilter !== 'ALL' && c.matchOutcome !== outcomeFilter) return false;
      if (!q) return true;
      return (
        c.reconciliationId.toLowerCase().includes(q) ||
        c.selectedAnnouncementId.toLowerCase().includes(q) ||
        c.candidateAnnouncementIds.some((id) => id.toLowerCase().includes(q))
      );
    });
  }, [conflictsQuery.data?.items, outcomeFilter, searchQuery]);

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Intelligent Reconciliation Center</h1>
        <p className="text-sm text-slate-600 mt-1">
          Compare authoritative publications with incoming verified updates across all six domains before approving atomic supersession.
        </p>
      </div>

      <div className="flex flex-wrap items-center gap-3">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="h-4 w-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" aria-hidden="true" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Filter by reconciliation or announcement ID…"
            aria-label="Filter conflicts"
            className="w-full rounded-lg border border-slate-300 bg-white pl-9 pr-3 py-2 text-sm"
          />
        </div>
        <select
          aria-label="Filter by outcome"
          value={outcomeFilter}
          onChange={(e) => setOutcomeFilter(e.target.value)}
          className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
        >
          <option value="ALL">All Outcomes</option>
          <option value="CORRECTION_CANDIDATE">CORRECTION_CANDIDATE</option>
          <option value="CONTRADICTION">CONTRADICTION</option>
          <option value="AMBIGUOUS">AMBIGUOUS</option>
        </select>
      </div>

      {errorMsg && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626]">{errorMsg}</div>}
      {feedback && <div role="status" className="rounded-lg border border-teal-200 bg-teal-50 p-3 text-sm text-[#0D9488]">{feedback}</div>}

      {pendingConfirm && (
        <div role="dialog" aria-modal="true" className="rounded-xl border-2 border-[#D97706] bg-amber-50 p-5 space-y-3">
          <div className="flex items-center gap-2 font-bold text-sm text-[#0F172A]">
            <AlertTriangle className="h-4 w-4 text-[#D97706]" aria-hidden="true" />
            Confirm Decision: {pendingConfirm.decision}
          </div>
          <p className="text-xs text-slate-700">
            Reconciliation <strong>{pendingConfirm.conflict.reconciliationId}</strong> · Candidate{' '}
            <strong>{pendingConfirm.conflict.selectedAnnouncementId} v{pendingConfirm.conflict.selectedVersion}</strong>
          </p>
          <div>
            <label htmlFor="decision-reason" className="block text-xs font-semibold text-slate-700 mb-1">Operator Decision Reason</label>
            <input
              id="decision-reason"
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm"
            />
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              disabled={busy}
              onClick={() => void handleConfirmDecision()}
              className="rounded-lg bg-[#0D9488] px-4 py-2 text-xs font-semibold text-white disabled:opacity-50"
            >
              Confirm &amp; Execute
            </button>
            <button
              type="button"
              disabled={busy}
              onClick={() => setPendingConfirm(null)}
              className="rounded-lg border border-slate-300 bg-white px-4 py-2 text-xs font-semibold text-slate-700"
            >
              Cancel
            </button>
          </div>
        </div>
      )}

      {conflictsQuery.isLoading ? (
        <p className="text-sm text-slate-500">Loading reconciliation conflicts…</p>
      ) : filteredConflicts.length === 0 ? (
        <div className="bg-white rounded-xl border border-slate-200 p-8 text-center text-sm text-slate-500">
          No pending reconciliation conflicts for {selectedVenue?.name ?? 'this venue'}.
        </div>
      ) : (
        <div className="space-y-4">
          {filteredConflicts.map((c) => (
            <ConflictComparisonPanel
              key={c.reconciliationId}
              tenantId={selectedTenantId}
              venueId={selectedVenue!.venueId}
              conflict={c}
              busy={busy}
              onSelectDecision={(conflict, decision) => setPendingConfirm({ conflict, decision })}
            />
          ))}
        </div>
      )}
    </div>
  );
}
