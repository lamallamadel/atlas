import { ChangeDetectorRef, Component, OnInit, input, inject } from '@angular/core';
import { DocumentApiService, DocumentResponse } from '../services/document-api.service';
import { ConfirmDeleteDialogComponent } from './confirm-delete-dialog.component';
import { DocumentPreviewDialogComponent } from './document-preview-dialog.component';
import { DocumentUploadComponent } from './document-upload.component';
import { LoadingSkeletonComponent } from './loading-skeleton.component';
import { CommonModule } from '@angular/common';
import { 
  DsButtonComponent, 
  DsIconComponent, 
  DsBadgeComponent,
  DsCardComponent,
  DsToastService,
  DsDialogService,
  DsSelectComponent,
  DsSelectOption,
  DsSwitchComponent
} from '../design-system';
import { FormsModule } from '@angular/forms';
import { DossierPieceApiService } from '../services/dossier-piece-api.service';
import { serverText } from '../utils/server-text';
import { ClientSpaceApiService } from '../services/client-space-api.service';
import { serverMessage } from './annonce-publication-panel.component';

@Component({
    selector: 'app-document-list',
    standalone: true,
    templateUrl: './document-list.component.html',
    styleUrls: ['./document-list.component.css'],
    imports: [
      CommonModule,
      DocumentUploadComponent, 
      LoadingSkeletonComponent, 
      DsButtonComponent, 
      DsIconComponent,
      DsBadgeComponent,
      DsCardComponent,
      DsSelectComponent,
      DsSwitchComponent,
      FormsModule
    ]
})
export class DocumentListComponent implements OnInit {
  private documentApiService = inject(DocumentApiService);
  private dsDialogService = inject(DsDialogService);
  private toastService = inject(DsToastService);
  private clientSpace = inject(ClientSpaceApiService);

  private pieceApi = inject(DossierPieceApiService);

  /** Document dont le partage avec le client est en cours d'enregistrement. */
  sharing: number | null = null;
  /** Pièces attendues du dossier ; vide quand son type n'en attend pas (SF-03 EX-CRM-060). */
  pieces: DsSelectOption[] = [];
  /** Document dont la pièce est en cours d'enregistrement. */
  attaching: number | null = null;

  private readonly cdr = inject(ChangeDetectorRef);
  readonly dossierId = input.required<number>();

  documents: DocumentResponse[] = [];
  loading = false;
  error: string | null = null;

  ngOnInit(): void {
    this.loadDocuments();
    this.loadPieces();
  }

  /** Sans réponse, la liste reste utilisable : seul le choix de la pièce manque. */
  private loadPieces(): void {
    const dossierId = this.dossierId();
    if (!dossierId) return;
    this.pieceApi.pieces(dossierId).subscribe({
      next: (res) => {
        this.pieces = res.pieces.map(p => ({ value: p.code, label: p.label }));
        this.cdr.markForCheck();
      },
      error: () => { this.pieces = []; this.cdr.markForCheck(); }
    });
  }

  /** Choix proposés pour un document : sa pièce reste lisible même si l'agence l'a retirée de sa liste. */
  pieceOptions(document: DocumentResponse): DsSelectOption[] {
    const options: DsSelectOption[] = [{ value: '', label: 'Aucune pièce' }, ...this.pieces];
    const code = document.pieceCode;
    return code && !this.pieces.some(p => p.value === code)
      ? [...options, { value: code, label: 'Pièce retirée de la liste', disabled: true }]
      : options;
  }

  /** Rattache le document à une pièce attendue, ou le détache. */
  setPiece(document: DocumentResponse, code: string): void {
    const pieceCode = code || null;
    if ((document.pieceCode ?? null) === pieceCode) return;
    this.attaching = document.id;
    this.documentApiService.setPiece(document.id, pieceCode).subscribe({
      next: (res) => {
        this.attaching = null;
        this.documents = this.documents.map(d => d.id === document.id ? { ...d, pieceCode: res.pieceCode ?? null } : d);
        this.toastService.success(pieceCode ? 'Document rattaché à la pièce.' : 'Document détaché de la pièce.');
        this.cdr.markForCheck();
      },
      error: (err) => {
        this.attaching = null;
        // Nouvelle liste : le choix revient à la pièce enregistrée.
        this.documents = this.documents.map(d => ({ ...d }));
        this.toastService.error(serverText(err.error?.detail, 'La pièce n’a pas pu être enregistrée.'));
        this.cdr.markForCheck();
      }
    });
  }

  loadDocuments(): void {
    const dossierId = this.dossierId();
    if (!dossierId) return;

    this.loading = true;
    this.error = null;

    this.documentApiService.listByDossier(dossierId, 0, 100)
      .subscribe({
        next: (response) => {
          this.cdr.markForCheck();
          this.documents = response.content;
          this.loading = false;
        },
        error: (err) => {
          this.cdr.markForCheck();
          this.error = 'Échec du chargement des documents';
          this.loading = false;
          console.error('Error loading documents:', err);
        }
      });
  }

  /** Montre ou cache le document dans l'espace client du dossier. */
  toggleShared(document: DocumentResponse, shared: boolean): void {
    this.sharing = document.id;
    this.clientSpace.setDocumentShared(document.id, shared).subscribe({
      next: (res) => {
        this.sharing = null;
        this.documents = this.documents.map(d => d.id === document.id ? { ...d, sharedWithClient: res.sharedWithClient } : d);
        this.toastService.success(shared ? 'Document visible dans l’espace client.' : 'Document retiré de l’espace client.');
      },
      error: (err) => {
        this.sharing = null;
        this.documents = [...this.documents];
        this.toastService.error(serverMessage(err, 'Le partage n’a pas pu être modifié.'));
      }
    });
  }

  onUploadComplete(document: DocumentResponse): void {
    this.documents = [document, ...this.documents];
  }

  previewDocument(document: DocumentResponse): void {
    if (this.documentApiService.isPreviewable(document.contentType)) {
      this.dsDialogService.open(DocumentPreviewDialogComponent, {
        width: '90vw',
        maxWidth: '1200px',
        data: { document }
      });
    } else {
      this.toastService.warning('Aperçu non disponible pour ce type de fichier');
    }
  }

  downloadDocument(doc: DocumentResponse): void {
    this.documentApiService.download(doc.id)
      .subscribe({
        next: (blob) => {
          const url = window.URL.createObjectURL(blob);
          const link = window.document.createElement('a');
          link.href = url;
          link.download = doc.fileName;
          link.click();
          window.URL.revokeObjectURL(url);
          this.toastService.success('Téléchargement démarré');
        },
        error: (err) => {
          this.toastService.error('Échec du téléchargement');
          console.error('Error downloading document:', err);
        }
      });
  }

  deleteDocument(document: DocumentResponse): void {
    const dialogRef = this.dsDialogService.open<boolean>(ConfirmDeleteDialogComponent, {
      width: '400px',
      data: {
        title: 'Supprimer le document',
        message: `Supprimer « ${document.fileName} » ? Le fichier est effacé ; le dossier et ses autres documents ne changent pas. Cette action est irréversible.`
      }
    });

    dialogRef.closed.subscribe((confirmed: boolean | undefined) => {
      if (confirmed) {
        this.documentApiService.delete(document.id)
          .subscribe({
            next: () => {
              this.documents = this.documents.filter(d => d.id !== document.id);
              this.toastService.success('Document supprimé avec succès');
            },
            error: (err) => {
              this.toastService.error('Échec de la suppression');
              console.error('Error deleting document:', err);
            }
          });
      }
    });
  }

  getFileIcon(document: DocumentResponse): string {
    return this.documentApiService.getFileIcon(document.fileName, document.contentType);
  }

  formatFileSize(bytes: number): string {
    return this.documentApiService.formatFileSize(bytes);
  }

  formatDate(dateString: string): string {
    const date = new Date(dateString);
    return date.toLocaleString('fr-FR', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit'
    });
  }

  getCategoryLabel(category?: string): string {
    if (!category) return '—';
    const labels: Record<string, string> = {
      'Contract': 'Contrat',
      'Invoice': 'Facture',
      'ID': 'Pièce d\'identité',
      'Photo': 'Photo',
      'Other': 'Autre'
    };
    return labels[category] || category;
  }

  getCategoryBadgeStatus(category?: string): any {
    if (!category) return 'neutral';
    const map: Record<string, any> = {
      'Contract': 'active',
      'Invoice': 'warning',
      'ID': 'info',
      'Photo': 'success',
      'Other': 'neutral'
    };
    return map[category] || 'neutral';
  }

  isPreviewable(document: DocumentResponse): boolean {
    return this.documentApiService.isPreviewable(document.contentType);
  }

  hasDocuments(): boolean {
    return this.documents.length > 0;
  }
}
