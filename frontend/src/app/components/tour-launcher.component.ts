/**
 * TourLauncherComponent — Menu flottant de démarrage des 3 tours guidés.
 *
 * Usage (ex. dans DashboardComponent) :
 *   <app-tour-launcher></app-tour-launcher>
 */
import { Component, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { NavigationEnd, Router } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { filter, map, startWith } from 'rxjs';
import { GuidedTourService } from '../services/guided-tour.service';

interface TourMeta {
  id: 'dashboard-welcome' | 'pipeline-dossiers' | 'messagerie-multicanal';
  icon: string;
  label: string;
  desc: string;
  mins: number;
}

const TOURS: TourMeta[] = [
  { id: 'dashboard-welcome',     icon: '🗺️', label: 'Accueil',            desc: 'KPIs, pipeline et navigation',          mins: 3 },
  { id: 'pipeline-dossiers',     icon: '📁', label: 'Dossiers & Pipeline', desc: 'Créer et piloter vos dossiers',         mins: 4 },
  { id: 'messagerie-multicanal', icon: '💬', label: 'Messagerie',          desc: 'WhatsApp, Email et SMS unifiés',        mins: 3 },
];

@Component({
  selector: 'app-tour-launcher',
  standalone: true,
  imports: [CommonModule],
  template: `
    @if (visible()) {
    <div class="tl">
      <button class="tl__trigger" (click)="open = !open" [attr.aria-expanded]="open"
        aria-label="Guides interactifs" title="Guides interactifs">
        <span class="tl__trigger-icon" aria-hidden="true">🧭</span>
        @if (!allDone) { <span class="tl__badge" aria-label="{{ remaining }} tours restants">{{ remaining }}</span> }
      </button>

      @if (open) {
        <div class="tl__panel" role="dialog" aria-label="Guides interactifs">
          <div class="tl__header">
            <span class="tl__title">Guides interactifs</span>
            <button class="tl__close" (click)="open = false" aria-label="Fermer">✕</button>
          </div>
          <div class="tl__list">
            @for (t of tours; track t.id) {
              <div class="tl__item" [class.tl__item--done]="guidedTour.isCompleted(t.id)">
                <div class="tl__item-icon" aria-hidden="true">{{ t.icon }}</div>
                <div class="tl__item-body">
                  <div class="tl__item-label">{{ t.label }}</div>
                  <div class="tl__item-desc">{{ t.desc }} · {{ t.mins }} min</div>
                </div>
                <button class="tl__item-btn"
                  (click)="launch(t.id)"
                  [attr.aria-label]="'Démarrer le tour ' + t.label">
                  @if (guidedTour.isCompleted(t.id)) { ↺ } @else { ▶ }
                </button>
              </div>
            }
          </div>
          <div class="tl__footer">
            <button class="tl__reset" (click)="resetAll()">Réinitialiser tous les tours</button>
          </div>
        </div>
      }
    </div>
    }
  `,
  styles: [`
    /* au-dessus du bouton de l'assistant IA (bas droite, 52 px) */
    .tl { position: fixed; bottom: 88px; right: 26px; z-index: 9000; font-family: var(--ds-font-body); }
    /* Au-dessus de la barre du bas et du bouton de l'assistant sur mobile. */
    @media (max-width: 767px) { .tl { bottom: calc(64px + 80px + env(safe-area-inset-bottom)); right: 20px; } }
    .tl__trigger {
      width: 48px; height: 48px; border-radius: 50%;
      background: var(--ds-marine); color: var(--ds-text-inverse); border: none; cursor: pointer;
      font-size: 20px; display: flex; align-items: center; justify-content: center;
      box-shadow: var(--ds-shadow-lg);
      transition: transform 150ms, box-shadow 150ms; position: relative;
    }
    .tl__trigger:hover { transform: scale(1.08); box-shadow: var(--ds-shadow-xl); }
    .tl__badge {
      position: absolute; top: -4px; right: -4px;
      width: 18px; height: 18px; border-radius: 50%;
      background: var(--ds-primary); color: var(--ds-text-inverse);
      font-size: 10px; font-weight: 700;
      display: flex; align-items: center; justify-content: center;
      border: 2px solid var(--ds-surface);
    }
    .tl__panel {
      position: absolute; bottom: 60px; right: 0; width: 320px;
      background: var(--ds-surface); border: 1px solid var(--ds-divider);
      border-radius: var(--ds-radius-lg, 12px);
      box-shadow: var(--ds-shadow-xl); overflow: hidden;
    }
    .tl__header {
      display: flex; align-items: center; justify-content: space-between;
      padding: 14px 16px; border-bottom: 1px solid var(--ds-divider);
      background: var(--ds-marine); color: #fff;
    }
    .tl__title { font-size: 13px; font-weight: 700; }
    .tl__close {
      background: none; border: none;
      color: color-mix(in srgb, var(--ds-text-inverse) 72%, transparent);
      cursor: pointer; font-size: 14px; padding: 0;
    }
    .tl__close:hover { color: var(--ds-text-inverse); }
    .tl__list { display: flex; flex-direction: column; }
    .tl__item {
      display: flex; align-items: center; gap: 12px;
      padding: 14px 16px; border-bottom: 1px solid var(--ds-surface-offset);
      transition: background 100ms;
    }
    .tl__item:hover { background: var(--ds-surface-offset); }
    .tl__item.tl__item--done .tl__item-label { color: var(--ds-text-faint); text-decoration: line-through; }
    .tl__item-icon { font-size: 20px; flex-shrink: 0; }
    .tl__item-body { flex: 1; }
    .tl__item-label { font-size: 13px; font-weight: 600; color: var(--ds-text); }
    .tl__item-desc { font-size: 11px; color: var(--ds-text-faint); margin-top: 2px; }
    .tl__item-btn {
      width: 32px; height: 32px; border-radius: var(--ds-radius-md, 8px);
      background: var(--ds-marine-hl); color: var(--ds-marine);
      border: none; cursor: pointer; font-size: 14px;
      display: flex; align-items: center; justify-content: center;
      transition: background 150ms;
    }
    .tl__item-btn:hover { background: var(--ds-marine); color: #fff; }
    .tl__footer { padding: 10px 16px; }
    .tl__reset {
      background: none; border: none; font-size: 11.5px;
      color: var(--ds-text-faint); cursor: pointer; padding: 0;
    }
    .tl__reset:hover { color: var(--ds-error); text-decoration: underline; }
  `],
})
export class TourLauncherComponent {
  open = false;
  private readonly router = inject(Router);
  /**
   * Le lanceur n'apparaît que sur le tableau de bord : ailleurs il recouvrait le contenu et le
   * bouton des actions rapides. Les guides restent accessibles depuis le tableau de bord.
   */
  readonly visible = toSignal(
    this.router.events.pipe(
      filter((e): e is NavigationEnd => e instanceof NavigationEnd),
      map(e => TourLauncherComponent.isDashboard(e.urlAfterRedirects)),
      startWith(TourLauncherComponent.isDashboard(this.router.url)),
    ),
    { initialValue: false },
  );

  static isDashboard(url: string): boolean {
    const path = (url || '').split(/[?#]/)[0];
    return path === '/dashboard' || path === '/pro/dashboard' || path === '/pro';
  }
  readonly tours = TOURS;
  readonly guidedTour = inject(GuidedTourService);

  get remaining(): number { return TOURS.filter(t => !this.guidedTour.isCompleted(t.id)).length; }
  get allDone(): boolean  { return this.remaining === 0; }

  launch(id: TourMeta['id']): void {
    this.open = false;
    this.guidedTour.start(id);
  }

  resetAll(): void {
    this.guidedTour.reset();
  }
}
