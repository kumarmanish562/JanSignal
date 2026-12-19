interface StatusBadgeProps {
  label: string;
  tone?: 'teal' | 'navy' | 'success' | 'warning' | 'critical' | 'neutral';
}

const TONE_CLASSES: Record<NonNullable<StatusBadgeProps['tone']>, string> = {
  teal: 'bg-teal-50 text-[#0D9488] border-teal-200',
  navy: 'bg-slate-100 text-[#0F172A] border-slate-300',
  success: 'bg-green-50 text-[#16A34A] border-green-200',
  warning: 'bg-amber-50 text-[#D97706] border-amber-200',
  critical: 'bg-red-50 text-[#DC2626] border-red-200',
  neutral: 'bg-slate-50 text-slate-700 border-slate-200',
};

export function StatusBadge({ label, tone = 'neutral' }: StatusBadgeProps) {
  return (
    <span
      className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold tracking-wide ${TONE_CLASSES[tone]}`}
    >
      {label}
    </span>
  );
}

export function toneForStatus(status: string): NonNullable<StatusBadgeProps['tone']> {
  const s = status.toUpperCase();
  if (s === 'PUBLISHED' || s === 'VERIFIED' || s === 'COMPLETED' || s === 'CURRENT' || s === 'TRANSLATED') {
    return 'success';
  }
  if (s === 'PENDING_VERIFICATION' || s === 'PENDING' || s === 'IN_PROGRESS' || s === 'SUBMITTED' || s === 'CORRECTION_CANDIDATE') {
    return 'warning';
  }
  if (s === 'REJECTED' || s === 'FAILED' || s === 'CONTRADICTION' || s === 'CRITICAL' || s === 'UNAVAILABLE') {
    return 'critical';
  }
  if (s === 'SUPERSEDED' || s === 'HIGH') {
    return 'navy';
  }
  return 'teal';
}
