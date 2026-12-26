import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { serverMessage } from '../../components/annonce-publication-panel.component';
import { DsButtonComponent, DsCardComponent, DsSkeletonComponent, DsToastService, PageHeaderComponent } from '../../design-system';
import { WriteActionDirective } from '../../directives/write-action.directive';
import { CompanySheet, PeopleApiService } from '../../services/people-api.service';
import { contactName } from '../../utils/people-view';

/** Fiche d'une société et de ses contacts. */
@Component({
  selector: 'app-company-detail',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, DsButtonComponent, DsCardComponent, DsSkeletonComponent, PageHeaderComponent, WriteActionDirective],
  template: `
    <div class="pro-page ds-form-stack">
      @if (sheet(); as s) {
        <ds-page-header eyebrow="Contacts" eyebrowLink="/pro/contacts" titleBefore="Fiche de" [titleAccent]="s.company.name"></ds-page-header>
        <ds-card [pad]="true">
          <h2 class="co-title">Identité</h2>
          <form class="co-form" (ngSubmit)="save()">
            <label class="ds-field"><span class="ds-field__label">Raison sociale</span><input class="ds-field__input" name="name" maxlength="255" required [(ngModel)]="form.name" /></label>
            <label class="ds-field"><span class="ds-field__label">ICE (15 chiffres)</span><input class="ds-field__input" name="ice" inputmode="numeric" maxlength="30" [(ngModel)]="form.ice" /></label>
            <label class="ds-field"><span class="ds-field__label">Registre de commerce</span><input class="ds-field__input" name="rc" maxlength="40" [(ngModel)]="form.rcNumber" /></label>
            <div class="co-save"><ds-button appWriteAction variant="marine" size="sm" [disabled]="busy() || !form.name.trim()" (dsClick)="save()">Enregistrer</ds-button></div>
          </form>
        </ds-card>
        <ds-card [pad]="true">
          <h2 class="co-title">Contacts</h2>
          @if (s.contacts.length) {
            <ul class="co-list" aria-label="Contacts de la société">
              @for (c of s.contacts; track c.id) { <li><a [routerLink]="['/pro/contacts', c.id]">{{ name(c) }}</a></li> }
            </ul>
          } @else { <p class="pro-muted">Aucun contact. Reliez-en un depuis sa fiche.</p> }
        </ds-card>
      } @else if (failed()) {
        <ds-page-header eyebrow="Contacts" eyebrowLink="/pro/contacts" titleBefore="Société" titleAccent="introuvable"></ds-page-header>
      } @else {
        <ds-page-header eyebrow="Contacts" eyebrowLink="/pro/contacts" titleBefore="Fiche de la" titleAccent="société"></ds-page-header>
        <ds-skeleton variant="rect" height="200px"></ds-skeleton>
      }
    </div>
  `,
  styles: [`
    .co-title { margin: 0 0 var(--ds-space-3); font-size: 15px; font-weight: 700; color: var(--ds-marine); }
    .co-form { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: var(--ds-space-3); }
    .co-save { grid-column: 1 / -1; }
    .co-list { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--ds-space-3); }
  `],
})
export class CompanyDetailComponent {
  private readonly api = inject(PeopleApiService);
  private readonly toasts = inject(DsToastService);
  readonly sheet = signal<CompanySheet | null>(null);
  readonly failed = signal(false);
  readonly busy = signal(false);
  readonly name = contactName;
  form = { name: '', ice: '', rcNumber: '' };

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe((p) => {
      this.sheet.set(null);
      this.failed.set(false);
      this.api.company(Number(p.get('id'))).subscribe({
        next: (s) => { this.form = { name: s.company.name, ice: s.company.ice ?? '', rcNumber: s.company.rcNumber ?? '' }; this.sheet.set(s); },
        error: () => this.failed.set(true),
      });
    });
  }

  save(): void {
    const s = this.sheet();
    if (!s || this.busy() || !this.form.name.trim()) return;
    this.busy.set(true);
    this.api.saveCompany(s.company.id, this.form).subscribe({
      next: (company) => { this.busy.set(false); this.sheet.set({ ...s, company }); this.toasts.success('Société enregistrée'); },
      error: (err) => { this.busy.set(false); this.toasts.error(serverMessage(err, 'La société n’a pas pu être enregistrée.')); },
    });
  }
}
