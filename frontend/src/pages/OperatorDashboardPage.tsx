import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  Building2,
  CheckCircle2,
  ExternalLink,
  FilePlus2,
  GitCompare,
  History,
  Mic,
  QrCode,
  Radio,
} from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import { Card, DomainBadge, ErrorAlert, PageHeader, SkeletonCard } from '../components/ui/UiPrimitives';

export function OperatorDashboardPage() {
  const { selectedTenantId, selectedVenue, venues } = useAuth();

  const verificationQuery = useQuery({
    queryKey: ['verification-queue', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.listPendingVerification(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const conflictsQuery = useQuery({
    queryKey: ['conflicts', selectedTenantId, selectedVenue?.venueId],
    queryFn: () => janSignalApi.listConflicts(selectedTenantId, selectedVenue!.venueId),
    enabled: Boolean(selectedTenantId && selectedVenue?.venueId),
  });

  const activeFeedQuery = useQuery({
    queryKey: ['dashboard-public-feed', selectedVenue?.qrSlug],
    queryFn: () => janSignalApi.getPublicFeed(selectedVenue!.qrSlug, 'en'),
    enabled: Boolean(selectedVenue?.qrSlug),
  });

  const pendingItems = verificationQuery.data?.items ?? [];
  const conflictItems = conflictsQuery.data?.items ?? [];
  const activeItems = activeFeedQuery.data?.items ?? [];

  const renderMetricValue = (isLoading: boolean, isError: boolean, value: number) => {
    if (isLoading) return '…';
    if (isError) return 'Unavailable';
    return String(value);
  };

  return (
    <div className="space-y-6">
      <PageHeader
        breadcrumb="Operator Workspace"
        title="Operational Overview"
        subtitle={
          selectedVenue
            ? `${selectedVenue.name} — Public QR Slug: ${selectedVenue.qrSlug}`
            : 'Select an authorized venue to view live queue and publication metrics.'
        }
        actions={
          <>
            <Link
              to="/operator/announcements/new"
              className="inline-flex items-center gap-2 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white hover:bg-teal-700"
            >
              <Mic className="h-4 w-4" aria-hidden="true" />
              Record / Create
            </Link>
            {selectedVenue?.qrSlug && (
              <Link
                to={`/venue/${selectedVenue.qrSlug}`}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 bg-white px-3.5 py-2 text-sm font-semibold text-[#0F172A] hover:bg-slate-50"
              >
                <ExternalLink className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
                Public Feed
              </Link>
            )}
          </>
        }
      />

      {(verificationQuery.isError || conflictsQuery.isError || activeFeedQuery.isError) && (
        <ErrorAlert
          message="One or more live workspace metrics could not be loaded."
          onRetry={() => {
            void verificationQuery.refetch();
            void conflictsQuery.refetch();
            void activeFeedQuery.refetch();
          }}
        />
      )}

      {verificationQuery.isLoading && conflictsQuery.isLoading ? (
        <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-4">
          <SkeletonCard />
          <SkeletonCard />
          <SkeletonCard />
          <SkeletonCard />
        </div>
      ) : (
        <div className="grid sm:grid-cols-2 lg:grid-cols-4 gap-4">
          <Card className="p-5 space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Active Publications
              </span>
              <Radio className="h-4 w-4 text-[#16A34A]" aria-hidden="true" />
            </div>
            <p className="text-3xl font-bold text-[#0F172A]">
              {renderMetricValue(activeFeedQuery.isLoading, activeFeedQuery.isError, activeItems.length)}
            </p>
            <p className="text-xs text-slate-500">Verified &amp; currently live on QR feed</p>
          </Card>

          <Card className="p-5 space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Pending Verification
              </span>
              <CheckCircle2 className="h-4 w-4 text-[#D97706]" aria-hidden="true" />
            </div>
            <p className="text-3xl font-bold text-[#0F172A]">
              {renderMetricValue(verificationQuery.isLoading, verificationQuery.isError, pendingItems.length)}
            </p>
            <Link to="/operator/verification" className="text-xs font-semibold text-[#0D9488] hover:underline inline-block">
              Review Queue →
            </Link>
          </Card>

          <Card className="p-5 space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Unresolved Conflicts
              </span>
              <GitCompare className="h-4 w-4 text-[#DC2626]" aria-hidden="true" />
            </div>
            <p className="text-3xl font-bold text-[#0F172A]">
              {renderMetricValue(conflictsQuery.isLoading, conflictsQuery.isError, conflictItems.length)}
            </p>
            <Link to="/operator/reconciliation" className="text-xs font-semibold text-[#0D9488] hover:underline inline-block">
              Reconciliation Center →
            </Link>
          </Card>

          <Card className="p-5 space-y-2">
            <div className="flex items-center justify-between">
              <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Available Venues
              </span>
              <Building2 className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
            </div>
            <p className="text-3xl font-bold text-[#0F172A]">{venues.length}</p>
            <Link to="/operator/venues" className="text-xs font-semibold text-[#0D9488] hover:underline inline-block">
              Venue &amp; QR Access →
            </Link>
          </Card>
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-2">
        <Card className="p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="font-bold text-base text-[#0F172A]">Verification Queue Preview</h2>
            <Link to="/operator/verification" className="text-xs font-semibold text-[#0D9488] hover:underline">
              Open Queue
            </Link>
          </div>
          {pendingItems.length === 0 ? (
            <p className="text-xs text-slate-500">No announcements awaiting verification right now.</p>
          ) : (
            <ul className="divide-y divide-slate-100">
              {pendingItems.slice(0, 3).map((item) => (
                <li key={`${item.announcementId}-v${item.versionNumber}`} className="py-2.5 flex items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-sm font-semibold text-[#0F172A] truncate">{item.content.title}</p>
                    <p className="text-xs text-slate-500">
                      v{item.versionNumber} · {item.content.location ?? 'Location unstated'}
                    </p>
                  </div>
                  <StatusBadge label={item.verificationStatus} tone={toneForStatus(item.verificationStatus)} />
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card className="p-5 space-y-3">
          <div className="flex items-center justify-between">
            <h2 className="font-bold text-base text-[#0F172A]">Reconciliation Attention Panel</h2>
            <Link to="/operator/reconciliation" className="text-xs font-semibold text-[#0D9488] hover:underline">
              Open Center
            </Link>
          </div>
          {conflictItems.length === 0 ? (
            <p className="text-xs text-slate-500">No pending reconciliation conflicts for this venue.</p>
          ) : (
            <ul className="divide-y divide-slate-100">
              {conflictItems.slice(0, 3).map((c) => (
                <li key={c.reconciliationId} className="py-2.5 flex items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-sm font-semibold text-[#0F172A] truncate">{c.reconciliationId}</p>
                    <p className="text-xs text-slate-500">
                      Candidate {c.selectedAnnouncementId} v{c.selectedVersion}
                    </p>
                  </div>
                  <StatusBadge label={c.matchOutcome} tone={toneForStatus(c.matchOutcome)} />
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      {selectedVenue && (
        <Card className="p-5 flex flex-wrap items-center justify-between gap-4">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <DomainBadge domain={selectedVenue.domainType} />
              <StatusBadge label={selectedVenue.status ?? 'ACTIVE'} tone="success" />
            </div>
            <p className="text-sm font-bold text-[#0F172A]">{selectedVenue.name}</p>
            <p className="text-xs text-slate-500">
              Venue ID: {selectedVenue.venueId} · Public QR: /venue/{selectedVenue.qrSlug}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Link
              to="/operator/announcements/new"
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
            >
              <FilePlus2 className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
              New Draft
            </Link>
            <Link
              to="/operator/announcements"
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
            >
              <History className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
              History
            </Link>
            <Link
              to="/operator/venues"
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
            >
              <QrCode className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
              QR Code
            </Link>
          </div>
        </Card>
      )}
    </div>
  );
}
