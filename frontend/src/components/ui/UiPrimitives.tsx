import type { ReactNode } from 'react';
import {
  AlertTriangle,
  Building2,
  GraduationCap,
  Heart,
  Plane,
  RefreshCw,
  Sparkles,
  Stethoscope,
  Train,
} from 'lucide-react';
import type { DomainType } from '../../types/api';

export function PageHeader({
  title,
  subtitle,
  breadcrumb,
  actions,
}: {
  title: string;
  subtitle?: string;
  breadcrumb?: string;
  actions?: ReactNode;
}) {
  return (
    <div className="flex flex-wrap items-start justify-between gap-4">
      <div>
        {breadcrumb && (
          <p className="text-xs font-semibold uppercase tracking-wider text-[#0D9488] mb-1">
            {breadcrumb}
          </p>
        )}
        <h1 className="text-2xl font-bold text-[#0F172A] tracking-tight">{title}</h1>
        {subtitle && <p className="text-sm text-slate-600 mt-1">{subtitle}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function Card({
  children,
  className = '',
}: {
  children: ReactNode;
  className?: string;
}) {
  return (
    <div className={`bg-white rounded-xl border border-slate-200 shadow-xs ${className}`}>
      {children}
    </div>
  );
}

export function SkeletonCard() {
  return (
    <div className="bg-white rounded-xl border border-slate-200 p-5 space-y-3 animate-pulse" aria-hidden="true">
      <div className="h-3 w-24 rounded bg-slate-200" />
      <div className="h-7 w-16 rounded bg-slate-200" />
      <div className="h-3 w-32 rounded bg-slate-100" />
    </div>
  );
}

export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon: ReactNode;
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <div className="bg-white rounded-xl border border-slate-200 p-8 text-center space-y-2 flex flex-col items-center">
      <div className="text-slate-400">{icon}</div>
      <h3 className="text-sm font-bold text-[#0F172A]">{title}</h3>
      <p className="text-xs text-slate-500 max-w-md">{description}</p>
      {action && <div className="pt-2">{action}</div>}
    </div>
  );
}

export function ErrorAlert({
  message,
  onRetry,
}: {
  message: string;
  onRetry?: () => void;
}) {
  return (
    <div
      role="alert"
      className="rounded-xl border border-red-200 bg-red-50 p-3.5 text-sm text-[#DC2626] flex flex-wrap items-center justify-between gap-3"
    >
      <span className="inline-flex items-center gap-2">
        <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
        {message}
      </span>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="inline-flex items-center gap-1 rounded-lg border border-red-300 bg-white px-2.5 py-1 text-xs font-semibold text-[#DC2626] hover:bg-red-50"
        >
          <RefreshCw className="h-3 w-3" aria-hidden="true" />
          Retry
        </button>
      )}
    </div>
  );
}

const DOMAIN_META: Record<DomainType, { label: string; icon: typeof Train }> = {
  RAILWAY: { label: 'Railway', icon: Train },
  AIRPORT: { label: 'Airport', icon: Plane },
  HOSPITAL: { label: 'Hospital', icon: Stethoscope },
  UNIVERSITY: { label: 'University', icon: GraduationCap },
  WEDDING: { label: 'Wedding', icon: Heart },
  FESTIVAL: { label: 'Festival', icon: Sparkles },
};

export function DomainBadge({ domain }: { domain: string }) {
  const key = domain.toUpperCase() as DomainType;
  const meta = DOMAIN_META[key] ?? { label: domain, icon: Building2 };
  const Icon = meta.icon;
  return (
    <span className="inline-flex items-center gap-1.5 rounded-md bg-slate-100 px-2.5 py-1 text-xs font-semibold text-[#0F172A]">
      <Icon className="h-3.5 w-3.5 text-[#0D9488]" aria-hidden="true" />
      {meta.label}
    </span>
  );
}
