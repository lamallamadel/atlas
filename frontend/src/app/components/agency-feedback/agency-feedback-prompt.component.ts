import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { supportSession } from '../../services/support-access';
import { AuthService } from '../../services/auth.service';
import { AgencyFeedbackApiService } from '../../services/agency-feedback-api.service';
import { DsButtonComponent } from '../../design-system/primitives/ds-button/ds-button.component';

/**
 * Demande d'avis à l'administrateur de l'agence après 30 jours (vague 3 du plan « 5 CRM »,
 * action 15). L'accord de publication est une case décochée par défaut ; « Plus tard » repousse la
 * demande de 30 jours. Rien n'est publié depuis cet écran.
 */
@Component({
  selector: 'app-agency-feedback-prompt',
  standalone: true,
  imports: [FormsModule, DsButtonComponent],
  templateUrl: './agency-feedback-prompt.component.html',
  styleUrls: ['./agency-feedback-prompt.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AgencyFeedbackPromptComponent implements OnInit {
  private readonly api = inject(AgencyFeedbackApiService);
  private readonly auth = inject(AuthService);

  readonly stars = [1, 2, 3, 4, 5];
  readonly maxComment = 1000;

  readonly state = signal<'hidden' | 'asking' | 'sending' | 'thanks'>('hidden');
  readonly consentText = signal('');
  readonly error = signal<string | null>(null);

  rating: number | null = null;
  comment = '';
  consent = false;

  ngOnInit(): void {
    // Seul l'administrateur de l'agence donne l'avis, pas l'équipe Atlas en accès support.
    if (!this.auth.hasRole('ADMIN') || supportSession()) return;
    this.api.prompt().subscribe({
      next: p => {
        if (p.due) {
          this.consentText.set(p.consentText);
          this.state.set('asking');
        }
      },
      error: () => this.state.set('hidden'),
    });
  }

  starLabel(n: number): string {
    return `${n} étoile${n > 1 ? 's' : ''} sur 5`;
  }

  send(): void {
    if (this.rating == null) {
      this.error.set('Choisissez une note de 1 à 5 étoiles.');
      return;
    }
    this.error.set(null);
    this.state.set('sending');
    const comment = this.comment.trim() || null;
    this.api.submit(this.rating, comment, this.consent).subscribe({
      next: () => this.state.set('thanks'),
      error: () => {
        this.state.set('asking');
        this.error.set('Votre avis n’a pas pu être envoyé. Réessayez dans un instant.');
      },
    });
  }

  later(): void {
    this.api.dismiss().subscribe({
      next: () => this.state.set('hidden'),
      error: () => this.state.set('hidden'),
    });
  }
}
