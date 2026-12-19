import { useEffect, useMemo, useRef, useState } from 'react';
import { ChevronDown, Languages, Search } from 'lucide-react';
import { SUPPORTED_LANGUAGES, getLanguageByCode } from '../lib/languages';

interface LanguageSelectorProps {
  value: string;
  onChange: (code: string) => void;
  highContrast?: boolean;
  label?: string;
}

export function LanguageSelector({
  value,
  onChange,
  highContrast = false,
  label = 'Select language',
}: LanguageSelectorProps) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const containerRef = useRef<HTMLDivElement>(null);

  const selected = getLanguageByCode(value);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return SUPPORTED_LANGUAGES;
    return SUPPORTED_LANGUAGES.filter(
      (lang) =>
        lang.englishName.toLowerCase().includes(q) ||
        lang.nativeName.toLowerCase().includes(q) ||
        lang.code.toLowerCase().includes(q),
    );
  }, [query]);

  useEffect(() => {
    const handleOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    return () => document.removeEventListener('mousedown', handleOutside);
  }, []);

  return (
    <div ref={containerRef} className="relative inline-block">
      <button
        type="button"
        aria-label={label}
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => setOpen((v) => !v)}
        className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-semibold border transition-colors ${
          highContrast
            ? 'border-yellow-400 text-yellow-300 bg-black'
            : 'border-slate-300 text-[#0F172A] bg-white hover:bg-slate-50'
        }`}
      >
        <Languages className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
        <span lang={selected.code}>{selected.nativeName}</span>
        <span className={highContrast ? 'text-yellow-200/80' : 'text-slate-500'}>
          ({selected.code.toUpperCase()})
        </span>
        <ChevronDown className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
      </button>

      {open && (
        <div
          className={`absolute right-0 z-50 mt-2 w-72 max-w-[90vw] rounded-xl border shadow-lg ${
            highContrast ? 'bg-black border-yellow-400 text-white' : 'bg-white border-slate-200 text-[#0F172A]'
          }`}
        >
          <div className={`p-2 border-b ${highContrast ? 'border-yellow-400/50' : 'border-slate-100'}`}>
            <div className="relative">
              <Search className="h-3.5 w-3.5 absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400" aria-hidden="true" />
              <input
                type="search"
                autoFocus
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search 11 languages…"
                aria-label="Search languages"
                className={`w-full rounded-lg border pl-8 pr-3 py-1.5 text-xs focus:outline-none focus:ring-2 focus:ring-[#0D9488] ${
                  highContrast
                    ? 'bg-black border-yellow-400 text-white placeholder-yellow-200/60'
                    : 'bg-slate-50 border-slate-200 text-[#0F172A]'
                }`}
              />
            </div>
          </div>

          <ul role="listbox" aria-label={label} className="max-h-64 overflow-y-auto py-1">
            {filtered.length === 0 ? (
              <li className="px-3 py-2 text-xs text-slate-500">No matching language found.</li>
            ) : (
              filtered.map((lang) => {
                const isSelected = lang.code === selected.code;
                return (
                  <li key={lang.code} role="option" aria-selected={isSelected}>
                    <button
                      type="button"
                      onClick={() => {
                        onChange(lang.code);
                        setOpen(false);
                        setQuery('');
                      }}
                      className={`w-full flex items-center justify-between gap-2 px-3 py-2 text-left text-xs transition-colors ${
                        isSelected
                          ? highContrast
                            ? 'bg-yellow-400 text-black font-semibold'
                            : 'bg-teal-50 text-[#0D9488] font-semibold'
                          : highContrast
                            ? 'hover:bg-yellow-400/20 text-white'
                            : 'hover:bg-slate-50 text-[#0F172A]'
                      }`}
                    >
                      <span className="flex flex-col">
                        <span lang={lang.code} dir={lang.direction} className="text-sm leading-tight">
                          {lang.nativeName}
                        </span>
                        <span className={isSelected ? 'opacity-80' : highContrast ? 'text-yellow-200/70' : 'text-slate-500'}>
                          {lang.englishName} · {lang.code}
                        </span>
                      </span>
                      {lang.direction === 'rtl' && (
                        <span className="rounded px-1 py-0.5 text-[10px] font-medium border border-current opacity-80 shrink-0">
                          RTL
                        </span>
                      )}
                    </button>
                  </li>
                );
              })
            )}
          </ul>
        </div>
      )}
    </div>
  );
}
