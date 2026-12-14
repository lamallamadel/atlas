import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { PublicLayoutComponent } from './public-layout.component';
import { VITRINE_SELF_SERVICE_TRIAL } from '../../pages/vitrine/shared/vitrine-trial';

@Component({ template: '' })
class EmptyPage {}

/** Langue de la vitrine (vague 3, action 12) : arabe sur les pages traduites, note ailleurs. */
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

  it('reste en français sur une page pas encore traduite, avec une note en arabe', async () => {
    const el = await at('/biz/fonctions');
    expect(el.querySelector('.pub-header')!.textContent).toContain('Tarifs');
    expect(el.querySelector('.pub-lang-btn')).toBeNull();
    const note = el.querySelector('.pub-fr-only')!;
    expect(note.getAttribute('lang')).toBe('ar');
    expect(note.textContent).toContain('بالفرنسية فقط');
    expect(document.documentElement.getAttribute('dir')).toBe('ltr');
  });
});
