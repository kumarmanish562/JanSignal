import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { Activity, BarChart3, CheckCircle2, GitCompare, Radio, RefreshCw } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { Card, ErrorAlert, PageHeader, SkeletonCard } from '../components/ui/UiPrimitives';

function BreakdownCard({
  title,
  entries,
  emptyLabel,
}: {
  title: string;
  entries: Record<string, number>;
  emptyLabel: string;
}) {
  const items = Object.entries(entries);
  const max = Math.max(1, ...items.map(([, v]) => v));

  return (
    <Card className="p-5 space-y-3">
      <h2 className="font-bold text-sm text-[#0F172A]">{title}</h2>
      {items.length === 0 ? (
        <p className="text-xs text-slate-500">{emptyLabel}</p>
      ) : (
        <div className="space-y-2.5">
          {items.map(([label, count]) => (
            <div key={label} className="space-y-1">
              <div className="flex justify-between text-xs">
                <span className="font-medium text-slate-700">{label}</span>
                <span className="font-bold text-[#0F172A]">{count}</span>
              </div>
              <div className="h-2 w-full rounded-full bg-slate-100 overflow-hidden" aria-hidden="true">
                <div
                  className="h-full bg-[#0D9488]"
                  style={{ width: `${Math.round((count / max) * 100)}%` }}
                />
              </div>
            </div>
          ))}
        </div>
      )}
    </Card>
  );
}

export function AnalyticsPage() {
  const { selectedTenantId, selectedVenue } = useAuth();

  const analyticsQuery = useQuery({
    queryKey: ['venue-analytics', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.getVenueAnalytics(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const data = analyticsQuery.data;

  const formatCount = (count: number, truncated: boolean) => (truncated ? `${count}+` : String(count));

  return (
    <div className="space-y-6">
      <PageHeader
        breadcrumb="Observability & Insights"
        title="Venue Operational Analytics"
        subtitle={
          selectedVenue
            ? `Real bounded DynamoDB metrics for ${selectedVenue.name} (${selectedVenue.domainType}).`
            : 'Select an authorized venue to view analytics.'
        }
        actions={
          <button
            type="button"
            onClick={() => void analyticsQuery.refetch()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${analyticsQuery.isFetching ? 'animate-spin' : ''}`} aria-hidden="true" />
            Refresh
          </button>
        }
      />

      {analyticsQuery.isError && (
        <ErrorAlert
          message="Analytics data could not be loaded for this venue."
          onRetry={() => void analyticsQuery.refetch()}
        />
      )}

      {analyticsQuery.isLoading ? (
        <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-4">
          <SkeletonCard />
          <SkeletonCard />
          <SkeletonCard />
          <SkeletonCard />
        </div>
      ) : data ? (
        <>
          <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <Card className="p-5 space-y-1.5">
              <div className="flex items-center justify-between text-xs font-semibold uppercase text-slate-500">
                <span>Active Publications</span>
                <Radio className="h-4 w-4 text-[#16A34A]" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-[#0F172A]">
                {formatCount(data.activePublicationsCount, data.activePublicationsTruncated)}
              </p>
              <p className="text-[11px] text-slate-500">Bounded query (max {data.boundedQueryLimit})</p>
            </Card>

            <Card className="p-5 space-y-1.5">
              <div className="flex items-center justify-between text-xs font-semibold uppercase text-slate-500">
                <span>Pending Verification</span>
                <CheckCircle2 className="h-4 w-4 text-[#D97706]" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-[#0F172A]">
                {formatCount(data.pendingVerificationCount, data.pendingVerificationTruncated)}
              </p>
              <Link to="/operator/verification" className="text-xs font-semibold text-[#0D9488] hover:underline">
                Review Queue →
              </Link>
            </Card>

            <Card className="p-5 space-y-1.5">
              <div className="flex items-center justify-between text-xs font-semibold uppercase text-slate-500">
                <span>Pending Conflicts</span>
                <GitCompare className="h-4 w-4 text-[#DC2626]" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-[#0F172A]">
                {formatCount(data.pendingConflictsCount, data.pendingConflictsTruncated)}
              </p>
              <Link to="/operator/reconciliation" className="text-xs font-semibold text-[#0D9488] hover:underline">
                Reconciliation Center →
              </Link>
            </Card>

            <Card className="p-5 space-y-1.5">
              <div className="flex items-center justify-between text-xs font-semibold uppercase text-slate-500">
                <span>Live SSE Clients</span>
                <Activity className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
              </div>
              <p className="text-3xl font-bold text-[#0F172A]">{data.liveSseConnections}</p>
              <p className="text-[11px] text-slate-500">Current backend instance</p>
            </Card>
          </div>

          <div className="grid gap-6 md:grid-cols-2">
            <BreakdownCard
              title="Active Announcements by Category"
              entries={data.activeByCategory}
              emptyLabel="No active publications in this venue."
            />
            <BreakdownCard
              title="Reconciliation Conflicts by Outcome"
              entries={data.conflictsByOutcome}
              emptyLabel="No pending reconciliation conflicts."
            />
            <BreakdownCard
              title="Active Announcements by Priority"
              entries={data.activeByPriority}
              emptyLabel="No active publications in this venue."
            />
            <BreakdownCard
              title="Recent Audit Actions (Last 20)"
              entries={data.recentAuditActions}
              emptyLabel="No recent audit events recorded."
            />
          </div>

          <Card className="p-5 flex flex-wrap items-center justify-between gap-4 text-xs text-slate-600">
            <div className="flex items-center gap-2">
              <BarChart3 className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
              <span>
                Process-lifetime events (since server start):{' '}
                <strong>{data.processMetrics.publicationsInProcess}</strong> published,{' '}
                <strong>{data.processMetrics.supersessionsInProcess}</strong> superseded,{' '}
                <strong>{data.processMetrics.withdrawalsInProcess}</strong> withdrawn.
              </span>
            </div>
            <span>Generated: {new Date(data.generatedAt).toLocaleString()}</span>
          </Card>
        </>
      ) : null}
    </div>
  );
}
