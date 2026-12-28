import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { DsButtonComponent, DsCardComponent, DsInputComponent, PageHeaderComponent } from '../../design-system';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { CreatedAgency, PlatformApiService } from '../../services/platform-api.service';
import { EMAIL, FieldErrors, missingFields } from '../../utils/form-checks';

type Field = 'name' | 'city' | 'phone' | 'contactEmail' | 'adminFirstName' | 'adminLastName' | 'adminEmail';

const REQUIRED: Partial<Record<Field, string>> = {
  name: 'Indiquez le nom de l’agence.',
  city: 'Indiquez la ville.',
  adminFirstName: 'Indiquez le prénom.',
  adminLastName: 'Indiquez le nom.',
  adminEmail: 'Indiquez une adresse e-mail valide.',
};

/** Plateforme : créer une agence et inviter son premier administrateur (SF-26, EX-PLT-007). */
@Component({
  selector: 'app-plateforme-agence-nouvelle',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsCardComponent, DsInputComponent, PageHeaderComponent],
  styleUrls: ['./plateforme-table.scss'],
  template: `
    <div class="pro-page ds-form-stack">
      <ds-page-header eyebrow="Plateforme" titleBefore="Créer" titleAccent="une agence"
        description="L’agence démarre avec un essai gratuit. Son administrateur reçoit un e-mail pour choisir son mot de passe."></ds-page-header>

      @if (notice()) { <p class="pf-note" role="status">{{ notice() }}</p> }

      @if (created(); as c) {
        <ds-card [pad]="true" elevation="xs">
          <div class="pf-section" role="status">
            <h2>{{ c.name }} est créée</h2>
            @if (c.invitationSent) {
              <p>Un e-mail est parti à {{ form.adminEmail }} pour choisir son mot de passe.</p>
            } @else {
              <p>L’e-mail d’invitation à {{ form.adminEmail }} n’est pas parti. L’agence existe bien : renvoyez l’e-mail quand l’envoi fonctionne de nouveau.</p>
            }
            <div class="pf-row">
              <a class="pf-link" [routerLink]="['/plateforme/organisations', c.orgId]">Ouvrir la fiche</a>
              @if (!c.invitationSent) {
                <ds-button variant="marine" size="sm" [loading]="busy()" [disabled]="busy()" (dsClick)="resend()">Renvoyer l’e-mail</ds-button>
              }
            </div>
          </div>
        </ds-card>
        @if (error()) { <p class="pf-error" role="alert">{{ error() }}</p> }
      } @else {
        <form class="ds-form-stack" (ngSubmit)="save()" novalidate>
          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="an-agence">
              <h2 id="an-agence">Agence</h2>
              <div class="pf-filters pf-filters--top">
                <ds-input label="Nom de l’agence" name="name" [(ngModel)]="form.name" [error]="errors().name ?? null"></ds-input>
                <ds-input label="Ville" name="city" [(ngModel)]="form.city" [error]="errors().city ?? null"></ds-input>
                <ds-input label="Téléphone (facultatif)" type="tel" name="phone" [(ngModel)]="form.phone"></ds-input>
                <ds-input label="E-mail de contact (facultatif)" type="email" name="contactEmail" [(ngModel)]="form.contactEmail" [error]="errors().contactEmail ?? null"></ds-input>
              </div>
            </section>
          </ds-card>
          <ds-card [pad]="true" elevation="xs">
            <section class="pf-section" aria-labelledby="an-admin">
              <h2 id="an-admin">Premier administrateur</h2>
              <div class="pf-filters pf-filters--top">
                <ds-input label="Prénom" name="adminFirstName" [(ngModel)]="form.adminFirstName" [error]="errors().adminFirstName ?? null"></ds-input>
                <ds-input label="Nom" name="adminLastName" [(ngModel)]="form.adminLastName" [error]="errors().adminLastName ?? null"></ds-input>
                <ds-input label="E-mail de connexion" type="email" name="adminEmail" [(ngModel)]="form.adminEmail" [error]="errors().adminEmail ?? null"></ds-input>
              </div>
            </section>
          </ds-card>
          @if (error()) { <p class="pf-error" role="alert">{{ error() }}</p> }
          <div class="pf-row">
            <ds-button variant="marine" nativeType="submit" [loading]="busy()" [disabled]="busy()">Créer l’agence</ds-button>
            @if (demoId(); as demo) {
              <a class="pf-link" [routerLink]="['/pro/dossiers', demo]">Annuler</a>
            } @else {
              <a class="pf-link" [routerLink]="requestId() ? '/plateforme/demandes' : '/plateforme/organisations'">Annuler</a>
            }
          </div>
        </form>
      }
    </div>
  `,
})
export class AgenceNouvelleComponent {
  private readonly api = inject(PlatformApiService);

  readonly form: Record<Field, string> = {
    name: '', city: '', phone: '', contactEmail: '', adminFirstName: '', adminLastName: '', adminEmail: '',
  };
  readonly requestId = signal<number | null>(null);
  /** Démo gagnée d'où vient l'agence (SF-04, EX-DEM-026). */
  readonly demoId = signal<number | null>(null);
  readonly notice = signal<string | null>(null);
  readonly errors = signal<FieldErrors<Field>>({});
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  readonly created = signal<CreatedAgency | null>(null);

  constructor() {
    const query = inject(ActivatedRoute).snapshot.queryParamMap;
    const id = Number(query.get('demande'));
    const demo = Number(query.get('demo'));
    if (id > 0) this.prefill(id);
    else if (demo > 0) this.prefillFromDemo(demo);
  }

  save(): void {
    const errors = missingFields<Field>(this.form, REQUIRED, ['adminEmail']);
    const contact = this.form.contactEmail.trim();
    if (contact && !EMAIL.test(contact)) errors.contactEmail = 'Indiquez une adresse e-mail valide.';
    this.errors.set(errors);
    this.error.set(null);
    if (Object.keys(errors).length || this.busy()) return;
    this.busy.set(true);
    this.api.createAgency({ ...this.form, requestId: this.requestId(), demoDossierId: this.demoId() }).subscribe({
      next: (c) => { this.busy.set(false); this.notice.set(null); this.created.set(c); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'L’agence n’a pas pu être créée. Rien n’a été enregistré.')); },
    });
  }

  resend(): void {
    const c = this.created();
    if (!c) return;
    this.busy.set(true);
    this.error.set(null);
    this.api.sendInvitation(c.orgId, c.adminUserId).subscribe({
      next: () => { this.busy.set(false); this.created.set({ ...c, invitationSent: true }); },
      error: (err) => { this.busy.set(false); this.error.set(serverMessage(err, 'L’e-mail n’est pas parti.')); },
    });
  }

  /** Démo gagnée : nom de la personne, contact et ville ; le nom de l'agence reste à saisir. */
  private prefillFromDemo(id: number): void {
    this.api.agencyFromDemo(id).subscribe({
      next: (d) => {
        if (d.agencyOrgId) {
          this.notice.set(`L’agence de cette démo existe déjà (${d.agencyName ?? d.agencyOrgId}) : le formulaire est vide.`);
          return;
        }
        if (!d.won) {
          this.notice.set('Cette démo n’est pas gagnée : le formulaire est vide.');
          return;
        }
        this.demoId.set(d.dossierId);
        Object.assign(this.form, {
          city: d.city ?? '', phone: d.phone ?? '', contactEmail: d.email ?? '',
          adminFirstName: d.adminFirstName ?? '', adminLastName: d.adminLastName ?? '', adminEmail: d.email ?? '',
        });
        this.notice.set('Formulaire rempli avec la demande de démo. Indiquez le nom de l’agence, que la demande ne donne pas, et vérifiez avant de créer. Le profil saisi sera recopié sur la fiche de l’agence.');
      },
      error: (err) => this.notice.set(serverMessage(err, 'La demande de démo n’a pas pu être lue : remplissez le formulaire.')),
    });
  }

  private prefill(id: number): void {
    this.api.request(id).subscribe({
      next: (r) => {
        if (r.status !== 'PENDING') {
          this.notice.set('Cette demande a déjà été traitée : le formulaire est vide.');
          return;
        }
        this.requestId.set(r.id);
        Object.assign(this.form, {
          name: r.agencyName, city: r.city, phone: r.phone, contactEmail: r.email,
          adminFirstName: r.firstName, adminLastName: r.lastName, adminEmail: r.email,
        });
        this.notice.set(`Formulaire rempli avec la demande de ${r.firstName} ${r.lastName}. Vérifiez avant de créer.`);
      },
      error: (err) => this.notice.set(serverMessage(err, 'La demande n’a pas pu être lue : remplissez le formulaire.')),
    });
  }
}
