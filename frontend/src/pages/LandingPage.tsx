import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  CheckCircle2,
  GitCompare,
  Languages,
  Mic,
  QrCode,
  Radio,
  ShieldCheck,
  Train,
} from 'lucide-react';

const DOMAINS = [
  { name: 'Railway', example: 'Train 12855 Platform updates & delays' },
  { name: 'Airport', example: 'Flight gate changes & boarding notices' },
  { name: 'Hospital', example: 'OPD room assignments & queue updates' },
  { name: 'University', example: 'Exam hall allocations & schedule changes' },
  { name: 'Wedding', example: 'Ceremony hall & schedule coordination' },
  { name: 'Festival', example: 'Stage performance & crowd safety notices' },
];

export function LandingPage() {
  const [venueSlug, setVenueSlug] = useState('dev-rail-hub');
  const navigate = useNavigate();

  const handleOpenPublicFeed = (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = venueSlug.trim();
    if (cleaned) {
      navigate(`/venue/${encodeURIComponent(cleaned)}`);
    }
  };

  return (
    <div className="min-h-screen bg-[#F8FAFC] text-[#0F172A]">
      <header className="bg-white border-b border-slate-200">
        <div className="max-w-6xl mx-auto px-6 py-4 flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-2.5">
            <Radio className="h-6 w-6 text-[#0D9488]" aria-hidden="true" />
            <div>
              <span className="font-bold text-xl tracking-tight">JanSignal</span>
              <span className="hidden sm:inline-block ml-3 text-xs font-medium text-slate-500">
                Every Voice. Every Language. Every Person.
              </span>
            </div>
          </div>
          <div className="flex items-center gap-3">
            <Link
              to="/venue/dev-rail-hub"
              className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-semibold text-[#0F172A] hover:bg-slate-50"
            >
              Public Feed Demo
            </Link>
            <Link
              to="/login"
              className="inline-flex items-center gap-1.5 rounded-lg bg-[#0D9488] px-4 py-2 text-sm font-semibold text-white hover:bg-teal-700"
            >
              Operator Login
              <ArrowRight className="h-4 w-4" aria-hidden="true" />
            </Link>
          </div>
        </div>
      </header>

      <main className="max-w-6xl mx-auto px-6 py-12 space-y-14">
        <section className="grid md:grid-cols-2 gap-8 items-center">
          <div className="space-y-5">
            <span className="inline-flex items-center gap-1.5 rounded-full bg-teal-50 border border-teal-200 px-3 py-1 text-xs font-semibold text-[#0D9488]">
              <ShieldCheck className="h-3.5 w-3.5" aria-hidden="true" />
              AI understands. Java validates. Humans verify.
            </span>
            <h1 className="text-3xl sm:text-4xl font-bold tracking-tight text-[#0F172A] leading-tight">
              Verified Public Announcements for Every Person, in Every Language.
            </h1>
            <p className="text-slate-600 text-base leading-relaxed">
              Spoken PA announcements in noisy stations, hospitals, and winter fog disruptions often leave
              deaf, hard-of-hearing, and non-local visitors behind. JanSignal turns voice or text notices
              into verified, multilingual, contradiction-free public updates accessible via a simple QR code.
            </p>
            <form onSubmit={handleOpenPublicFeed} className="flex flex-wrap gap-2 pt-2">
              <label htmlFor="public-venue-input" className="sr-only">
                Public Venue QR Slug
              </label>
              <input
                id="public-venue-input"
                type="text"
                value={venueSlug}
                onChange={(e) => setVenueSlug(e.target.value)}
                placeholder="Enter venue QR slug (e.g. dev-rail-hub)"
                className="flex-1 min-w-[220px] rounded-lg border border-slate-300 bg-white px-3.5 py-2.5 text-sm"
              />
              <button
                type="submit"
                className="inline-flex items-center gap-2 rounded-lg bg-[#0F172A] px-4 py-2.5 text-sm font-semibold text-white hover:bg-slate-800"
              >
                <QrCode className="h-4 w-4" aria-hidden="true" />
                Open Public Feed
              </button>
            </form>
          </div>

          <div className="bg-white rounded-2xl border border-slate-200 p-6 shadow-sm space-y-4">
            <h2 className="font-bold text-sm uppercase tracking-wider text-slate-500">
              End-to-End Verification Pipeline
            </h2>
            <ol className="space-y-3 text-sm">
              <li className="flex items-start gap-3">
                <Mic className="h-5 w-5 text-[#0D9488] mt-0.5 flex-shrink-0" aria-hidden="true" />
                <div>
                  <strong className="block">1. Audio Upload & Amazon Transcribe</strong>
                  <span className="text-slate-600">Private S3 storage and batch speech-to-text (EN-IN, EN-US, HI-IN).</span>
                </div>
              </li>
              <li className="flex items-start gap-3">
                <CheckCircle2 className="h-5 w-5 text-[#0D9488] mt-0.5 flex-shrink-0" aria-hidden="true" />
                <div>
                  <strong className="block">2. Bedrock Nova Lite + Java Validation</strong>
                  <span className="text-slate-600">Structured extraction with deterministic normalization and mandatory human review.</span>
                </div>
              </li>
              <li className="flex items-start gap-3">
                <GitCompare className="h-5 w-5 text-[#0D9488] mt-0.5 flex-shrink-0" aria-hidden="true" />
                <div>
                  <strong className="block">3. Intelligent Reconciliation & Supersession</strong>
                  <span className="text-slate-600">Detects contradictions (e.g., Platform 2 → Platform 4) and supersedes atomically.</span>
                </div>
              </li>
              <li className="flex items-start gap-3">
                <Languages className="h-5 w-5 text-[#0D9488] mt-0.5 flex-shrink-0" aria-hidden="true" />
                <div>
                  <strong className="block">4. Multilingual Accessible QR Feed</strong>
                  <span className="text-slate-600">English & Hindi support with large-text and high-contrast modes—no login needed.</span>
                </div>
              </li>
            </ol>
          </div>
        </section>

        <section className="space-y-4">
          <h2 className="text-xl font-bold flex items-center gap-2">
            <Train className="h-5 w-5 text-[#0D9488]" aria-hidden="true" />
            Universal Six-Domain Architecture
          </h2>
          <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-4">
            {DOMAINS.map((d) => (
              <div key={d.name} className="bg-white rounded-xl border border-slate-200 p-4">
                <h3 className="font-semibold text-[#0F172A]">{d.name}</h3>
                <p className="text-sm text-slate-600 mt-1">{d.example}</p>
              </div>
            ))}
          </div>
        </section>

        <footer className="border-t border-slate-200 pt-6 text-xs text-slate-500 flex flex-wrap justify-between gap-2">
          <span>JanSignal — Team NobiTech (8XKRT5) | AWS Winter Hacks 2026</span>
          <span>
            Simulated-data disclaimer: All railway, airport, hospital, university, wedding, and festival
            announcements in demonstrations are simulated fixtures.
          </span>
        </footer>
      </main>
    </div>
  );
}
