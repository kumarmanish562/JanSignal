import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Building2, Copy, MapPin, ShieldCheck, Users } from 'lucide-react';
import { QRCodeSVG } from 'qrcode.react';
import { useAuth } from '../features/auth/AuthContext';
import { janSignalApi } from '../services/janSignalApi';
import { StatusBadge, toneForStatus } from '../components/StatusBadge';
import { SUPPORTED_LANGUAGES } from '../lib/languages';
import { env } from '../lib/env';

const DOMAIN_OPTIONS = ['RAILWAY', 'AIRPORT', 'HOSPITAL', 'UNIVERSITY', 'WEDDING', 'FESTIVAL'] as const;
const ROLE_OPTIONS = ['OPERATOR', 'VERIFIER', 'TENANT_ADMIN'] as const;

type AdminTab = 'tenant' | 'venues' | 'operators';

export function AdminWorkspacePage() {
  const { selectedTenantId, me } = useAuth();
  const queryClient = useQueryClient();
  const [tab, setTab] = useState<AdminTab>('venues');
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const [tenantName, setTenantName] = useState('');
  const [tenantStatus, setTenantStatus] = useState<'ACTIVE' | 'SUSPENDED'>('ACTIVE');

  const [venueId, setVenueId] = useState('');
  const [venueName, setVenueName] = useState('');
  const [domainType, setDomainType] = useState<string>('RAILWAY');
  const [qrOrSlug, setQrOrSlug] = useState('');
  const [defaultLang, setDefaultLang] = useState('en');

  const [opSubject, setOpSubject] = useState('');
  const [opRoles, setOpRoles] = useState<string[]>(['OPERATOR']);
  const [opVenues, setOpVenues] = useState<string[]>([]);
  const [opStatus, setOpStatus] = useState<'ACTIVE' | 'SUSPENDED'>('ACTIVE');

  const tenantQuery = useQuery({
    queryKey: ['admin-tenant', selectedTenantId],
    queryFn: () => janSignalApi.getAdminTenant(selectedTenantId),
    enabled: Boolean(selectedTenantId),
  });

  const venuesQuery = useQuery({
    queryKey: ['admin-venues', selectedTenantId],
    queryFn: () => janSignalApi.listAdminVenues(selectedTenantId),
    enabled: Boolean(selectedTenantId),
  });

  const operatorsQuery = useQuery({
    queryKey: ['admin-operators', selectedTenantId],
    queryFn: () => janSignalApi.listAdminOperators(selectedTenantId),
    enabled: Boolean(selectedTenantId),
  });

  const clearStatus = () => {
    setFeedback(null);
    setErrorMsg(null);
  };

  const handleSaveTenant = async (e: React.FormEvent) => {
    e.preventDefault();
    clearStatus();
    try {
      const updated = await janSignalApi.updateAdminTenant(selectedTenantId, {
        name: tenantName.trim() || tenantQuery.data?.name || '',
        status: tenantStatus,
      });
      setFeedback(`Updated tenant ${updated.tenantId} (${updated.status}).`);
      await queryClient.invalidateQueries({ queryKey: ['admin-tenant', selectedTenantId] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to update tenant.');
    }
  };

  const handleCreateVenue = async (e: React.FormEvent) => {
    e.preventDefault();
    clearStatus();
    try {
      const created = await janSignalApi.createAdminVenue(selectedTenantId, {
        venueId: venueId.trim().toLowerCase(),
        name: venueName.trim(),
        domainType,
        timezone: 'Asia/Kolkata',
        defaultLanguage: defaultLang,
        supportedLanguages: [defaultLang, 'hi'].filter((v, i, a) => a.indexOf(v) === i),
        qrOrSlug: qrOrSlug.trim().toLowerCase(),
      });
      setFeedback(`Created venue ${created.venueId} (QR: /venue/${created.qrOrSlug}).`);
      setVenueId('');
      setVenueName('');
      setQrOrSlug('');
      await queryClient.invalidateQueries({ queryKey: ['admin-venues', selectedTenantId] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to create venue.');
    }
  };

  const handleToggleVenueStatus = async (venue: {
    venueId: string;
    name: string;
    domainType: string;
    timezone: string;
    defaultLanguage: string;
    supportedLanguages: string[];
    status: string;
  }) => {
    clearStatus();
    const nextStatus = venue.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
    try {
      await janSignalApi.updateAdminVenue(selectedTenantId, venue.venueId, {
        name: venue.name,
        domainType: venue.domainType,
        timezone: venue.timezone || 'Asia/Kolkata',
        defaultLanguage: venue.defaultLanguage || 'en',
        supportedLanguages: venue.supportedLanguages || ['en'],
        status: nextStatus,
      });
      setFeedback(`Venue ${venue.venueId} status updated to ${nextStatus}.`);
      await queryClient.invalidateQueries({ queryKey: ['admin-venues', selectedTenantId] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to update venue.');
    }
  };

  const handleUpsertOperator = async (e: React.FormEvent) => {
    e.preventDefault();
    clearStatus();
    if (!me?.issuer) {
      setErrorMsg('Authenticated issuer not available.');
      return;
    }
    try {
      const saved = await janSignalApi.upsertAdminOperator(selectedTenantId, {
        issuer: me.issuer,
        subject: opSubject.trim(),
        roles: opRoles,
        venueIds: opVenues,
        status: opStatus,
      });
      setFeedback(`Saved operator membership for ${saved.subject} (${saved.status}).`);
      setOpSubject('');
      await queryClient.invalidateQueries({ queryKey: ['admin-operators', selectedTenantId] });
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Failed to save operator membership.');
    }
  };

  const toggleRole = (role: string) => {
    setOpRoles((prev) => (prev.includes(role) ? prev.filter((r) => r !== role) : [...prev, role]));
  };

  const toggleVenue = (id: string) => {
    setOpVenues((prev) => (prev.includes(id) ? prev.filter((v) => v !== id) : [...prev, id]));
  };

  const venues = venuesQuery.data ?? [];
  const operators = operatorsQuery.data ?? [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold text-[#0F172A] flex items-center gap-2">
            <ShieldCheck className="h-6 w-6 text-[#0D9488]" aria-hidden="true" />
            Tenant Administration
          </h1>
          <p className="text-sm text-slate-600 mt-1">
            Manage workspace settings, multi-domain venues, QR slugs, and role-based operator memberships. Requires TENANT_ADMIN role.
          </p>
        </div>
      </div>

      <div role="tablist" aria-label="Administration sections" className="flex flex-wrap gap-2 border-b border-slate-200 pb-2">
        {[
          { id: 'venues' as const, label: `Venues (${venues.length})`, icon: MapPin },
          { id: 'operators' as const, label: `Operators (${operators.length})`, icon: Users },
          { id: 'tenant' as const, label: 'Tenant Settings', icon: Building2 },
        ].map(({ id, label, icon: Icon }) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={tab === id}
            onClick={() => setTab(id)}
            className={`inline-flex items-center gap-1.5 rounded-lg px-3.5 py-2 text-xs font-semibold transition-colors ${
              tab === id ? 'bg-[#0D9488] text-white' : 'bg-white border border-slate-200 text-slate-700 hover:bg-slate-50'
            }`}
          >
            <Icon className="h-3.5 w-3.5" aria-hidden="true" />
            {label}
          </button>
        ))}
      </div>

      {errorMsg && <div role="alert" className="rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-[#DC2626]">{errorMsg}</div>}
      {feedback && <div role="status" className="rounded-lg border border-teal-200 bg-teal-50 p-3 text-sm text-[#0D9488]">{feedback}</div>}

      {tab === 'tenant' && (
        <form onSubmit={handleSaveTenant} className="bg-white rounded-xl border border-slate-200 p-6 space-y-4 max-w-xl">
          <h2 className="font-bold text-base text-[#0F172A]">Tenant Workspace Settings</h2>
          <p className="text-xs text-slate-500">Tenant ID: <strong>{tenantQuery.data?.tenantId ?? selectedTenantId}</strong></p>
          <div>
            <label htmlFor="tenant-name" className="block text-xs font-semibold text-slate-700 mb-1">Workspace Name</label>
            <input
              id="tenant-name"
              type="text"
              value={tenantName}
              onChange={(e) => setTenantName(e.target.value)}
              placeholder={tenantQuery.data?.name ?? 'JanSignal Workspace'}
              className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
            />
          </div>
          <div>
            <label htmlFor="tenant-status" className="block text-xs font-semibold text-slate-700 mb-1">Status</label>
            <select
              id="tenant-status"
              value={tenantStatus}
              onChange={(e) => setTenantStatus(e.target.value as 'ACTIVE' | 'SUSPENDED')}
              className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
            >
              <option value="ACTIVE">ACTIVE</option>
              <option value="SUSPENDED">SUSPENDED</option>
            </select>
          </div>
          <button type="submit" className="rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white">
            Save Tenant Settings
          </button>
        </form>
      )}

      {tab === 'venues' && (
        <div className="grid gap-6 lg:grid-cols-2">
          <div className="space-y-3">
            <h2 className="font-bold text-base text-[#0F172A]">Registered Venues</h2>
            {venuesQuery.isLoading ? (
              <p className="text-sm text-slate-500">Loading venues…</p>
            ) : venues.length === 0 ? (
              <div className="bg-white rounded-xl border border-slate-200 p-6 text-sm text-slate-500">
                No venues registered in this tenant yet.
              </div>
            ) : (
              venues.map((v) => {
                const publicUrl = `${env.publicBaseUrl}/venue/${v.qrOrSlug}`;
                return (
                  <div key={v.venueId} className="bg-white rounded-xl border border-slate-200 p-4 flex flex-wrap items-center justify-between gap-3">
                    <div className="flex items-center gap-3">
                      <QRCodeSVG value={publicUrl} size={44} />
                      <div>
                        <p className="font-bold text-sm text-[#0F172A]">{v.name}</p>
                        <p className="text-xs text-slate-500">
                          ID: {v.venueId} · QR: /venue/{v.qrOrSlug} · {v.domainType}
                        </p>
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      <StatusBadge label={v.status} tone={toneForStatus(v.status)} />
                      <button
                        type="button"
                        onClick={() => {
                          void navigator.clipboard?.writeText(publicUrl);
                          setFeedback(`Copied public link: ${publicUrl}`);
                        }}
                        className="inline-flex items-center gap-1 rounded-lg border border-slate-300 px-2.5 py-1 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                      >
                        <Copy className="h-3 w-3" aria-hidden="true" />
                        Copy Link
                      </button>
                      <button
                        type="button"
                        onClick={() => void handleToggleVenueStatus(v)}
                        className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs font-semibold text-slate-700 hover:bg-slate-50"
                      >
                        {v.status === 'ACTIVE' ? 'Deactivate' : 'Activate'}
                      </button>
                    </div>
                  </div>
                );
              })
            )}
          </div>

          <form onSubmit={handleCreateVenue} className="bg-white rounded-xl border border-slate-200 p-5 space-y-3 h-fit">
            <h2 className="font-bold text-base text-[#0F172A]">Create Venue</h2>
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <label htmlFor="new-venue-id" className="block text-xs font-semibold text-slate-700 mb-1">Venue ID</label>
                <input
                  id="new-venue-id"
                  required
                  value={venueId}
                  onChange={(e) => setVenueId(e.target.value)}
                  placeholder="ven-demo-air-01"
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
              <div>
                <label htmlFor="new-venue-slug" className="block text-xs font-semibold text-slate-700 mb-1">Public QR Slug</label>
                <input
                  id="new-venue-slug"
                  required
                  value={qrOrSlug}
                  onChange={(e) => setQrOrSlug(e.target.value)}
                  placeholder="demo-airport-t1"
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                />
              </div>
            </div>
            <div>
              <label htmlFor="new-venue-name" className="block text-xs font-semibold text-slate-700 mb-1">Venue Name</label>
              <input
                id="new-venue-name"
                required
                value={venueName}
                onChange={(e) => setVenueName(e.target.value)}
                placeholder="Simulated Terminal 1"
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
              />
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <div>
                <label htmlFor="new-venue-domain" className="block text-xs font-semibold text-slate-700 mb-1">Domain</label>
                <select
                  id="new-venue-domain"
                  value={domainType}
                  onChange={(e) => setDomainType(e.target.value)}
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                >
                  {DOMAIN_OPTIONS.map((d) => (
                    <option key={d} value={d}>{d}</option>
                  ))}
                </select>
              </div>
              <div>
                <label htmlFor="new-venue-lang" className="block text-xs font-semibold text-slate-700 mb-1">Default Language</label>
                <select
                  id="new-venue-lang"
                  value={defaultLang}
                  onChange={(e) => setDefaultLang(e.target.value)}
                  className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm"
                >
                  {SUPPORTED_LANGUAGES.map((l) => (
                    <option key={l.code} value={l.code}>{l.englishName} ({l.nativeName})</option>
                  ))}
                </select>
              </div>
            </div>
            <button type="submit" className="w-full rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white">
              Create Venue &amp; Public QR Lookup
            </button>
          </form>
        </div>
      )}

      {tab === 'operators' && (
        <div className="grid gap-6 lg:grid-cols-2">
          <div className="space-y-3">
            <h2 className="font-bold text-base text-[#0F172A]">Tenant Operators</h2>
            {operatorsQuery.isLoading ? (
              <p className="text-sm text-slate-500">Loading operators…</p>
            ) : operators.length === 0 ? (
              <div className="bg-white rounded-xl border border-slate-200 p-6 text-sm text-slate-500">
                No operators found for this tenant.
              </div>
            ) : (
              operators.map((op) => (
                <div key={`${op.issuer}#${op.subject}`} className="bg-white rounded-xl border border-slate-200 p-4 space-y-2">
                  <div className="flex items-center justify-between gap-2">
                    <p className="font-mono text-xs font-semibold text-[#0F172A] break-all">{op.subject}</p>
                    <StatusBadge label={op.status} tone={toneForStatus(op.status)} />
                  </div>
                  <p className="text-xs text-slate-600">Roles: <strong>{op.roles.join(', ')}</strong></p>
                  <p className="text-xs text-slate-600">Venues: <strong>{op.venueIds.join(', ')}</strong></p>
                </div>
              ))
            )}
          </div>

          <form onSubmit={handleUpsertOperator} className="bg-white rounded-xl border border-slate-200 p-5 space-y-3 h-fit">
            <h2 className="font-bold text-base text-[#0F172A]">Add / Update Operator</h2>
            <div>
              <label htmlFor="op-subject" className="block text-xs font-semibold text-slate-700 mb-1">Cognito Subject (sub)</label>
              <input
                id="op-subject"
                required
                value={opSubject}
                onChange={(e) => setOpSubject(e.target.value)}
                placeholder="61e3ed4a-6051-7077-a514-632b85be5516"
                className="w-full rounded-lg border border-slate-300 px-3 py-2 text-sm font-mono"
              />
            </div>
            <div>
              <span className="block text-xs font-semibold text-slate-700 mb-1">Roles</span>
              <div className="flex flex-wrap gap-2">
                {ROLE_OPTIONS.map((role) => (
                  <label key={role} className="inline-flex items-center gap-1.5 text-xs bg-slate-50 border border-slate-200 rounded-lg px-2.5 py-1.5 cursor-pointer">
                    <input type="checkbox" checked={opRoles.includes(role)} onChange={() => toggleRole(role)} />
                    {role}
                  </label>
                ))}
              </div>
            </div>
            <div>
              <span className="block text-xs font-semibold text-slate-700 mb-1">Assigned Venues</span>
              <div className="flex flex-wrap gap-2">
                {venues.map((v) => (
                  <label key={v.venueId} className="inline-flex items-center gap-1.5 text-xs bg-slate-50 border border-slate-200 rounded-lg px-2.5 py-1.5 cursor-pointer">
                    <input type="checkbox" checked={opVenues.includes(v.venueId)} onChange={() => toggleVenue(v.venueId)} />
                    {v.venueId}
                  </label>
                ))}
              </div>
            </div>
            <div>
              <label htmlFor="op-status" className="block text-xs font-semibold text-slate-700 mb-1">Status</label>
              <select
                id="op-status"
                value={opStatus}
                onChange={(e) => setOpStatus(e.target.value as 'ACTIVE' | 'SUSPENDED')}
                className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
              >
                <option value="ACTIVE">ACTIVE</option>
                <option value="SUSPENDED">SUSPENDED</option>
              </select>
            </div>
            <button
              type="submit"
              disabled={opRoles.length === 0 || opVenues.length === 0}
              className="w-full rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50"
            >
              Save Operator Membership
            </button>
          </form>
        </div>
      )}
    </div>
  );
}
