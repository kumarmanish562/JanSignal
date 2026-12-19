import { Link, NavLink, Outlet } from 'react-router-dom';
import {
  CheckCircle2,
  FilePlus2,
  GitCompare,
  History,
  LayoutDashboard,
  LogOut,
  QrCode,
  Radio,
} from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';

const NAV_ITEMS = [
  { to: '/operator/dashboard', label: 'Dashboard', icon: LayoutDashboard },
  { to: '/operator/announcements/new', label: 'Create Announcement', icon: FilePlus2 },
  { to: '/operator/verification', label: 'Verification Queue', icon: CheckCircle2 },
  { to: '/operator/reconciliation', label: 'Conflict Resolution', icon: GitCompare },
  { to: '/operator/announcements', label: 'History', icon: History },
  { to: '/operator/venues', label: 'Venue QR Access', icon: QrCode },
];

export function OperatorLayout() {
  const { me, venues, selectedVenue, setSelectedVenueId, logout } = useAuth();

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-[#0F172A] flex flex-col md:flex-row">
      <aside className="w-full md:w-64 bg-[#0F172A] text-white flex-shrink-0">
        <div className="p-5 border-b border-slate-800 flex items-center justify-between">
          <Link to="/" className="flex items-center gap-2 font-bold text-lg tracking-tight">
            <Radio className="h-5 w-5 text-[#0D9488]" aria-hidden="true" />
            <span>JanSignal</span>
          </Link>
        </div>

        <nav aria-label="Operator navigation" className="p-3 space-y-1">
          {NAV_ITEMS.map(({ to, label, icon: Icon }) => (
            <NavLink
              key={to}
              to={to}
              className={({ isActive }) =>
                `flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors ${
                  isActive
                    ? 'bg-[#0D9488] text-white'
                    : 'text-slate-300 hover:bg-slate-800 hover:text-white'
                }`
              }
            >
              <Icon className="h-4 w-4" aria-hidden="true" />
              <span>{label}</span>
            </NavLink>
          ))}
        </nav>
      </aside>

      <div className="flex-1 flex flex-col min-w-0">
        <header className="bg-white border-b border-slate-200 px-6 py-3.5 flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <label htmlFor="venue-selector" className="text-xs font-semibold uppercase tracking-wider text-slate-500">
              Active Venue
            </label>
            <select
              id="venue-selector"
              value={selectedVenue?.venueId ?? ''}
              onChange={(e) => setSelectedVenueId(e.target.value)}
              className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-[#0F172A]"
            >
              {venues.map((v) => (
                <option key={v.venueId} value={v.venueId}>
                  {v.name} ({v.domainType})
                </option>
              ))}
            </select>
          </div>

          <div className="flex items-center gap-4">
            <span className="text-xs text-slate-600">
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

        <main className="flex-1 p-6 max-w-6xl w-full mx-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
