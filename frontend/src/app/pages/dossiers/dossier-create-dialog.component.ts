import { Component, OnInit } from '@angular/core';
import { PHONE_ERROR, phoneValidator } from '../../utils/phone';
import { FormBuilder, FormGroup, Validators, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { DialogRef } from '@angular/cdk/dialog';
import { DossierApiService, DossierCreateRequest, DossierResponse } from '../../services/dossier-api.service';
import { AnnonceApiService, AnnonceResponse } from '../../services/annonce-api.service';
import { statusLabel } from '../../utils/activity-view';
import { Observable } from 'rxjs';
import { map, startWith, debounceTime, switchMap } from 'rxjs/operators';
import { AsyncPipe, CommonModule } from '@angular/common';
import {
  DsButtonComponent,
  DsIconComponent,
  DsInputComponent,
  DsCardComponent,
  DsDialogHeaderComponent,
  DsDialogContentComponent,
  DsDialogActionsComponent
} from '../../design-system';

@Component({
    selector: 'app-dossier-create-dialog',
    standalone: true,
    templateUrl: './dossier-create-dialog.component.html',
    styleUrls: ['./dossier-create-dialog.component.scss'],
    imports: [
      CommonModule,
      FormsModule, 
      ReactiveFormsModule, 
      AsyncPipe,
      DsButtonComponent,
      DsIconComponent,
      DsInputComponent,
      DsCardComponent,
      DsDialogHeaderComponent,
      DsDialogContentComponent,
      DsDialogActionsComponent
    ]
})
export class DossierCreateDialogComponent implements OnInit {
  readonly statusLabel = statusLabel;
  dossierForm!: FormGroup;
  submitting = false;
  error: string | null = null;
  validationErrors: { [key: string]: string } = {};
  duplicates: DossierResponse[] = [];
  checkingDuplicates = false;
  filteredAnnonces!: Observable<AnnonceResponse[]>;
  annonceSearchControl = this.fb.control('');
  showAnnonceSuggestions = false;

  constructor(
    private fb: FormBuilder,
    private dossierApiService: DossierApiService,
    private annonceApiService: AnnonceApiService,
    private dialogRef: DialogRef<any>
  ) {}

  ngOnInit(): void {
    this.initForm();
    this.setupAnnonceAutocomplete();
  }

  initForm(): void {
    this.dossierForm = this.fb.group({
      leadName: ['', [Validators.maxLength(255)]],
      leadPhone: ['', [
        Validators.maxLength(50),
        phoneValidator
      ]],
      leadEmail: ['', [Validators.maxLength(255), Validators.email]],
      leadSource: ['', [Validators.maxLength(255)]],
      annonceId: [null]
    });
  }

  setupAnnonceAutocomplete(): void {
    this.filteredAnnonces = this.annonceSearchControl.valueChanges.pipe(
      startWith(''),
      debounceTime(300),
      switchMap(value => {
        const searchTerm = typeof value === 'string' ? value : '';
        if (!searchTerm || searchTerm.trim().length === 0) {
          return this.annonceApiService.list({ size: 20 }).pipe(
            map(page => page.content)
          );
        }
        return this.annonceApiService.list({ q: searchTerm, size: 20 }).pipe(
          map(page => page.content)
        );
      })
    );
  }

  displayAnnonceFn(annonce: AnnonceResponse | null): string {
    if (!annonce) return '';
    const title = annonce.title || 'Sans titre';
    const city = annonce.city || 'Ville inconnue';
    const price = annonce.price ? `${annonce.price}` : 'Prix non défini';
    const currency = annonce.currency || '';
    const status = annonce.status || '';
    return `${title} - ${city} - ${price} ${currency} (${status})`;
  }

  onAnnonceSelected(annonce: AnnonceResponse): void {
    this.dossierForm.patchValue({ annonceId: annonce.id });
    this.annonceSearchControl.setValue(this.displayAnnonceFn(annonce), { emitEvent: false });
    this.showAnnonceSuggestions = false;
  }

  onAnnonceInputBlur(): void {
    setTimeout(() => { this.showAnnonceSuggestions = false; }, 150);
  }

  onAnnonceIdDirectInput(event: Event): void {
    const input = event.target as HTMLInputElement;
    const value = input.value;
    this.dossierForm.patchValue({ annonceId: value ? Number(value) : null });
    this.annonceSearchControl.setValue('', { emitEvent: false });
  }

  /**
   * Dossiers ouverts de même téléphone ou de même e-mail, montrés avant d'enregistrer (SF-31,
   * EX-QDD-012) : l'agent ouvre l'existant ou continue.
   */
  onPhoneBlur(): void {
    this.refreshDuplicates();
  }

  onEmailBlur(): void {
    this.refreshDuplicates();
  }

  refreshDuplicates(): void {
    const phone = (this.dossierForm.get('leadPhone')?.value || '').trim();
    const email = this.dossierForm.get('leadEmail')?.valid ? (this.dossierForm.get('leadEmail')?.value || '').trim() : '';
    if (!phone && !email) {
      this.duplicates = [];
      return;
    }
    this.checkDuplicates(phone, email);
  }

  checkDuplicates(phone: string, email = ''): void {
    this.checkingDuplicates = true;
    this.dossierApiService.checkDuplicates(phone, email).subscribe({
      next: (duplicates) => {
        this.duplicates = duplicates;
        this.checkingDuplicates = false;
      },
      error: (err) => {
        console.error('Error checking duplicates:', err);
        this.checkingDuplicates = false;
      }
    });
  }

  onSubmit(): void {
    if (this.dossierForm.invalid) {
      this.markFormGroupTouched(this.dossierForm);
      return;
    }

    this.submitting = true;
    this.error = null;
    this.validationErrors = {};

    const formValue = this.dossierForm.value;
    const request: DossierCreateRequest = {
      leadName: formValue.leadName || undefined,
      leadPhone: formValue.leadPhone || undefined,
      leadEmail: formValue.leadEmail?.trim() || undefined,
      leadSource: formValue.leadSource || undefined,
      annonceId: formValue.annonceId !== null && formValue.annonceId !== '' ? formValue.annonceId : undefined
    };

    this.dossierApiService.create(request).subscribe({
      next: (dossier) => {
        this.submitting = false;
        this.dialogRef.close(dossier);
      },
      error: (err) => {
        this.submitting = false;
        this.handleError(err);
      }
    });
  }

  handleError(err: { status?: number; error?: { errors?: { field?: string; message?: string; defaultMessage?: string }[]; message?: string } }): void {
    console.error('Error submitting dossier:', err);
    
    if (err.status === 400 && err.error && err.error.errors) {
      this.validationErrors = {};
      err.error.errors.forEach((error: { field?: string; message?: string; defaultMessage?: string }) => {
        const field = error.field || 'general';
        this.validationErrors[field] = error.message || error.defaultMessage || 'Valeur invalide';
      });
      this.error = 'Veuillez corriger les erreurs de validation ci-dessous.';
    } else if (err.error && err.error.message) {
      this.error = err.error.message;
    } else {
      this.error = 'Échec de la création du dossier. Veuillez réessayer.';
    }
  }

  onCancel(): void {
    this.dialogRef.close();
  }

  openExistingDossier(dossierId: number): void {
    this.dialogRef.close({ openExisting: dossierId });
  }

  markFormGroupTouched(formGroup: FormGroup): void {
    Object.keys(formGroup.controls).forEach(key => {
      const control = formGroup.get(key);
      control?.markAsTouched();
    });
  }

  getFieldError(fieldName: string): string | null {
    const control = this.dossierForm.get(fieldName);
    
    if (this.validationErrors[fieldName]) {
      return this.validationErrors[fieldName];
    }

    if (control && control.touched && control.invalid) {
      if (control.errors?.['required']) {
        return `${this.getFieldLabel(fieldName)} est requis`;
      }
      if (control.errors?.['maxlength']) {
        const maxLength = control.errors['maxlength'].requiredLength;
        return `${this.getFieldLabel(fieldName)} ne doit pas dépasser ${maxLength} caractères`;
      }
      if (control.errors?.['phone']) {
        return PHONE_ERROR;
      }
      if (control.errors?.['email']) {
        return 'Adresse e-mail non reconnue';
      }
    }

    return null;
  }

  getFieldLabel(fieldName: string): string {
    const labels: { [key: string]: string } = {
      leadName: 'Nom du prospect',
      leadPhone: 'Téléphone du prospect',
      leadEmail: 'E-mail du prospect',
      leadSource: 'Source du prospect',
      annonceId: 'ID annonce'
    };
    return labels[fieldName] || fieldName;
  }

  isFieldInvalid(fieldName: string): boolean {
    const control = this.dossierForm.get(fieldName);
    return !!(control && control.touched && (control.invalid || this.validationErrors[fieldName]));
  }
}
