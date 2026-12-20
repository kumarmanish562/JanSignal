import { useState } from 'react';
import { Link, NavLink, Outlet } from 'react-router-dom';
import {
  BarChart3,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  FilePlus2,
  GitCompare,
  History,
  Languages,
  LayoutDashboard,
  LogOut,
  Menu,
  QrCode,
  Radio,
  ScrollText,
  ShieldCheck,
  X,
} from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';

export function OperatorLayout() {
  const {
    me,
    tenants,
    venues,
    roles,
    selectedTenantId,
    selectedVenue,
    setSelectedTenantId,
    setSelectedVenueId,
    logout,
  } = useAuth();
  const [collapsed, setCollapsed] = useState(false);
  const [mobileOpen, setMobileOpen] = useState(false);

  const isTenantAdmin = roles.includes('TENANT_ADMIN');

  const navItems = [
    { to: '/operator/dashboard', label: 'Overview', icon: LayoutDashboard },
    { to: '/operator/announcements/new', label: 'Create Announcement', icon: FilePlus2 },
    { to: '/operator/verification', label: 'Verification Queue', icon: CheckCircle2 },
    { to: '/operator/reconciliation', label: 'Reconciliation Center', icon: GitCompare },
    { to: '/operator/announcements', label: 'Announcement History', icon: History },
    { to: '/operator/translations', label: 'Translation Center', icon: Languages },
    { to: '/operator/analytics', label: 'Analytics', icon: BarChart3 },
    { to: '/operator/audit', label: 'Audit Center', icon: ScrollText },
    { to: '/operator/venues', label: 'Venue & QR Management', icon: QrCode },
    ...(isTenantAdmin ? [{ to: '/operator/admin', label: 'Administration', icon: ShieldCheck }] : []),
  ];

  const renderNavLinks = (isCollapsed: boolean) => (
    <nav aria-label="Operator navigation" className="p-3 space-y-1">
      {navItems.map(({ to, label, icon: Icon }) => (
        <NavLink
          key={to}
          to={to}
          onClick={() => setMobileOpen(false)}
          title={isCollapsed ? label : undefined}
          className={({ isActive }) =>
            `flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors ${
              isActive
                ? 'bg-[#0D9488] text-white'
                : 'text-slate-300 hover:bg-slate-800 hover:text-white'
            }`
          }
        >
          <Icon className="h-4 w-4 shrink-0" aria-hidden="true" />
          {!isCollapsed && <span className="truncate">{label}</span>}
        </NavLink>
      ))}
    </nav>
  );

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-[#0F172A] flex flex-col md:flex-row overflow-x-hidden">
      {/* Desktop Collapsible Sidebar */}
      <aside
        className={`hidden md:flex md:flex-col bg-[#0F172A] text-white flex-shrink-0 transition-all duration-150 ${
          collapsed ? 'w-16' : 'w-64'
        }`}
      >
        <div className="p-4 border-b border-slate-800 flex items-center justify-between gap-2">
          <Link to="/" className="flex items-center gap-2 font-bold text-lg tracking-tight min-w-0">
            <Radio className="h-5 w-5 text-[#0D9488] shrink-0" aria-hidden="true" />
            {!collapsed && <span className="truncate">JanSignal</span>}
          </Link>
          <button
            type="button"
            onClick={() => setCollapsed((v) => !v)}
            aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
            className="rounded-lg p-1 text-slate-400 hover:text-white hover:bg-slate-800"
          >
            {collapsed ? <ChevronRight className="h-4 w-4" /> : <ChevronLeft className="h-4 w-4" />}
          </button>
        </div>

        <div className="flex-1 overflow-y-auto">{renderNavLinks(collapsed)}</div>

        {!collapsed && (
          <div className="p-4 border-t border-slate-800 text-[11px] text-slate-400">
            Every Voice. Every Language. Every Person.
          </div>
        )}
      </aside>

      {/* Mobile Drawer Overlay */}
      {mobileOpen && (
        <div className="fixed inset-0 z-50 md:hidden flex">
          <div
            className="fixed inset-0 bg-black/50"
            aria-hidden="true"
            onClick={() => setMobileOpen(false)}
          />
          <aside className="relative z-10 w-72 max-w-[85vw] bg-[#0F172A] text-white flex flex-col h-full">
            <div className="p-4 border-b border-slate-800 flex items-center justify-between">
              <Link to="/" className="flex items-center gap-2 font-bold text-lg">
                <Radio className="h-5 w-5 text-[#0D9488]" aria-hidden="true" />
                <span>JanSignal</span>
              </Link>
              <button
                type="button"
                aria-label="Close navigation menu"
                onClick={() => setMobileOpen(false)}
                className="rounded-lg p-1 text-slate-300 hover:text-white"
              >
                <X className="h-5 w-5" />
              </button>
            </div>
            <div className="flex-1 overflow-y-auto">{renderNavLinks(false)}</div>
          </aside>
        </div>
      )}

      <div className="flex-1 flex flex-col min-w-0">
        <header className="bg-white border-b border-slate-200 px-4 sm:px-6 py-3 flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileOpen(true)}
              aria-label="Open navigation menu"
              className="md:hidden rounded-lg border border-slate-300 p-2 text-slate-700 hover:bg-slate-50"
            >
              <Menu className="h-4 w-4" />
            </button>

            {tenants.length > 1 && (
              <div className="flex items-center gap-2">
                <label htmlFor="tenant-selector" className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                  Tenant
                </label>
                <select
                  id="tenant-selector"
                  value={selectedTenantId}
                  onChange={(e) => setSelectedTenantId(e.target.value)}
                  className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-sm font-medium text-[#0F172A]"
                >
                  {tenants.map((t) => (
                    <option key={t.tenantId} value={t.tenantId}>
                      {t.name}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div className="flex items-center gap-2">
              <label htmlFor="venue-selector" className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Active Venue
              </label>
              <select
                id="venue-selector"
                value={selectedVenue?.venueId ?? ''}
                onChange={(e) => setSelectedVenueId(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-[#0F172A] max-w-[240px] sm:max-w-xs"
              >
                {venues.map((v) => (
                  <option key={v.venueId} value={v.venueId}>
                    {v.name} ({v.domainType})
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="flex items-center gap-3">
            <span className="text-xs text-slate-600 hidden sm:inline">
              Operator: <strong className="text-[#0F172A]">{me?.email ?? me?.subject ?? 'Authenticated'}</strong>
            </span>
            <button
              type="button"
              onClick={logout}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-100"
            >
              <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
              Sign Out
            </button>
          </div>
        </header>

        <main className="flex-1 p-4 sm:p-6 max-w-6xl w-full mx-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
