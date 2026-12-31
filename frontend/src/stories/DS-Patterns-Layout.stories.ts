import type { Meta, StoryObj } from '@storybook/angular';
import { CommonModule } from '@angular/common';
import { PageHeaderComponent }  from '../app/design-system/patterns/page-header/page-header.component';
import { KpiCardComponent }     from '../app/design-system/patterns/kpi-card/kpi-card.component';
import { DsButtonComponent }    from '../app/design-system/primitives/ds-button/ds-button.component';
import { FilterBarComponent }   from '../app/design-system/patterns/filter-bar/filter-bar.component';
import { StageStepperComponent } from '../app/design-system/patterns/stage-stepper/stage-stepper.component';
import { DsChoiceCardsComponent } from '../app/design-system/patterns/choice-cards/choice-cards.component';
import { DsGaugeComponent }       from '../app/design-system/patterns/gauge/gauge.component';
import { DsFactDirective, DsFactListComponent } from '../app/design-system/patterns/fact-list/fact-list.component';

/* ═══════════════════════════════════════
   PAGE HEADER
   ═══════════════════════════════════════ */
export const PageHeaderDefault: StoryObj = {
  name: 'PageHeader / Default',
  render: () => ({
    moduleMetadata: { imports: [PageHeaderComponent] },
    template: `<div style="padding:32px;background:var(--ds-bg)">
      <ds-page-header
        eyebrow="CRM Immobilier"
        titleBefore="Tableau de"
        titleAccent="bord"
        description="Vue synthétique de votre activité commerciale">
      </ds-page-header>
    </div>`,
  }),
};

export const PageHeaderWithActions: StoryObj = {
  name: 'PageHeader / With Actions',
  render: () => ({
    moduleMetadata: { imports: [PageHeaderComponent, DsButtonComponent] },
    template: `<div style="padding:32px;background:var(--ds-bg)">
      <ds-page-header
        eyebrow="Dossiers"
        titleBefore="Pipeline"
        titleAccent="commercial"
        description="137 dossiers actifs · 12 relances en attente">
        <ds-button slot="actions" size="sm" variant="secondary">Exporter</ds-button>
        <ds-button slot="actions" size="sm">Nouveau dossier</ds-button>
      </ds-page-header>
    </div>`,
  }),
};

export const PageHeaderCompact: StoryObj = {
  name: 'PageHeader / Compact',
  render: () => ({
    moduleMetadata: { imports: [PageHeaderComponent] },
    template: `<div style="padding:16px;background:var(--ds-surface);border-bottom:1px solid var(--ds-divider)">
      <ds-page-header titleBefore="Dossier #1042" [compact]="true"></ds-page-header>
    </div>`,
  }),
};

/* ═══════════════════════════════════════
   KPI CARDS
   ═══════════════════════════════════════ */
export const KpiCardsRow: StoryObj = {
  name: 'KpiCard / Dashboard row',
  render: () => ({
    moduleMetadata: { imports: [CommonModule, KpiCardComponent] },
    template: `
      <div style="display:grid;grid-template-columns:repeat(4,1fr);gap:16px;padding:32px;background:var(--ds-bg)">
        <ds-kpi-card value="137" label="Dossiers actifs" delta="+14 ce mois" trend="up" [sparkline]="[80,90,85,110,125,130,137]"></ds-kpi-card>
        <ds-kpi-card value="12" label="Relances en attente" delta="-3 vs hier" trend="down" valueColor="var(--ds-warning)"></ds-kpi-card>
        <ds-kpi-card value="8" label="RDV cette semaine" delta="→ stable" trend="flat"></ds-kpi-card>
        <ds-kpi-card value="4.2 M€" label="Volume signé" delta="+18%" trend="up" valueColor="var(--ds-success)"></ds-kpi-card>
      </div>`,
  }),
};

export const KpiCardLoading: StoryObj = {
  name: 'KpiCard / Loading',
  render: () => ({
    moduleMetadata: { imports: [KpiCardComponent] },
    template: `
      <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:16px;padding:32px;background:var(--ds-bg)">
        <ds-kpi-card [loading]="true" label="Chargement..."></ds-kpi-card>
        <ds-kpi-card [loading]="true" label="Chargement..."></ds-kpi-card>
        <ds-kpi-card [loading]="true" label="Chargement..."></ds-kpi-card>
      </div>`,
  }),
};

/* ═══════════════════════════════════════
   STAGE STEPPER
   ═══════════════════════════════════════ */
export const StageStepperStory: StoryObj = {
  name: 'StageStepper / CRM pipeline',
  render: () => ({
    moduleMetadata: { imports: [StageStepperComponent] },
    template: `
      <div style="padding:32px;background:var(--ds-bg)">
        <ds-stage-stepper [stages]="stages" [activeStage]="'appointment'"></ds-stage-stepper>
      </div>`,
    props: {
      stages: [
        { id: 'new',          label: 'Nouveau',       status: 'done' },
        { id: 'qualifying',   label: 'Qualification', status: 'done' },
        { id: 'qualified',    label: 'Qualifié',      status: 'done' },
        { id: 'appointment',  label: 'RDV',           status: 'active' },
        { id: 'won',          label: 'Gagné',         status: 'pending' },
      ],
    },
  }),
};

/* ═══════════════════════════════════════
   FILTER BAR
   ═══════════════════════════════════════ */
export const FilterBarStory: StoryObj = {
  name: 'FilterBar / Multi-select',
  render: () => ({
    moduleMetadata: { imports: [FilterBarComponent] },
    template: `
      <div style="padding:32px;background:var(--ds-bg)">
        <ds-filter-bar [filters]="filters" [activeFilters]="['acheteur']"></ds-filter-bar>
      </div>`,
    props: {
      filters: [
        { id: 'all',       label: 'Tous',      count: 137 },
        { id: 'acheteur',  label: 'Acheteurs', count: 89 },
        { id: 'locataire', label: 'Locataires',count: 34 },
        { id: 'vendeur',   label: 'Vendeurs',  count: 14 },
      ],
    },
  }),
};

/* meta required by Storybook */
export default {
  title: 'Design System/Patterns/Layout & Data',
  tags: ['autodocs'],
} as Meta;

/* ═══════════════════════════════════════
   CHOICE CARDS
   ═══════════════════════════════════════ */
export const ChoiceCardsStory: StoryObj = {
  name: 'ChoiceCards / Canal d’une campagne',
  render: () => ({
    moduleMetadata: { imports: [DsChoiceCardsComponent] },
    template: `<div style="padding:32px;background:var(--ds-bg);max-width:720px;display:grid;gap:24px">
      <ds-choice-cards legend="Canal" name="story-channel" [choices]="choices" [value]="value" (valueChange)="value = $event"></ds-choice-cards>
      <ds-choice-cards legend="Canal" name="story-channel-error" [choices]="choices" error="Choisissez le canal de la campagne."></ds-choice-cards>
    </div>`,
    props: {
      value: 'EVENT',
      choices: [
        { value: 'EVENT', label: 'Salon ou événement', description: 'Salon, portes ouvertes, journée de lancement' },
        { value: 'SOCIAL_MEDIA', label: 'Réseaux sociaux', description: 'Publications et annonces sur les réseaux' },
        { value: 'PORTAL', label: 'Portail d’annonces', description: 'Annonces diffusées sur les portails immobiliers' },
        { value: 'ADVERTISING', label: 'Publicité', description: 'Affichage, presse, radio, annonces payantes' },
      ],
    },
  }),
};

/* ═══════════════════════════════════════
   GAUGE
   ═══════════════════════════════════════ */
export const GaugeStory: StoryObj = {
  name: 'Gauge / Objectif, accords, quota',
  render: () => ({
    moduleMetadata: { imports: [DsGaugeComponent] },
    template: `<div style="padding:32px;background:var(--ds-bg);max-width:420px;display:grid;gap:24px">
      <ds-gauge label="Objectif : 40 leads" value="24 sur 40 · 60 %" [percent]="60" hint="Il en manque 16."></ds-gauge>
      <ds-gauge label="Accord confirmé pour recevoir des propositions" value="10 sur 12 contacts" [percent]="83" variant="success"></ds-gauge>
      <ds-gauge label="Messages inclus utilisés" value="492 sur 600" [percent]="82" variant="warning" hint="80 % des messages inclus utilisés."></ds-gauge>
      <ds-gauge label="Messages inclus utilisés" value="600 sur 600" [percent]="100" variant="error"></ds-gauge>
    </div>`,
  }),
};

/* ═══════════════════════════════════════
   FACT LIST
   ═══════════════════════════════════════ */
export const FactListStory: StoryObj = {
  name: 'FactList / Récapitulatif',
  render: () => ({
    moduleMetadata: { imports: [DsFactListComponent, DsFactDirective] },
    template: `<div style="padding:32px;background:var(--ds-bg);max-width:420px;display:grid;gap:24px">
      <ds-fact-list>
        <ng-template dsFact="Budget">18 000 MAD</ng-template>
        <ng-template dsFact="Coût par lead">750 MAD</ng-template>
        <ng-template dsFact="Période">du 01/12/2026 au 31/01/2027</ng-template>
      </ds-fact-list>
      <ds-fact-list [stacked]="true">
        <ng-template dsFact="Le plus de leads">Salon ou événement, 62 leads</ng-template>
        <ng-template dsFact="Meilleur taux de leads gagnés">Recommandation, 33 %</ng-template>
      </ds-fact-list>
    </div>`,
  }),
};
