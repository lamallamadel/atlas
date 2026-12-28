import { Component, OnInit, ChangeDetectorRef } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { FormBuilder, FormGroup, Validators, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { AuthService } from '../../services/auth.service';
import { AuthHeroComponent } from '../../design-system/patterns/auth-hero/auth-hero.component';
import { environment } from '../../../environments/environment';
import { DEMO_ACCOUNTS, DemoAccount } from './demo-accounts';
import { demoLanding, demoToken, mockLoginToken } from './demo-token';
import { sessionNotice } from '../../utils/auth-session';

@Component({
    selector: 'app-login',
    templateUrl: './login.component.html',
    styleUrls: ['./login.component.css'],
    imports: [FormsModule, ReactiveFormsModule, RouterLink, AuthHeroComponent]
})
export class LoginComponent implements OnInit {
  loginForm: FormGroup;
  errorMessage = '';
  /** Motif d'arrivée sans erreur (déconnecté, inactivité, session expirée), lu dans l'adresse. */
  noticeMessage = '';
  /** Arrivé depuis l'espace propriétaire (?espace=proprietaire) : on lui parle de son numéro. */
  owner = false;
  isLoading = false;
  logoPath: string | null = null;

  /** Comptes démo (seed db/demo) : hors production, le backend doit être en mode mock. */
  readonly demoEnabled = !environment.production;
  readonly demoQuick: { label: string; account: DemoAccount }[] = [
    ['Agent', 'demo-detroit-agent1'],
    ['Manager', 'demo-detroit-manager'],
    ['Directeur', 'demo-detroit-directeur'],
    ['Propriétaire', 'demo-owner-01'],
    ['Super-admin', 'demo-superadmin'],
  ].map(([label, sub]) => ({ label, account: DEMO_ACCOUNTS.find(a => a.sub === sub)! }));
  /** Comptes groupés, libellés calculés une fois (la liste est fixe). */
  readonly demoGroups: { name: string; accounts: { sub: string; label: string }[] }[] = DEMO_ACCOUNTS.reduce(
    (groups, a) => {
      const option = { sub: a.sub, label: a.roles.includes('OWNER') ? a.name : `${a.label} — ${a.name}` };
      const g = groups.find(x => x.name === a.group);
      if (g) g.accounts.push(option); else groups.push({ name: a.group, accounts: [option] });
      return groups;
    },
    [] as { name: string; accounts: { sub: string; label: string }[] }[]);
  demoSelected = 'demo-detroit-agent1';

  constructor(
    private authService: AuthService,
    private router: Router,
    private fb: FormBuilder,
    private cdr: ChangeDetectorRef,
    private route: ActivatedRoute
  ) {
    this.loginForm = this.fb.group({
      orgId: ['ORG-001', [Validators.required]],
      token: ['', [Validators.required]]
    });
  }

  ngOnInit(): void {
    if (this.authService.isAuthenticated()) {
      this.router.navigateByUrl(this.authService.homeUrl());
      return;
    }
    // ?erreur= : retour de connexion en échec ; ?state= : motif renvoyé par Keycloak après la
    // déconnexion, ou posé par l'application (inactivité, session expirée).
    const params = this.route.snapshot.queryParamMap;
    this.owner = params.get('espace') === 'proprietaire';
    const notice = sessionNotice(params.get('erreur')) ?? sessionNotice(params.get('state'));
    if (notice?.kind === 'error') {
      this.errorMessage = notice.text;
    } else if (notice) {
      this.noticeMessage = notice.text;
    }
  }

  get orgId() {
    return this.loginForm.get('orgId');
  }

  get token() {
    return this.loginForm.get('token');
  }

  async loginWithKeycloak(): Promise<void> {
    this.errorMessage = '';
    this.noticeMessage = '';
    this.isLoading = true;
    // L'agence vient du jeton Keycloak (claim org_id), pas de ce formulaire.
    const started = await this.authService.loginWithKeycloak().catch(() => false);
    if (!started) {
      this.isLoading = false;
      this.errorMessage = sessionNotice('indisponible')?.text ?? 'Connexion impossible pour le moment.';
    }
  }

  async login(): Promise<void> {
    this.errorMessage = '';

    if (this.loginForm.invalid) {
      this.loginForm.markAllAsTouched();
      return;
    }

    this.isLoading = true;

    try {
      const orgIdValue = this.loginForm.get('orgId')?.value?.trim() || 'ORG-001';
      const tokenValue = this.loginForm.get('token')?.value?.trim();

      localStorage.setItem('org_id', orgIdValue);
      this.authService.login(tokenValue);
      const ok = await this.router.navigate(['/dashboard']);
      if (!ok) {
        this.errorMessage = 'Erreur de navigation. Veuillez réessayer.';
        this.isLoading = false;
        this.cdr.markForCheck();
      }
    } catch (error) {
      this.errorMessage = 'Token invalide';
      this.isLoading = false;
      this.cdr.markForCheck();
    }
  }

  async mockOidcLogin(): Promise<void> {
    this.errorMessage = '';
    this.isLoading = true;

    try {
      const orgIdValue = this.loginForm.get('orgId')?.value?.trim() || 'ORG-001';
      const mockToken = mockLoginToken(['USER'], orgIdValue);
      localStorage.setItem('org_id', orgIdValue);
      this.authService.login(mockToken);
      const ok = await this.router.navigate(['/dashboard']);
      if (!ok) {
        this.errorMessage = 'Erreur de navigation. Veuillez réessayer.';
        this.isLoading = false;
        this.cdr.markForCheck();
      }
    } catch (error) {
      this.errorMessage = 'Erreur lors de la génération du token';
      this.isLoading = false;
      this.cdr.markForCheck();
    }
  }

  async mockAdminLogin(): Promise<void> {
    this.errorMessage = '';
    this.isLoading = true;

    try {
      const orgIdValue = this.loginForm.get('orgId')?.value?.trim() || 'ORG-001';
      const mockAdminToken = mockLoginToken(['ADMIN', 'USER'], orgIdValue);
      localStorage.setItem('org_id', orgIdValue);
      this.authService.login(mockAdminToken);
      const ok = await this.router.navigate(['/dashboard']);
      if (!ok) {
        this.errorMessage = 'Erreur de navigation. Veuillez réessayer.';
        this.isLoading = false;
        this.cdr.markForCheck();
      }
    } catch (error) {
      this.errorMessage = 'Erreur lors de la génération du token';
      this.isLoading = false;
      this.cdr.markForCheck();
    }
  }

  /** Connexion avec un compte démo : jeton mock-demo, organisation du compte, page d'arrivée. */
  async demoLogin(account: DemoAccount | undefined): Promise<void> {
    if (!account) return;
    this.errorMessage = '';
    this.isLoading = true;
    localStorage.setItem('org_id', account.orgId);
    this.authService.login(demoToken(account));
    const ok = await this.router.navigate([demoLanding(account)]);
    if (!ok) {
      this.errorMessage = 'Erreur de navigation. Veuillez réessayer.';
      this.isLoading = false;
      this.cdr.markForCheck();
    }
  }

  demoAccount(sub: string): DemoAccount | undefined {
    return DEMO_ACCOUNTS.find(a => a.sub === sub);
  }

}
