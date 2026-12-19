export type LanguageDirection = 'ltr' | 'rtl';

export interface LanguageOption {
  code: string;
  englishName: string;
  nativeName: string;
  direction: LanguageDirection;
  provider: 'AMAZON_TRANSLATE';
  transcribeSupported: boolean;
  pollySupported: boolean;
}

export const SUPPORTED_LANGUAGES: readonly LanguageOption[] = [
  { code: 'en', englishName: 'English', nativeName: 'English', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: true, pollySupported: true },
  { code: 'hi', englishName: 'Hindi', nativeName: 'हिन्दी', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: true, pollySupported: true },
  { code: 'bn', englishName: 'Bengali', nativeName: 'বাংলা', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'gu', englishName: 'Gujarati', nativeName: 'ગુજરાતી', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'kn', englishName: 'Kannada', nativeName: 'ಕನ್ನಡ', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'ml', englishName: 'Malayalam', nativeName: 'മലയാളം', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'mr', englishName: 'Marathi', nativeName: 'मराठी', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'pa', englishName: 'Punjabi', nativeName: 'ਪੰਜਾਬੀ', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'ta', englishName: 'Tamil', nativeName: 'தமிழ்', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'te', englishName: 'Telugu', nativeName: 'తెలుగు', direction: 'ltr', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
  { code: 'ur', englishName: 'Urdu', nativeName: 'اردو', direction: 'rtl', provider: 'AMAZON_TRANSLATE', transcribeSupported: false, pollySupported: false },
] as const;

export const DEFAULT_LANGUAGE_CODE = 'en';
export const PUBLIC_LANG_STORAGE_KEY = 'jansignal_public_lang';

export function getLanguageByCode(code: string | null | undefined): LanguageOption {
  const normalized = (code ?? DEFAULT_LANGUAGE_CODE).trim().toLowerCase();
  return SUPPORTED_LANGUAGES.find((l) => l.code === normalized) ?? SUPPORTED_LANGUAGES[0];
}

export function getStoredPublicLanguage(): string {
  try {
    const stored = localStorage.getItem(PUBLIC_LANG_STORAGE_KEY);
    return getLanguageByCode(stored).code;
  } catch {
    return DEFAULT_LANGUAGE_CODE;
  }
}

export function storePublicLanguage(code: string): void {
  try {
    localStorage.setItem(PUBLIC_LANG_STORAGE_KEY, getLanguageByCode(code).code);
  } catch {
    // ignore storage errors
  }
}
