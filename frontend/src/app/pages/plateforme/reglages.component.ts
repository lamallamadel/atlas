import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, PageHeaderComponent } from '../../design-system';
import { PlatformApiService, SettingStatus } from '../../services/platform-api.service';

const LABELS: Readonly<Record<string, { label: string; effect: string }>> = {
  PUBLIC_URL: { label: 'Adresse publique du site', effect: 'Les liens des e-mails et des messages pointent vers elle.' },
  DIRECTORY: { label: 'Annuaire des comptes', effect: 'Crée les comptes des agences et envoie les invitations.' },
  SELLER: { label: 'Identité d’Atlas sur les factures', effect: 'Nom, adresse et ICE de l’émetteur.' },
  TRANSFER: { label: 'Paiement par virement', effect: 'Sans RIB, le virement n’est pas proposé aux agences.' },
  CARD: { label: 'Paiement par carte', effect: 'Sans ces deux clés, la carte n’est pas proposée ou le paiement n’est pas confirmé.' },
  OWNER_ALERTS: { label: 'Alertes WhatsApp aux propriétaires', effect: 'Sans modèle, les alertes partent par SMS.' },
  CALENDAR_GOOGLE: { label: 'Google Agenda', effect: 'Sans ces identifiants, la connexion n’est pas proposée aux agents.' },
  CALENDAR_MICROSOFT: { label: 'Outlook', effect: 'Sans ces identifiants, la connexion n’est pas proposée aux agents.' },
  SIGNATURE: { label: 'Retour des signatures DocuSign', effect: 'Sans cette clé, aucun retour de signature n’est accepté.' },
  MAIL: { label: 'Serveur d’e-mail', effect: 'Sans serveur ni adresse d’expéditeur, les rapports programmés des agences ne partent pas.' },
  RETENTION: { label: 'Durée de conservation des messages clients et du journal Atlas', effect: 'Sans durée, ils sont gardés sans limite. Au moins 12 mois.' },
  MCP: { label: 'Connexion à Claude et ChatGPT (MCP)', effect: 'Sans adresse https publique, les assistants ne peuvent pas joindre Atlas.' },
  VIDEO: { label: 'Serveur de visio (Atlas Meeting)', effect: 'Sans ces trois réglages, la salle n’est pas proposée. Réunions et absences marchent.' },
  REFERRAL: { label: 'Parrainage et partenaires', effect: 'Module fermé tant qu’il n’est pas activé.' },
  AI_ANNEX: { label: 'Annexe IA du contrat', effect: 'Sans texte publié, aucune agence ne peut allumer l’IA.' },
  ASSISTANT_QUOTA: { label: 'Messages d’Atlas IA par mois', effect: 'Sans plafond par formule, les agences n’ont pas de limite de messages.' },
  DEMO_ORG: { label: 'Organisation de l’équipe Atlas', effect: 'Sans elle, les demandes de démo arrivent dans l’agence de test ORG-001.' },
};

/** Plateforme : réglages du serveur remplis ou manquants, sans leur valeur (SF-26, EX-PLT-014). */
@Component({
  selector: 'app-plateforme-reglages',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RouterLink, DsCardComponent, DsEmptyStateComponent, DsSkeletonComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Réglages du" titleAccent="serveur"
        description="Ils se modifient sur le serveur, puis demandent un redémarrage. « Rempli » ne veut pas dire « testé »."></ds-page-header>
      <div><a class="pf-link" routerLink="/plateforme/organisations">Régler une agence : modules, messages, limite de requêtes</a></div>

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (failed()) {
        <ds-empty-state title="Les réglages n’ont pas pu être lus" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      } @else {
        @for (g of groups(); track g.title) {
          @if (g.items.length) {
            <ds-card [pad]="true" elevation="xs">
              <section class="pf-section" [attr.aria-label]="g.title">
                <h2>{{ g.title }} ({{ g.items.length }})</h2>
                <ul class="pf-list">
                  @for (s of g.items; track s.key) {
                    <li><strong>{{ labels[s.key]?.label ?? s.key }}</strong>
                      <span class="pf-block">{{ labels[s.key]?.effect }}</span>
                      @if (s.settings.length) { <code class="pf-id">{{ s.settings.join(', ') }}</code> }
                    </li>
                  }
                </ul>
              </section>
            </ds-card>
          }
        }
      }
    </div>
  `,
})
export class ReglagesComponent {
  private readonly api = inject(PlatformApiService);
  readonly labels = LABELS;
  readonly settings = signal<SettingStatus[]>([]);
  readonly loading = signal(true);
  readonly failed = signal(false);
  readonly groups = computed(() => [
    { title: 'À remplir', items: this.settings().filter((s) => !s.ready) },
    { title: 'Remplis', items: this.settings().filter((s) => s.ready) },
  ]);

  constructor() { this.load(); }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.api.settingsStatus().subscribe({
      next: (s) => { this.settings.set(s); this.loading.set(false); },
      error: () => { this.failed.set(true); this.loading.set(false); },
    });
  }
}
