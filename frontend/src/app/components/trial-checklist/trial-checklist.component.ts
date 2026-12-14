import { ChangeDetectionStrategy, Component, OnInit, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../../services/auth.service';
import { TrialChecklist, TrialChecklistApiService, TrialStepKey } from '../../services/trial-checklist-api.service';

interface StepView {
  key: TrialStepKey;
  done: boolean;
  title: string;
  text: string;
  /** Lien vers l'écran où faire l'étape ; null quand le rôle ne le permet pas. */
  link: string | null;
  query: Record<string, string> | null;
  action: string;
  /** Texte affiché à la place du lien quand le rôle ne permet pas l'étape. */
  otherRole: string;
}

const DAY_MS = 24 * 60 * 60 * 1000;

/**
 * Liste de démarrage de l'essai (vague 3 du plan « 5 CRM », action 13) : quatre étapes lues dans les
 * données de l'agence. En carte sur l'accueil, elle ne s'affiche que pendant l'essai et tant qu'il
 * reste une étape ; sur la page de bienvenue, elle s'affiche toujours.
 */
@Component({
  selector: 'app-trial-checklist',
  standalone: true,
  imports: [RouterLink],
  templateUrl: './trial-checklist.component.html',
  styleUrls: ['./trial-checklist.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class TrialChecklistComponent implements OnInit {
  /** card : carte de l'accueil ; page : page de bienvenue. */
  readonly variant = input<'card' | 'page'>('card');

  private readonly api = inject(TrialChecklistApiService);
  private readonly auth = inject(AuthService);

  readonly data = signal<TrialChecklist | null>(null);
  readonly failed = signal(false);

  readonly visible = computed(() => {
    const d = this.data();
    if (!d) return false;
    if (this.variant() === 'page') return true;
    return d.subscriptionState === 'TRIAL' && d.doneCount < d.totalCount;
  });

  readonly daysLeft = computed(() => {
    const end = this.data()?.trialEndsAt;
    if (!end) return null;
    const days = Math.ceil((new Date(end).getTime() - Date.now()) / DAY_MS);
    return days > 0 ? days : null;
  });

  readonly steps = computed<StepView[]>(() => {
    const d = this.data();
    if (!d) return [];
    const admin = this.auth.hasRole('ADMIN') || this.auth.hasRole('SUPER_ADMIN');
    const manager = admin || this.auth.hasRole('MANAGER');
    return d.steps.map(s => this.view(s.key, s.done, admin, manager));
  });

  ngOnInit(): void {
    this.api.get().subscribe({
      next: d => this.data.set(d),
      error: () => this.failed.set(true),
    });
  }

  private view(key: TrialStepKey, done: boolean, admin: boolean, manager: boolean): StepView {
    switch (key) {
      case 'leads':
        return {
          key, done,
          title: 'Importez vos leads',
          text: 'Reprenez vos contacts depuis un fichier Excel ou CSV, ou créez votre premier dossier.',
          link: '/pro/dossiers', query: { import: '1' }, action: 'Importer des leads', otherRole: '',
        };
      case 'whatsapp':
        return {
          key, done,
          title: 'Connectez WhatsApp Business',
          text: 'Recevez et envoyez les messages de vos clients depuis leurs dossiers.',
          link: admin ? '/pro/parametres/integrations/whatsapp' : null, query: null,
          action: 'Connecter WhatsApp',
          otherRole: 'L’administrateur de l’agence connecte le numéro.',
        };
      case 'team':
        return {
          key, done,
          title: 'Invitez un collègue',
          text: 'Ajoutez un agent ou un manager : il reçoit une invitation par e-mail.',
          link: manager ? '/pro/parametres/equipe' : null, query: null,
          action: 'Inviter un collègue',
          otherRole: 'L’administrateur ou un manager envoie les invitations.',
        };
      case 'listings':
      default:
        return {
          key, done,
          title: 'Publiez une annonce',
          text: 'Créez une annonce ou importez vos biens, puis publiez-la.',
          link: '/pro/annonces', query: null, action: 'Voir les annonces', otherRole: '',
        };
    }
  }
}
