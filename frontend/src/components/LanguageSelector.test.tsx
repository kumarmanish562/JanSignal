import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { SUPPORTED_LANGUAGES, getLanguageByCode } from '../lib/languages';
import { LanguageSelector } from './LanguageSelector';

describe('11-language AWS registry and LanguageSelector', () => {
  it('contains only the 11 Amazon Translate supported languages with Urdu RTL metadata', () => {
    expect(SUPPORTED_LANGUAGES).toHaveLength(11);
    expect(SUPPORTED_LANGUAGES.map((l) => l.code)).toEqual([
      'en', 'hi', 'bn', 'gu', 'kn', 'ml', 'mr', 'pa', 'ta', 'te', 'ur',
    ]);
    expect(SUPPORTED_LANGUAGES.every((l) => l.provider === 'AMAZON_TRANSLATE')).toBe(true);
    expect(getLanguageByCode('ur').direction).toBe('rtl');
    expect(getLanguageByCode('hi').direction).toBe('ltr');
    expect(SUPPORTED_LANGUAGES.filter((l) => l.transcribeSupported).map((l) => l.code)).toEqual(['en', 'hi']);
  });

  it('filters languages by search query and selects native language option', () => {
    const onChange = vi.fn();
    render(<LanguageSelector value="en" onChange={onChange} />);

    fireEvent.click(screen.getByRole('button', { name: /select language/i }));
    const search = screen.getByRole('searchbox', { name: /search languages/i });
    fireEvent.change(search, { target: { value: 'Tamil' } });

    const tamilOption = screen.getByText('தமிழ்');
    expect(tamilOption).toBeTruthy();
    fireEvent.click(tamilOption);
    expect(onChange).toHaveBeenCalledWith('ta');
  });
});
