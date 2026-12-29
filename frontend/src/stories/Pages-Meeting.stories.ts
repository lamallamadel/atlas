import type { Meta, StoryObj } from '@storybook/angular';
import { applicationConfig, moduleMetadata } from '@storybook/angular';
import { Component, Input } from '@angular/core';
import { provideAnimations } from '@angular/platform-browser/animations';
import { provideRouter } from '@angular/router';
import {
  CallControlComponent, CallStageComponent, DsAvatarComponent, DsBadgeComponent, DsButtonComponent, DsCardComponent,
  DsCheckboxComponent, DsDialogActionsComponent, DsDialogContentComponent, DsDialogHeaderComponent, DsEmptyStateComponent,
  DsInputComponent, DsSelectComponent, DsSkeletonComponent, DsTabsComponent, DsTextareaComponent, MessagingThreadComponent,
  PageHeaderComponent, ParticipantTileComponent,
} from '../app/design-system';
import type { DsBadgeStatus, DsTab } from '../app/design-system';

/* Écrans d'Atlas Meeting (SF-32). Maquette cliquable : design-system-source/meeting.html. */
const TEAM = ['Yasmine Alaoui', 'Omar Bennani', 'Salma Idrissi', 'Mehdi Tazi', 'Nadia Chraibi', 'Karim Fassi'];
const AGENDA = [
  { title: 'Relances en retard', done: true },
  { title: 'Visites de la semaine', done: false },
  { title: 'Annonces à publier', done: false },
];
const TABS: DsTab[] = [
  { value: 'a-venir', label: 'À venir' },
  { value: 'passees', label: 'Passées' },
  { value: 'absences', label: 'Absences' },
];
interface Meeting { time: string; day: string; title: string; info: string; badge?: string; status?: DsBadgeStatus; action: string }
const UPCOMING: Meeting[] = [
  { time: '09:30', day: 'Aujourd’hui', title: 'Point d’équipe du lundi', info: '30 min · 6 participants · organisée par vous', badge: 'En cours', status: 'success', action: 'Rejoindre' },
  { time: '15:00', day: 'Demain', title: 'Revue des mandats', info: '45 min · 3 participants · organisée par Omar Bennani', badge: 'Vous êtes invité', status: 'info', action: 'Ouvrir' },
];
const PAST: Meeting[] = [
  { time: '09:30', day: '21 décembre', title: 'Point d’équipe du lundi', info: '30 min · 6 participants · organisée par vous', action: 'Compte rendu' },
];
const ROW = 'display:flex;flex-wrap:wrap;align-items:center;gap:12px';
const LINE = ROW + ';padding:14px 0;border-bottom:1px solid var(--ds-divider)';
const PAGE = 'pro-page ds-form-stack';
const H2 = 'margin:0 0 10px;font-family:var(--ds-font-display);font-size:18px;font-weight:500';

@Component({
  selector: 'sb-meeting-list-mock',
  standalone: true,
  imports: [PageHeaderComponent, DsButtonComponent, DsTabsComponent, DsCardComponent, DsBadgeComponent, DsAvatarComponent, DsEmptyStateComponent, DsSkeletonComponent],
  template: `
    <div class="${PAGE}">
      <ds-page-header eyebrow="Activité" titleBefore="Atlas" titleAccent="Meeting"
        description="Les réunions de votre équipe, avec l’ordre du jour, les décisions et les actions au même endroit.">
        <ng-container slot="actions">
          <ds-button variant="ghost">Rejoindre avec un code</ds-button>
          <ds-button variant="marine">Planifier</ds-button>
          <ds-button variant="copper">Réunion instantanée</ds-button>
        </ng-container>
      </ds-page-header>
      <ds-tabs [tabs]="tabs" [activeTab]="tab" label="Réunions et absences"></ds-tabs>
      @if (state === 'loading') {
        <ds-card><div aria-busy="true"><ds-skeleton variant="rect" height="72px"></ds-skeleton></div></ds-card>
      } @else if (state === 'error') {
        <ds-card><div role="alert" style="${ROW}"><span>Les réunions n’ont pas pu être chargées.</span><ds-button variant="ghost" size="sm">Réessayer</ds-button></div></ds-card>
      } @else if (state === 'empty') {
        <ds-empty-state title="Aucune réunion prévue" ctaLabel="Planifier une réunion"
          description="Planifiez le prochain point d’équipe : les participants sont prévenus et leur agenda se met à jour."></ds-empty-state>
      } @else if (tab === 'absences') {
        <p class="pro-muted">Vous lisez les motifs. Vos agents voient seulement « Absent ».</p>
        <ds-card>
          <h2 style="${H2}">En cours et à venir</h2>
          <div style="${LINE}">
            <ds-avatar name="Nadia Chraibi"></ds-avatar>
            <div style="flex:1;min-width:0"><strong>Nadia Chraibi</strong><p class="pro-muted" style="margin:4px 0 0">Du 29 décembre au 2 janvier · Revue des mandats</p></div>
            <ds-badge status="warning">Congé</ds-badge>
            <ds-button variant="ghost" size="sm" ariaLabel="Retirer l’absence de Nadia Chraibi">Retirer</ds-button>
          </div>
        </ds-card>
      } @else {
        <ds-card>
          @for (m of tab === 'passees' ? past : upcoming; track m.time) {
            <article style="${LINE}">
              <time style="width:84px"><strong>{{ m.time }}</strong><br><span class="pro-muted">{{ m.day }}</span></time>
              <div style="flex:1 1 240px;min-width:0">
                <div style="${ROW}"><h2 style="${H2};margin:0">{{ m.title }}</h2>@if (m.badge) { <ds-badge [status]="m.status || 'neutral'">{{ m.badge }}</ds-badge> }</div>
                <p class="pro-muted" style="margin:4px 0 0">{{ m.info }}</p>
              </div>
              <ds-button [variant]="m.action === 'Rejoindre' ? 'marine' : 'ghost'">{{ m.action }}</ds-button>
            </article>
          }
        </ds-card>
      }
    </div>
  `,
})
class MeetingListMockComponent {
  @Input() tab = 'a-venir';
  @Input() state: 'ready' | 'loading' | 'error' | 'empty' = 'ready';
  readonly tabs = TABS;
  readonly upcoming = UPCOMING;
  readonly past = PAST;
}

@Component({
  selector: 'sb-meeting-plan-mock',
  standalone: true,
  imports: [DsDialogHeaderComponent, DsDialogContentComponent, DsDialogActionsComponent, DsInputComponent, DsSelectComponent, DsTextareaComponent, DsCheckboxComponent, DsButtonComponent],
  template: `
    <div class="ds-dialog-panel" role="dialog" aria-label="Planifier une réunion" style="max-width:560px;margin:24px auto">
      <ds-dialog-header>Planifier une réunion</ds-dialog-header>
      <ds-dialog-content>
        <div style="display:grid;gap:16px">
          <ds-input label="Titre"></ds-input>
          <ds-input label="Date" type="date"></ds-input>
          <ds-input label="Heure" type="time"></ds-input>
          <ds-select label="Durée" [options]="durations"></ds-select>
          <div role="group" aria-label="Participants" style="display:grid;gap:10px">
            @for (name of team; track name) { <ds-checkbox [label]="name" [description]="name === 'Nadia Chraibi' ? 'Absence déclarée ce jour-là' : null"></ds-checkbox> }
          </div>
          <ds-textarea label="Ordre du jour, un point par ligne" [rows]="3"></ds-textarea>
        </div>
      </ds-dialog-content>
      <ds-dialog-actions><ds-button variant="ghost">Fermer</ds-button><ds-button variant="marine">Planifier</ds-button></ds-dialog-actions>
    </div>
  `,
})
class MeetingPlanMockComponent {
  readonly team = TEAM.slice(1);
  readonly durations = [15, 30, 45, 60].map((n) => ({ value: n, label: `${n} min` }));
}

@Component({
  selector: 'sb-meeting-lobby-mock',
  standalone: true,
  imports: [PageHeaderComponent, DsCardComponent, DsButtonComponent, DsAvatarComponent, DsBadgeComponent, CallControlComponent],
  template: `
    <div class="${PAGE}">
      <ds-page-header eyebrow="Atlas Meeting" eyebrowLink="/" titleBefore="Point d’équipe du lundi" description="Aujourd’hui à 09:30 · 30 min"></ds-page-header>
      <div style="display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,320px),1fr));gap:18px;align-items:start">
        <ds-card><div style="display:grid;place-items:center;align-content:center;gap:18px;min-height:300px;text-align:center">
          @if (denied) {
            <div><strong>Micro et caméra bloqués</strong><p class="pro-muted">Autorisez-les dans la barre d’adresse du navigateur, ou entrez sans eux.</p></div>
            <ds-button variant="ghost" size="sm">Réessayer</ds-button>
          } @else {
            <ds-avatar name="Yasmine Alaoui" size="xl"></ds-avatar>
            <div style="display:flex;gap:8px">
              <ds-call-control icon="mic" label="Micro" [pressed]="true"></ds-call-control>
              <ds-call-control icon="video-off" label="Caméra" [pressed]="false" tone="off"></ds-call-control>
            </div>
          }
        </div></ds-card>
        <div style="display:grid;gap:18px">
          <ds-card>
            <h2 style="${H2}">Ordre du jour</h2>
            <ul style="margin:0 0 18px;padding-left:18px">@for (a of agenda; track a.title) { <li style="padding:6px 0">{{ a.title }}</li> }</ul>
            <ds-button variant="copper">{{ denied ? 'Entrer sans micro ni caméra' : 'Entrer dans la réunion' }}</ds-button>
          </ds-card>
          <ds-card>
            <h2 style="${H2}">Participants</h2>
            @for (name of team; track name) {
              <div style="${LINE}"><ds-avatar [name]="name" size="sm"></ds-avatar><span style="flex:1">{{ name }}</span>
                @if (name === 'Nadia Chraibi') { <ds-badge status="warning">Congé</ds-badge> }</div>
            }
          </ds-card>
        </div>
      </div>
    </div>
  `,
})
class MeetingLobbyMockComponent {
  @Input() denied = false;
  readonly team = TEAM;
  readonly agenda = AGENDA;
}

@Component({
  selector: 'sb-meeting-room-mock',
  standalone: true,
  imports: [CallStageComponent, CallControlComponent, ParticipantTileComponent, DsBadgeComponent, DsButtonComponent, DsTabsComponent, DsCheckboxComponent, DsInputComponent, DsAvatarComponent, MessagingThreadComponent],
  template: `
    <div style="height:100vh">
      <ds-call-stage title="Point d’équipe du lundi" [count]="team.length" [sharing]="sharing" [panelOpen]="panel !== null">
        <ds-badge slot="status" status="info">{{ team.length }} présents</ds-badge>
        @if (reconnecting) { <p slot="notice" role="status" style="margin:0;padding:10px 14px;border-radius:var(--ds-radius-md);background:var(--ds-surface-dynamic)">Connexion perdue. Nouvelle tentative…</p> }
        <div slot="shared" style="padding:24px">
          <p class="pro-muted">Présenté par Yasmine Alaoui</p>
          <h2 style="${H2};font-size:24px">Appartement 3 pièces, Malabata</h2>
          <p>Vente · 1 450 000 MAD · 92 m² · Tanger</p>
          <p class="pro-muted">Chaque participant ouvre l’annonce avec ses propres droits.</p>
          <ds-button variant="ghost">Ouvrir l’annonce</ds-button>
        </div>
        @for (name of team; track name; let i = $index) {
          <ds-participant-tile [name]="name" [label]="i ? name.split(' ')[0] : 'Vous'" [speaking]="i === 1" [muted]="i === 2" [handRaised]="i === 3" [compact]="sharing"></ds-participant-tile>
        }
        <div slot="panel">
          <ds-tabs [tabs]="tabs" [activeTab]="panel || 'suivi'" label="Panneau de la réunion"></ds-tabs>
          <div style="display:grid;gap:14px;padding:16px">
            @if (panel === 'discussion') {
              <ds-messaging-thread [messages]="messages" ariaLabel="Discussion"></ds-messaging-thread>
              <p class="pro-muted">La discussion n’est pas conservée après la réunion.</p>
              <ds-input label="Message"></ds-input><ds-button variant="marine">Envoyer</ds-button>
            } @else if (panel === 'participants') {
              @for (name of team; track name) { <div style="${ROW}"><ds-avatar [name]="name" size="sm"></ds-avatar><span>{{ name }}</span></div> }
            } @else {
              <h2 style="${H2};margin:0">Ordre du jour</h2>
              @for (a of agenda; track a.title) { <ds-checkbox [label]="a.title" [checked]="a.done"></ds-checkbox> }
              <h2 style="${H2};margin:0">Décisions</h2>
              <ds-input label="Nouvelle décision"></ds-input><ds-button variant="marine">Noter</ds-button>
            }
          </div>
        </div>
        <ds-call-control slot="controls" icon="mic" label="Micro" [pressed]="true"></ds-call-control>
        <ds-call-control slot="controls" icon="video-off" label="Caméra" [pressed]="false" tone="off"></ds-call-control>
        <ds-call-control slot="controls" icon="monitor" label="Partager" [desktopOnly]="true" [pressed]="sharing" [tone]="sharing ? 'on' : 'default'"></ds-call-control>
        <ds-call-control slot="controls" icon="hand" label="Main" [pressed]="false"></ds-call-control>
        <ds-call-control slot="controls" icon="tasks" label="Suivi" [pressed]="panel !== null" [tone]="panel ? 'on' : 'default'"></ds-call-control>
        <ds-call-control slot="controls" icon="log-out" label="Quitter" tone="leave"></ds-call-control>
      </ds-call-stage>
    </div>
  `,
})
class MeetingRoomMockComponent {
  @Input() sharing = false;
  @Input() reconnecting = false;
  @Input() panel: 'suivi' | 'participants' | 'discussion' | null = null;
  readonly team = TEAM;
  readonly agenda = AGENDA;
  readonly tabs: DsTab[] = [
    { value: 'suivi', label: 'Suivi' }, { value: 'participants', label: 'Participants' }, { value: 'discussion', label: 'Discussion' },
  ];
  readonly messages = [
    { id: 1, senderName: 'Omar Bennani', content: 'La liste des visites est dans l’agenda.', direction: 'inbound' as const, time: '09:41' },
    { id: 2, content: 'Merci, je regarde.', direction: 'outbound' as const, time: '09:42' },
  ];
}

@Component({
  selector: 'sb-meeting-report-mock',
  standalone: true,
  imports: [PageHeaderComponent, DsCardComponent, DsButtonComponent, DsBadgeComponent, DsAvatarComponent, DsEmptyStateComponent],
  template: `
    <div class="${PAGE}">
      <ds-page-header eyebrow="Atlas Meeting" eyebrowLink="/" titleBefore="Compte" titleAccent="rendu" description="Point d’équipe du lundi · aujourd’hui à 09:30">
        <ng-container slot="actions">@if (!empty) { <ds-button variant="marine">Ajouter aux Tâches</ds-button> }</ng-container>
      </ds-page-header>
      @if (empty) {
        <ds-empty-state title="Rien n’a été noté" description="Ajoutez une décision ou une action pour en garder la trace."></ds-empty-state>
      } @else {
        <ds-card><h2 style="${H2}">Décisions</h2><p>Les visites du samedi sont réparties entre Omar et Salma.</p></ds-card>
        <ds-card>
          <h2 style="${H2}">Actions</h2>
          <div style="${LINE}"><ds-avatar name="Omar Bennani" size="sm"></ds-avatar><span style="flex:1">Rappeler les acheteurs sans réponse<br><span class="pro-muted">Omar Bennani · pour le 30 décembre</span></span><ds-badge status="success">Dans les Tâches</ds-badge></div>
        </ds-card>
      }
      <ds-card>
        <h2 style="${H2}">Présences</h2>
        @for (name of team; track name) {
          <div style="${LINE}"><ds-avatar [name]="name" size="sm"></ds-avatar><span style="flex:1">{{ name }}</span>
            <ds-badge [status]="name === 'Nadia Chraibi' ? 'warning' : 'success'">{{ name === 'Nadia Chraibi' ? 'Excusée' : 'Présence confirmée' }}</ds-badge></div>
        }
      </ds-card>
    </div>
  `,
})
class MeetingReportMockComponent {
  @Input() empty = false;
  readonly team = TEAM;
}

const meta: Meta = {
  title: 'Pages/Atlas Meeting',
  parameters: { layout: 'fullscreen' },
  decorators: [
    applicationConfig({ providers: [provideAnimations(), provideRouter([])] }),
    moduleMetadata({ imports: [MeetingListMockComponent, MeetingPlanMockComponent, MeetingLobbyMockComponent, MeetingRoomMockComponent, MeetingReportMockComponent] }),
  ],
};
export default meta;

const page = (name: string, template: string): StoryObj => ({ name, render: () => ({ template: `<div style="min-height:100vh;background:var(--ds-bg);color:var(--ds-text)">${template}</div>` }) });
export const Upcoming = page('Réunions / À venir', '<sb-meeting-list-mock></sb-meeting-list-mock>');
export const Past = page('Réunions / Passées', '<sb-meeting-list-mock tab="passees"></sb-meeting-list-mock>');
export const Absences = page('Réunions / Absences', '<sb-meeting-list-mock tab="absences"></sb-meeting-list-mock>');
export const ListEmpty = page('Réunions / Vide', '<sb-meeting-list-mock state="empty"></sb-meeting-list-mock>');
export const ListLoading = page('Réunions / Chargement', '<sb-meeting-list-mock state="loading"></sb-meeting-list-mock>');
export const ListError = page('Réunions / Erreur', '<sb-meeting-list-mock state="error"></sb-meeting-list-mock>');
export const Plan = page('Planifier', '<sb-meeting-plan-mock></sb-meeting-plan-mock>');
export const Lobby = page('Entrée', '<sb-meeting-lobby-mock></sb-meeting-lobby-mock>');
export const LobbyDenied = page('Entrée / Micro et caméra refusés', '<sb-meeting-lobby-mock [denied]="true"></sb-meeting-lobby-mock>');
export const Room = page('Salle', '<sb-meeting-room-mock></sb-meeting-room-mock>');
export const RoomSharing = page('Salle / Partage', '<sb-meeting-room-mock [sharing]="true"></sb-meeting-room-mock>');
export const RoomFollowUp = page('Salle / Suivi', '<sb-meeting-room-mock panel="suivi"></sb-meeting-room-mock>');
export const RoomChat = page('Salle / Discussion', '<sb-meeting-room-mock panel="discussion"></sb-meeting-room-mock>');
export const RoomReconnecting = page('Salle / Connexion perdue', '<sb-meeting-room-mock [reconnecting]="true"></sb-meeting-room-mock>');
export const Report = page('Compte rendu', '<sb-meeting-report-mock></sb-meeting-report-mock>');
export const ReportEmpty = page('Compte rendu / Vide', '<sb-meeting-report-mock [empty]="true"></sb-meeting-report-mock>');
