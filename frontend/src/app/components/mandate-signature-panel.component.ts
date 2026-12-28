import { ChangeDetectionStrategy, Component, ElementRef, OnInit, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import {
  DsBadgeComponent,
  DsButtonComponent,
  DsCheckboxComponent,
  DsIconComponent,
  DsInputComponent,
  DsSkeletonComponent,
  DsToastService,
} from '../design-system';
import { MandateDocumentView, MandateSignatureView, OwnerMandateApiService } from '../services/mandate-api.service';
import { MarketplaceApiService } from '../services/marketplace-api.service';
import { AuthService } from '../services/auth.service';
import { agencyRoleOf } from '../services/agency-role';
import { WriteActionDirective } from '../directives/write-action.directive';
import { serverMessage } from './annonce-publication-panel.component';

/**
 * Document de mandat et signature en ligne (spec 13, UC-P7 étape 4), pour le propriétaire
 * (code reçu sur son numéro vérifié) et pour l'agence (compte et consentement). Les deux parties
 * lisent le même document figé ; la signature renvoie son empreinte, si bien qu'un document
 * modifié entre-temps est refusé. Sans le module « Signature électronique », le panneau rappelle
 * que le mandat se signe sur papier.
 */
@Component({
  selector: 'app-mandate-signature-panel',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [DatePipe, FormsModule, DsBadgeComponent, DsButtonComponent, DsCheckboxComponent, DsIconComponent, DsInputComponent, DsSkeletonComponent, WriteActionDirective],
  template: `
    <section class="msp" aria-labelledby="msp-title">
      <header class="msp-head">
        <h2 id="msp-title" class="msp-title">Document de mandat</h2>
        @if (status(); as s) {
          <ds-badge size="sm" [status]="s.completed ? 'success' : 'warning'">{{ s.completed ? 'Signé par les deux parties' : 'En attente de signature' }}</ds-badge>
        }
      </header>

      @if (loading()) {
        <ds-skeleton variant="rect" width="100%" height="240px"></ds-skeleton>
      } @else if (status(); as s) {
        @if (!s.templateValidated) {
          <p class="msp-note msp-note--warning"><ds-icon name="alert-circle" [size]="16"></ds-icon><span>Modèle en attente de validation par un juriste.</span></p>
        }

        <iframe #frame class="msp-frame" title="Document de mandat" sandbox="allow-same-origin allow-modals"></iframe>
        <div class="msp-tools">
          <ds-button variant="ghost" size="sm" (dsClick)="print()">Imprimer</ds-button>
          @if (doc(); as d) { <span class="msp-hash" [attr.title]="'Empreinte SHA-256 : ' + d.documentSha256">Empreinte {{ d.documentSha256.slice(0, 12) }}…</span> }
        </div>

        <ul class="msp-parties" role="list">
          <li><ds-icon [name]="s.ownerSignedAt ? 'check' : 'clock'" [size]="16"></ds-icon>Propriétaire : {{ s.ownerSignedAt ? 'signé le ' + (s.ownerSignedAt | date: 'd MMMM, HH:mm') : 'pas encore signé' }}</li>
          <li><ds-icon [name]="s.agencySignedAt ? 'check' : 'clock'" [size]="16"></ds-icon>Agence : {{ s.agencySignedAt ? 'signé le ' + (s.agencySignedAt | date: 'd MMMM, HH:mm') + (s.agencySignerName ? ' par ' + s.agencySignerName : '') : 'pas encore signé' }}</li>
        </ul>

        @if (s.completed) {
          <p class="msp-note">Le document signé, avec l'annexe des preuves, est joint au mandat.</p>
        } @else if (s.mode === 'PAPER') {
          <p class="msp-note">{{ side() === 'owner' ? 'Ce mandat se signe sur papier avec l’agence.' : 'La signature en ligne n’est pas activée pour votre agence : faites signer ce document sur papier, puis déclarez-le signé.' }}</p>
        } @else if (s.blockedReason === 'TEMPLATE_NOT_VALIDATED') {
          <p class="msp-note">La signature en ligne ouvrira quand le modèle aura été validé. En attendant, le mandat se signe sur papier.</p>
        } @else if (s.blockedReason === 'AGENCY_IDENTITY_MISSING') {
          @if (side() === 'owner') {
            <p class="msp-note msp-note--warning"><ds-icon name="alert-circle" [size]="16"></ds-icon><span>Le registre de commerce et l'ICE de l'agence manquent sur ce mandat. Vous pourrez signer dès que l'agence les aura indiqués.</span></p>
          } @else if (s.ownerSignedAt || s.agencySignedAt) {
            <p class="msp-note msp-note--warning"><ds-icon name="alert-circle" [size]="16"></ds-icon><span>Ce mandat a été signé par une partie sans le registre de commerce ni l'ICE de l'agence : terminez-le sur papier.</span></p>
          } @else if (canIdentify) {
            <form class="msp-identity" (ngSubmit)="saveIdentity()" novalidate>
              <p class="msp-note msp-note--warning"><ds-icon name="alert-circle" [size]="16"></ds-icon><span>Le registre de commerce et l'ICE de votre agence manquent sur ce mandat. Indiquez-les une fois : ils serviront à tous vos mandats et ne se modifient plus ici.</span></p>
              <ds-input label="Registre de commerce" name="rc" placeholder="Ex. RC 123456 Tanger" [(ngModel)]="rc"></ds-input>
              <ds-input label="ICE (15 chiffres)" name="ice" placeholder="001234567000089" [(ngModel)]="ice"></ds-input>
              <div class="msp-actions"><ds-button variant="marine" size="md" nativeType="submit" appWriteAction [loading]="busy()" [disabled]="busy() || !rc.trim() || !ice.trim()">Enregistrer</ds-button></div>
            </form>
          } @else {
            <p class="msp-note msp-note--warning"><ds-icon name="alert-circle" [size]="16"></ds-icon><span>Le registre de commerce et l'ICE de l'agence manquent sur ce mandat. Demandez à votre administrateur ou à un manager de les indiquer ici.</span></p>
          }
        } @else if (s.canSignOnline && !mySignature()) {
          @if (side() === 'owner') {
            @if (step() === 'code') {
              <ds-input label="Code reçu par {{ channel() === 'WHATSAPP' ? 'WhatsApp' : 'SMS' }}" name="code" inputmode="numeric" autocomplete="one-time-code" [(ngModel)]="code" placeholder="6 chiffres"></ds-input>
              <div class="msp-actions">
                <ds-button variant="ghost" size="sm" [disabled]="busy()" (dsClick)="sendCode()">Renvoyer le code</ds-button>
                <ds-button variant="marine" size="md" prefixIcon="check" [loading]="busy()" [disabled]="busy() || code.trim().length < 6" (dsClick)="signOwner()">Signer le mandat</ds-button>
              </div>
            } @else {
              <p class="msp-note">Après lecture, signez avec le code envoyé à votre numéro vérifié. Votre signature porte sur ce document précis.</p>
              <div class="msp-actions"><ds-button variant="marine" size="md" prefixIcon="send" [loading]="busy()" [disabled]="busy()" (dsClick)="sendCode()">Recevoir le code de signature</ds-button></div>
            }
          } @else {
            <ds-checkbox name="consent" label="J'ai lu le mandat et je l'approuve au nom de l'agence." [(ngModel)]="consent"></ds-checkbox>
            <div class="msp-actions"><ds-button variant="marine" size="md" prefixIcon="check" [loading]="busy()" [disabled]="busy() || !consent" (dsClick)="signAgency()">Signer pour l'agence</ds-button></div>
          }
        } @else if (mySignature() && !s.completed) {
          <p class="msp-note">Votre signature est enregistrée. {{ side() === 'owner' ? 'L’agence doit encore signer.' : 'Le propriétaire doit encore signer.' }}</p>
        }
        <p class="msp-legal">Signature électronique simple au sens de la loi n° 43-20 : elle identifie le signataire et enregistre son accord sur ce document. Ce n'est pas une signature électronique qualifiée.</p>
      }
    </section>
  `,
  styles: [`
    .msp { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .msp-head { display: flex; align-items: center; justify-content: space-between; gap: var(--ds-space-2); }
    .msp-title { margin: 0; font-size: var(--ds-text-base); font-weight: 600; color: var(--ds-text); }
    .msp-frame { width: 100%; height: 420px; border: 1px solid var(--ds-border); border-radius: var(--ds-radius-md); background: var(--ds-surface); }
    .msp-tools { display: flex; align-items: center; gap: var(--ds-space-3); }
    .msp-hash { font-family: var(--ds-font-mono, monospace); font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
    .msp-parties { display: flex; flex-direction: column; gap: var(--ds-space-1); margin: 0; padding: 0; list-style: none; font-size: var(--ds-text-sm); color: var(--ds-text); }
    .msp-parties li { display: flex; align-items: center; gap: var(--ds-space-2); }
    .msp-note { display: flex; gap: var(--ds-space-2); align-items: flex-start; margin: 0; font-size: var(--ds-text-sm); color: var(--ds-text-muted); }
    .msp-note--warning { color: var(--ds-warning); }
    .msp-note ds-icon { flex: none; margin-top: 2px; }
    .msp-actions { display: flex; flex-wrap: wrap; gap: var(--ds-space-2); justify-content: flex-end; }
    .msp-identity { display: flex; flex-direction: column; gap: var(--ds-space-3); }
    .msp-legal { margin: 0; font-size: var(--ds-text-xs); color: var(--ds-text-muted); }
  `],
})
export class MandateSignaturePanelComponent implements OnInit {
  readonly mandateId = input.required<number>();
  readonly side = input.required<'owner' | 'agency'>();
  /** Émis quand la seconde signature rend le mandat actif. */
  readonly completed = output<MandateSignatureView>();

  private readonly owner = inject(OwnerMandateApiService);
  private readonly agency = inject(MarketplaceApiService);
  private readonly toast = inject(DsToastService);
  private readonly frame = viewChild<ElementRef<HTMLIFrameElement>>('frame');

  readonly loading = signal(true);
  readonly busy = signal(false);
  readonly status = signal<MandateSignatureView | null>(null);
  readonly doc = signal<MandateDocumentView | null>(null);
  readonly step = signal<'start' | 'code'>('start');
  readonly channel = signal('SMS');
  readonly mySignature = computed(() => {
    const s = this.status();
    if (!s) return null;
    return this.side() === 'owner' ? s.ownerSignedAt : s.agencySignedAt;
  });
  code = '';
  consent = false;
  rc = '';
  ice = '';
  /** Comme la demande de vérification : l'administrateur ou un manager. */
  readonly canIdentify = ['ADMIN', 'MANAGER'].includes(agencyRoleOf(inject(AuthService)) ?? '');

  constructor() {
    effect(() => {
      const el = this.frame()?.nativeElement;
      const d = this.doc();
      if (el && d) el.srcdoc = d.html;
    });
  }

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    const id = this.mandateId();
    const status$: Observable<MandateSignatureView> = this.side() === 'owner' ? this.owner.mandateSignature(id) : this.agency.mandateSignature(id);
    const doc$: Observable<MandateDocumentView> = this.side() === 'owner' ? this.owner.mandateDocument(id) : this.agency.mandateDocument(id);
    status$.subscribe({
      next: s => {
        this.status.set(s);
        doc$.subscribe({
          next: d => { this.doc.set(d); this.loading.set(false); },
          error: err => { this.loading.set(false); this.toast.error(serverMessage(err, 'Document indisponible')); },
        });
      },
      error: err => { this.loading.set(false); this.toast.error(serverMessage(err, 'Signature indisponible')); },
    });
  }

  print(): void {
    const win = this.frame()?.nativeElement.contentWindow;
    if (!win) return;
    win.focus();
    win.print();
  }

  sendCode(): void {
    this.busy.set(true);
    this.owner.startMandateSignature(this.mandateId()).subscribe({
      next: r => { this.busy.set(false); this.channel.set(r.channel); this.step.set('code'); this.toast.success('Code envoyé'); },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Envoi du code impossible')); },
    });
  }

  signOwner(): void {
    const d = this.doc();
    if (!d) return;
    this.busy.set(true);
    this.owner.signMandate(this.mandateId(), this.code.trim(), d.documentSha256).subscribe({
      next: s => this.afterSign(s),
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Code incorrect')); },
    });
  }

  signAgency(): void {
    const d = this.doc();
    if (!d || !this.consent) return;
    this.busy.set(true);
    this.agency.signMandate(this.mandateId(), d.documentSha256).subscribe({
      next: s => this.afterSign(s),
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Signature impossible')); },
    });
  }

  saveIdentity(): void {
    this.busy.set(true);
    this.agency.requestVerification({ rc: this.rc.trim(), ice: this.ice }).subscribe({
      next: () => { this.busy.set(false); this.toast.success('Agence identifiée sur le mandat'); this.load(); },
      error: err => { this.busy.set(false); this.toast.error(serverMessage(err, 'Enregistrement impossible')); },
    });
  }

  private afterSign(s: MandateSignatureView): void {
    this.busy.set(false);
    this.code = '';
    this.status.set(s);
    if (s.completed) {
      this.toast.success('Mandat signé par les deux parties');
      this.completed.emit(s);
      this.load();
    } else {
      this.toast.success('Signature enregistrée');
    }
  }
}
