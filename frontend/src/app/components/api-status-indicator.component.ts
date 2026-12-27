import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, OnDestroy, inject } from '@angular/core';
import { PingService } from '../services/ping.service';
import { Subject, takeUntil } from 'rxjs';
import { CdkConnectedOverlay, CdkOverlayOrigin, ConnectedPosition, Overlay } from '@angular/cdk/overlay';
import { CommonModule, DatePipe } from '@angular/common';
import { 
  DsButtonComponent, 
  DsIconComponent, 
  DsCardComponent
} from '../design-system';

@Component({
    selector: 'app-api-status-indicator',
    standalone: true,
    templateUrl: './api-status-indicator.component.html',
    styleUrls: ['./api-status-indicator.component.scss'],
    imports: [
      CommonModule,
      CdkConnectedOverlay, 
      CdkOverlayOrigin, 
      DsButtonComponent, 
      DsIconComponent, 
      DsCardComponent,
      DatePipe
    ]
})
export class ApiStatusIndicatorComponent implements OnInit, OnDestroy {
  private readonly overlay = inject(Overlay);

  private destroy$ = new Subject<void>();

  statusMenuOpen = false;
  readonly statusMenuScrollStrategy = this.overlay.scrollStrategies.reposition();
  readonly statusMenuPositions: ConnectedPosition[] = [
    { originX: 'start', originY: 'bottom', overlayX: 'start', overlayY: 'top', offsetY: 6 },
    { originX: 'start', originY: 'top', overlayX: 'start', overlayY: 'bottom', offsetY: -6 },
  ];
  
  apiStatus: 'checking' | 'connected' | 'disconnected' = 'checking';
  lastChecked: Date | null = null;
  private serverDown = false;

  constructor(private pingService: PingService) { }

  ngOnInit(): void {
    this.checkApiConnection();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  toggleStatusMenu(): void {
    this.statusMenuOpen = !this.statusMenuOpen;
  }

  closeStatusMenu(): void {
    this.statusMenuOpen = false;
  }

  checkApiConnection(): void {
    this.closeStatusMenu();
    this.apiStatus = 'checking';

    this.pingService.ping()
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: () => {
          this.apiStatus = 'connected';
          this.lastChecked = new Date();
        },
        error: (err: HttpErrorResponse) => {
          // Une réponse, même un refus (trop de demandes), prouve que le serveur est joint.
          this.apiStatus = err.status > 0 && err.status < 500 ? 'connected' : 'disconnected';
          this.serverDown = err.status >= 500;
          this.lastChecked = new Date();
        }
      });
  }

  getStatusText(): string {
    switch (this.apiStatus) {
      case 'connected':
        return 'En ligne';
      case 'disconnected':
        return this.serverDown ? 'Atlas ne répond pas : modifications non enregistrées' : 'Hors ligne : modifications non enregistrées';
      case 'checking':
        return 'Vérification…';
      default:
        return '';
    }
  }

  getTooltipText(): string {
    if (this.lastChecked) {
      return `Dernière vérification : ${this.lastChecked.toLocaleString('fr-FR')}`;
    }
    return 'Vérification de la connexion au serveur';
  }

  getStatusClass(): string {
    return `status-${this.apiStatus}`;
  }

  statusMenuIcon(): string {
    switch (this.apiStatus) {
      case 'connected':
        return 'check';
      case 'disconnected':
        return 'info';
      default:
        return 'refresh';
    }
  }
}
