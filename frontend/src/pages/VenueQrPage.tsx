import { useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { QRCodeCanvas } from 'qrcode.react';
import { Check, Copy, Download, ExternalLink } from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { env } from '../lib/env';

export function VenueQrPage() {
  const { selectedVenue } = useAuth();
  const [copied, setCopied] = useState(false);
  const qrWrapperRef = useRef<HTMLDivElement>(null);

  const qrSlug = selectedVenue?.qrSlug ?? 'dev-rail-hub';
  const publicUrl = `${env.publicBaseUrl.replace(/\/$/, '')}/venue/${encodeURIComponent(qrSlug)}`;

  const handleCopy = async () => {
    await navigator.clipboard.writeText(publicUrl);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  const handleDownload = () => {
    const canvas = qrWrapperRef.current?.querySelector('canvas');
    if (!canvas) return;
    const url = canvas.toDataURL('image/png');
    const a = document.createElement('a');
    a.href = url;
    a.download = `jansignal-${qrSlug}-qr.png`;
    a.click();
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold text-[#0F172A]">Venue QR Access</h1>
        <p className="text-sm text-slate-600 mt-1">
          Share or print this QR code so visitors can open the anonymous public announcement feed without an account.
        </p>
      </div>

      <div className="bg-white rounded-2xl border border-slate-200 p-8 max-w-lg space-y-5">
        <div>
          <h2 className="font-bold text-lg text-[#0F172A]">{selectedVenue?.name ?? 'Active Venue'}</h2>
          <p className="text-xs text-slate-500">QR Slug: <code>{qrSlug}</code></p>
        </div>

        <div ref={qrWrapperRef} className="inline-block p-4 bg-white border border-slate-200 rounded-xl">
          <QRCodeCanvas value={publicUrl} size={220} level="M" includeMargin />
        </div>

        <div className="text-xs break-all bg-slate-50 border border-slate-200 rounded-lg p-3 text-slate-700">
          {publicUrl}
        </div>

        <div className="flex flex-wrap gap-2">
          <button
            type="button"
            onClick={() => void handleCopy()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-slate-300 px-3.5 py-2 text-xs font-semibold text-[#0F172A]"
          >
            {copied ? <Check className="h-3.5 w-3.5 text-[#16A34A]" /> : <Copy className="h-3.5 w-3.5" />}
            {copied ? 'Copied!' : 'Copy Public Link'}
          </button>
          <button
            type="button"
            onClick={handleDownload}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#0F172A] px-3.5 py-2 text-xs font-semibold text-white"
          >
            <Download className="h-3.5 w-3.5" aria-hidden="true" />
            Download QR PNG
          </button>
          <Link
            to={`/venue/${encodeURIComponent(qrSlug)}`}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-3.5 py-2 text-xs font-semibold text-white"
          >
            <ExternalLink className="h-3.5 w-3.5" aria-hidden="true" />
            Open Public Feed
          </Link>
        </div>
      </div>
    </div>
  );
}
