import { Component, input, output, inject, signal, computed } from '@angular/core';
import { HttpEventType } from '@angular/common/http';
import { DocumentApiService, DocumentCategory, DocumentResponse } from '../services/document-api.service';
import { WriteActionDirective } from '../directives/write-action.directive';
import { serverText } from '../utils/server-text';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import { 
  DsButtonComponent, 
  DsIconComponent, 
  DsSelectComponent, 
  DsSelectOption,
  DsSkeletonComponent,
  DsProgressBarComponent,
  DsToastService
} from '../design-system';

export interface UploadProgress {
  file: File;
  progress: number;
  uploading: boolean;
  completed: boolean;
  error: string | null;
  response?: DocumentResponse;
}

@Component({
    selector: 'app-document-upload',
    standalone: true,
    templateUrl: './document-upload.component.html',
    styleUrls: ['./document-upload.component.css'],
    imports: [
      CommonModule,
      FormsModule, 
      WriteActionDirective,
      DsButtonComponent,
      DsIconComponent,
      DsSelectComponent,
      DsSkeletonComponent,
      DsProgressBarComponent
    ]
})
export class DocumentUploadComponent {
  private documentApiService = inject(DocumentApiService);
  private toastService = inject(DsToastService);

  readonly dossierId = input.required<number>();
  /** Pièces attendues du dossier ; vide quand son type n'en attend pas (SF-03 EX-CRM-060). */
  readonly pieces = input<DsSelectOption[]>([]);
  readonly uploadComplete = output<DocumentResponse>();

  readonly selectedFiles = signal<File[]>([]);
  uploadProgressMap = signal<Map<string, UploadProgress>>(new Map());
  isDragging = false;
  selectedCategory: DocumentCategory = DocumentCategory.OTHER;
  /** Pièce à laquelle les fichiers envoyés répondent ; vide : aucune. */
  selectedPiece = '';
  readonly pieceOptions = computed<DsSelectOption[]>(() => [{ value: '', label: 'Aucune pièce' }, ...this.pieces()]);

  readonly categories: DsSelectOption[] = [
    { value: 'ID', label: 'Pièce d\'identité' },
    { value: 'Contract', label: 'Contrat / Offre' },
    { value: 'Invoice', label: 'Justificatif / Facture' },
    { value: 'Photo', label: 'Photo de bien' },
    { value: 'Other', label: 'Autre' }
  ];

  isUploading = computed(() => {
    return Array.from(this.uploadProgressMap().values()).some(p => p.uploading);
  });

  hasSelectedFiles = computed(() => this.selectedFiles().length > 0);

  getUploadProgressArray = computed(() => {
    return Array.from(this.uploadProgressMap().values());
  });

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.addFiles(input.files ?? []);
    // Le même fichier, retiré puis choisi de nouveau, doit revenir dans la liste.
    input.value = '';
  }

  private addFiles(files: FileList | File[]): void {
    const added = Array.from(files);
    this.selectedFiles.update(list => [...list, ...added]);
  }

  removeFile(index: number): void {
    this.selectedFiles.update(list => list.filter((_, i) => i !== index));
  }

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging = true;
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging = false;
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragging = false;

    if (event.dataTransfer?.files) {
      this.addFiles(event.dataTransfer.files);
    }
  }

  uploadFiles(): void {
    const filesToUpload = this.selectedFiles();
    this.selectedFiles.set([]);
    // Une pièce que l'agence vient de retirer de sa liste ne part pas avec l'envoi.
    const pieceCode = this.pieces().some(p => p.value === this.selectedPiece) ? this.selectedPiece : null;

    filesToUpload.forEach(file => {
      const progressKey = `${file.name}-${file.size}-${Date.now()}`;
      const progress: UploadProgress = {
        file,
        progress: 0,
        uploading: true,
        completed: false,
        error: null
      };

      this.updateProgress(progressKey, progress);

      this.documentApiService.upload(this.dossierId(), file, this.selectedCategory, pieceCode)
        .subscribe({
          next: (event) => {
            if (event.type === HttpEventType.UploadProgress) {
              const currentProgress = Math.round((100 * event.loaded) / (event.total || 100));
              this.updateProgress(progressKey, { ...progress, progress: currentProgress });
            } else if (event.type === HttpEventType.Response) {
              const response = event.body as DocumentResponse;
              this.updateProgress(progressKey, { 
                ...progress, 
                progress: 100, 
                uploading: false, 
                completed: true, 
                response 
              });
              this.uploadComplete.emit(response);
              this.toastService.success(`Document "${file.name}" ajouté`);
            }
          },
          error: (err) => {
            this.updateProgress(progressKey, { 
              ...progress, 
              uploading: false, 
              error: serverText(err.error?.detail, 'L’envoi a échoué. Réessayez dans un instant.') 
            });
            this.toastService.error(`« ${file.name} » n’a pas pu être envoyé`);
          }
        });
    });
  }

  private updateProgress(key: string, progress: UploadProgress): void {
    const map = new Map(this.uploadProgressMap());
    map.set(key, progress);
    this.uploadProgressMap.set(map);
  }

  formatFileSize(bytes: number): string {
    return this.documentApiService.formatFileSize(bytes);
  }
}
