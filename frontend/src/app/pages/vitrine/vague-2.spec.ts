import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { Type } from '@angular/core';
import { of } from 'rxjs';
import { VITRINE_SELF_SERVICE_TRIAL } from './shared/vitrine-trial';
import { SHOW_CAPTURE_PLACEHOLDERS } from './shared/product-captures.component';
import { ProductVideosComponent } from './shared/product-videos.component';
import { VIDEOS } from './shared/videos';
import { FEATURE_GROUPS } from './shared/fonctions';
import { FonctionsComponent } from './fonctions/fonctions.component';
import { RolePageComponent } from './roles/role-page.component';
import { ChangerOutilComponent } from './changer-outil/changer-outil.component';
import { SecuriteComponent } from './securite/securite.component';
import { VITRINE_ROUTES } from './vitrine.routes';

/** Promesses que la vitrine ne doit jamais faire tant qu'elles ne sont pas vraies. */
const OVERCLAIMS = /certifi|ISO ?27001|RGPD|h[ée]berg[ée]e? au Maroc|garanti|chiffr[ée]e?s? de bout en bout|99[.,]9|synchronis|import des annonces disponible/i;

function render<T>(component: Type<T>, opts: { trial?: boolean; placeholders?: boolean; role?: string } = {}) {
  TestBed.configureTestingModule({
    imports: [component],
    providers: [
      provideRouter([]),
      { provide: VITRINE_SELF_SERVICE_TRIAL, useValue: opts.trial ?? false },
      { provide: SHOW_CAPTURE_PLACEHOLDERS, useValue: opts.placeholders ?? false },
      ...(opts.role ? [{ provide: ActivatedRoute, useValue: { data: of({ role: opts.role }), snapshot: { data: { role: opts.role } } } }] : []),
    ],
  });
  const fixture = TestBed.createComponent(component);
  fixture.detectChanges();
  return fixture.nativeElement as HTMLElement;
}

describe('Vitrine — vague 2', () => {
  afterEach(() => TestBed.resetTestingModule());

  it('déclare les nouvelles pages dans les routes /biz', () => {
    const paths = VITRINE_ROUTES.map(r => r.path);
    for (const p of ['fonctions', 'pour/directeur-agence', 'pour/agent', 'pour/promoteur', 'changer-d-outil', 'securite']) {
      expect(paths).toContain(p);
    }
  });

  describe('Fonctions', () => {
    it('montre une section par catégorie du tableau des tarifs, avec ses liens d’aide', () => {
      const el = render(FonctionsComponent);
      for (const g of FEATURE_GROUPS) {
        const section = el.querySelector(`section#${g.id}`);
        expect(section, g.id).not.toBeNull();
        for (const r of g.rows) expect(section!.textContent).toContain(r);
        for (const h of g.help) expect(section!.querySelector(`a[href="${h.route}"]`), h.route).not.toBeNull();
      }
      expect(el.textContent).toContain('Pas encore disponible');
      expect(el.textContent).not.toMatch(OVERCLAIMS);
    });

    it('cache les captures pas encore prises en production, montre leur place en développement', () => {
      expect(render(FonctionsComponent).querySelector('.fn-capture')).toBeNull();
      TestBed.resetTestingModule();
      expect(render(FonctionsComponent, { placeholders: true }).querySelectorAll('.fn-capture-placeholder').length).toBeGreaterThan(0);
    });

    it('avant le lancement, aucun lien vers l’inscription', () => {
      expect(render(FonctionsComponent).querySelector('a[href="/signup"]')).toBeNull();
      TestBed.resetTestingModule();
      expect(render(FonctionsComponent, { trial: true }).querySelector('a[href="/signup"]')).not.toBeNull();
    });
  });

  describe('Pages par rôle', () => {
    it('directeur d’agence : distribution, validation, rapports, et liens vers les autres rôles', () => {
      const el = render(RolePageComponent, { role: 'directeur-agence' });
      expect(el.querySelector('h1')?.textContent).toContain('Sachez où en est chaque dossier');
      const text = el.textContent ?? '';
      for (const t of ['Des leads distribués selon vos règles', 'Les étapes clés validées', 'Une équipe pilotée avec des chiffres']) {
        expect(text).toContain(t);
      }
      expect(el.querySelector('a[href="/biz/pour/agent"]')).not.toBeNull();
      expect(el.querySelector('a[href="/biz/promoteurs"]')).not.toBeNull();
      expect(el.querySelector('a[href="/biz/pour/directeur-agence"]')).toBeNull();
      expect(text).not.toMatch(OVERCLAIMS);
    });

    it('agent : dossier, WhatsApp, relances et agenda', () => {
      const el = render(RolePageComponent, { role: 'agent' });
      expect(el.querySelector('h1')?.textContent).toContain('Vos clients, vos messages et vos visites');
      const text = el.textContent ?? '';
      for (const t of ['WhatsApp depuis le dossier', 'Personne sans réponse', 'Des visites sans aller-retour']) {
        expect(text).toContain(t);
      }
      expect(el.querySelector('a[href="/biz/aide/agenda"]')).not.toBeNull();
      expect(el.querySelector('a[href="/signup"]')).toBeNull();
    });
  });

  describe('Changer d’outil', () => {
    it('donne le modèle CSV et les colonnes que le serveur lit, et dit ce qui ne s’importe pas', () => {
      const el = render(ChangerOutilComponent);
      const dl = el.querySelector('a[download]');
      expect(dl?.getAttribute('href')).toBe('assets/vitrine/modele-import-leads.csv');
      const text = el.textContent ?? '';
      for (const c of ['name', 'phone', 'email', 'source', 'lead_source', 'notes', 'score']) expect(text).toContain(c);
      for (const s of ['web', 'phone', 'email', 'social_media', 'referral', 'walk_in', 'mobile', 'unknown']) expect(text).toContain(s);
      expect(text).toContain('Ce qui ne s’importe pas encore');
      expect(text).toContain('Virgules ou points-virgules, les deux sont lus');
      // Vague 3 : l'import des annonces existe, avec correspondance des colonnes.
      expect(text).toContain('Vos annonces et leurs propriétaires');
      expect(text).toContain('Importer depuis Excel');
      expect(text).toContain('Seule la ville est obligatoire');
      expect(text).toContain('aucune annonce n’est publiée par l’import');
      expect(text).not.toContain('que l’import ne lit pas');
      expect(el.querySelector('.co-box ul')?.textContent).not.toContain('Les annonces');
      expect(text).not.toMatch(OVERCLAIMS);
    });
  });

  describe('Sécurité et données', () => {
    it('décrit ce que fait le code et renvoie à plus tard ce qui n’est pas encore connu', () => {
      const el = render(SecuriteComponent);
      const text = el.textContent ?? '';
      for (const t of ['Chaque agence chez elle', 'double authentification', 'Administrateur, Manager et Agent', 'journal détaillé', 'Le lien de téléchargement expire']) {
        expect(text).toContain(t);
      }
      expect(text).toContain('Publié ici avant l’ouverture de la plateforme');
      expect(text).toContain('L’hébergeur et le pays où les données sont hébergées');
      expect(text).not.toMatch(OVERCLAIMS);
      // Aucun numéro de récépissé ni déclaration présentée comme faite.
      expect(text).not.toMatch(/récépissé n°|déclaré auprès de la CNDP|déclaration CNDP effectuée/i);
    });
  });

  describe('Vidéos', () => {
    it('aucune vidéo n’est encore tournée : rien n’apparaît en production', () => {
      expect(VIDEOS.every(v => !v.ready)).toBe(true);
      TestBed.configureTestingModule({
        imports: [ProductVideosComponent],
        providers: [{ provide: SHOW_CAPTURE_PLACEHOLDERS, useValue: false }],
      });
      const fixture = TestBed.createComponent(ProductVideosComponent);
      fixture.componentRef.setInput('keys', ['presentation-fr', 'demo-agence']);
      fixture.detectChanges();
      const el = fixture.nativeElement as HTMLElement;
      expect(el.querySelector('section')).toBeNull();
      expect(el.querySelector('video')).toBeNull();
    });

    it('en développement, un cadre « Vidéo à venir » montre la place de chaque vidéo', () => {
      TestBed.configureTestingModule({
        imports: [ProductVideosComponent],
        providers: [{ provide: SHOW_CAPTURE_PLACEHOLDERS, useValue: true }],
      });
      const fixture = TestBed.createComponent(ProductVideosComponent);
      fixture.componentRef.setInput('keys', ['presentation-fr', 'presentation-darija']);
      fixture.detectChanges();
      const el = fixture.nativeElement as HTMLElement;
      expect(el.querySelectorAll('.vz-video-placeholder').length).toBe(2);
      expect(el.textContent).toContain('presentation-darija.mp4');
    });
  });
});
