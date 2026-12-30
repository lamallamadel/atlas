import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { DsIconComponent, PageHeaderComponent } from '../../design-system';
import type { DsIconName } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { isAccountantOnly, isManagerOrAdmin } from '../../services/agency-role';
import { REFERRAL_ENABLED } from '../../services/referral-api.service';

/** Une rubrique du menu des paramètres. */
export interface SettingsLink {
  path: string;
  label: string;
  icon: DsIconName;
}

export interface SettingsGroup {
  label: string;
  links: SettingsLink[];
}

/**
 * Rubriques visibles selon le rôle : le compte pour tous, l'agence pour l'administrateur et les
 * managers (le serveur refuse de toute façon ce qui n'est pas permis). {@code referral} : rubrique
 * Parrainage, quand le module est allumé.
 */
export function settingsGroups(manager: boolean, admin = false, referral = false, accountant = false): SettingsGroup[] {
  // Comptable seul (SF-25) : son profil, ses préférences et la sécurité de son compte.
  if (accountant) {
    return [
      {
        label: 'Compte',
        links: [
          { path: 'profil', label: 'Profil', icon: 'user' },
          { path: 'preferences', label: 'Préférences', icon: 'settings' },
          { path: 'securite', label: 'Sécurité', icon: 'lock' },
        ],
      },
    ];
  }
  const groups: SettingsGroup[] = [
    {
      label: 'Compte',
      links: [
        { path: 'profil', label: 'Profil', icon: 'user' },
        { path: 'preferences', label: 'Préférences', icon: 'settings' },
        { path: 'notifications', label: 'Notifications', icon: 'bell' },
        { path: 'agenda', label: 'Agenda', icon: 'calendar' },
        { path: 'securite', label: 'Sécurité', icon: 'lock' },
        // Applications tierces autorisées par le membre (SF-28).
        { path: 'applications-autorisees', label: 'Applications autorisées', icon: 'check' },
      ],
    },
  ];
  if (manager) {
    groups.push({
      label: 'Agence',
      links: [
        { path: 'agence', label: 'Informations', icon: 'building' },
        { path: 'equipe', label: 'Équipe', icon: 'users' },
        { path: 'modeles-whatsapp', label: 'Modèles WhatsApp', icon: 'whatsapp' },
        { path: 'abonnement', label: 'Abonnement', icon: 'coin' },
        // Parrainage (SF-14) : seulement quand le module est allumé.
        ...(referral ? [{ path: 'parrainage', label: 'Parrainage', icon: 'megaphone' }] : []),
        ...(admin ? [{ path: 'export', label: 'Export des données', icon: 'download' }] : []),
      ],
    });
  }
  // Agenda personnel pour tous ; WhatsApp et diffusion des annonces gérés par les managers.
  // MCP et IA (SF-29) : chaque membre y branche son assistant.
  const plateforme: SettingsLink[] = [
    { path: 'integrations', label: 'Intégrations', icon: 'refresh' },
    { path: 'mcp', label: 'MCP et IA', icon: 'code' },
  ];
  // Clés d'API et webhooks : elles ouvrent les données de l'agence, donc l'administrateur seul.
  if (admin) {
    plateforme.push({ path: 'api', label: 'Accès API', icon: 'code' });
    plateforme.push({ path: 'applications', label: 'Applications', icon: 'monitor' });
  }
  groups.push({ label: 'Plateforme', links: plateforme });
  return groups;
}

/**
 * Paramètres de l'espace Pro : menu des rubriques à gauche, une route par rubrique à droite
 * (`/pro/parametres/<rubrique>`), titre et description de la rubrique tirés de la route.
 */
@Component({
  selector: 'app-settings-shell',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, DsIconComponent, PageHeaderComponent],
  template: `
    <div class="pro-page ds-form-stack set-page">
      <ds-page-header eyebrow="Paramètres" titleBefore="Votre" [titleAccent]="manager ? 'agence.' : 'compte.'"
        [description]="manager ? 'Votre profil, vos préférences, l’agence, son équipe et ses intégrations.' : accountant ? 'Votre profil, vos préférences et la sécurité de votre compte.' : 'Votre profil, vos préférences, la sécurité de votre compte et votre agenda.'"></ds-page-header>

      <div class="set-layout">
        <nav class="set-nav" aria-label="Rubriques des paramètres">
          @for (g of groups; track g.label) {
            <div class="set-nav__group">
              <span class="set-nav__label" [id]="'set-group-' + g.label">{{ g.label }}</span>
              <ul class="set-nav__list" [attr.aria-labelledby]="'set-group-' + g.label">
                @for (l of g.links; track l.path) {
                  <li>
                    <a class="set-nav__link" [routerLink]="l.path" routerLinkActive="set-nav__link--active"
                      ariaCurrentWhenActive="page">
                      <ds-icon [name]="l.icon" [size]="16" aria-hidden="true"></ds-icon>
                      <span>{{ l.label }}</span>
                    </a>
                  </li>
                }
              </ul>
            </div>
          }
        </nav>

        <section class="set-content" [attr.aria-labelledby]="title() ? 'set-section-title' : null">
          @if (title()) {
            <header class="set-section">
              <h2 class="set-section__title" id="set-section-title">{{ title() }}</h2>
              @if (description()) { <p class="set-section__desc">{{ description() }}</p> }
            </header>
          }
          <router-outlet></router-outlet>
        </section>
      </div>
    </div>
  `,
  styles: [`
    .set-layout { display: grid; grid-template-columns: 220px minmax(0, 1fr); gap: var(--ds-space-6); align-items: start; }
    .set-nav { position: sticky; top: var(--ds-space-6); display: flex; flex-direction: column; gap: var(--ds-space-3);
      padding: var(--ds-space-2); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-lg); background: var(--ds-surface); }
    .set-nav__group { display: flex; flex-direction: column; gap: 2px; }
    .set-nav__label { padding: var(--ds-space-2) var(--ds-space-3) var(--ds-space-1); font-size: var(--ds-text-xs); font-weight: 700;
      letter-spacing: 0.08em; text-transform: uppercase; color: var(--ds-text-muted); }
    .set-nav__list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 2px; }
    .set-nav__link { display: flex; align-items: center; justify-content: flex-start; gap: var(--ds-space-2); padding: var(--ds-space-2) var(--ds-space-3);
      min-height: 40px; border-radius: var(--ds-radius-md); color: var(--ds-text-muted); font-size: var(--ds-text-sm);
      font-weight: 500; text-decoration: none; }
    .set-nav__link:hover { background: var(--ds-surface-offset); color: var(--ds-text); }
    .set-nav__link:focus-visible { outline: 2px solid var(--ds-marine); outline-offset: 2px; }
    .set-nav__link--active, .set-nav__link--active:hover { background: var(--ds-marine-hl); color: var(--ds-marine); font-weight: 600; }
    /* Thème sombre (classe sur <body>) : marine clair, lisible sur le fond actif. */
    :host-context([data-theme='dark']) .set-nav__link--active,
    :host-context(.dark-theme) .set-nav__link--active { color: var(--ds-marine-light); }
    .set-content { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; }
    .set-section { display: flex; flex-direction: column; gap: var(--ds-space-1); }
    .set-section__title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-xl); font-weight: 600; color: var(--ds-text); }
    .set-section__desc { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }

    @media (max-width: 900px) {
      .set-layout { grid-template-columns: minmax(0, 1fr); }
      .set-nav { position: static; flex-direction: row; overflow-x: auto; gap: var(--ds-space-2); }
      .set-nav__group { flex-direction: row; align-items: center; }
      .set-nav__label { display: none; }
      .set-nav__list { flex-direction: row; }
      .set-nav__link { white-space: nowrap; }
    }
  `],
})
export class SettingsShellComponent {
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  private readonly auth = inject(AuthService);

  readonly manager = isManagerOrAdmin(this.auth);
  readonly accountant = isAccountantOnly(this.auth);
  readonly groups = settingsGroups(
    this.manager, this.auth.hasRole('ADMIN') || this.auth.hasRole('SUPER_ADMIN'), inject(REFERRAL_ENABLED),
    this.accountant);

  private readonly data = signal<Record<string, unknown>>({});
  readonly title = computed(() => (this.data()['title'] as string | undefined) ?? '');
  readonly description = computed(() => (this.data()['description'] as string | undefined) ?? '');

  constructor() {
    this.readChildData();
    this.router.events
      .pipe(filter((e) => e instanceof NavigationEnd), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => this.readChildData());
  }

  private readChildData(): void {
    let child = this.route.firstChild;
    while (child?.firstChild) child = child.firstChild;
    this.data.set(child?.snapshot?.data ?? {});
  }
}
