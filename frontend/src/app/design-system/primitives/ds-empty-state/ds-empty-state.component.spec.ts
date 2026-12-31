import { ComponentFixture, TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';
import { ICONS } from '../../icons/ds-icon.component';
import { DsEmptyStateComponent } from './ds-empty-state.component';

describe('DsEmptyStateComponent', () => {
  let fixture: ComponentFixture<DsEmptyStateComponent>;
  const el = () => fixture.nativeElement as HTMLElement;
  const drawn = () => Array.from(el().querySelectorAll('.ds-empty__icon svg > *')).map((n) => n.outerHTML.replace(/ xmlns="[^"]*"/g, '')).join('');
  /** Tracé attendu, relu par le navigateur comme celui de l'icône (mêmes guillemets, mêmes balises fermantes). */
  const expected = (name: string) => {
    const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    svg.innerHTML = ICONS[name];
    return Array.from(svg.children).map((n) => n.outerHTML.replace(/ xmlns="[^"]*"/g, '')).join('');
  };

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [DsEmptyStateComponent] }).compileComponents();
    fixture = TestBed.createComponent(DsEmptyStateComponent);
  });

  it('dessine l’icône du design system dont on donne le nom', () => {
    fixture.componentRef.setInput('icon', 'folder');
    fixture.detectChanges();
    expect(drawn()).toBe(expected('folder'));
    expect(el().querySelectorAll('.ds-empty__icon path').length).toBeGreaterThan(0);
  });

  it('change de tracé quand le nom change', () => {
    fixture.componentRef.setInput('icon', 'folder');
    fixture.detectChanges();
    fixture.componentRef.setInput('icon', 'send');
    fixture.detectChanges();
    expect(drawn()).toBe(expected('send'));
    expect(expected('send')).not.toBe(expected('folder'));
  });

  it('n’écrit jamais le nom de l’icône comme du texte', () => {
    fixture.componentRef.setInput('icon', 'folder');
    fixture.detectChanges();
    expect(el().querySelector('.ds-empty__icon')!.textContent!.trim()).toBe('');
  });

  it('cache l’icône aux lecteurs d’écran : le titre porte le sens', () => {
    fixture.componentRef.setInput('icon', 'folder');
    fixture.componentRef.setInput('title', 'Aucun dossier');
    fixture.detectChanges();
    expect(el().querySelector('.ds-empty__icon')!.getAttribute('aria-hidden')).toBe('true');
    expect(el().querySelector('[role="status"] .ds-empty__title')!.textContent).toBe('Aucun dossier');
  });

  it('dessine l’icône d’information pour un nom inconnu, plutôt qu’un rond vide', () => {
    fixture.componentRef.setInput('icon', 'nom-qui-n-existe-pas');
    fixture.detectChanges();
    expect(drawn()).toBe(expected('info'));
  });

  it('n’affiche pas de rond sans icône', () => {
    fixture.detectChanges();
    expect(el().querySelector('.ds-empty__icon')).toBeNull();
  });

  it('garde le texte, le bouton et son événement', () => {
    let clicks = 0;
    fixture.componentInstance.ctaClick.subscribe(() => clicks++);
    fixture.componentRef.setInput('icon', 'folder');
    fixture.componentRef.setInput('description', 'Créez votre premier dossier.');
    fixture.componentRef.setInput('ctaLabel', 'Nouveau dossier');
    fixture.componentRef.setInput('compact', true);
    fixture.detectChanges();
    expect(el().querySelector('.ds-empty__desc')!.textContent).toBe('Créez votre premier dossier.');
    expect(el().querySelector('.ds-empty')!.classList.contains('ds-empty--compact')).toBe(true);
    const button = el().querySelector('ds-button button') as HTMLButtonElement;
    expect(button.textContent!.trim()).toBe('Nouveau dossier');
    button.click();
    expect(clicks).toBe(1);
  });
});
