import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule, NgForm } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCardComponent,
  DsEmptyStateComponent,
  DsIconComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsSwitchComponent,
  DsTabsComponent,
  DsTextareaComponent,
  DsToastService,
  StageStepperComponent,
} from '../../../design-system';
import type { DsStage } from '../../../design-system/patterns/stage-stepper/stage-stepper.component';
import type { DsTab } from '../../../design-system/primitives/ds-tabs/ds-tabs.component';
import type { DsBadgeStatus } from '../../../design-system/primitives/ds-badge/ds-badge.component';
import {
  AppointmentRequestStatus,
  ClientSpace,
  ClientSpaceApiService,
  ClientSpaceConsent,
  ClientSpaceDocument,
  ClientSpaceListing,
  ClientSpaceRecommendation,
  ClientSpaceSurvey,
  ClientSpaceAccess,
} from '../../../services/client-space-api.service';
import { ACCOUNT_BADGE, ACCOUNT_KIND, ACCOUNT_STATUS } from '../../../utils/people-view';
import { isOpenSlot } from '../../../utils/agenda';
import { serverMessage } from '../../../components/annonce-publication-panel.component';
import { ConversationThreadComponent } from '../../owner/conversation-thread.component';
import { addMinutes, localInputValue } from '../../owner/owner-visit-dialog.component';

type Tab = 'suivi' | 'messages' | 'documents' | 'rendez-vous' | 'biens' | 'preferences';

const CHANNEL_LABELS: Record<string, string> = { WHATSAPP: 'WhatsApp', EMAIL: 'E-mail', SMS: 'SMS' };
const USE_LABELS: Record<string, { label: string; description: string }> = {
  TRANSACTIONNEL: { label: 'Suivi de mon dossier', description: 'Rendez-vous, réponses de votre conseiller, documents.' },
  MARKETING: { label: 'Nouveaux biens et offres', description: 'Des biens qui correspondent à votre recherche.' },
};

/**
 * Espace client, ouvert par le lien personnel envoyé par l'agence : où en est le dossier, les
 * rendez-vous, les documents partagés, les échanges avec le conseiller, les biens recommandés,
 * l'avis demandé et les accords de contact. Pas de compte : le lien suffit, l'agence peut le retirer.
 */
@Component({
  selector: 'app-client-space',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [
    DatePipe, FormsModule, RouterLink,
    DsBadgeComponent, DsButtonComponent, DsCardComponent, DsEmptyStateComponent, DsIconComponent, DsInputComponent,
    DsSkeletonComponent, DsSwitchComponent, DsTabsComponent, DsTextareaComponent, StageStepperComponent,
    ConversationThreadComponent,
  ],
  template: `
    <div class="cs-page">
      @if (space(); as s) {
        <header class="cs-head">
          <div class="cs-brand">
            @if (s.agency.logoUrl) {
              <img class="cs-logo" [src]="s.agency.logoUrl" [alt]="'Logo de ' + s.agency.name" />
            } @else {
              <span class="cs-logo cs-logo--text" aria-hidden="true">{{ initials(s.agency.name) }}</span>
            }
            <span class="cs-brand__name">{{ s.agency.name }}</span>
          </div>
          <p class="cs-eyebrow">{{ s.progress.kind }}</p>
          <h1 class="cs-title">Bonjour{{ s.firstName ? ' ' + s.firstName : '' }}</h1>
          <p class="cs-headline" role="status">
            <ds-badge [status]="stageBadge(s.progress.stage)" size="sm">{{ stageLabel(s.progress.stage) }}</ds-badge>
            <span>{{ s.progress.headline }}</span>
          </p>
          <ds-stage-stepper [stages]="stages()" ariaLabel="Étapes de votre dossier"></ds-stage-stepper>
        </header>

        @if (s.dossiers.length) {
          <nav class="cs-dossiers" aria-label="Vos dossiers">
            @for (d of s.dossiers; track d.id) {
              <button type="button" class="cs-dossier" [attr.aria-current]="d.current ? 'true' : null" [disabled]="!!busy()" (click)="d.current || openDossier(d.id)">
                <span class="cs-strong">{{ d.kind }}</span>
                <span class="cs-muted">{{ stageLabel(d.stage) }} · depuis le {{ d.createdAt | date: 'd MMM yyyy' }}</span>
              </button>
            }
          </nav>
        }

        @if (s.surveys.length) {
          <div class="cs-banner" role="region" aria-label="Avis demandé">
            <ds-icon name="star" [size]="20"></ds-icon>
            <span>Votre conseiller aimerait votre avis sur son accompagnement.</span>
            <ds-button variant="copper" size="sm" (dsClick)="go('suivi'); surveyOpen.set(true)">Donner mon avis</ds-button>
          </div>
        }

        <ds-tabs [tabs]="tabs()" [activeTab]="tab()" (tabChange)="go($any($event))" label="Rubriques de votre espace"></ds-tabs>

        <div class="cs-body">
          @switch (tab()) {
            @case ('suivi') {
              <div class="cs-grid">
                <div class="cs-col">
                  @if (surveyOpen() && s.surveys[0]; as survey) {
                    <ds-card [pad]="true" elevation="sm">
                      <form class="cs-stack" #sf="ngForm" (ngSubmit)="sendSurvey(survey, sf)">
                        <h2 class="cs-card-title">{{ survey.title }}</h2>
                        @for (q of questions; track q.key) {
                          <fieldset class="cs-rating">
                            <legend>{{ q.label }}@if (q.required) {<span class="cs-req"> (obligatoire)</span>}</legend>
                            <div class="cs-rating__scale">
                              @for (n of scale; track n) {
                                <label class="cs-rating__opt">
                                  <input type="radio" [name]="q.key" [value]="n" [(ngModel)]="ratings[q.key]" [required]="q.required" />
                                  <span>{{ n }}</span>
                                </label>
                              }
                            </div>
                          </fieldset>
                        }
                        <p class="cs-muted">1 = pas du tout satisfait, 5 = très satisfait.</p>
                        <ds-textarea label="Un mot pour votre conseiller (facultatif)" name="comments" [rows]="3" [maxLength]="2000" [(ngModel)]="surveyComments"></ds-textarea>
                        <div class="cs-actions">
                          <ds-button variant="ghost" size="md" (dsClick)="surveyOpen.set(false)">Plus tard</ds-button>
                          <ds-button variant="marine" size="md" nativeType="submit" [loading]="busy() === 'survey'" [disabled]="!!busy() || !ratings['overall']">Envoyer mon avis</ds-button>
                        </div>
                      </form>
                    </ds-card>
                  }

                  <ds-card [pad]="true" elevation="xs">
                    <h2 class="cs-card-title">Vos prochains rendez-vous</h2>
                    @if (s.appointments.length) {
                      <ul class="cs-list" role="list">
                        @for (a of s.appointments; track a.id) {
                          <li class="cs-item">
                            <ds-icon name="calendar" [size]="20"></ds-icon>
                            <span class="cs-item__text">
                              <span class="cs-strong">{{ a.start | date: 'EEEE d MMMM' }}</span>
                              <span class="cs-muted">{{ a.start | date: 'HH:mm' }} – {{ a.end | date: 'HH:mm' }}@if (a.location) { · {{ a.location }}}</span>
                            </span>
                          </li>
                        }
                      </ul>
                    } @else {
                      <p class="cs-muted">Aucun rendez-vous prévu.</p>
                    }
                    @if (!s.coHolder) {
                      <div class="cs-actions">
                        <ds-button variant="ghost" size="sm" prefixIcon="calendar" (dsClick)="go('rendez-vous')">Demander un rendez-vous</ds-button>
                      </div>
                    }
                  </ds-card>

                  @if (s.listing; as l) {
                    <ds-card [pad]="true" elevation="xs">
                      <h2 class="cs-card-title">Le bien de votre dossier</h2>
                      <div class="cs-listing">
                        @if (l.photo) { <img class="cs-listing__photo" [src]="l.photo" alt="" loading="lazy" /> }
                        <div class="cs-listing__text">
                          <span class="cs-strong">{{ l.title || 'Bien immobilier' }}</span>
                          <span class="cs-muted">{{ listingLine(l) }}</span>
                          @if (l.published) {
                            <a class="cs-link" [routerLink]="['/annonces', l.id]">Voir l'annonce</a>
                          }
                        </div>
                      </div>
                    </ds-card>
                  }

                  <ds-card [pad]="true" elevation="xs">
                    <h2 class="cs-card-title">Ce qui s'est passé</h2>
                    @if (s.updates.length) {
                      <ol class="cs-timeline">
                        @for (u of s.updates; track $index) {
                          <li>
                            <span class="cs-muted">{{ u.at | date: 'd MMM yyyy' }}</span>
                            <p class="cs-timeline__text">{{ u.text }}</p>
                          </li>
                        }
                      </ol>
                    } @else {
                      <p class="cs-muted">Votre conseiller notera ici les étapes importantes de votre dossier.</p>
                    }
                  </ds-card>
                </div>

                <aside class="cs-col cs-col--side" aria-label="Votre conseiller">
                  <ds-card [pad]="true" elevation="xs">
                    <h2 class="cs-card-title">Votre conseiller</h2>
                    @if (s.agent; as a) {
                      <p class="cs-strong">{{ a.name }}</p>
                      <div class="cs-contact">
                        @if (a.phone) {
                          <a class="cs-contact__btn" [href]="'tel:' + a.phone"><ds-icon name="phone" [size]="16"></ds-icon> Appeler</a>
                          <a class="cs-contact__btn" [href]="whatsapp(a.phone)" target="_blank" rel="noopener"><ds-icon name="whatsapp" [size]="16"></ds-icon> WhatsApp</a>
                        }
                        @if (a.email) {
                          <a class="cs-contact__btn" [href]="'mailto:' + a.email"><ds-icon name="mail" [size]="16"></ds-icon> E-mail</a>
                        }
                      </div>
                    } @else {
                      <p class="cs-muted">Un conseiller de {{ s.agency.name }} suit votre dossier.</p>
                    }
                    @if (!s.coHolder) { <ds-button variant="marine" size="md" prefixIcon="send" (dsClick)="go('messages')">Écrire un message</ds-button> }
                  </ds-card>
                  @if (s.accounts.length) {
                    <ds-card [pad]="true" elevation="xs">
                      <h2 class="cs-card-title">Vos comptes à l'agence</h2>
                      <ul class="cs-plain" role="list">
                        @for (a of s.accounts; track a.id) {
                          <li class="cs-item">
                            <span class="cs-item__text">
                              <span class="cs-strong">{{ accountKind[a.kind] }}</span>
                              <span class="cs-muted">{{ a.closedAt ? 'Clos le ' + (a.closedAt | date: 'd MMM yyyy') : 'Ouvert le ' + (a.openedAt | date: 'd MMM yyyy') }}</span>
                            </span>
                            <ds-badge [status]="accountBadge[a.status]" size="sm">{{ accountStatus[a.status] }}</ds-badge>
                          </li>
                        }
                      </ul>
                    </ds-card>
                  }
                  <ds-card [pad]="true" elevation="xs">
                    <h2 class="cs-card-title">{{ s.agency.name }}</h2>
                    <ul class="cs-plain" role="list">
                      @if (s.agency.phone) { <li><a class="cs-link" [href]="'tel:' + s.agency.phone"><bdi dir="ltr">{{ s.agency.phone }}</bdi></a></li> }
                      @if (s.agency.email) { <li><a class="cs-link" [href]="'mailto:' + s.agency.email">{{ s.agency.email }}</a></li> }
                      @if (s.agency.pageUrl) { <li><a class="cs-link" [routerLink]="s.agency.pageUrl">Page de l'agence</a></li> }
                    </ul>
                  </ds-card>
                </aside>
              </div>
            }

            @case ('messages') {
              <ds-card [pad]="true" elevation="xs">
                <h2 class="cs-card-title">Échanges avec {{ agentName(s) }}</h2>
                <app-conversation-thread
                  me="CLIENT"
                  [otherName]="agentName(s)"
                  [messages]="s.messages"
                  [sending]="busy() === 'message'"
                  [replyLabel]="'Écrire à ' + agentName(s)"
                  hint="Votre conseiller est prévenu de votre message."
                  emptyText="Posez ici vos questions : votre conseiller vous répond dans cet espace."
                  (send)="sendMessage($event)">
                </app-conversation-thread>
              </ds-card>
            }

            @case ('documents') {
              <ds-card [pad]="true" elevation="xs">
                <h2 class="cs-card-title">Documents partagés</h2>
                @if (s.documents.length) {
                  <ul class="cs-list" role="list">
                    @for (d of s.documents; track d.id) {
                      <li class="cs-item">
                        <ds-icon [name]="d.contentType === 'application/pdf' ? 'file-pdf' : 'folder'" [size]="20"></ds-icon>
                        <span class="cs-item__text">
                          <span class="cs-strong cs-break">{{ d.name }}</span>
                          <span class="cs-muted">{{ size(d.size) }}@if (d.at) { · ajouté le {{ d.at | date: 'd MMM yyyy' }}}</span>
                        </span>
                        <ds-button variant="ghost" size="sm" prefixIcon="download" [ariaLabel]="'Télécharger ' + d.name" [loading]="busy() === 'doc-' + d.id" [disabled]="!!busy()" (dsClick)="download(d)">Télécharger</ds-button>
                      </li>
                    }
                  </ul>
                } @else {
                  <ds-empty-state [compact]="true" icon="folder" title="Aucun document pour l'instant" description="Votre conseiller partagera ici les documents utiles : offre, compromis, diagnostics…"></ds-empty-state>
                }
              </ds-card>
            }

            @case ('rendez-vous') {
              <div class="cs-grid">
                <ds-card class="cs-col" [pad]="true" elevation="xs">
                  @if (s.progress.stage === 'LOST') {
                    <h2 class="cs-card-title">Demander un rendez-vous</h2>
                    <p class="cs-muted">Votre dossier est clôturé. Pour reprendre votre projet, écrivez à votre conseiller.</p>
                  } @else {
                  <form class="cs-stack" #rf="ngForm" (ngSubmit)="requestAppointment(rf)">
                    <h2 class="cs-card-title">Demander un rendez-vous</h2>
                    <p class="cs-muted">Proposez un créneau : votre conseiller le confirme ou vous en propose un autre. Du lundi au samedi, de 9 h à 19 h, dans les 3 prochains mois.</p>
                    <div class="cs-row">
                      <ds-input label="Date et heure" type="datetime-local" name="start" [(ngModel)]="draft.start" required></ds-input>
                      <ds-input label="Durée (minutes)" type="number" name="minutes" [(ngModel)]="draft.minutes" required></ds-input>
                    </div>
                    <ds-input label="Lieu souhaité (facultatif)" name="location" [(ngModel)]="draft.location" placeholder="À l'agence, sur place, en visio…"></ds-input>
                    <ds-textarea label="Objet (facultatif)" name="notes" [rows]="3" [maxLength]="1000" [(ngModel)]="draft.notes"></ds-textarea>
                    <div class="cs-actions">
                      <ds-button variant="marine" size="md" nativeType="submit" [loading]="busy() === 'request'" [disabled]="!!busy() || !draft.start">Envoyer la demande</ds-button>
                    </div>
                  </form>
                  }
                </ds-card>
                <ds-card class="cs-col cs-col--side" [pad]="true" elevation="xs">
                  <h2 class="cs-card-title">Vos demandes</h2>
                  @if (s.requests.length) {
                    <ul class="cs-list" role="list">
                      @for (r of s.requests; track r.id) {
                        <li class="cs-item cs-item--top">
                          <span class="cs-item__text">
                            <span class="cs-strong">{{ r.start | date: 'EEE d MMM, HH:mm' }}</span>
                            <ds-badge [status]="requestBadge(r.status)" size="sm">{{ requestLabel(r.status) }}</ds-badge>
                            @if (r.agentResponse) { <span class="cs-muted">« {{ r.agentResponse }} »</span> }
                          </span>
                          @if (r.status === 'PENDING') {
                            <ds-button variant="ghost" size="sm" [ariaLabel]="'Annuler la demande du ' + (r.start | date: 'd MMMM')" [disabled]="!!busy()" (dsClick)="cancelRequest(r.id)">Annuler</ds-button>
                          }
                        </li>
                      }
                    </ul>
                  } @else {
                    <p class="cs-muted">Aucune demande.</p>
                  }
                </ds-card>
              </div>
            }

            @case ('biens') {
              <div class="cs-cards">
                @for (r of s.recommendations; track r.listing.id) {
                  <ds-card [pad]="false" elevation="xs">
                    <article class="cs-reco" [attr.aria-labelledby]="'reco-' + r.listing.id">
                      @if (r.listing.photo) {
                        <img class="cs-reco__photo" [src]="r.listing.photo" alt="" loading="lazy" />
                      } @else {
                        <div class="cs-reco__photo cs-reco__photo--empty" aria-hidden="true"><ds-icon name="building" [size]="32"></ds-icon></div>
                      }
                      <div class="cs-reco__body">
                        <h3 class="cs-reco__title" [id]="'reco-' + r.listing.id">{{ r.listing.title || 'Bien immobilier' }}</h3>
                        <p class="cs-muted">{{ listingLine(r.listing) }}</p>
                        @if (r.reasons.length) {
                          <ul class="cs-reasons">
                            @for (why of r.reasons.slice(0, 3); track why) { <li>{{ why }}</li> }
                          </ul>
                        }
                        <a class="cs-link" [routerLink]="['/annonces', r.listing.id]">Voir l'annonce</a>
                        <div class="cs-actions cs-actions--start" role="group" [attr.aria-label]="'Votre avis sur ' + (r.listing.title || 'ce bien')">
                          <ds-button [variant]="r.interest === 'INTERESTED' ? 'marine' : 'ghost'" size="sm" prefixIcon="heart" [disabled]="!!busy()" (dsClick)="interest(r, true)">
                            {{ r.interest === 'INTERESTED' ? 'Intéressé(e)' : "Ça m'intéresse" }}
                          </ds-button>
                          <ds-button [variant]="r.interest === 'NOT_INTERESTED' ? 'marine' : 'ghost'" size="sm" [disabled]="!!busy()" (dsClick)="interest(r, false)">Pas pour moi</ds-button>
                        </div>
                      </div>
                    </article>
                  </ds-card>
                }
              </div>
            }

            @case ('preferences') {
              <ds-card [pad]="true" elevation="xs">
                <h2 class="cs-card-title">Comment l'agence peut vous contacter</h2>
                <p class="cs-muted">Vous pouvez changer d'avis à tout moment. Votre choix est enregistré avec la date.</p>
                @for (group of consentGroups(); track group.type) {
                  <fieldset class="cs-consents">
                    <legend class="cs-strong">{{ group.label }}</legend>
                    <p class="cs-muted">{{ group.description }}</p>
                    @for (c of group.items; track c.channel) {
                      <ds-switch [label]="channelLabel(c.channel)" [checked]="c.granted" [disabled]="!!busy()" (checkedChange)="setConsent(c, $event)"></ds-switch>
                    }
                  </fieldset>
                }
                @if (!s.consents.length) {
                  <p class="cs-muted">Aucun moyen de contact enregistré sur votre dossier.</p>
                }
              </ds-card>
            }
          }
        </div>

        <p class="cs-legal">
          Ce lien est personnel : ne le partagez pas. Il reste valable jusqu'au {{ s.linkExpiresAt | date: 'd MMMM yyyy' }} ; {{ s.agency.name }} peut vous en envoyer un nouveau.
          Loi 09-08 : vous pouvez exercer vos droits d'accès, de rectification et d'opposition auprès de l'agence
          (<a routerLink="/confidentialite">politique de confidentialité</a>).
        </p>
      } @else if (error()) {
        <div class="cs-error">
          <ds-empty-state icon="lock" title="Lien non valable" [description]="error()"></ds-empty-state>
        </div>
      } @else {
        <div class="cs-stack" aria-busy="true" aria-label="Chargement de votre espace">
          <ds-skeleton variant="text" width="40%"></ds-skeleton>
          <ds-skeleton variant="rect" height="120px"></ds-skeleton>
          <ds-skeleton variant="rect" height="240px"></ds-skeleton>
        </div>
      }
    </div>
  `,
  styles: [`
    .cs-page { max-width: 1040px; margin: 0 auto; padding: var(--ds-space-8) var(--ds-space-4) var(--ds-space-12); display: flex; flex-direction: column; gap: var(--ds-space-5); }
    .cs-head { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .cs-brand { display: flex; align-items: center; gap: var(--ds-space-3); }
    .cs-logo { width: 44px; height: 44px; border-radius: var(--ds-radius-md); object-fit: contain; background: var(--ds-surface); border: 1px solid var(--ds-border); }
    .cs-logo--text { display: inline-flex; align-items: center; justify-content: center; font-weight: 700; color: var(--ds-marine); }
    .cs-brand__name { font-weight: 600; color: var(--ds-text); }
    .cs-eyebrow { margin: 0; font-size: var(--ds-text-xs); font-weight: 600; letter-spacing: 0.06em; text-transform: uppercase; color: var(--ds-text-muted); }
    .cs-title { margin: 0; font-family: var(--ds-font-display); font-size: var(--ds-text-3xl); color: var(--ds-marine); }
    .cs-headline { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin: 0; font-size: var(--ds-text-lg); color: var(--ds-text); }
    .cs-banner { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-3); padding: var(--ds-space-3) var(--ds-space-4); border-radius: var(--ds-radius-lg); background: var(--ds-surface-2); border: 1px solid var(--ds-border); color: var(--ds-text); }
    .cs-banner > span { flex: 1 1 220px; }
    .cs-dossiers { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); }
    .cs-dossier { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-1); min-height: 44px; padding: var(--ds-space-2) var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); color: var(--ds-text); font: inherit; text-align: start; cursor: pointer; }
    .cs-dossier[aria-current] { border-color: var(--ds-marine); box-shadow: inset 0 0 0 1px var(--ds-marine); }
    .cs-dossier:hover { background: var(--ds-surface-2); }
    .cs-dossier:focus-visible { outline: 2px solid var(--ds-focus-ring, var(--ds-marine)); outline-offset: 2px; }
    .cs-body { display: flex; flex-direction: column; gap: var(--ds-space-4); }
    .cs-grid { display: grid; grid-template-columns: minmax(0, 2fr) minmax(0, 1fr); gap: var(--ds-space-4); align-items: start; }
    .cs-col { display: flex; flex-direction: column; gap: var(--ds-space-4); min-width: 0; }
    .cs-stack { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .cs-card-title { margin: 0 0 var(--ds-space-3); font-size: var(--ds-text-md); font-weight: 600; color: var(--ds-text); }
    .cs-reco__title { margin: 0; font-size: var(--ds-text-md); font-weight: 600; color: var(--ds-text); }
    .cs-muted { margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cs-strong { font-weight: 600; color: var(--ds-text); }
    .cs-break { overflow-wrap: anywhere; }
    .cs-req { font-weight: 400; color: var(--ds-text-muted); }
    .cs-list, .cs-plain { display: flex; flex-direction: column; gap: var(--ds-space-3); margin: 0; padding: 0; list-style: none; }
    .cs-item { display: flex; align-items: center; gap: var(--ds-space-3); color: var(--ds-text-muted); }
    .cs-item--top { align-items: flex-start; justify-content: space-between; }
    .cs-item__text { display: flex; flex-direction: column; align-items: flex-start; gap: var(--ds-space-1); flex: 1; min-width: 0; }
    .cs-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--ds-space-2); margin-top: var(--ds-space-3); }
    .cs-actions--start { justify-content: flex-start; }
    .cs-row { display: grid; grid-template-columns: 2fr 1fr; gap: var(--ds-space-3); }
    .cs-link { display: inline; min-height: 0; min-width: 0; padding: 0; color: var(--ds-marine); text-decoration: underline; font-size: var(--ds-text-sm); }
    .cs-contact { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); margin: var(--ds-space-2) 0 var(--ds-space-4); }
    .cs-contact__btn { display: inline-flex; align-items: center; gap: var(--ds-space-2); min-height: 44px; padding: 0 var(--ds-space-3); border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); color: var(--ds-text); text-decoration: none; font-size: var(--ds-text-sm); font-weight: 500; }
    .cs-contact__btn:hover { background: var(--ds-surface-2); }
    .cs-contact__btn:focus-visible, .cs-link:focus-visible { outline: 2px solid var(--ds-focus-ring, var(--ds-marine)); outline-offset: 2px; }
    .cs-listing { display: flex; gap: var(--ds-space-3); align-items: center; }
    .cs-listing__photo { width: 96px; height: 72px; border-radius: var(--ds-radius-md); object-fit: cover; flex-shrink: 0; }
    .cs-listing__text { display: flex; flex-direction: column; gap: var(--ds-space-1); min-width: 0; }
    .cs-timeline { display: flex; flex-direction: column; gap: var(--ds-space-3); margin: 0; padding: 0 0 0 var(--ds-space-4); list-style: none; border-left: 2px solid var(--ds-divider); }
    .cs-timeline__text { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-sm); color: var(--ds-text); white-space: pre-line; }
    .cs-cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: var(--ds-space-4); }
    .cs-reco { display: flex; flex-direction: column; height: 100%; }
    .cs-reco__photo { width: 100%; aspect-ratio: 4 / 3; object-fit: cover; border-radius: var(--ds-radius-lg) var(--ds-radius-lg) 0 0; }
    .cs-reco__photo--empty { display: flex; align-items: center; justify-content: center; background: var(--ds-surface-2); color: var(--ds-text-faint); }
    .cs-reco__body { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-4); flex: 1; }
    .cs-reasons { margin: 0; padding-left: var(--ds-space-4); font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .cs-rating { margin: 0; padding: 0; border: 0; display: flex; flex-direction: column; gap: var(--ds-space-2); }
    .cs-rating legend { padding: 0; font-size: var(--ds-text-sm); font-weight: 600; color: var(--ds-text); }
    .cs-rating__scale { display: flex; gap: var(--ds-space-2); }
    .cs-rating__opt { position: relative; }
    .cs-rating__opt input { position: absolute; opacity: 0; width: 1px; height: 1px; }
    .cs-rating__opt span { display: inline-flex; align-items: center; justify-content: center; width: 44px; height: 44px; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); color: var(--ds-text); font-weight: 600; cursor: pointer; }
    .cs-rating__opt input:checked + span { background: var(--ds-marine); border-color: var(--ds-marine); color: var(--ds-text-inverse); }
    .cs-rating__opt input:focus-visible + span { outline: 2px solid var(--ds-focus-ring, var(--ds-marine)); outline-offset: 2px; }
    .cs-consents { display: flex; flex-direction: column; gap: var(--ds-space-2); margin: var(--ds-space-4) 0 0; padding: var(--ds-space-4) 0 0; border: 0; border-top: 1px solid var(--ds-divider); }
    .cs-consents legend { padding: 0; float: left; width: 100%; }
    .cs-legal { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .cs-legal a { display: inline; min-height: 0; min-width: 0; padding: 0; color: var(--ds-marine); text-decoration: underline; }
    .cs-error { padding: var(--ds-space-12) 0; }
    @media (max-width: 760px) {
      .cs-page { padding-top: var(--ds-space-5); }
      .cs-grid { grid-template-columns: 1fr; }
      .cs-row { grid-template-columns: 1fr; }
      .cs-title { font-size: var(--ds-text-2xl); }
    }
  `],
})
export class ClientSpaceComponent implements OnInit {
  private readonly api = inject(ClientSpaceApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly toast = inject(DsToastService);

  readonly space = signal<ClientSpace | null>(null);
  readonly error = signal<string | null>(null);
  readonly tab = signal<Tab>('suivi');
  /** Action en cours : un seul envoi à la fois. */
  readonly busy = signal<string | null>(null);
  readonly surveyOpen = signal(false);

  readonly scale = [1, 2, 3, 4, 5];
  readonly questions = [
    { key: 'overall', label: 'Votre satisfaction générale', required: true },
    { key: 'communication', label: 'Clarté des échanges', required: false },
    { key: 'responsiveness', label: 'Réactivité', required: false },
    { key: 'professionalism', label: 'Professionnalisme', required: false },
  ];
  ratings: Record<string, number | null> = { overall: null, communication: null, responsiveness: null, professionalism: null };
  surveyComments = '';
  draft = { start: '', minutes: 60, location: '', notes: '' };

  private access: ClientSpaceAccess = { token: '', dossierId: null };

  readonly accountKind = ACCOUNT_KIND;
  readonly accountStatus = ACCOUNT_STATUS;
  readonly accountBadge = ACCOUNT_BADGE;

  readonly stages = computed<DsStage[]>(() =>
    (this.space()?.progress.steps ?? []).map(s => ({
      label: s.label,
      state: s.state === 'DONE' ? 'done' : s.state === 'CURRENT' ? 'current' : 'upcoming',
    })),
  );

  readonly tabs = computed<DsTab[]>(() => {
    const s = this.space();
    if (!s) return [];
    if (s.coHolder) return [{ value: 'suivi', label: 'Suivi' }, { value: 'documents', label: 'Documents', badge: s.documents.length || undefined }];
    const tabs: DsTab[] = [
      { value: 'suivi', label: 'Suivi' },
      { value: 'messages', label: 'Messages' },
      { value: 'documents', label: 'Documents', badge: s.documents.length || undefined },
      { value: 'rendez-vous', label: 'Rendez-vous' },
    ];
    if (s.recommendations.length) tabs.push({ value: 'biens', label: 'Biens pour vous', badge: s.recommendations.length });
    tabs.push({ value: 'preferences', label: 'Préférences' });
    return tabs;
  });

  readonly consentGroups = computed(() => {
    const consents = this.space()?.consents ?? [];
    return (['TRANSACTIONNEL', 'MARKETING'] as const)
      .map(type => ({ type, ...USE_LABELS[type], items: consents.filter(c => c.type === type) }))
      .filter(g => g.items.length);
  });

  ngOnInit(): void {
    this.access.token = this.route.snapshot.paramMap.get('token') ?? '';
    const tab = this.route.snapshot.queryParamMap.get('onglet') as Tab | null;
    if (tab) this.tab.set(tab);
    const start = new Date();
    start.setDate(start.getDate() + 2);
    if (start.getDay() === 0) start.setDate(start.getDate() + 1);
    start.setHours(10, 0, 0, 0);
    this.draft.start = localInputValue(start);
    this.api.view(this.access).subscribe({
      next: s => {
        if (s.coHolder && this.tab() !== 'documents') this.tab.set('suivi');
        this.space.set(s);
      },
      error: err => this.error.set(serverMessage(err, "Ce lien n'existe pas ou n'est plus valable. Demandez-en un nouveau à votre conseiller.")),
    });
  }

  go(tab: Tab): void {
    this.tab.set(tab);
  }

  /** Un message ou une demande en cours de saisie appartient au dossier affiché : on repart à vide. */
  openDossier(id: number): void {
    if (this.busy()) return;
    this.busy.set('dossier');
    const access = { ...this.access, dossierId: id };
    this.api.view(access).subscribe({
      next: s => {
        this.access = access;
        this.surveyOpen.set(false);
        this.draft = { ...this.draft, location: '', notes: '' };
        this.space.set(s);
        this.tab.set('suivi');
        this.busy.set(null);
      },
      error: err => {
        this.busy.set(null);
        this.toast.error(serverMessage(err, "Ce dossier n'a pas pu être ouvert. Réessayez."));
      },
    });
  }

  sendMessage(body: string): void {
    this.run('message', this.api.sendMessage(this.access, body), 'Message envoyé.');
  }

  requestAppointment(form: NgForm): void {
    const minutes = Number(this.draft.minutes);
    if (!this.draft.start || !(minutes >= 15 && minutes <= 240)) {
      this.toast.error('Indiquez une date et une durée entre 15 et 240 minutes.');
      return;
    }
    if (!isOpenSlot(this.draft.start, minutes)) {
      this.toast.error('Choisissez un jour du lundi au samedi, entre 9 h et 19 h, dans les 3 prochains mois.');
      return;
    }
    this.run(
      'request',
      this.api.requestAppointment(this.access, {
        start: this.draft.start,
        end: addMinutes(this.draft.start, minutes),
        location: this.draft.location || null,
        notes: this.draft.notes || null,
      }),
      'Demande envoyée à votre conseiller.',
      () => {
        this.draft = { ...this.draft, location: '', notes: '' };
        form.resetForm({ start: this.draft.start, minutes: this.draft.minutes, location: '', notes: '' });
      },
    );
  }

  cancelRequest(id: number): void {
    this.run('cancel', this.api.cancelRequest(this.access, id), 'Demande annulée.');
  }

  interest(r: ClientSpaceRecommendation, interested: boolean): void {
    this.run(
      'interest',
      this.api.interest(this.access, r.listing.id, interested),
      interested ? 'Votre conseiller est prévenu de votre intérêt.' : 'Noté : ce bien ne vous intéresse pas.',
    );
  }

  sendSurvey(survey: ClientSpaceSurvey, form: NgForm): void {
    if (!this.ratings['overall']) return;
    this.run(
      'survey',
      this.api.answerSurvey(this.access, survey.id, {
        overall: Number(this.ratings['overall']),
        communication: this.num(this.ratings['communication']),
        responsiveness: this.num(this.ratings['responsiveness']),
        professionalism: this.num(this.ratings['professionalism']),
        comments: this.surveyComments || null,
      }),
      'Merci pour votre avis !',
      () => { this.surveyOpen.set(false); form.resetForm(); this.surveyComments = ''; },
    );
  }

  setConsent(c: ClientSpaceConsent, granted: boolean): void {
    this.run('consent', this.api.setConsent(this.access, c.channel, c.type, granted), 'Préférence enregistrée.');
  }

  download(d: ClientSpaceDocument): void {
    this.busy.set('doc-' + d.id);
    this.api.document(this.access, d.id).subscribe({
      next: blob => {
        this.busy.set(null);
        const url = URL.createObjectURL(blob);
        const a = document.createElement('a');
        a.href = url;
        a.download = d.name;
        a.click();
        setTimeout(() => URL.revokeObjectURL(url), 1000);
      },
      error: () => {
        this.busy.set(null);
        this.toast.error("Le document n'a pas pu être téléchargé. Réessayez.");
      },
    });
  }

  // ── affichage ──

  agentName(s: ClientSpace): string {
    return s.agent?.name ?? 'votre conseiller';
  }

  initials(name: string): string {
    return name.split(/\s+/).filter(Boolean).slice(0, 2).map(w => w[0]!.toUpperCase()).join('');
  }

  whatsapp(phone: string): string {
    return 'https://wa.me/' + phone.replace(/[^0-9]/g, '');
  }

  stageLabel(stage: string): string {
    return stage === 'WON' ? 'Conclu' : stage === 'LOST' ? 'Clôturé' : 'En cours';
  }

  stageBadge(stage: string): DsBadgeStatus {
    return stage === 'WON' ? 'success' : stage === 'LOST' ? 'neutral' : 'info';
  }

  requestLabel(status: AppointmentRequestStatus): string {
    return { PENDING: 'En attente', ACCEPTED: 'Confirmé', DECLINED: 'Refusé', CANCELLED: 'Annulé' }[status];
  }

  requestBadge(status: AppointmentRequestStatus): DsBadgeStatus {
    return status === 'ACCEPTED' ? 'success' : status === 'DECLINED' ? 'error' : status === 'PENDING' ? 'warning' : 'neutral';
  }

  channelLabel(channel: string): string {
    return CHANNEL_LABELS[channel] ?? channel;
  }

  listingLine(l: ClientSpaceListing): string {
    const parts: string[] = [];
    if (l.city) parts.push(l.city);
    if (l.surface) parts.push(`${Math.round(l.surface)} m²`);
    if (l.price) {
      parts.push(new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 }).format(l.price).replace(/\u202f/g, ' ') + ' ' + (l.currency || 'MAD'));
    }
    return parts.join(' · ');
  }

  size(bytes: number | null): string {
    if (!bytes) return 'Fichier';
    if (bytes < 1024 * 1024) return `${Math.max(1, Math.round(bytes / 1024))} Ko`;
    return `${(bytes / (1024 * 1024)).toFixed(1).replace('.', ',')} Mo`;
  }

  private num(v: number | null | undefined): number | null {
    return v == null ? null : Number(v);
  }

  private run(key: string, call: ReturnType<ClientSpaceApiService['view']>, success: string, after?: () => void): void {
    this.busy.set(key);
    call.subscribe({
      next: s => {
        this.busy.set(null);
        this.space.set(s);
        after?.();
        this.toast.success(success);
      },
      error: err => {
        this.busy.set(null);
        if (err?.status === 404 && key !== 'interest' && key !== 'cancel') {
          this.space.set(null);
          this.error.set(serverMessage(err, "Ce lien n'est plus valable. Demandez-en un nouveau à votre conseiller."));
          return;
        }
        this.toast.error(serverMessage(err, "L'envoi a échoué. Réessayez."));
      },
    });
  }
}
