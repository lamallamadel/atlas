import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent,
  DsTextareaComponent, DsToastService, PageHeaderComponent,
} from '../../design-system';
import type { DsBadgeStatus, DsSelectOption } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { AGENCY_ROLE_LABELS } from '../../services/agency-role';
import { AccessState, longDate } from '../../services/billing-api.service';
import type { FeatureStatus } from '../../services/feature.service';
import { AgencyMember, AgencySheet, JournalEntry, PlatformApiService, PlatformOrganization } from '../../services/platform-api.service';
import { PAGE_LOADER, SupportAccessView, startSupport } from '../../services/support-access';
import { actionLabel } from './journal-actions';
import { demoProfileLines } from '../../utils/demo-profile';

const ACCESS: Record<AccessState, { label: string; badge: DsBadgeStatus }> = {
  TRIAL: { label: 'Essai gratuit', badge: 'info' },
  ACTIVE: { label: 'Abonnement actif', badge: 'success' },
  PAYMENT_DUE: { label: 'Paiement attendu', badge: 'warning' },
  READ_ONLY: { label: 'Lecture seule', badge: 'error' },
  COMPLIMENTARY: { label: 'Accès offert', badge: 'success' },
};
const PLANS = { ESSENTIEL: 'Essentiel', AGENCE: 'Agence', PREMIUM: 'Premium', RESEAU: 'Réseau' } as const;
const VERIFICATION = { NONE: 'Pas demandée', PENDING: 'En attente', REJECTED: 'Refusée', VERIFIED: 'Vérifiée' } as const;

/**
 * Plateforme : fiche d'une agence (SF-26, EX-PLT-009). Ce que la plateforme sait d'elle, sans les
 * données de ses clients : celles-ci demandent un accès support, motivé et limité (EX-PLT-010).
 */
@Component({
  selector: 'app-plateforme-agence',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsBadgeComponent, DsButtonComponent, DsCardComponent, DsCheckboxComponent, DsEmptyStateComponent, DsInputComponent, DsSelectComponent, DsSkeletonComponent, DsTextareaComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <div><a class="pf-link" routerLink="/plateforme/organisations">← Toutes les organisations</a></div>
      @if (expired) { <p class="pf-note" role="status">L’accès support a pris fin. Ouvrez-en un autre si vous en avez encore besoin.</p> }

      @if (loading()) {
        <ds-card [pad]="true" elevation="xs"><ds-skeleton variant="text" width="50%"></ds-skeleton></ds-card>
      } @else if (missing()) {
        <ds-empty-state title="Agence introuvable" description="Aucune agence ne porte cet identifiant."></ds-empty-state>
      } @else if (sheet(); as s) {
        <ds-page-header eyebrow="Agence" [titleBefore]="s.organization.name" [description]="s.organization.orgId + ' · créée le ' + date(s.organization.createdAt)"></ds-page-header>

        @if (s.organization.suspendedAt) {
          <p class="pf-note" role="status">Agence suspendue depuis le {{ date(s.organization.suspendedAt) }}.</p>
        }

        <ds-card [pad]="true" elevation="xs">
          <section class="pf-section" aria-labelledby="ag-support">
            <h2 id="ag-support">Accès support</h2>
            @if (open(); as o) {
              <p>Vous avez déjà un accès ouvert à cette agence.</p>
              <div><ds-button variant="marine" size="sm" (dsClick)="enter(o)">Reprendre l’accès</ds-button></div>
            } @else {
              <p>Consultez l’espace de l’agence pendant 60 minutes, sans rien pouvoir modifier. Votre nom, l’heure et le motif sont inscrits au journal.</p>
              <form class="pf-decide" (ngSubmit)="openSupport()" novalidate>
                <ds-textarea label="Motif de l’accès" name="supportReason" [rows]="2" [maxLength]="500" [(ngModel)]="supportReason" [error]="supportError()"></ds-textarea>
                <div><ds-button variant="marine" size="sm" nativeType="submit" [loading]="busy() === 'support'" [disabled]="busy() !== null">Entrer dans l’agence</ds-button></div>
              </form>
            }
          </section>
        </ds-card>

        <div class="pf-grid">
          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="ag-infos">
              <h2 id="ag-infos">Coordonnées et vérification</h2>
              <dl class="pf-dl">
                <div><dt>Ville</dt><dd>{{ s.organization.city || '—' }}</dd></div>
                <div><dt>Adresse</dt><dd>{{ s.contact.address || '—' }}</dd></div>
                <div><dt>Téléphone</dt><dd>{{ s.contact.phone || '—' }}</dd></div>
                <div><dt>E-mail</dt><dd>{{ s.contact.email || '—' }}</dd></div>
                <div><dt>Vérification</dt><dd>{{ verification(s) }}@if (s.verification.note) { <span class="pf-id">{{ s.verification.note }}</span> }</dd></div>
                <div><dt>RC</dt><dd>{{ s.verification.rc || '—' }}</dd></div>
                <div><dt>ICE</dt><dd>{{ s.verification.ice || '—' }}</dd></div>
              </dl>
              @if (s.verification.status === 'PENDING') { <a class="pf-link" routerLink="/plateforme/moderation">Traiter la vérification</a> }
            </section>
          </ds-card>

          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="ag-abo">
              <h2 id="ag-abo">Abonnement</h2>
              @if (s.subscription; as b) {
                <dl class="pf-dl">
                  <div><dt>État</dt><dd><ds-badge [status]="access(b.state).badge" size="sm">{{ access(b.state).label }}</ds-badge></dd></div>
                  <div><dt>Formule</dt><dd>{{ b.plan ? plans[b.plan] : '—' }}</dd></div>
                  <div><dt>Jusqu’au</dt><dd>{{ date(b.coveredUntil) || '—' }}</dd></div>
                  <div><dt>Facture ouverte</dt><dd>{{ b.openInvoice ? 'Oui' : 'Non' }}</dd></div>
                </dl>
                <a class="pf-link" routerLink="/plateforme/abonnements">Voir les abonnements</a>
              } @else { <p>Cette organisation n’est pas facturée.</p> }
            </section>
          </ds-card>

          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="ag-usage">
              <h2 id="ag-usage">Usage</h2>
              @if (s.usage; as u) {
                <dl class="pf-dl">
                  <div><dt>Dossiers</dt><dd>{{ u.dossiers }}, dont {{ u.dossiersLast30Days }} sur 30 jours</dd></div>
                  <div><dt>Annonces publiées</dt><dd>{{ u.publishedListings }}</dd></div>
                  <div><dt>Messages sur 30 jours</dt><dd>{{ u.messagesLast30Days }}</dd></div>
                  <div><dt>Dernière activité</dt><dd>{{ date(u.lastDossierActivity) || 'Aucune' }}</dd></div>
                </dl>
              } @else { <p>Aucune activité.</p> }
            </section>
          </ds-card>

          @if (s.demo; as demo) {
            <ds-card [pad]="true" elevation="xs">
              <section class="pf-section" aria-labelledby="ag-demo">
                <h2 id="ag-demo">Profil à la demande de démo</h2>
                @if (demoLines(s).length) {
                  <dl class="pf-dl">
                    @for (line of demoLines(s); track line.label) { <div><dt>{{ line.label }}</dt><dd>{{ line.value }}</dd></div> }
                  </dl>
                } @else { <p>La demande ne donnait pas de profil.</p> }
                <a class="pf-link" [routerLink]="['/pro/dossiers', demo.dossierId]">Ouvrir la demande de démo</a>
              </section>
            </ds-card>
          }
        </div>

        <ds-card [pad]="true" elevation="xs">
          <section class="pf-section" aria-labelledby="ag-membres">
            <h2 id="ag-membres">Membres</h2>
            @if (!s.membersFromDirectory) { <p class="pf-note">L’annuaire ne répond pas : cette liste vient des dossiers et peut être incomplète.</p> }
            @if (s.members.length === 0) { <p>Aucun membre trouvé.</p> } @else {
              <div class="pf-wrap">
                <table class="pf-table">
                  <caption class="sr-only">Membres de l’agence</caption>
                  <thead><tr><th scope="col">Nom</th><th scope="col">E-mail</th><th scope="col">Rôle</th><th scope="col">Compte</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
                  <tbody>
                    @for (m of s.members; track m.userId) {
                      <tr>
                        <th scope="row"><span class="pf-name">{{ m.name || m.userId }}</span></th>
                        <td>{{ m.email || '—' }}</td>
                        <td>{{ m.role ? roles[m.role] : '—' }}</td>
                        <td>{{ m.enabled ? 'Actif' : 'Désactivé' }}</td>
                        <td>@if (s.membersFromDirectory && m.enabled) {
                          <ds-button variant="ghost" size="sm" [loading]="busy() === m.userId" [disabled]="busy() !== null" title="Envoie un lien pour choisir un mot de passe"
                            [ariaLabel]="'Envoyer un lien de mot de passe à ' + (m.name || m.email)" (dsClick)="invite(m)">Envoyer un lien de mot de passe</ds-button> }</td>
                      </tr>
                    }
                  </tbody>
                </table>
              </div>
            }
          </section>
        </ds-card>

        <ds-card [pad]="true" elevation="xs">
          <fieldset class="pf-modules">
            <legend>Modules</legend>
            <p>Un module coupé disparaît du menu de l’agence. Ses données sont gardées.</p>
            <div class="pf-filters pf-filters--top">
              @for (m of modules(); track m.key) {
                <ds-checkbox [label]="m.label" [checked]="m.enabled" [disabled]="busy() !== null" (checkedChange)="toggle(m, $event)"></ds-checkbox>
              }
            </div>
          </fieldset>
        </ds-card>

        <div class="pf-grid">
          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="ag-messages">
              <h2 id="ag-messages">Messages</h2>
              @if (s.messages.counted) {
                <p>{{ s.messages.usedUnits }} sur {{ s.messages.includedUnits + s.messages.packUnits }} messages utilisés ce mois.</p>
              }
              @for (c of channels(s); track c.key) {
                <ds-select [label]="'Compte ' + c.label" [name]="c.key" [options]="modes" [disabled]="busy() !== null" [ngModel]="c.mode" (ngModelChange)="setMode(c.key, $event)"></ds-select>
              } @empty { <p>Aucun compte WhatsApp ni SMS branché.</p> }
              @if (s.messages.counted) {
                <form class="pf-decide" (ngSubmit)="addPacks()" novalidate>
                  <ds-input [label]="'Packs payés de ' + s.messages.packSize + ' messages à ajouter ce mois'" type="number" name="packs" [(ngModel)]="packs" [error]="packsError()"></ds-input>
                  <div><ds-button variant="ghost" size="sm" nativeType="submit" [loading]="busy() === 'packs'" [disabled]="busy() !== null">Ajouter</ds-button></div>
                </form>
              }
            </section>
          </ds-card>
          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="ag-limite">
              <h2 id="ag-limite">Limite de requêtes</h2>
              <p>{{ s.requestLimit.custom ? 'Limite propre à cette agence : ' + s.requestLimit.custom : 'Limite standard : ' + s.requestLimit.standard }} requêtes par minute et par membre. Au-delà, ses écrans répondent « trop de demandes ».</p>
              <form class="pf-decide" (ngSubmit)="saveLimit()" novalidate>
                <ds-input label="Requêtes par minute" type="number" name="limit" [(ngModel)]="limit" [error]="limitError()"></ds-input>
                <div class="pf-row">
                  <ds-button variant="ghost" size="sm" nativeType="submit" [loading]="busy() === 'limit'" [disabled]="busy() !== null">Enregistrer</ds-button>
                  @if (s.requestLimit.custom) { <ds-button variant="ghost" size="sm" [disabled]="busy() !== null" (dsClick)="saveLimit(true)">Revenir à la limite standard</ds-button> }
                </div>
              </form>
            </section>
          </ds-card>
        </div>

        <ds-card [pad]="true" elevation="xs">
          <section class="pf-section" aria-labelledby="ag-etat">
            <h2 id="ag-etat">{{ s.organization.suspendedAt ? 'Réactiver l’agence' : 'Suspendre l’agence' }}</h2>
            <p>{{ s.organization.suspendedAt ? 'Ses membres retrouvent l’accès et ses annonces reviennent sur le portail.' : 'Ses membres perdent l’accès, ses annonces quittent le portail et ses messages ne partent plus. L’abonnement n’est pas modifié.' }}</p>
            <form class="pf-decide" (ngSubmit)="decide(s.organization)" novalidate>
              <ds-textarea label="Motif de la décision (interne)" name="reason" [rows]="2" [maxLength]="500" [(ngModel)]="reason" [error]="reasonError()"></ds-textarea>
              <div><ds-button variant="ghost" size="sm" nativeType="submit" [loading]="busy() === 'decision'" [disabled]="busy() !== null">{{ s.organization.suspendedAt ? 'Réactiver' : 'Suspendre' }}</ds-button></div>
            </form>
          </section>
        </ds-card>

        <ds-card [pad]="true" elevation="xs">
          <section class="pf-section" aria-labelledby="ag-journal">
            <h2 id="ag-journal">Dernières actions de l’équipe Atlas</h2>
            @if (journal().length === 0) { <p>Aucune action enregistrée.</p> } @else {
              <ul class="pf-list">
                @for (e of journal(); track e.id) {
                  <li><strong>{{ label(e.action) }}</strong> · {{ date(e.occurredAt) }} · {{ e.actorName }}@if (e.reason) { <span class="pf-id">{{ e.reason }}</span> }</li>
                }
              </ul>
            }
            <a class="pf-link" routerLink="/plateforme/journal">Tout le journal</a>
          </section>
        </ds-card>
      } @else {
        <ds-empty-state title="La fiche n’a pas pu être chargée" description="Vérifiez la connexion, puis recommencez."
          ctaLabel="Réessayer" (ctaClick)="load()"></ds-empty-state>
      }
    </div>
  `,
})
export class AgenceComponent {
  private readonly api = inject(PlatformApiService);
  private readonly toast = inject(DsToastService);
  private readonly loadPage = inject(PAGE_LOADER);
  private readonly route = inject(ActivatedRoute).snapshot;
  private readonly orgId = this.route.paramMap.get('orgId') ?? '';

  readonly expired = this.route.queryParamMap.get('acces') === 'expire';
  readonly roles = AGENCY_ROLE_LABELS;
  readonly plans = PLANS;
  readonly label = actionLabel;
  readonly modes: DsSelectOption[] = [
    { value: 'AGENCY', label: 'Compte de l’agence, hors quota' },
    { value: 'ATLAS', label: 'Compte d’Atlas, dans le quota' },
  ];

  readonly loading = signal(true);
  readonly missing = signal(false);
  readonly sheet = signal<AgencySheet | null>(null);
  readonly modules = signal<FeatureStatus[]>([]);
  readonly journal = signal<JournalEntry[]>([]);
  readonly open = signal<SupportAccessView | null>(null);
  /** Action en cours : « support », « decision », clé d'un module ou identifiant d'un membre. */
  readonly busy = signal<string | null>(null);
  readonly supportError = signal<string | null>(null);
  readonly reasonError = signal<string | null>(null);
  supportReason = '';
  reason = '';
  readonly packsError = signal<string | null>(null);
  readonly limitError = signal<string | null>(null);
  packs: string | number = '1';
  limit: string | number = '';

  constructor() {
    this.load();
    this.api.currentSupport().subscribe({
      next: (a) => this.open.set(a?.orgId === this.orgId ? a : null),
      error: () => undefined,
    });
    this.loadJournal();
  }

  load(): void {
    this.loading.set(true);
    this.missing.set(false);
    this.api.agency(this.orgId).subscribe({
      next: (s) => {
        this.sheet.set(s);
        this.modules.set(s.modules.filter((m) => !m.core));
        this.loading.set(false);
      },
      error: (err: HttpErrorResponse) => {
        this.missing.set(err.status === 404);
        this.loading.set(false);
      },
    });
  }

  openSupport(): void {
    const reason = this.supportReason.trim();
    this.supportError.set(reason.length < 3 ? 'Indiquez un motif de 3 caractères au moins.' : null);
    if (this.supportError() || this.busy()) return;
    this.busy.set('support');
    this.api.openSupport(this.orgId, reason).subscribe({
      next: (access) => this.enter(access),
      error: (err) => { this.busy.set(null); this.supportError.set(serverMessage(err, 'L’accès n’a pas pu être ouvert.')); },
    });
  }

  enter(access: SupportAccessView): void {
    startSupport(access);
    this.loadPage('/pro/dashboard');
  }

  toggle(m: FeatureStatus, enabled: boolean): void {
    this.busy.set(m.key);
    this.setModule(m.key, enabled);
    this.api.setModule(this.orgId, m.key, enabled).subscribe({
      next: () => {
        this.busy.set(null);
        this.toast.success(`${m.label} : module ${enabled ? 'activé' : 'coupé'}.`);
        this.loadJournal();
      },
      error: (err) => {
        this.busy.set(null);
        this.setModule(m.key, !enabled);
        this.toast.error(serverMessage(err, 'Le module n’a pas pu être modifié.'));
      },
    });
  }

  /** Canaux branchés : le mode n'existe que pour eux. */
  channels(s: AgencySheet): { key: 'whatsapp' | 'sms'; label: string; mode: 'AGENCY' | 'ATLAS' }[] {
    const all = [
      { key: 'whatsapp' as const, label: 'WhatsApp', mode: s.messages.whatsappMode },
      { key: 'sms' as const, label: 'SMS', mode: s.messages.smsMode },
    ];
    return all.flatMap((c) => (c.mode ? [{ ...c, mode: c.mode }] : []));
  }

  setMode(channel: 'whatsapp' | 'sms', mode: 'AGENCY' | 'ATLAS'): void {
    this.busy.set(channel);
    this.api.setMessageModes(this.orgId, { [channel]: mode }).subscribe({
      next: (messages) => this.saved({ messages }, 'Compte d’envoi modifié.'),
      error: (err) => {
        this.busy.set(null);
        // La liste montre déjà le choix refusé : relire la fiche rétablit le mode enregistré.
        this.load();
        this.toast.error(serverMessage(err, 'Le compte d’envoi n’a pas pu être modifié.'));
      },
    });
  }

  addPacks(): void {
    const count = Number(this.packs);
    this.packsError.set(Number.isInteger(count) && count >= 1 && count <= 20 ? null : 'Indiquez un nombre entre 1 et 20.');
    if (this.packsError() || this.busy()) return;
    this.busy.set('packs');
    this.api.addMessagePacks(this.orgId, count).subscribe({
      next: (messages) => { this.packs = '1'; this.saved({ messages }, count > 1 ? `${count} packs ajoutés.` : 'Pack ajouté.'); },
      error: (err) => { this.busy.set(null); this.packsError.set(serverMessage(err, 'Le pack n’a pas pu être ajouté.')); },
    });
  }

  saveLimit(standard = false): void {
    const value = standard ? null : Number(this.limit);
    const valid = value === null || (Number.isInteger(value) && value >= 30 && value <= 5000);
    this.limitError.set(valid ? null : 'Indiquez un nombre entre 30 et 5000.');
    if (!valid || this.busy()) return;
    this.busy.set('limit');
    this.api.setRequestLimit(this.orgId, value).subscribe({
      next: (s) => { this.limit = ''; this.saved({ requestLimit: s.requestLimit }, 'Limite de requêtes enregistrée.'); },
      error: (err) => { this.busy.set(null); this.limitError.set(serverMessage(err, 'La limite n’a pas pu être enregistrée.')); },
    });
  }

  private saved(change: Partial<AgencySheet>, message: string): void {
    this.busy.set(null);
    this.sheet.update((s) => (s ? { ...s, ...change } : s));
    this.toast.success(message);
    this.loadJournal();
  }

  invite(m: AgencyMember): void {
    this.busy.set(m.userId);
    this.api.sendInvitation(this.orgId, m.userId).subscribe({
      next: () => { this.busy.set(null); this.toast.success(`E-mail envoyé à ${m.email || m.name}.`); this.loadJournal(); },
      error: (err) => { this.busy.set(null); this.toast.error(serverMessage(err, 'L’e-mail n’est pas parti.')); },
    });
  }

  decide(o: PlatformOrganization): void {
    const reason = this.reason.trim();
    this.reasonError.set(reason.length < 3 ? 'Indiquez un motif de 3 caractères au moins.' : null);
    if (this.reasonError() || this.busy()) return;
    this.busy.set('decision');
    const call = o.suspendedAt ? this.api.reactivate(o.orgId, reason) : this.api.suspend(o.orgId, reason);
    call.subscribe({
      next: (row) => {
        this.busy.set(null);
        this.reason = '';
        this.sheet.update((s) => (s ? { ...s, organization: row } : s));
        this.toast.success(row.suspendedAt ? `${row.name} est suspendue.` : `${row.name} est de nouveau active.`);
        this.loadJournal();
      },
      error: (err) => { this.busy.set(null); this.reasonError.set(serverMessage(err, 'La décision n’a pas pu être enregistrée.')); },
    });
  }

  access(state: AccessState) { return ACCESS[state]; }
  verification(s: AgencySheet): string { return VERIFICATION[s.verification.status]; }

  /** Profil saisi dans la demande de démo, recopié à la création de l’agence (SF-04, décision D5). */
  demoLines(s: AgencySheet) { return demoProfileLines(s.demo?.profile); }
  date(iso: string | null): string { return longDate(iso); }

  private setModule(key: string, enabled: boolean): void {
    this.modules.update((list) => list.map((x) => (x.key === key ? { ...x, enabled } : x)));
  }

  private loadJournal(): void {
    this.api.journal({ orgId: this.orgId }).subscribe({ next: (p) => this.journal.set(p.content.slice(0, 5)), error: () => undefined });
  }
}
