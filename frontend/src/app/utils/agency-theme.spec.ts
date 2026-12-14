import { AGENCY_THEME_VAR_NAMES, agencyThemeVars, applyAgencyTheme, brandColorError, contrastWithWhite, mix, normalizeHex } from './agency-theme';

describe('couleurs de marque de l’agence', () => {
  it('écrit la couleur en minuscules avec son dièse', () => {
    expect(normalizeHex(' #1B4D3E ')).toBe('#1b4d3e');
    expect(normalizeHex('8a2be2')).toBe('#8a2be2');
    expect(normalizeHex('bleu')).toBeNull();
    expect(normalizeHex('')).toBeNull();
  });

  it('mesure le contraste sous un texte blanc comme le serveur', () => {
    expect(contrastWithWhite('#0d2c4a')).toBeGreaterThan(14);
    expect(contrastWithWhite('#b55126')).toBeGreaterThan(4.5);
    expect(contrastWithWhite('#ffd54f')).toBeLessThan(2);
    expect(brandColorError('')).toBeNull();
    expect(brandColorError('#1b4d3e')).toBeNull();
    expect(brandColorError('#ffd54f')).toContain('Trop claire');
    expect(brandColorError('#12345')).toContain('six chiffres');
  });

  it('déduit les teintes de survol et de fond des deux couleurs', () => {
    expect(mix('#000000', '#ffffff', 0.5)).toBe('#808080');
    const vars = agencyThemeVars('#1b4d3e', '#8a2be2');
    expect(vars['--ds-marine']).toBe('#1b4d3e');
    expect(vars['--ds-primary']).toBe('#8a2be2');
    expect(Object.keys(vars).sort()).toEqual([...AGENCY_THEME_VAR_NAMES].sort());
    expect(agencyThemeVars(null, undefined)).toEqual({});
    expect(Object.keys(agencyThemeVars('#1b4d3e', null))).not.toContain('--ds-primary');
  });

  it('pose puis retire les couleurs sur un élément', () => {
    const el = document.createElement('div');
    applyAgencyTheme(el, agencyThemeVars('#1b4d3e', null));
    expect(el.style.getPropertyValue('--ds-marine')).toBe('#1b4d3e');
    applyAgencyTheme(el, {});
    expect(el.style.getPropertyValue('--ds-marine')).toBe('');
  });
});
