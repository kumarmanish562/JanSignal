import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { CheckCircle2, FilePlus2, GitCompare, History, QrCode } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge } from '../components/StatusBadge';

export function OperatorDashboardPage() {
  const { selectedTenantId, selectedVenue } = useAuth();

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

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-[#0F172A]">Operator Dashboard</h1>
          <p className="text-sm text-slate-600 mt-1">
            {selectedVenue
              ? `${selectedVenue.name} (${selectedVenue.domainType}) — QR Slug: ${selectedVenue.qrSlug}`
              : 'Select an authorized venue above'}
          </p>
        </div>
        <Link
          to="/operator/announcements/new"
          className="inline-flex items-center gap-2 rounded-lg bg-[#0D9488] px-4 py-2.5 text-sm font-semibold text-white hover:bg-teal-700"
        >
          <FilePlus2 className="h-4 w-4" aria-hidden="true" />
          Create Announcement
        </Link>
      </div>

      <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
        <div className="bg-white rounded-xl border border-slate-200 p-5 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Pending Verification
            </span>
            <CheckCircle2 className="h-4 w-4 text-[#D97706]" aria-hidden="true" />
          </div>
          <p className="text-3xl font-bold text-[#0F172A]">
            {verificationQuery.isLoading ? '…' : verificationQuery.data?.items.length ?? 0}
          </p>
          <Link to="/operator/verification" className="text-xs font-semibold text-[#0D9488] hover:underline">
            Review Verification Queue →
          </Link>
        </div>

        <div className="bg-white rounded-xl border border-slate-200 p-5 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Pending Conflicts
            </span>
            <GitCompare className="h-4 w-4 text-[#DC2626]" aria-hidden="true" />
          </div>
          <p className="text-3xl font-bold text-[#0F172A]">
            {conflictsQuery.isLoading ? '…' : conflictsQuery.data?.items.length ?? 0}
          </p>
          <Link to="/operator/reconciliation" className="text-xs font-semibold text-[#0D9488] hover:underline">
            Resolve Conflicts →
          </Link>
        </div>

        <div className="bg-white rounded-xl border border-slate-200 p-5 space-y-2">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Public QR Access
            </span>
            <QrCode className="h-4 w-4 text-[#0D9488]" aria-hidden="true" />
          </div>
          <div className="pt-1">
            <StatusBadge label={selectedVenue?.status ?? 'ACTIVE'} tone="success" />
          </div>
          <Link to="/operator/venues" className="block text-xs font-semibold text-[#0D9488] hover:underline pt-1">
            View & Download Venue QR →
          </Link>
        </div>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 p-5 flex flex-wrap items-center justify-between gap-4">
        <div className="flex items-center gap-3">
          <History className="h-5 w-5 text-[#0D9488]" aria-hidden="true" />
          <div>
            <h2 className="font-semibold text-sm">Version & Audit History</h2>
            <p className="text-xs text-slate-600">
              Inspect preserved historical versions, current publications, and superseded announcements.
            </p>
          </div>
        </div>
        <Link
          to="/operator/announcements"
          className="rounded-lg border border-slate-300 px-3.5 py-2 text-xs font-semibold text-[#0F172A] hover:bg-slate-50"
        >
          Open History Lookup
        </Link>
      </div>
    </div>
  );
}
