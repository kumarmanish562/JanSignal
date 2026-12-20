import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { RefreshCw, Search, ShieldCheck } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge } from '../components/StatusBadge';
import { Card, EmptyState, ErrorAlert, PageHeader } from '../components/ui/UiPrimitives';

export function AuditCenterPage() {
  const { selectedTenantId, selectedVenue } = useAuth();
  const [searchQuery, setSearchQuery] = useState('');
  const [actionFilter, setActionFilter] = useState('ALL');

  const auditQuery = useQuery({
    queryKey: ['venue-audit', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.listVenueAudit(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const events = auditQuery.data ?? [];
  const uniqueActions = useMemo(
    () => ['ALL', ...Array.from(new Set(events.map((e) => e.eventType).filter(Boolean)))],
    [events],
  );

  const filteredEvents = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return events.filter((ev) => {
      if (actionFilter !== 'ALL' && ev.eventType !== actionFilter) return false;
      if (!q) return true;
      return (
        (ev.announcementId ?? '').toLowerCase().includes(q) ||
        ev.eventType.toLowerCase().includes(q) ||
        (ev.actorSubject ?? '').toLowerCase().includes(q) ||
        (ev.details ?? '').toLowerCase().includes(q)
      );
    });
  }, [events, actionFilter, searchQuery]);

  return (
    <div className="space-y-6">
      <PageHeader
        breadcrumb="Governance & Compliance"
        title="Audit Center"
        subtitle="Read-only immutable operational audit trail for the active venue (last 50 events via GSI1)."
        actions={
          <button
            type="button"
            onClick={() => void auditQuery.refetch()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${auditQuery.isFetching ? 'animate-spin' : ''}`} aria-hidden="true" />
            Refresh
          </button>
        }
      />

      {auditQuery.isError && (
        <ErrorAlert
          message="Failed to load venue audit events."
          onRetry={() => void auditQuery.refetch()}
        />
      )}

      <div className="flex flex-wrap gap-3">
        <div className="relative flex-1 min-w-[220px]">
          <Search className="h-4 w-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-400" aria-hidden="true" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Filter by announcement ID, action, actor, reason…"
            aria-label="Filter audit events"
            className="w-full rounded-lg border border-slate-300 bg-white pl-9 pr-3 py-2 text-sm"
          />
        </div>
        <select
          aria-label="Filter by action"
          value={actionFilter}
          onChange={(e) => setActionFilter(e.target.value)}
          className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm"
        >
          {uniqueActions.map((a) => (
            <option key={a} value={a}>{a === 'ALL' ? 'All Actions' : a}</option>
          ))}
        </select>
      </div>

      {auditQuery.isLoading ? (
        <p className="text-sm text-slate-500">Loading audit events…</p>
      ) : filteredEvents.length === 0 ? (
        <EmptyState
          icon={<ShieldCheck className="h-8 w-8" aria-hidden="true" />}
          title="No Audit Events"
          description="No persisted audit events match your current venue and filter."
        />
      ) : (
        <Card className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase">
              <tr>
                <th className="px-4 py-3">Timestamp</th>
                <th className="px-4 py-3">Action</th>
                <th className="px-4 py-3">Announcement</th>
                <th className="px-4 py-3">Version</th>
                <th className="px-4 py-3">Actor</th>
                <th className="px-4 py-3">Reason / Details</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filteredEvents.map((ev) => (
                <tr key={ev.eventId}>
                  <td className="px-4 py-3 whitespace-nowrap text-slate-500">
                    {new Date(ev.createdAt).toLocaleString()}
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge label={ev.eventType} tone="teal" />
                  </td>
                  <td className="px-4 py-3 font-mono">
                    {ev.announcementId ? (
                      <Link to="/operator/announcements" className="text-[#0D9488] hover:underline">
                        {ev.announcementId}
                      </Link>
                    ) : (
                      '—'
                    )}
                  </td>
                  <td className="px-4 py-3">{ev.actorRole}</td>
                  <td className="px-4 py-3 font-mono text-slate-600">{ev.actorSubject}</td>
                  <td className="px-4 py-3 text-slate-700">{ev.details ?? '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </div>
  );
}
