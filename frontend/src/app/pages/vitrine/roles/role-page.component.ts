import { Component, computed, effect, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { Meta, Title } from '@angular/platform-browser';
import { ProductCapturesComponent } from '../shared/product-captures.component';
import { ProductVideosComponent } from '../shared/product-videos.component';
import { DEMO_ROUTE, TRIAL_ROUTE, VITRINE_SELF_SERVICE_TRIAL } from '../shared/vitrine-trial';
import { isRoleKey, ROLE_PAGES, RoleKey } from './roles';

/** Une page par rôle : `/biz/pour/directeur-agence`, `/biz/pour/agent` (le rôle vient des données de route). */
@Component({
  selector: 'app-role-page',
  imports: [RouterLink, ProductCapturesComponent, ProductVideosComponent],
  template: `
    <section class="at-page-hero"><div class="at-container at-page-hero-content">
      <p class="at-page-hero-eyebrow">{{ page().eyebrow }}</p>
      <h1 class="at-page-hero-title">{{ page().title }}</h1>
      <p class="at-page-hero-lead">{{ page().lead }}</p>
      <div class="rl-actions">
        @if (trialEnabled) {
          <a [routerLink]="trialRoute" class="at-btn at-btn-primary at-btn-lg">Essayer 14 jours</a>
          <a [routerLink]="demoRoute" class="at-btn at-btn-secondary at-btn-lg">Demander une démo</a>
        } @else {
          <a [routerLink]="demoRoute" class="at-btn at-btn-primary at-btn-lg">Demander une démo</a>
        }
      </div>
    </div></section>

    <section class="at-section"><div class="at-container">
      <div class="at-features-grid">
        @for (p of page().points; track p.title) {
          <div class="at-card">
            <div class="at-card-title">{{ p.title }}</div>
            <div class="at-card-body">{{ p.desc }}</div>
            @if (p.help) { <a class="rl-help" [routerLink]="p.help.route">{{ p.help.label }} →</a> }
          </div>
        }
      </div>
    </div></section>

    <app-product-captures [keys]="page().captures" [heading]="page().capturesHeading" />
    @if (page().videos.length) { <app-product-videos [keys]="page().videos" /> }

    <section class="at-section" style="background:var(--ds-surface-2);"><div class="at-container" style="text-align:center;">
      <p class="at-section-eyebrow">Autres rôles</p>
      <nav class="rl-others" aria-label="Autres rôles">
        @for (o of others(); track o.route) { <a [routerLink]="o.route" class="at-btn at-btn-secondary">{{ o.label }}</a> }
        <a routerLink="/biz/fonctions" class="at-btn at-btn-secondary">Toutes les fonctions</a>
      </nav>
    </div></section>
  `,
  styles: [`
    .rl-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-3); margin-top: var(--ds-space-6); }
    .rl-help { display: inline-block; margin-top: var(--ds-space-3); color: var(--ds-primary); font-size: var(--ds-text-sm); font-weight: 600; }
    .rl-others { display: flex; flex-wrap: wrap; gap: var(--ds-space-3); justify-content: center; margin-top: var(--ds-space-4); }
  `],
})
export class RolePageComponent {
  /** Rôle lu dans les données de la route (`data: { role: 'agent' }`). */
  readonly role = toSignal(
    inject(ActivatedRoute).data.pipe(map(d => (isRoleKey(d['role']) ? d['role'] : 'directeur-agence') as RoleKey)),
    { initialValue: 'directeur-agence' as RoleKey },
  );

  readonly page = computed(() => ROLE_PAGES[this.role()]);

  readonly others = computed(() => {
    const all = [
      { key: 'directeur-agence', label: 'Directeur d’agence', route: '/biz/pour/directeur-agence' },
      { key: 'agent', label: 'Agent', route: '/biz/pour/agent' },
      { key: 'promoteur', label: 'Promoteur', route: '/biz/promoteurs' },
    ];
    return all.filter(o => o.key !== this.role());
  });

  readonly trialEnabled = inject(VITRINE_SELF_SERVICE_TRIAL);
  readonly trialRoute = TRIAL_ROUTE;
  readonly demoRoute = DEMO_ROUTE;

  private readonly title = inject(Title);
  private readonly meta = inject(Meta);

  constructor() {
    effect(() => {
      const p = this.page();
      this.title.setTitle(`${p.eyebrow} — Atlas Immobilier`);
      this.meta.updateTag({ name: 'description', content: p.metaDescription });
    });
  }
}
