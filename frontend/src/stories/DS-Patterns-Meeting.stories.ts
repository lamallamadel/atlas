import type { Meta, StoryObj } from '@storybook/angular';
import { CallControlComponent } from '../app/design-system/patterns/call-control/call-control.component';
import { CallStageComponent } from '../app/design-system/patterns/call-stage/call-stage.component';
import { ParticipantTileComponent } from '../app/design-system/patterns/participant-tile/participant-tile.component';
import { DsBadgeComponent } from '../app/design-system/primitives/ds-badge/ds-badge.component';

const imports = [CallControlComponent, CallStageComponent, ParticipantTileComponent, DsBadgeComponent];
const story = (name: string, template: string): StoryObj => ({ name, render: () => ({ moduleMetadata: { imports }, template }) });

const CONTROLS = `
  <ds-call-control slot="controls" icon="mic" label="Micro" [pressed]="true"></ds-call-control>
  <ds-call-control slot="controls" icon="video-off" label="Caméra" [pressed]="false" tone="off"></ds-call-control>
  <ds-call-control slot="controls" icon="hand" label="Main" [pressed]="false"></ds-call-control>
  <ds-call-control slot="controls" icon="log-out" label="Quitter" tone="leave"></ds-call-control>`;

const tiles = (compact: boolean) => `
  <ds-participant-tile name="Yasmine Alaoui" label="Vous" [compact]="${compact}"></ds-participant-tile>
  <ds-participant-tile name="Omar Bennani" label="Omar" [speaking]="true" [compact]="${compact}"></ds-participant-tile>
  <ds-participant-tile name="Salma Idrissi" label="Salma" [muted]="true" [compact]="${compact}"></ds-participant-tile>
  <ds-participant-tile name="Mehdi Tazi" label="Mehdi" [handRaised]="true" [compact]="${compact}"></ds-participant-tile>`;

const stage = (attributes: string, slots = '', compact = false) => `
  <div style="height:640px">
    <ds-call-stage title="Point d’équipe du lundi" [count]="4" ${attributes}>
      <ds-badge slot="status" status="info">4 présents</ds-badge>
      ${slots}${tiles(compact)}${CONTROLS}
    </ds-call-stage>
  </div>`;

const row = (theme: string, content: string) =>
  `<div data-theme="${theme}" style="display:flex;flex-wrap:wrap;gap:8px;padding:24px;background:var(--ds-bg)">${content}</div>`;

const ALL_CONTROLS = `
  <ds-call-control icon="mic" label="Micro" [pressed]="true"></ds-call-control>
  <ds-call-control icon="mic-off" label="Micro" [pressed]="false" tone="off"></ds-call-control>
  <ds-call-control icon="hand" label="Main" [pressed]="true" tone="on"></ds-call-control>
  <ds-call-control icon="video" label="Caméra" [disabled]="true"></ds-call-control>
  <ds-call-control icon="log-out" label="Quitter" tone="leave"></ds-call-control>`;

const tile = (inputs: string) => `
  <div role="list" aria-label="Participants" data-theme="dark" style="width:260px;height:180px;padding:16px;background:var(--ds-bg)">
    <ds-participant-tile name="Omar Bennani" ${inputs}></ds-participant-tile>
  </div>`;

export const ControlsDark = story('CallControl / Salle, tous les états', row('dark', ALL_CONTROLS));
export const ControlsLight = story('CallControl / Entrée, thème clair', row('light', ALL_CONTROLS));
export const TileDefault = story('ParticipantTile / Caméra coupée', tile(''));
export const TileSpeaking = story('ParticipantTile / Parle', tile('[speaking]="true"'));
export const TileMuted = story('ParticipantTile / Micro coupé', tile('[muted]="true"'));
export const TileHand = story('ParticipantTile / Main levée', tile('[handRaised]="true"'));
export const TileCompact = story('ParticipantTile / Petite, à côté d’un partage', tile('[compact]="true"'));
export const StageGrid = story('CallStage / Vignettes', stage(''));
export const StageSharing = story('CallStage / Partage',
  stage('[sharing]="true"', '<div slot="shared" style="padding:24px">Écran ou élément partagé</div>', true));
export const StagePanel = story('CallStage / Panneau ouvert',
  stage('[panelOpen]="true"', '<div slot="panel" style="padding:16px">Suivi, participants ou discussion</div>'));

export default {
  title: 'Design System/Patterns/Meeting',
  tags: ['autodocs'],
} as Meta;
