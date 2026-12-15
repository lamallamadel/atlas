import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { PublicLayoutComponent } from './public-layout.component';
import { VITRINE_SELF_SERVICE_TRIAL } from '../../pages/vitrine/shared/vitrine-trial';

@Component({ template: '' })
class EmptyPage {}

/** Langue de la vitrine : arabe partout sauf sur les pages légales, où une note le dit. */
describe('PublicLayoutComponent — langue de la vitrine', () => {
  async function at(url: string) {
    localStorage.setItem('portal_lang', 'ar');
    TestBed.configureTestingModule({
      imports: [PublicLayoutComponent],
      providers: [
        provideRouter([{ path: '**', component: EmptyPage }]),
        { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: false },
      ],
    });
    await TestBed.inject(Router).navigateByUrl(url);
    const fixture = TestBed.createComponent(PublicLayoutComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  afterEach(() => {
    localStorage.removeItem('portal_lang');
    document.documentElement.setAttribute('dir', 'ltr');
    document.documentElement.setAttribute('lang', 'fr');
  });

  it('traduit l’en-tête et le pied de page sur une page traduite, avec le bouton de langue', async () => {
    const el = await at('/biz/tarifs');
    expect(el.querySelector('.pub-header')!.textContent).toContain('الأسعار');
    expect(el.querySelector('.pub-footer')!.textContent).toContain('الموارد');
    expect(el.querySelector('.pub-lang-btn')!.textContent).toContain('Français');
    expect(el.querySelector('.pub-fr-only')).toBeNull();
    expect(document.documentElement.getAttribute('dir')).toBe('rtl');
  });

  for (const url of ['/biz/fonctions', '/biz/aide/agenda']) {
    it(`traduit aussi ${url}, sans note`, async () => {
      const el = await at(url);
      expect(el.querySelector('.pub-header')!.textContent).toContain('الأسعار');
      expect(el.querySelector('.pub-fr-only')).toBeNull();
      expect(document.documentElement.getAttribute('dir')).toBe('rtl');
    });
  }

  it('reste en français sur une page légale, avec une note en arabe', async () => {
    const el = await at('/biz/mentions-legales');
    expect(el.querySelector('.pub-header')!.textContent).toContain('Tarifs');
    expect(el.querySelector('.pub-lang-btn')).toBeNull();
    const note = el.querySelector('.pub-fr-only')!;
    expect(note.getAttribute('lang')).toBe('ar');
    expect(note.textContent).toContain('القانونية متاحة بالفرنسية فقط');
    expect(document.documentElement.getAttribute('dir')).toBe('ltr');
  });
});
