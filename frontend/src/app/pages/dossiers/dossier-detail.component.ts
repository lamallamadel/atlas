import { DossierEmail, MailApiService } from '../../services/mail-api.service';
import { DossierListStateService } from '../../services/dossier-list-state.service';
import { DossierEmailsComponent } from '../../components/dossier-emails.component';
import { ClientSpaceApiService, ClientSpaceMessage } from '../../services/client-space-api.service';
import { DossierAiComponent } from '../../components/dossier-ai/dossier-ai.component';
import { DossierClientSpaceComponent } from '../../components/client-space/dossier-client-space.component';
import { isApprovalRequest } from '../../services/status-approval-api.service';
import { dossierOriginLabel } from '../../utils/lead-source';
import { DossierClosingComponent } from '../../components/closing/dossier-closing.component';
import { DossierNextActionsComponent } from '../../components/next-actions/dossier-next-actions.component';
import { DossierCallsComponent } from '../../components/calls/dossier-calls.component';
import { DossierConversionScoreComponent } from '../../components/conversion-score/dossier-conversion-score.component';
import { DossierAssigneeCardComponent } from '../../components/dossier-assignee-card.component';
import { DossierStatusCardComponent } from '../../components/dossier-status-card.component';
import { DemoAgencyCardComponent } from '../../components/b2b-demo/demo-agency-card.component';
import { DossierPerson, PersonPick } from '../../components/deals/dossier-deal.component';
import { ChangeDetectorRef, Component, OnInit, OnDestroy, effect, viewChild, inject } from '@angular/core';
import { CallsApiService, telLink, whatsAppLink } from '../../services/calls-api.service';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { DossierApiService, DossierMandateSheet, DossierResponse, DossierStatus, DossierSummary, DossierSummaryNext, PartiePrenanteResponse, PartiePrenanteRole } from '../../services/dossier-api.service';
import { ImportOrigin, ListingImportApiService, importOriginText } from '../../services/listing-import-api.service';
import { PartiePrenanteApiService } from '../../services/partie-prenante-api.service';
import { MessageApiService, MessageResponse, MessageChannel, MessageDirection } from '../../services/message-api.service';
import { AppointmentApiService, AppointmentResponse, AppointmentStatus } from '../../services/appointment-api.service';
import { ConsentementApiService, ConsentementResponse, ConsentementChannel, ConsentementStatus } from '../../services/consentement-api.service';
import { AuditEventApiService, AuditEventResponse, AuditEntityType, AuditAction } from '../../services/audit-event-api.service';
import { PartiePrenanteFormDialogComponent, PartiePrenanteFormData } from '../../components/partie-prenante-form-dialog.component';
import { MessageFormDialogComponent } from '../../components/message-form-dialog.component';
import { ConfirmDeleteDialogComponent } from '../../components/confirm-delete-dialog.component';
import { archiveRefusal } from '../../components/archived-dossiers-dialog.component';
import { AuthService } from '../../services/auth.service';
import { DossierDealComponent } from '../../components/deals/dossier-deal.component';
import { ContactConsentsComponent } from '../../components/deals/contact-consents.component';
import { DossierProjectComponent } from '../../components/dossier-workspace/dossier-project.component';
import { DossierPropertiesComponent } from '../../components/dossier-workspace/dossier-properties.component';
import { DossierNotesComponent } from '../../components/dossier-workspace/dossier-notes.component';
import { LastCallComponent } from '../../components/calls/last-call.component';
import { CallLog } from '../../services/calls-api.service';
import { DossierSearchCriteria } from '../../services/dossier-matching-api.service';
import { dayLabel, statusLabel as statusName, time, failureText } from '../../utils/activity-view';
import { DossierType, dossierType } from '../../utils/dossier-types';
import { summaryAmount } from '../../utils/dossier-summary';
import { formatAnnoncePrice } from '../../utils/annonce-format';
import { DossierTypeChoiceComponent } from '../../components/dossier-workspace/dossier-type-choice.component';
import { DossierMandateClientsComponent, DossierMandateComponent, mandateSeeker } from '../../components/dossier-workspace/dossier-mandate.component';
import { DossierPiecesComponent } from '../../components/dossier-workspace/dossier-pieces.component';
import { DossierFinanceComponent } from '../../components/dossier-workspace/dossier-finance.component';
import { DossierMandateTermsComponent } from '../../components/dossier-workspace/dossier-mandate-terms.component';
import { DossierRetainedCandidateComponent } from '../../components/dossier-workspace/dossier-retained-candidate.component';
import { TaskFormDialogComponent } from '../../components/task-form-dialog.component';
import { TaskApiService, TaskResponse } from '../../services/task-api.service';
import { initials } from '../../utils/people-view';
import { agendaMessage } from '../../utils/agenda';
import { AppointmentFormDialogComponent, AppointmentFormData } from '../../components/appointment-form-dialog.component';
import { RecentNavigationService } from '../../services/recent-navigation.service';
import { CollaborationService, CollaborationEdit } from '../../services/collaboration.service';
import { Subscription } from 'rxjs';
import { FormsModule } from '@angular/forms';
import { 
  DsTabsComponent, 
  DsTab,
  DsCardComponent, 
  EntityDetailLayoutComponent, 
  DsSelectComponent, 
  DsSelectOption, 
  DsToastService,
  DsDialogService,
  DsButtonComponent,
  DsIconComponent,
  DsBadgeComponent,
  DsEmptyStateComponent,
  DsSkeletonComponent,
  DsTableComponent,
  DsColumn,
  DsCellDirective,
  DsBadgeStatus,
  DsFilterChipComponent,
  DsTypeMarkComponent
} from '../../design-system';
import { QuickActionsComponent } from '../../components/quick-actions.component';
import { ActivityTimelineComponent, ReceivedMessage } from '../../components/activity-timeline.component';
import { DocumentListComponent } from '../../components/document-list.component';
import { WhatsappMessagingContainerComponent } from '../../components/whatsapp-messaging-container.component';
import { OutboundMessageApiService, DossierOutboundMessage } from '../../services/outbound-message-api.service';
import { ConsentLinkApiService, ConsentLinkResponse, ConsentPurpose } from '../../services/consent-link-api.service';
import { DossierWhatsAppApiService } from '../../services/dossier-whatsapp-api.service';
import { HttpErrorResponse } from '@angular/common/http';
import { CommonModule, DatePipe } from '@angular/common';

import { WriteActionDirective } from '../../directives/write-action.directive';
import { DossierBillingComponent } from '../../components/dossier-billing/dossier-billing.component';
import { FeatureService } from '../../services/feature.service';
export interface RendezVous {
  id: number;
  date: Date;
  time: string;
  location: string;
  status: 'SCHEDULED' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED';
  notes?: string;
}

export interface ConsentementGroup {
  channel: ConsentementChannel;
  current: ConsentementResponse | null;
}

export interface DiffChange {
  field: string;
  oldValue: any;
  newValue: any;
}

@Component({
    selector: 'app-dossier-detail',
    standalone: true,
    templateUrl: './dossier-detail.component.html',
    styleUrls: ['./dossier-detail.component.css'],
    imports: [DossierAiComponent, DsTypeMarkComponent, WriteActionDirective, DossierBillingComponent, DossierEmailsComponent,
        DossierAssigneeCardComponent,
        DossierStatusCardComponent,
        DemoAgencyCardComponent,
        DossierNextActionsComponent,
        DossierTypeChoiceComponent,
        DossierMandateComponent, DossierPiecesComponent, DossierFinanceComponent, DossierMandateTermsComponent, DossierRetainedCandidateComponent,
        DossierMandateClientsComponent,
        DossierConversionScoreComponent,
        DossierCallsComponent,
        DossierClosingComponent,
        DossierClientSpaceComponent,
      CommonModule,
      RouterLink,
      DossierProjectComponent,
      DossierDealComponent,
      ContactConsentsComponent,
      DossierPropertiesComponent,
      DossierNotesComponent,
      LastCallComponent,
      FormsModule, 
      DsTabsComponent, 
      DsCardComponent, 
      EntityDetailLayoutComponent, 
      DsEmptyStateComponent, 
      QuickActionsComponent, 
      ActivityTimelineComponent,
      DsFilterChipComponent,
      DocumentListComponent,
      WhatsappMessagingContainerComponent,
      DsSelectComponent,
      DsButtonComponent,
      DsIconComponent,
      DsBadgeComponent,
      DsSkeletonComponent,
      DsTableComponent,
      DsCellDirective,
      DatePipe
    ]
})
export class DossierDetailComponent implements OnInit, OnDestroy {
  /** Source lisible du dossier (jamais un code comme BOURSE_MANDATS). */
  readonly sourceLabel = dossierOriginLabel;
  private dossierApiService = inject(DossierApiService);
  private featureService = inject(FeatureService);
  private partiePrenanteApiService = inject(PartiePrenanteApiService);
  private messageApiService = inject(MessageApiService);
  private mailApi = inject(MailApiService);
  private appointmentApiService = inject(AppointmentApiService);
  private consentementApiService = inject(ConsentementApiService);
  private importApi = inject(ListingImportApiService);

  /** Autres dossiers ouverts de même téléphone ou de même e-mail (SF-31, EX-QDD-011). */
  duplicateDossiers: DossierResponse[] = [];
  /** Origine de la personne si elle vient d'un import (SF-31, EX-QDD-032). */
  importOrigin: ImportOrigin | null = null;
  readonly importOriginText = importOriginText;
  private auditEventApiService = inject(AuditEventApiService);
  private outboundMessageApiService = inject(OutboundMessageApiService);
  private consentLinkApi = inject(ConsentLinkApiService);
  private dossierWhatsAppApi = inject(DossierWhatsAppApiService);
  private clientSpaceApi = inject(ClientSpaceApiService);
  // Application sans zone : une réponse HTTP ne redessine pas la vue d'elle-même.
  private cdr = inject(ChangeDetectorRef);
  private callsApi = inject(CallsApiService);
  private taskApi = inject(TaskApiService);

  /**
   * « Appeler le client » des actions rapides demande la fiche d'appel, qui vit sous la conversation
   * dans Suivi : depuis un autre onglet, on y revient pour qu'elle s'ouvre après l'appel.
   */
  private readonly callLogOnSuivi = effect(() => {
    const requested = this.callsApi.logRequested();
    if (requested === null || requested !== this.dossier?.id) return;
    if (this.activeTab !== 'suivi' || this.pane !== 'echanges') {
      this.activeTab = 'suivi';
      this.pane = 'echanges';
      this.cdr.markForCheck();
    }
  });
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  /** Filtres de la liste d'où l'on vient : le retour y ramène (SF-03 EX-CRM-049). */
  readonly listQuery = inject(DossierListStateService).query;
  private toastService = inject(DsToastService);
  private dsDialogService = inject(DsDialogService);
  private recentNavigationService = inject(RecentNavigationService);
  private collaborationService = inject(CollaborationService);

  dossier: DossierResponse | null = null;
  loading = false;
  error: string | null = null;

  collaborationEnabled = false;
  currentUserId = 'user-' + Math.random().toString(36).substr(2, 9);
  currentUsername = 'Current User';
  private collaborationSubscriptions: Subscription[] = [];

  selectedStatus: DossierStatus | null = null;
  updatingStatus = false;
  successMessage: string | null = null;
  statusError: string | null = null;
  showStatusChange = false;

  showLeadForm = false;
  updatingLead = false;
  leadFormName = '';
  leadFormPhone = '';
  leadError: string | null = null;
  leadSuccessMessage: string | null = null;

  activeTab = 'suivi';
  dossierTabs: DsTab[] = [
    { value: 'suivi',      label: 'Suivi' },
    { value: 'rendezvous', label: 'Rendez-vous' },
    { value: 'compromis',  label: 'Compromis et documents' },
    { value: 'client',     label: 'Personnes et accords' },
    { value: 'espace',     label: 'Espace client' },
    { value: 'ia',         label: 'IA' },
    { value: 'activite',   label: 'Activité' },
  ];
  /** Colonne de « Suivi » affichée sur téléphone. « biens » : la colonne de droite, biens à proposer ou clients pour le bien confié. */
  pane: 'echanges' | 'biens' | 'client' = 'echanges';
  /** Chiffre clé et prochaine échéance du dossier (résumé par type) ; absent tant qu'il n'est pas lu. */
  summary: DossierSummary | null = null;
  /** Bien confié, mandat et diffusion d'un dossier de mandat ; absent pendant la lecture. */
  mandateSheet: DossierMandateSheet | null = null;
  mandateSheetFailed = false;
  /** Critères du client ; undefined tant qu'ils ne sont pas lus. */
  criteria: DossierSearchCriteria | null | undefined = undefined;
  calls: CallLog[] = [];

  readonly exchangeOptions: DsSelectOption[] = [
    { value: 'whatsapp', label: 'WhatsApp' },
    { value: 'emails', label: 'E-mails' },
    { value: 'messages', label: 'Tous les canaux' },
    { value: 'messages-sortants', label: 'Envois et statuts' },
  ];

  /** Un client qui achète ou loue : projet et biens à proposer. Pas un mandat, ni une demande de démo. */
  get seeksProperty(): boolean {
    return this.type.seeksProperty;
  }

  /** Libellé, rôle et repère du type du dossier (référentiel unique, SF-03 EX-CRM-047). */
  get type(): DossierType {
    return dossierType(this.dossier?.caseType);
  }

  /** Un bien confié : la fiche montre le bien, le mandat, sa diffusion et les clients pour ce bien. */
  get isMandate(): boolean {
    return this.type.family === 'mandate';
  }

  /** Un prospect encore ouvert : la fiche propose de préciser s'il achète ou s'il loue (EX-CRM-057). */
  get canSpecifyType(): boolean {
    return this.type.code === 'CRM_LEAD' && !this.closed;
  }

  /** Colonne de droite sur téléphone : « Biens » pour qui cherche, « Acquéreurs » ou « Locataires » pour un bien confié. */
  get rightPaneLabel(): string {
    if (this.seeksProperty) return 'Biens';
    if (!this.isMandate) return '';
    const many = mandateSeeker(this.type).many;
    return many.charAt(0).toUpperCase() + many.slice(1);
  }

  /** Chiffre clé du type dans l'en-tête : « Budget maximum », « 2 400 000 MAD », « par mois » pour un loyer. */
  get keyFigure(): { label: string; amount: string; perMonth: boolean } | null {
    const figure = this.type.keyFigure;
    // Mandat papier ou verbal : le résumé n'a pas le bien, la fiche de mandat a son prix.
    const good = this.mandateSheet?.property;
    const amount = summaryAmount(this.summary)
      || (this.isMandate && good?.price ? formatAnnoncePrice({ price: good.price, currency: good.currency }) : '');
    return figure && amount ? { label: figure.label, amount, perMonth: figure.perMonth } : null;
  }

  get telHref(): string | null { return telLink(this.dossier?.leadPhone); }
  get whatsAppHref(): string | null { return whatsAppLink(this.dossier?.leadPhone); }
  get mailHref(): string | null {
    const email = this.dossier?.leadEmail?.trim();
    return email ? `mailto:${email}` : null;
  }

  /** Après l'appel lancé depuis l'en-tête, la fiche d'appel s'ouvre sous la conversation. */
  noteCall(): void {
    if (this.dossier) this.callsApi.logRequested.set(this.dossier.id);
  }

  /** Les notes du rendez-vous, quand il est la prochaine échéance. */
  get nextNote(): string | null {
    const next = this.summary?.next;
    if (next?.kind !== 'APPOINTMENT') return null;
    return this.appointments.find(a => a.id === next.id)?.notes?.trim() || null;
  }

  get upcomingAppointments(): AppointmentResponse[] {
    return this.appointments.filter(a => this.isUpcoming(a)).sort((a, b) => a.startTime.localeCompare(b.startTime));
  }

  get pastAppointments(): AppointmentResponse[] {
    return this.appointments.filter(a => !this.isUpcoming(a));
  }

  /** Un rendez-vous annulé d'avance n'est pas « passé ». */
  get pastAppointmentsTitle(): string {
    const now = Date.now();
    return this.pastAppointments.some(a => new Date(a.startTime).getTime() > now) ? 'Passés ou annulés' : 'Passés';
  }

  /** Prévu et pas encore commencé, ou prévu et à marquer terminé : encore à traiter. */
  private isUpcoming(a: AppointmentResponse): boolean {
    return a.status === AppointmentStatus.SCHEDULED;
  }

  /** « Jeudi 17 décembre à 15:00 ». */
  appointmentWhen(a: AppointmentResponse): string {
    return `${dayLabel(a.startTime)} à ${time(a.startTime)}`;
  }

  readonly initials = initials;

  /** Ligne sous le nom : numéro du dossier, qui le suit, d'où il vient. */
  get headMeta(): string {
    const d = this.dossier;
    if (!d) return '';
    // Une origine inconnue ne se dit pas : « vient de Non renseignée » n'apprend rien.
    const known = d.leadSource?.trim() || (d.source && String(d.source).toUpperCase() !== 'UNKNOWN');
    const origin = known ? this.sourceLabel(d) : null;
    return [`Dossier #${d.id}`, d.assignedToName ? `suivi par ${d.assignedToName}` : 'à attribuer', origin ? `vient de ${origin}` : null]
      .filter(Boolean).join(' · ');
  }

  /** Le rôle affiché décrit le type : rien n'est affirmé pour un type que l'écran ne connaît pas. */
  get headRole(): string {
    return this.dossier && this.type.label ? this.type.role : '';
  }

  /** En-tête (maquette) : le type de dossier, puis le client en italique cuivre. */
  get titleKind(): string {
    return this.type.label;
  }

  get titleName(): string {
    const d = this.dossier;
    // Pendant le chargement : « Dossier », jamais « Dossier #null ».
    return !d ? 'Dossier' : d.leadName?.trim() || d.leadPhone?.trim() || `Dossier #${d.id}`;
  }

  /** Dossier clôturé, gagné ou perdu : seul moment où « Archiver » s'affiche. */
  get closed(): boolean {
    return this.dossier?.status === DossierStatus.WON || this.dossier?.status === DossierStatus.LOST;
  }

  /** Archiver est réservé aux administrateurs, comme dans la liste des dossiers. */
  readonly canArchive = inject(AuthService).hasRole('ADMIN');

  confirmArchive(): void {
    const d = this.dossier;
    if (!d) return;
    this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      data: {
        title: 'Archiver le dossier',
        message: `Le dossier de ${d.leadName || 'ce prospect'} disparaîtra des listes et de l’agenda. Rien n’est effacé : vous pourrez le restaurer depuis « Archivés ».`,
        confirmLabel: 'Archiver',
        icon: 'folder'
      }
    }).closed.subscribe(confirmed => {
      if (!confirmed) return;
      this.dossierApiService.archive(d.id).subscribe({
        next: () => { this.toastService.success('Dossier archivé'); void this.router.navigate(['/pro/dossiers'], { queryParams: this.listQuery }); },
        error: (err) => this.toastService.error(archiveRefusal(err)),
      });
    });
  }

  get peopleCount(): number {
    return (this.mainClient ? 1 : 0) + (this.dossier?.parties?.length ?? 0);
  }

  /** Jour court et numéro du jour, pour la pastille du prochain rendez-vous. */
  appointmentDay(a: AppointmentResponse): { weekday: string; day: string } {
    const d = new Date(a.startTime);
    return { weekday: d.toLocaleDateString('fr-FR', { weekday: 'short' }), day: String(d.getDate()) };
  }

  /** Une ligne par canal et finalité : accordé, refusé, à confirmer ou jamais demandé, avec sa date. */
  get consentRows(): { key: string; label: string; state: 'granted' | 'denied' | 'pending' | 'none'; text: string; source: string }[] {
    const rows: { key: string; label: string; state: 'granted' | 'denied' | 'pending' | 'none'; text: string; source: string }[] = [];
    for (const ch of this.consentChannels) {
      for (const p of this.consentPurposes) {
        const c = this.latestConsent(ch, p);
        const label = `${this.getChannelLabel(ch)} · ${this.consentTypeLabel(p)}`;
        if (!c) {
          rows.push({ key: `${ch}-${p}`, label, state: 'none', text: 'non renseigné', source: '' });
          continue;
        }
        const when = c.updatedAt ? new Date(c.updatedAt).toLocaleDateString('fr-FR', { day: 'numeric', month: 'short' }) : '';
        const confirm = p === 'MARKETING' && this.needsClientConfirmation(ch);
        const state = confirm || c.status === ConsentementStatus.PENDING ? 'pending'
          : c.status === ConsentementStatus.GRANTED ? 'granted' : 'denied';
        const text = confirm ? 'à confirmer par le client' : `${this.getConsentementStatusLabel(c.status).toLowerCase()}${when ? ' le ' + when : ''}`;
        rows.push({ key: `${ch}-${p}`, label, state, text, source: this.consentSourceLabel(c) });
      }
    }
    return rows;
  }

  /** Ce que le client accepte ; ce qui peut partir maintenant se lit au-dessus de la zone de saisie. */
  get whatsAppConsentText(): string {
    if (!this.canReplyOnWhatsApp()) return 'Le client refuse d’être contacté';
    const c = this.latestConsent(ConsentementChannel.WHATSAPP, 'TRANSACTIONNEL') ?? this.latestConsent(ConsentementChannel.WHATSAPP, 'MARKETING');
    return c?.status === ConsentementStatus.GRANTED ? 'Le client accepte d’être contacté' : 'Accord du client non renseigné';
  }

  /** Messages du client, ajoutés à la chronologie. */
  get receivedMessages(): ReceivedMessage[] {
    void this.exchanges;
    return this.receivedCache;
  }

  /** Messages écrits dans l'espace client : un canal de plus dans les échanges et la chronologie. */
  spaceMessages: ClientSpaceMessage[] = [];
  get spaceReceived(): number {
    return this.spaceMessages.filter(m => m.author === 'CLIENT').length;
  }

  private exchangesFrom: [MessageResponse[], ClientSpaceMessage[], DossierEmail[]] | null = null;
  private exchangesCache: (ReceivedMessage & { inbound: boolean })[] = [];
  private receivedCache: ReceivedMessage[] = [];
  /** Tous les messages, tous canaux, du plus récent au plus ancien. */
  get exchanges(): (ReceivedMessage & { inbound: boolean })[] {
    if (this.exchangesFrom?.[0] !== this.messages || this.exchangesFrom[1] !== this.spaceMessages || this.exchangesFrom[2] !== this.emails) {
      this.exchangesFrom = [this.messages, this.spaceMessages, this.emails];
      // Un e-mail se lit par ses rattachements : on le retire des messages pour ne pas le montrer deux fois.
      const mailIds = new Set(this.emails.map(e => e.id));
      this.exchangesCache = [
        ...this.emails.map(e => ({
          id: e.id, content: [e.subject, e.preview].filter(Boolean).join('\n'), at: e.at, channelLabel: 'E-mail',
          inbound: e.direction === 'INBOUND',
        })),
        ...this.messages.filter(m => !(m.channel === MessageChannel.EMAIL && mailIds.has(m.id))).map(m => ({
          id: m.id, content: m.content, at: m.timestamp || m.createdAt, channelLabel: this.getChannelLabel(m.channel),
          inbound: m.direction === MessageDirection.INBOUND,
        })),
        // Autre table : identifiant négatif pour ne pas heurter celui d'un message ordinaire.
        ...this.spaceMessages.map(m => ({ id: -m.id, content: m.body, at: m.at, channelLabel: 'Espace client', inbound: m.author === 'CLIENT' })),
      ].sort((a, b) => (b.at ?? '').localeCompare(a.at ?? ''));
      this.receivedCache = this.exchangesCache.filter(m => m.inbound)
        .map(({ id, content, at, channelLabel }) => ({ id, content, at, channelLabel }));
    }
    return this.exchangesCache;
  }

  loadSpaceMessages(): void {
    const id = this.dossier?.id;
    if (!id) return;
    this.clientSpaceApi.proView(id).subscribe({
      next: v => {
        if (this.dossier?.id !== id) return;
        this.spaceMessages = v.messages;
        this.showUnread(v.unread);
        this.cdr.markForCheck();
      },
      error: () => undefined,
    });
  }

  /** Vue des échanges (« Suivi ») : conversation WhatsApp, tous les canaux, ou envois et leur statut. */
  exchangeView: 'whatsapp' | 'emails' | 'messages' | 'messages-sortants' = 'whatsapp';
  /** Vue de l'onglet Activité : chronologie lisible ou journal d'audit filtrable. */
  activityView: 'chronologie' | 'historique' = 'chronologie';

  /** Pastille de l'onglet « Espace client » : messages du client non lus. */
  /** L'onglet « Espace client » a lu ou écrit : les échanges suivent. */
  setClientSpaceUnread(unread: number): void {
    this.showUnread(unread);
    this.loadSpaceMessages();
  }

  private showUnread(unread: number): void {
    const tab = this.dossierTabs.find(t => t.value === 'espace');
    if (tab && tab.badge !== (unread || undefined)) {
      tab.badge = unread || undefined;
      this.dossierTabs = [...this.dossierTabs];
    }
  }

  /**
   * Onglet « Facturation » (SF-25) : dossier gagné et module des intégrations actif, ou
   * demandes déjà préparées (l'onglet reste si le dossier change de statut ensuite).
   */
  updateBillingTab(): void {
    const show = !!this.dossier && this.dossier.status === DossierStatus.WON && this.featureService.isEnabled('addon.integrations');
    const has = this.dossierTabs.some(t => t.value === 'facturation');
    if (show && !has) {
      this.dossierTabs = [...this.dossierTabs, { value: 'facturation', label: 'Facturation' }];
      if (this.pendingTab === 'facturation') this.activeTab = 'facturation';
    }
  }

  /** Onglet demandé par l'adresse avant que le dossier ne soit chargé. */
  private pendingTab: string | null = null;

  /** Accepte aussi les anciens noms d'onglets (liens, raccourcis, visite guidée). */
  selectTab(tab: string): void {
    switch (tab) {
      case 'whatsapp':
      case 'emails':
      case 'messages':
      case 'messages-sortants':
        this.exchangeView = tab;
        this.pane = 'echanges';
        this.activeTab = 'suivi';
        break;
      case 'chronologie':
      case 'historique':
        this.activityView = tab;
        this.activeTab = 'activite';
        break;
      case 'documents':
        this.activeTab = 'compromis';
        break;
      case 'parties':
      case 'consentements':
        this.activeTab = 'client';
        break;
      case 'espace-client':
        this.activeTab = 'espace';
        break;
      case 'matching':
        this.pane = 'biens';
        this.activeTab = 'suivi';
        break;
      case 'facturation':
        this.pendingTab = tab;
        this.activeTab = this.dossierTabs.some(t => t.value === tab) ? tab : 'suivi';
        break;
      default:
        this.activeTab = this.dossierTabs.some(t => t.value === tab) ? tab : 'suivi';
    }
  }

  DossierStatus = DossierStatus;
  PartiePrenanteRole = PartiePrenanteRole;
  
  get statusOptions(): DsSelectOption[] {
    return [
      { value: DossierStatus.NEW, label: statusName(DossierStatus.NEW) },
      { value: DossierStatus.QUALIFYING, label: statusName(DossierStatus.QUALIFYING) },
      { value: DossierStatus.QUALIFIED, label: statusName(DossierStatus.QUALIFIED) },
      { value: DossierStatus.APPOINTMENT, label: statusName(DossierStatus.APPOINTMENT) },
      { value: DossierStatus.WON, label: statusName(DossierStatus.WON) },
      { value: DossierStatus.LOST, label: statusName(DossierStatus.LOST) }
    ];
  }

  get availableStatusOptions(): DsSelectOption[] {
    const all = this.statusOptions;
    if (!this.dossier) return all;
    
    const allowed = this.getAvailableStatusKeys();
    return all.map(opt => ({
      ...opt,
      disabled: !allowed.includes(opt.value as DossierStatus)
    }));
  }

  private getAvailableStatusKeys(): DossierStatus[] {
    if (!this.dossier) return [DossierStatus.NEW];
    const current = this.dossier.status;
    switch (current) {
      case DossierStatus.WON:
      case DossierStatus.LOST: return [current];
      case DossierStatus.NEW: return [DossierStatus.NEW, DossierStatus.QUALIFYING, DossierStatus.LOST];
      case DossierStatus.QUALIFYING: return [DossierStatus.QUALIFYING, DossierStatus.QUALIFIED, DossierStatus.LOST];
      case DossierStatus.QUALIFIED: return [DossierStatus.QUALIFIED, DossierStatus.APPOINTMENT, DossierStatus.LOST];
      case DossierStatus.APPOINTMENT: return [DossierStatus.APPOINTMENT, DossierStatus.WON, DossierStatus.LOST];
      default: return Object.values(DossierStatus);
    }
  }

  messages: MessageResponse[] = [];
  /** E-mails rattachés au dossier (SF-17, message_dossier) : un e-mail peut avoir pour premier dossier un autre dossier. */
  emails: DossierEmail[] = [];
  loadingMessages = false;
  outboundMessages: DossierOutboundMessage[] = [];
  retryingOutbound: number | null = null;
  readonly failureText = failureText;
  loadingOutbound = false;
  appointments: AppointmentResponse[] = [];
  loadingAppointments = false;
  rendezVous: RendezVous[] = [];
  consentements: ConsentementResponse[] = [];
  consentementsLoading = false;
  consentementGroups: ConsentementGroup[] = [];
  
  auditEvents: AuditEventResponse[] = [];
  auditEventsLoading = false;
  auditTotalElements = 0;
  auditPageSize = 10;
  auditPageIndex = 0;
  auditFilterEntityType: AuditEntityType | '' = '';
  auditFilterAction: AuditAction | '' = '';
  
  dsAuditColumns: DsColumn<AuditEventResponse>[] = [
    { key: 'createdAt',  header: 'Date' },
    { key: 'action',     header: 'Action' },
    { key: 'entityType', header: 'Type d\'entité' },
    { key: 'updatedBy',  header: 'Utilisateur' },
    { key: 'diff',       header: 'Changements' }
  ];

  get auditPaginationData(): any {
    return {
      number: this.auditPageIndex,
      size: this.auditPageSize,
      totalElements: this.auditTotalElements,
      totalPages: Math.ceil(this.auditTotalElements / this.auditPageSize),
      first: this.auditPageIndex === 0,
      last: (this.auditPageIndex + 1) * this.auditPageSize >= this.auditTotalElements
    };
  }

  ConsentementChannel = ConsentementChannel;
  ConsentementStatus = ConsentementStatus;
  AuditEntityType = AuditEntityType;
  AuditAction = AuditAction;


  readonly auditPaginator = viewChild<HTMLElement>('auditPaginator');

  showPartieForm = false;
  partieFormRole: PartiePrenanteRole = PartiePrenanteRole.BUYER;
  partieFormFirstName = '';
  partieFormLastName = '';
  partieFormEmail = '';
  partieFormPhone = '';

  showRendezVousForm = false;
  rdvFormDate = '';
  rdvFormTime = '';
  rdvFormLocation = '';
  rdvFormStatus: 'SCHEDULED' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED' = 'SCHEDULED';
  rdvFormNotes = '';

  isStatusChangeDisabled(): boolean {
    if (!this.dossier) return false;
    return this.dossier.status === DossierStatus.WON || this.dossier.status === DossierStatus.LOST;
  }

  getStatusChangeTooltip(): string {
    if (!this.dossier) return '';
    if (this.dossier.status === DossierStatus.WON) return 'Le statut GAGNÉ est terminal';
    if (this.dossier.status === DossierStatus.LOST) return 'Le statut PERDU est terminal';
    return 'Sélectionnez un nouveau statut';
  }

  ngOnInit(): void {
    const tab = this.route.snapshot.queryParamMap?.get('onglet');
    if (tab) this.selectTab(tab);
    // Lien d'un avis « Nouvel e-mail sur un dossier » (SF-17).
    if (this.route.snapshot.queryParamMap?.get('echanges') === 'emails') this.selectTab('emails');
    this.loadDossier();
    this.loadMockData();
    this.initializeCollaboration();
  }

  async initializeCollaboration(): Promise<void> {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) return;
    const dossierId = parseInt(id, 10);
    if (isNaN(dossierId)) return;
    try {
      await this.collaborationService.initializeForDossier(dossierId, this.currentUserId, this.currentUsername);
      this.collaborationEnabled = true;
      this.subscribeToCollaborationUpdates();
    } catch (error) {
      console.error('Failed to initialize collaboration:', error);
    }
  }

  private subscribeToCollaborationUpdates(): void {
    this.collaborationSubscriptions.push(this.collaborationService.getEditUpdates().subscribe(edit => this.handleRemoteEdit(edit)));
    this.collaborationSubscriptions.push(this.collaborationService.getActivityUpdates().subscribe(() => this.loadAuditEvents()));
  }

  private handleRemoteEdit(edit: CollaborationEdit): void {
    if (!this.dossier) return;
    if (edit.fieldName === 'notes' && this.dossier.id === edit.dossierId) {
      this.dossier.notes = edit.newValue as string;
      this.toastService.info(`${edit.username} a mis à jour les notes`);
    } else if (edit.fieldName === 'status' && this.dossier.id === edit.dossierId) {
      this.loadDossier();
      this.toastService.info(`${edit.username} a changé le statut vers ${edit.newValue}`);
    }
  }

  /** Notes enregistrées : les collègues qui ont le dossier ouvert les voient. */
  broadcastNotesEdit(): void {
    if (!this.collaborationEnabled || !this.dossier) return;
    this.collaborationService.broadcastEdit('notes', this.dossier.notes, this.dossier.notes);
  }

  ngOnDestroy(): void {
    this.collaborationSubscriptions.forEach(sub => sub.unsubscribe());
    this.collaborationService.leaveDossier();
  }

  loadDossier(): void {
    const id = this.route.snapshot.paramMap.get('id');
    const dossierId = parseInt(id || '', 10);
    if (isNaN(dossierId)) { this.error = 'ID invalide'; return; }
    this.loading = true;
    this.error = null;
    this.dossierApiService.getById(dossierId).subscribe({
      next: (response) => {
        this.dossier = response;
        this.selectedStatus = response.status;
        this.updateDocumentsTab();
        this.updateBillingTab();
        this.loading = false;
        // Les onglets dépendent de l'id du dossier : on les charge une fois le dossier connu.
        this.loadRelatedData();
        this.recentNavigationService.addRecentItem({
          id: String(response.id),
          type: 'dossier',
          title: response.leadName || `Dossier #${response.id}`,
          subtitle: response.leadPhone || undefined,
          route: `/dossiers/${response.id}`
        });
      },
      error: (err) => {
        this.error = err.status === 404 ? 'Dossier introuvable' : 'Erreur de chargement';
        this.loading = false;
      }
    });
  }

  loadMessages(): void {
    const dossierId = this.dossier?.id;
    if (!dossierId) return;
    this.loadingMessages = true;
    this.messageApiService.list({ dossierId, size: 100, sort: 'timestamp,desc' }).subscribe({
      next: (response) => { this.cdr.markForCheck(); this.messages = response.content; this.loadingMessages = false; },
      error: () => { this.cdr.markForCheck(); this.loadingMessages = false; }
    });
    this.mailApi.ofDossier(dossierId).subscribe({
      next: (emails) => { this.cdr.markForCheck(); this.emails = emails; },
      error: () => { this.cdr.markForCheck(); this.emails = []; },
    });
  }

  // ---------- Consentements : saisie par l'agent et lien de confirmation ----------

  readonly consentChannels: ConsentementChannel[] = [ConsentementChannel.WHATSAPP, ConsentementChannel.SMS, ConsentementChannel.EMAIL];
  readonly consentPurposes: ConsentPurpose[] = ['TRANSACTIONNEL', 'MARKETING'];
  readonly channelOptions: DsSelectOption[] = [
    { value: ConsentementChannel.WHATSAPP, label: 'WhatsApp' },
    { value: ConsentementChannel.SMS, label: 'SMS' },
    { value: ConsentementChannel.EMAIL, label: 'E-mail' },
  ];
  readonly purposeOptions: DsSelectOption[] = [
    { value: 'TRANSACTIONNEL', label: 'Suivi du dossier (réponses, visites, documents)' },
    { value: 'MARKETING', label: 'Prospection (propositions de biens)' },
  ];
  readonly decisionOptions: DsSelectOption[] = [
    { value: ConsentementStatus.GRANTED, label: 'Le client est d\'accord' },
    { value: ConsentementStatus.DENIED, label: 'Le client refuse' },
    { value: ConsentementStatus.REVOKED, label: 'Le client retire son accord' },
  ];
  readonly methodOptions: DsSelectOption[] = [
    { value: 'PHONE_CALL', label: 'Au téléphone' },
    { value: 'IN_PERSON', label: 'En agence ou en visite' },
    { value: 'WRITTEN', label: 'Par écrit (document signé)' },
    { value: 'MESSAGE', label: 'Par message (WhatsApp, SMS, e-mail)' },
    { value: 'OTHER', label: 'Autre' },
  ];

  consentPanel: 'none' | 'record' | 'link' = 'none';
  recordForm = { channel: ConsentementChannel.WHATSAPP as ConsentementChannel, purpose: 'TRANSACTIONNEL' as ConsentPurpose,
    decision: ConsentementStatus.GRANTED as ConsentementStatus, method: 'PHONE_CALL', note: '' };
  savingConsent = false;
  linkForm = { channel: ConsentementChannel.WHATSAPP as ConsentementChannel, purpose: 'MARKETING' as ConsentPurpose };
  generatedLink: ConsentLinkResponse | null = null;
  generatingLink = false;
  sendingLink = false;

  openConsentPanel(panel: 'record' | 'link'): void {
    this.consentPanel = this.consentPanel === panel ? 'none' : panel;
    if (panel === 'link') this.generatedLink = null;
  }

  /** Dernier consentement pour un canal et une finalité (liste triée du plus récent au plus ancien). */
  latestConsent(channel: ConsentementChannel, purpose: ConsentPurpose): ConsentementResponse | undefined {
    return this.consentements
      .filter(c => c.channel === channel && (c.consentType || '').toUpperCase() === purpose)
      .sort((a, b) => (b.updatedAt || '').localeCompare(a.updatedAt || ''))[0];
  }

  /** Accord confirmé par le client lui-même (double opt-in), exigé pour la prospection. */
  isClientConfirmed(c: ConsentementResponse | undefined): boolean {
    const m = c?.meta || {};
    return c?.status === ConsentementStatus.GRANTED && (m['doubleOptInConfirmed'] === true || m['doubleOptInConfirmed'] === 'true');
  }

  consentSourceLabel(c: ConsentementResponse | undefined): string {
    if (!c) return '';
    const m = c.meta || {};
    if (m['source'] === 'CLIENT_LINK') return m['via'] === 'CLIENT_SPACE' ? 'confirmé par le client dans son espace' : 'confirmé par le client';
    if (m['source'] === 'AGENT') {
      const how = this.methodOptions.find(o => o.value === m['method'])?.label?.toLowerCase();
      return `noté par ${m['recordedByName'] || m['recordedBy'] || 'un agent'}${how ? ' — ' + how : ''}`;
    }
    if (m['source'] === 'PORTAIL_FORM') return 'formulaire du portail';
    if (m['source'] === 'VITRINE_FORM') return 'formulaire du site Atlas';
    if (m['source'] === 'API') return 'API publique';
    return this.isClientConfirmed(c) ? 'confirmé par le client' : '';
  }

  /** La prospection est bloquée tant que le client n'a pas confirmé lui-même. */
  needsClientConfirmation(channel: ConsentementChannel): boolean {
    const c = this.latestConsent(channel, 'MARKETING');
    return c?.status === ConsentementStatus.GRANTED && !this.isClientConfirmed(c);
  }

  /**
   * Dans la fenêtre de 24 h ouverte par un message du client, WhatsApp n'exige pas d'opt-in pour
   * lui répondre : seul un refus ou un retrait explicite de l'accord « suivi » bloque l'écriture.
   * (Le serveur vérifie la fenêtre et renvoie un message clair si elle est fermée.)
   */
  canReplyOnWhatsApp(): boolean {
    const status = this.latestConsent(ConsentementChannel.WHATSAPP, 'TRANSACTIONNEL')?.status;
    return status !== ConsentementStatus.DENIED && status !== ConsentementStatus.REVOKED;
  }

  saveAgentConsent(): void {
    if (!this.dossier || this.savingConsent) return;
    const f = this.recordForm;
    this.savingConsent = true;
    this.consentementApiService.create({
      dossierId: this.dossier.id,
      channel: f.channel,
      consentType: f.purpose,
      status: f.decision,
      meta: { source: 'AGENT', method: f.method, ...(f.note.trim() ? { note: f.note.trim() } : {}) }
    }).subscribe({
      next: () => { this.cdr.markForCheck(); this.cdr.markForCheck();
        this.savingConsent = false;
        this.consentPanel = 'none';
        this.recordForm.note = '';
        this.toastService.success('Consentement enregistré');
        this.loadConsentements();
      },
      error: (err: HttpErrorResponse) => { this.cdr.markForCheck();
        this.savingConsent = false;
        this.toastService.error(this.apiError(err, 'Impossible d\'enregistrer le consentement'));
      }
    });
  }

  generateConsentLink(): void {
    if (!this.dossier || this.generatingLink) return;
    this.generatingLink = true;
    this.consentLinkApi.createLink(this.dossier.id, this.linkForm.channel, this.linkForm.purpose).subscribe({
      next: (link) => { this.cdr.markForCheck(); this.generatedLink = link; this.generatingLink = false; },
      error: (err: HttpErrorResponse) => { this.cdr.markForCheck();
        this.generatingLink = false;
        this.toastService.error(this.apiError(err, 'Impossible de générer le lien'));
      }
    });
  }

  copyConsentLink(): void {
    const url = this.generatedLink?.url;
    if (!url) return;
    navigator.clipboard?.writeText(url).then(
      () => this.toastService.success('Lien copié'),
      () => this.toastService.info(url)
    );
  }

  consentLinkMessage(): string {
    const first = (this.dossier?.leadName || '').trim().split(/\s+/)[0];
    const purpose = this.generatedLink?.consentType === 'MARKETING'
      ? 'recevoir nos propositions de biens par WhatsApp'
      : 'que nous suivions votre dossier par WhatsApp';
    return `Bonjour${first ? ' ' + first : ''}, pour ${purpose}, merci de confirmer votre accord ici : ${this.generatedLink?.url}`;
  }

  sendConsentLinkOnWhatsApp(): void {
    if (!this.dossier || !this.generatedLink || this.sendingLink) return;
    this.sendingLink = true;
    this.dossierWhatsAppApi.reply(this.dossier.id, this.consentLinkMessage()).subscribe({
      next: () => { this.cdr.markForCheck(); this.cdr.markForCheck();
        this.sendingLink = false;
        this.toastService.success('Lien envoyé sur WhatsApp');
        this.loadOutboundMessages();
      },
      error: (err: HttpErrorResponse) => { this.cdr.markForCheck();
        this.sendingLink = false;
        this.toastService.error(this.apiError(err, 'Envoi impossible : copiez le lien et transmettez-le autrement.'));
      }
    });
  }

  private apiError(err: HttpErrorResponse, fallback: string): string {
    const detail = err?.error?.detail;
    return typeof detail === 'string' && detail && detail !== 'An unexpected error occurred' ? detail : fallback;
  }

  loadRelatedData(): void {
    this.loadMessages();
    this.loadSpaceMessages();
    this.loadOutboundMessages();
    this.loadAppointments();
    this.loadConsentements();
    this.loadAuditEvents();
    this.loadDuplicates();
    this.loadImportOrigin();
    this.loadMandateSheet();
  }

  /** L'onglet des documents porte le nom du type ; son identifiant reste « compromis » (EX-CRM-054). */
  private updateDocumentsTab(): void {
    const label = this.type.documentsTab;
    if (this.dossierTabs.some(t => t.value === 'compromis' && t.label !== label)) {
      this.dossierTabs = this.dossierTabs.map(t => t.value === 'compromis' ? { ...t, label } : t);
    }
  }

  /** Chiffre clé et prochaine échéance : relus après tout ce qui les déplace (rendez-vous, tâche, étape, type). */
  loadSummary(): void {
    const id = this.dossier?.id;
    if (!id) return;
    this.dossierApiService.summaries([id]).subscribe({
      next: list => {
        if (this.dossier?.id !== id) return;
        this.summary = list.find(s => s.id === id) ?? null;
        this.cdr.markForCheck();
      },
      error: () => { /* la fiche reste lisible sans chiffre clé ni échéance */ },
    });
  }

  loadMandateSheet(): void {
    const id = this.dossier?.id;
    if (!id || !this.isMandate) { this.mandateSheet = null; this.mandateSheetFailed = false; return; }
    this.dossierApiService.mandateSheet(id).subscribe({
      next: sheet => {
        if (this.dossier?.id !== id) return;
        this.mandateSheet = sheet;
        this.mandateSheetFailed = false;
        this.cdr.markForCheck();
      },
      error: () => { this.mandateSheetFailed = true; this.cdr.markForCheck(); },
    });
  }

  /** « Nouvelle tâche » de la carte « Prochaine action » : la tâche est rattachée au dossier. */
  openTaskDialog(): void {
    if (!this.dossier) return;
    this.dsDialogService.open<TaskResponse>(TaskFormDialogComponent, { width: '600px', data: { dossierId: this.dossier.id } })
      .closed.subscribe(task => {
        if (!task) return;
        this.toastService.success('Tâche créée');
        this.loadSummary();
      });
  }

  /** « Marquer comme faite » : la tâche planifiée est terminée, la suivante prend sa place. */
  completeNextTask(next: DossierSummaryNext): void {
    if (next.kind !== 'TASK') return;
    this.taskApi.complete(next.id).subscribe({
      next: () => { this.toastService.success('Tâche terminée'); this.loadSummary(); },
      error: () => this.toastService.error('La tâche n’a pas pu être terminée'),
    });
  }

  /** Prospect précisé en Achat ou en Location : même dossier, même étape, écran du nouveau type. */
  onTypeSpecified(updated: DossierResponse): void {
    if (!this.dossier || this.dossier.id !== updated.id) return;
    this.dossier = { ...this.dossier, ...updated };
    this.updateDocumentsTab();
    this.toastService.success(`Dossier ${this.type.label}`);
    this.loadSummary();
    this.loadAuditEvents();
    this.cdr.markForCheck();
  }

  /** Un lead arrivé par le portail, l'API, un import ou WhatsApp est reconnu ici comme doublon. */
  loadDuplicates(): void {
    const d = this.dossier;
    if (!d || d.status === DossierStatus.WON || d.status === DossierStatus.LOST) { this.duplicateDossiers = []; return; }
    if (!d.leadPhone && !d.leadEmail) { this.duplicateDossiers = []; return; }
    this.dossierApiService.checkDuplicates(d.leadPhone || '', d.leadEmail || '', d.id).subscribe({
      next: (list) => { this.cdr.markForCheck(); this.duplicateDossiers = list; },
      error: () => { this.cdr.markForCheck(); this.duplicateDossiers = []; }
    });
  }

  loadImportOrigin(): void {
    const id = this.dossier?.id;
    if (!id) return;
    this.importApi.originOfDossier(id).subscribe({
      next: (o) => { this.cdr.markForCheck(); this.importOrigin = o ?? null; },
      error: () => { this.cdr.markForCheck(); this.importOrigin = null; }
    });
  }

  /**
   * Preuve d'un consentement (SF-31, EX-QDD-033) : le texte lu, sa version et sa langue ; la date,
   * le canal, la source et l'auteur sont sur la même ligne de l'historique.
   */
  consentProof(c: ConsentementResponse): { text: string; details: string } | null {
    const m = c.meta || {};
    const text = typeof m['consentText'] === 'string' ? m['consentText'] as string : '';
    if (!text) return null;
    const lang = m['consentLanguage'] === 'ar' ? 'arabe' : m['consentLanguage'] === 'fr' ? 'français' : (m['consentLanguage'] as string) || '';
    const version = (m['consentTextVersion'] as string) || '';
    return {
      text: text.replace(/\n/g, ' '),
      details: [version ? `version ${version}` : '', lang ? `lu en ${lang}` : ''].filter(Boolean).join(' · ')
    };
  }

  loadOutboundMessages(): void {
    const dossierId = this.dossier?.id ?? parseInt(this.route.snapshot.paramMap.get('id') || '', 10);
    if (!dossierId || isNaN(dossierId)) return;
    this.loadingOutbound = true;
    this.outboundMessageApiService.listForDossier(dossierId).subscribe({
      next: (list) => { this.cdr.markForCheck();
        this.outboundMessages = [...list].sort((a, b) => (b.createdAt || '').localeCompare(a.createdAt || ''));
        this.loadingOutbound = false;
      },
      error: () => { this.cdr.markForCheck(); this.outboundMessages = []; this.loadingOutbound = false; }
    });
  }

  outboundText(m: DossierOutboundMessage): string {
    const p = m.payloadJson || {};
    return p['body'] || p['text'] || p['content'] || m.subject || (m.templateCode ? `Modèle « ${m.templateCode} »` : '—');
  }

  outboundStatusLabel(status: DossierOutboundMessage['status']): string {
    switch (status) {
      case 'QUEUED': return 'En attente';
      case 'SENDING': return 'Envoi en cours';
      case 'SENT': return 'Envoyé';
      case 'DELIVERED': return 'Livré';
      case 'FAILED': return 'Échec';
      case 'CANCELLED': return 'Annulé';
      case 'THROTTLED': return 'Quota atteint';
      default: return status;
    }
  }

  outboundStatusBadge(status: DossierOutboundMessage['status']): DsBadgeStatus {
    switch (status) {
      case 'SENT': case 'DELIVERED': return 'success';
      case 'FAILED': return 'error';
      case 'QUEUED': case 'SENDING': case 'THROTTLED': return 'warning';
      default: return 'neutral';
    }
  }

  appointmentBadge(status: AppointmentStatus): DsBadgeStatus {
    switch (status) {
      case AppointmentStatus.COMPLETED: return 'success';
      case AppointmentStatus.CANCELLED: return 'neutral';
      case AppointmentStatus.NO_SHOW: return 'warning';
      default: return 'info';
    }
  }

  consentBadge(status: ConsentementStatus | undefined): DsBadgeStatus {
    switch (status) {
      case ConsentementStatus.GRANTED: return 'success';
      case ConsentementStatus.DENIED:
      case ConsentementStatus.REVOKED: return 'error';
      case ConsentementStatus.PENDING: return 'warning';
      default: return 'neutral';
    }
  }

  consentTypeLabel(type: string | undefined): string {
    switch ((type || '').toUpperCase()) {
      case 'MARKETING': return 'Prospection';
      case 'TRANSACTIONNEL': return 'Suivi du dossier';
      case 'PROFILING': return 'Profilage';
      case 'GESTIONNEL': return 'Gestion';
      case 'RECHERCHE': return 'Recherche';
      default: return type || '—';
    }
  }

  loadAppointments(): void {
    const dossierId = this.dossier?.id;
    if (!dossierId) return;
    this.loadingAppointments = true;
    this.appointmentApiService.list({ dossierId, size: 100, sort: 'startTime,desc' }).subscribe({
      next: (response) => { this.cdr.markForCheck(); this.appointments = response.content; this.loadingAppointments = false; },
      error: () => { this.cdr.markForCheck(); this.loadingAppointments = false; }
    });
    // Un rendez-vous créé, déplacé ou terminé déplace la prochaine échéance.
    this.loadSummary();
  }

  loadConsentements(): void {
    const dossierId = this.dossier?.id;
    if (!dossierId) return;
    this.consentementsLoading = true;
    this.consentementApiService.list({ dossierId, size: 100, sort: 'updatedAt,desc' }).subscribe({
      next: (response) => { this.cdr.markForCheck(); 
        this.consentements = response.content; 
        this.buildConsentementGroups();
        this.consentementsLoading = false; 
      },
      error: () => { this.cdr.markForCheck(); this.consentementsLoading = false; }
    });
  }

  buildConsentementGroups(): void {
    const channels = [ConsentementChannel.EMAIL, ConsentementChannel.SMS, ConsentementChannel.WHATSAPP];
    this.consentementGroups = channels.map(channel => ({
      channel, current: this.consentements.find(c => c.channel === channel) || null
    }));
  }

  loadMockData(): void {
    this.rendezVous = [
      { id: 1, date: new Date('2024-01-20T14:00:00'), time: '14:00', location: '123 Rue de la Paix, Paris', status: 'CONFIRMED', notes: 'Visite de l\'appartement' },
      { id: 2, date: new Date('2024-01-25T10:30:00'), time: '10:30', location: 'Bureau de l\'agence', status: 'SCHEDULED', notes: 'Signature du compromis' }
    ];
  }

  loadAuditEvents(): void {
    const dossierId = this.dossier?.id;
    if (!dossierId) return;
    this.auditEventsLoading = true;
    const params: any = { page: this.auditPageIndex, size: this.auditPageSize, sort: 'createdAt,desc' };
    if (this.auditFilterAction) params.action = this.auditFilterAction;
    if (this.auditFilterEntityType) {
      params.entityType = this.auditFilterEntityType;
      if (this.auditFilterEntityType === AuditEntityType.DOSSIER) params.entityId = dossierId;
      this.auditEventApiService.list(params).subscribe({
        next: (response) => { this.cdr.markForCheck(); this.auditEvents = response.content; this.auditTotalElements = response.totalElements; this.auditEventsLoading = false; },
        error: () => { this.cdr.markForCheck(); this.auditEventsLoading = false; }
      });
    } else {
      this.auditEventApiService.listByDossier(dossierId, params).subscribe({
        next: (response) => { this.cdr.markForCheck(); this.auditEvents = response.content; this.auditTotalElements = response.totalElements; this.auditEventsLoading = false; },
        error: () => { this.cdr.markForCheck(); this.auditEventsLoading = false; }
      });
    }
  }

  onAuditPageChange(direction: 'next' | 'previous'): void {
    if (direction === 'next' && (this.auditPageIndex + 1) * this.auditPageSize < this.auditTotalElements) {
      this.auditPageIndex++;
    } else if (direction === 'previous' && this.auditPageIndex > 0) {
      this.auditPageIndex--;
    }
    this.loadAuditEvents();
  }

  onAuditFilterChange(): void {
    this.auditPageIndex = 0;
    this.loadAuditEvents();
  }

  updateStatus(): void {
    if (!this.dossier || !this.selectedStatus || this.selectedStatus === this.dossier.status) return;
    this.updatingStatus = true;
    this.dossierApiService.patchStatus(this.dossier.id, this.selectedStatus).subscribe({
      next: (result) => {
        this.updatingStatus = false;
        this.toastService.success(isApprovalRequest(result)
          ? 'Demande envoyée : un manager doit valider ce passage'
          : 'Statut mis à jour avec succès');
        this.loadDossier();
        this.showStatusChange = false;
      },
      error: (err) => {
        this.updatingStatus = false;
        this.toastService.error(err.error?.message || 'Erreur lors de la mise à jour');
      }
    });
  }

  updateLead(): void {
    if (!this.dossier || !this.leadFormName?.trim() || !this.leadFormPhone?.trim()) {
      this.leadError = 'Nom et téléphone requis';
      return;
    }
    this.updatingLead = true;
    this.dossierApiService.patchLead(this.dossier.id, this.leadFormName, this.leadFormPhone).subscribe({
      next: () => {
        this.updatingLead = false;
        this.toastService.success('Prospect mis à jour');
        this.loadDossier();
        this.showLeadForm = false;
      },
      error: (err) => {
        this.updatingLead = false;
        this.toastService.error(err.error?.message || 'Erreur de mise à jour');
      }
    });
  }

  /** Personne principale du dossier ; null si elle figure déjà parmi les personnes ajoutées. */
  get mainClient(): { name: string; phone: string | null; role: string } | null {
    const d = this.dossier;
    if (!d || (!d.leadName?.trim() && !d.leadPhone?.trim())) return null;
    const listed = (d.parties ?? []).some(p => this.isLeadParty(p));
    if (listed) return null;
    const type = d.caseType ?? '';
    const role = type.includes('MANDATE') ? 'Propriétaire' : type.includes('RENT') ? 'Locataire' : type.includes('BUY') ? 'Acheteur' : 'Client';
    return { name: d.leadName?.trim() || d.leadPhone!.trim(), phone: d.leadName?.trim() ? d.leadPhone || null : null, role };
  }

  /** La personne ajoutée est le client du lead (même téléphone ou même nom). */
  isLeadParty(p: PartiePrenanteResponse): boolean {
    const d = this.dossier;
    if (!d) return false;
    const digits = (v?: string | null) => (v ?? '').replace(/\D/g, '').slice(-9);
    const fold = (v: string) => v.trim().toLowerCase();
    return (!!digits(p.phone) && digits(p.phone) === digits(d.leadPhone))
      || (!!d.leadName && fold(this.partyName(p)) === fold(d.leadName));
  }

  private peopleCache: { key: unknown[]; list: DossierPerson[] } | null = null;

  /** Personnes du dossier : le client du lead, puis les personnes ajoutées. Même liste dans Suivi et dans « Personnes et accords ». */
  get people(): DossierPerson[] {
    const d = this.dossier;
    const key = [d, d?.parties, d?.leadName, d?.leadPhone, d?.caseType];
    if (this.peopleCache && this.peopleCache.key.every((v, i) => v === key[i])) return this.peopleCache.list;
    const list: DossierPerson[] = [];
    const main = this.mainClient;
    if (main) list.push({ key: 'main', name: main.name, role: main.role, phone: main.phone, contactId: null, main: true });
    for (const p of d?.parties ?? []) {
      list.push({ key: `p${p.id}`, name: this.partyName(p), role: this.getRoleLabel(p.role), phone: p.phone || null, contactId: p.contactId ?? null, main: !main && this.isLeadParty(p) });
    }
    this.peopleCache = { key, list };
    return list;
  }

  /** Personne choisie dans Suivi qui n'est pas dans la liste (copropriétaire lié à l'affaire). */
  private pickedPerson: DossierPerson | null = null;

  /** Personne dont « Personnes et accords » montre les accords. */
  selectedPersonKey: string | null = null;

  get selectedPerson(): DossierPerson | null {
    const list = this.people;
    return list.find(p => p.key === this.selectedPersonKey)
      ?? (this.pickedPerson && this.pickedPerson.key === this.selectedPersonKey ? this.pickedPerson : undefined)
      ?? list.find(p => p.main) ?? list[0] ?? null;
  }

  /** Clic sur une personne dans Suivi : ses accords, dans « Personnes et accords ». */
  openPersonAccords(pick: PersonPick): void {
    const list = this.people;
    const found = (pick.key ? list.find(p => p.key === pick.key) : undefined)
      ?? (pick.contactId != null ? list.find(p => p.contactId === pick.contactId) : undefined)
      ?? (pick.main ? list.find(p => p.main) : undefined);
    // Copropriétaire lié à l'affaire sans être une personne ajoutée : ses accords, par sa fiche contact.
    this.pickedPerson = !found && !pick.main && pick.contactId != null
      ? { key: `c${pick.contactId}`, name: pick.name, role: '', phone: null, contactId: pick.contactId, main: false }
      : null;
    this.selectedPersonKey = this.pickedPerson?.key ?? found?.key ?? null;
    this.activeTab = 'client';
    window.scrollTo?.({ top: 0 });
  }

  /** Nom du client du dossier, pour les accords du dossier. */
  get clientName(): string {
    return this.people.find(p => p.main)?.name || this.dossier?.leadName?.trim() || '';
  }

  partyName(p: PartiePrenanteResponse): string {
    return p.name || [p.firstName, p.lastName].filter(Boolean).join(' ') || p.phone || p.email || 'Sans nom';
  }

  openPartiePrenanteDialog(partie?: PartiePrenanteResponse): void {
    // Une fiche connue par son seul nom complet : le premier mot fait office de prénom.
    const [first, ...rest] = (partie?.name ?? '').split(' ');
    const dialogData = partie ? { id: partie.id, role: partie.role, firstName: partie.firstName || first, lastName: partie.lastName || rest.join(' '), phone: partie.phone || '', email: partie.email || '' } : null;
    const dialogRef = this.dsDialogService.open<PartiePrenanteFormData>(PartiePrenanteFormDialogComponent, { width: '500px', data: dialogData });
    dialogRef.closed.subscribe((result: PartiePrenanteFormData | undefined) => {
      if (result) {
        if (result.id) this.updatePartie(result.id, result);
        else this.addPartie(result);
      }
    });
  }

  addPartie(data: PartiePrenanteFormData): void {
    if (!this.dossier) return;
    this.partiePrenanteApiService.create({ dossierId: this.dossier.id, ...data }).subscribe({
      next: () => { this.toastService.success('Partie prenante ajoutée'); this.loadDossier(); },
      error: (err) => this.toastService.error(err.error?.message || 'Échec de l\'ajout')
    });
  }

  updatePartie(id: number, data: PartiePrenanteFormData): void {
    this.partiePrenanteApiService.update(id, data).subscribe({
      next: () => { this.toastService.success('Partie prenante modifiée'); this.loadDossier(); },
      error: (err) => this.toastService.error(err.error?.message || 'Échec de la modification')
    });
  }

  deletePartie(partie: PartiePrenanteResponse): void {
    const dialogRef = this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      data: {
        title: 'Retirer du dossier',
        message: `Retirer ${this.partyName(partie)} de ce dossier ? Sa fiche contact et l’historique de son rôle sont gardés.`
      }
    });

    dialogRef.closed.subscribe(confirmed => {
      if (confirmed) {
        this.partiePrenanteApiService.delete(partie.id).subscribe({
          next: () => {
            this.toastService.success('Personne retirée du dossier');
            this.loadDossier();
          },
          error: (err) => {
            this.toastService.error(err.error?.message || 'Échec de la suppression');
          }
        });
      }
    });
  }

  openAppointmentDialog(appointment?: AppointmentResponse): void {
    if (!this.dossier) return;
    const data: AppointmentFormData = appointment ? { appointment } : { dossierId: this.dossier.id };
    this.dsDialogService.open<boolean>(AppointmentFormDialogComponent, { width: '600px', data }).closed.subscribe(changed => {
      if (!changed) return;
      this.loadAppointments();
      this.refreshStatus();
    });
  }

  deleteAppointment(appointment: AppointmentResponse): void {
    const dialogRef = this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      data: { title: 'Supprimer le rendez-vous', message: 'Supprimer ce rendez-vous ? Il disparaît de l’agenda et compte comme annulé ; le dossier et ses échanges restent.' }
    });
    dialogRef.closed.subscribe(confirmed => {
      if (confirmed) {
        this.appointmentApiService.delete(appointment.id).subscribe({
          next: () => {
            this.toastService.success('Rendez-vous supprimé');
            this.loadAppointments();
          },
          error: (err) => {
            this.toastService.error(agendaMessage(err, 'Échec de la suppression'));
          }
        });
      }
    });
  }

  toggleConsentement(group: ConsentementGroup, newStatus: ConsentementStatus): void {
    if (!this.dossier) return;
    if (group.current) {
      if (group.current.status === newStatus) return;
      this.consentementApiService.update(group.current.id, { channel: group.channel, status: newStatus }).subscribe({
        next: () => { this.toastService.success('Consentement mis à jour'); this.loadConsentements(); },
        error: () => this.toastService.error('Échec mise à jour')
      });
    } else {
      this.consentementApiService.create({ dossierId: this.dossier.id, channel: group.channel, status: newStatus }).subscribe({
        next: () => { this.toastService.success('Consentement créé'); this.loadConsentements(); },
        error: () => this.toastService.error('Échec création')
      });
    }
  }

  openMessageDialog(): void {
    if (!this.dossier) return;
    const dialogRef = this.dsDialogService.open<MessageResponse>(MessageFormDialogComponent, { width: '500px', data: { dossierId: this.dossier.id } });
    dialogRef.closed.subscribe((result: MessageResponse | undefined) => {
      if (result) {
        this.messageApiService.create(result as any).subscribe({
          next: (m) => { this.toastService.success('Message créé'); this.messages = [m, ...this.messages]; },
          error: (err: any) => this.toastService.error(err.error?.message || 'Échec création')
        });
      }
    });
  }

  /** Réponse ou modèle parti de la conversation : les autres vues des échanges se relisent. */
  onWhatsAppSent(): void {
    this.loadMessages();
    this.loadOutboundMessages();
  }

  /** Renvoie un envoi échoué ; le serveur le reprend tout de suite. */
  retryOutbound(o: DossierOutboundMessage): void {
    this.retryingOutbound = o.id;
    this.outboundMessageApiService.retry(o.id).subscribe({
      next: () => { this.retryingOutbound = null; this.toastService.info('Renvoi lancé.'); this.loadOutboundMessages(); },
      error: () => { this.retryingOutbound = null; this.cdr.markForCheck(); },
    });
  }

  formatDate(dateString: string): string { if (!dateString) return '—'; return new Date(dateString).toLocaleString('fr-FR'); }
  formatMessageTimestamp(ts: string): string { return new Date(ts).toLocaleString('fr-FR'); }
  truncateContent(c: string, max = 200): string { return c.length <= max ? c : c.substring(0, max) + '...'; }

  /** Agent changé depuis la carte « Agent » : on garde le reste du dossier affiché. */
  /** Libellé du statut dans l'en-tête (l'enum, projection du code de statut). */
  get statusLabel(): string {
    if (!this.dossier) return '';
    return this.statusOptions.find(o => o.value === this.dossier!.status)?.label ?? String(this.dossier.status);
  }

  /** Statut changé depuis la carte « Statut » : tout le dossier est rechargé (historique, activité). */
  /** Un appel noté peut faire avancer le statut côté serveur ; le premier chargement ne compte pas. */
  onCallsChanged(calls: CallLog[]): void {
    const added = this.callsRead && calls.length > this.calls.length;
    this.callsRead = true;
    this.calls = calls;
    if (added) this.refreshStatus();
  }
  private callsRead = false;

  /** `?conclure=gagne|perdu` : dossier déposé dans cette colonne du kanban. */
  readonly closing = ({ gagne: 'WON', perdu: 'LOST' } as const)[this.route.snapshot.queryParamMap?.get('conclure') as 'gagne' | 'perdu'] ?? null;
  /** `?vers=` : l'étape exacte de la colonne, quand le workflow de l'agence a plusieurs clôtures. */
  readonly closingCode = this.route.snapshot.queryParamMap?.get('vers') ?? null;

  /** Relit le statut sans recharger la page (messages en cours de rédaction, onglet). */
  refreshStatus(): void {
    const id = this.dossier?.id;
    if (!id) return;
    this.dossierApiService.getById(id).subscribe({
      next: d => {
        if (!this.dossier || this.dossier.id !== d.id || this.dossier.statusCode === d.statusCode) return;
        this.dossier = { ...this.dossier, status: d.status, statusCode: d.statusCode ?? null };
        this.selectedStatus = d.status;
        this.toastService.info(`Statut : ${statusName(d.statusCode ?? d.status)}`);
        this.cdr.markForCheck();
      },
    });
  }

  onStatusChanged(updated: DossierResponse): void {
    if (!this.dossier) return;
    this.dossier = {
      ...this.dossier,
      status: updated.status,
      statusCode: updated.statusCode ?? null,
      lossReason: updated.lossReason ?? null,
      wonReason: updated.wonReason ?? null,
    };
    this.cdr.markForCheck();
    this.loadDossier();
  }

  onAssigneeChanged(updated: DossierResponse): void {
    if (!this.dossier) return;
    this.dossier = {
      ...this.dossier,
      assignedTo: updated.assignedTo ?? null,
      assignedToName: updated.assignedToName ?? null,
      assignedAt: updated.assignedAt ?? null,
    };
    this.cdr.markForCheck();
  }

  goBack(): void {
    this.router.navigate(['/pro/dossiers'], { queryParams: this.listQuery });
  }

  toggleStatusChange(): void {
    this.showStatusChange = !this.showStatusChange;
    if (this.showStatusChange && this.dossier) {
      this.selectedStatus = this.dossier.status;
    }
  }

  getVirtualCoachNudge(): string {
    if (!this.dossier) return '';
    if (this.dossier.status === DossierStatus.NEW) return 'Pensez à qualifier ce prospect rapidement.';
    if (this.dossier.status === DossierStatus.QUALIFYING && !this.dossier.leadPhone) return 'Le numéro de téléphone est manquant pour ce prospect.';
    return 'Continuez le bon travail sur ce dossier !';
  }

  hasEmptyFields(): boolean {
    return !this.dossier?.leadPhone || !this.dossier?.leadSource;
  }

  getEmptyFieldsList(): string {
    const fields = [];
    if (!this.dossier?.leadPhone) fields.push('Téléphone');
    if (!this.dossier?.leadSource) fields.push('Source');
    return fields.join(', ');
  }

  isLeadEmpty(): boolean {
    return !this.dossier?.leadName && !this.dossier?.leadPhone;
  }

  toggleLeadForm(): void {
    this.showLeadForm = !this.showLeadForm;
    if (this.showLeadForm && this.dossier) {
      this.leadFormName = this.dossier.leadName || '';
      this.leadFormPhone = this.dossier.leadPhone || '';
    }
  }

  togglePartieForm(): void {
    this.showPartieForm = !this.showPartieForm;
  }

  getRoleBadgeClass(role: PartiePrenanteRole): string {
    switch (role) {
      case PartiePrenanteRole.BUYER: return 'role-buyer';
      case PartiePrenanteRole.SELLER: return 'role-seller';
      case PartiePrenanteRole.NOTARY: return 'role-notary';
      default: return 'role-other';
    }
  }

  getRoleLabel(role: PartiePrenanteRole): string {
    switch (role) {
      case PartiePrenanteRole.BUYER: return 'Acheteur';
      case PartiePrenanteRole.SELLER: return 'Vendeur';
      case PartiePrenanteRole.NOTARY: return 'Notaire';
      case PartiePrenanteRole.OWNER: return 'Propriétaire';
      case PartiePrenanteRole.TENANT: return 'Locataire';
      case PartiePrenanteRole.LANDLORD: return 'Bailleur';
      case PartiePrenanteRole.BANK: return 'Banque';
      case PartiePrenanteRole.ATTORNEY: return 'Avocat';
      case PartiePrenanteRole.AGENT: return 'Agent';
      case PartiePrenanteRole.LEAD: return 'Client';
      default: return role;
    }
  }

  editPartie(partie: PartiePrenanteResponse): void {
    this.openPartiePrenanteDialog(partie);
  }

  getMessagesSorted(): MessageResponse[] {
    return [...this.messages].sort((a, b) => new Date(b.timestamp).getTime() - new Date(a.timestamp).getTime());
  }

  getMessagesForDsThread(): any[] {
    return this.getMessagesSorted();
  }

  formatAppointmentDateTime(date: string): string {
    return this.formatDate(date);
  }

  getAppointmentStatusBadgeClass(status: AppointmentStatus): string {
    return `badge-apt-${status.toLowerCase()}`;
  }

  getAppointmentStatusLabel(status: AppointmentStatus): string {
    switch (status) {
      case AppointmentStatus.SCHEDULED: return 'Planifié';
      case AppointmentStatus.COMPLETED: return 'Terminé';
      case AppointmentStatus.CANCELLED: return 'Annulé';
      case AppointmentStatus.NO_SHOW: return 'Client absent';
      default: return status;
    }
  }

  editAppointment(appointment: AppointmentResponse): void {
    this.openAppointmentDialog(appointment);
  }

  completeAppointment(appointment: AppointmentResponse): void {
    this.appointmentApiService.update(appointment.id, { status: AppointmentStatus.COMPLETED }).subscribe({
      next: () => { this.toastService.success('Rendez-vous terminé'); this.loadAppointments(); },
      error: (err) => this.toastService.error(agendaMessage(err, 'Échec modification')),
    });
  }

  getChannelLabel(channel: MessageChannel | ConsentementChannel): string {
    switch (channel) {
      case MessageChannel.WHATSAPP:
      case ConsentementChannel.WHATSAPP: return 'WhatsApp';
      case MessageChannel.EMAIL:
      case ConsentementChannel.EMAIL: return 'Email';
      case MessageChannel.SMS:
      case ConsentementChannel.SMS: return 'SMS';
      default: return channel;
    }
  }

  getConsentementStatusBadgeClass(status: ConsentementStatus): string {
    return `badge-consent-${status.toLowerCase()}`;
  }

  getConsentementStatusLabel(status: ConsentementStatus): string {
    switch (status) {
      case ConsentementStatus.GRANTED: return 'Accordé';
      case ConsentementStatus.REVOKED: return 'Révoqué';
      case ConsentementStatus.DENIED: return 'Refusé';
      case ConsentementStatus.PENDING: return 'En attente';
      default: return status;
    }
  }

  getConsentDate(consent: ConsentementResponse): string {
    return this.formatDate(consent.updatedAt);
  }

  getConsentementsHistory(): ConsentementResponse[] {
    return this.consentements;
  }

  getChannelBadgeClass(channel: ConsentementChannel): string {
    return `badge-channel-${channel.toLowerCase()}`;
  }

  getUserFromMeta(meta: any): string {
    return meta.updatedBy || 'Système';
  }

  getAuditActionLabel(action: AuditAction): string {
    switch (action) {
      case AuditAction.CREATED: return 'Création';
      case AuditAction.UPDATED: return 'Mise à jour';
      case AuditAction.DELETED: return 'Suppression';
      default: return action;
    }
  }

  getAuditEntityTypeLabel(entityType: AuditEntityType): string {
    switch (entityType) {
      case AuditEntityType.DOSSIER: return 'Dossier';
      case AuditEntityType.ANNONCE: return 'Annonce';
      case AuditEntityType.MESSAGE: return 'Message';
      case AuditEntityType.PARTIE_PRENANTE: return 'Partie Prenante';
      case AuditEntityType.CONSENTEMENT: return 'Consentement';
      default: return entityType;
    }
  }

  parseDiffChanges(diff: any): DiffChange[] {
    try {
      if (!diff) return [];
      const parsed = typeof diff === 'string' ? JSON.parse(diff) : diff;
      return Object.keys(parsed).map(key => ({
        field: key,
        oldValue: parsed[key].old,
        newValue: parsed[key].new
      }));
    } catch (e) {
      return [];
    }
  }

  formatDiffValue(value: any): string {
    if (value === null || value === undefined) return '—';
    if (typeof value === 'boolean') return value ? 'Oui' : 'Non';
    return String(value);
  }
}
