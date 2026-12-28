import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { DsTabsComponent } from '../../design-system';
import type { DsTab } from '../../design-system';
import { AuthService } from '../../services/auth.service';
import { AiAgencySettingsComponent } from './ai-agency-settings.component';
import { LlmProviderSettingsComponent } from './llm-provider-settings.component';
import { McpConnectionComponent } from './mcp-connection.component';
import { McpGrantsComponent } from './mcp-grants.component';

/**
 * Paramètres → MCP et IA (SF-29) : onglets dans l'adresse (`?onglet=acces|ia|fournisseur`, connexion
 * par défaut). Le fournisseur d'IA de l'agence ne concerne que l'administrateur et le manager.
 */
@Component({
  selector: 'app-mcp-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [AiAgencySettingsComponent, DsTabsComponent, LlmProviderSettingsComponent, McpConnectionComponent, McpGrantsComponent],
  template: `
    <ds-tabs [tabs]="tabs" [activeTab]="tab()" label="Sections de MCP et IA" (tabChange)="select($event)"></ds-tabs>
    @switch (tab()) {
      @case ('acces') { <app-mcp-grants></app-mcp-grants> }
      @case ('ia') { <app-ai-agency-settings></app-ai-agency-settings> }
      @case ('fournisseur') { <app-llm-provider-settings></app-llm-provider-settings> }
      @default { <app-mcp-connection></app-mcp-connection> }
    }
  `,
  styles: [`:host { display: flex; flex-direction: column; gap: var(--ds-space-4); }`],
})
export class McpSettingsComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly tabs: DsTab[] = [
    { value: 'connexion', label: 'Connexion' },
    { value: 'acces', label: this.auth.hasRole('ADMIN') ? 'Accès des membres' : 'Mes accès' },
    ...(['ADMIN', 'MANAGER', 'SUPER_ADMIN'].some((r) => this.auth.hasRole(r))
      ? [{ value: 'ia', label: 'IA de l’agence' }, { value: 'fournisseur', label: 'Fournisseur d’IA' }]
      : []),
  ];

  private readonly query = toSignal(this.route.queryParamMap, { initialValue: this.route.snapshot.queryParamMap });
  readonly tab = computed(() => {
    const asked = this.query().get('onglet');
    return this.tabs.find((t) => t.value === asked)?.value ?? 'connexion';
  });

  select(value: string): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { onglet: value === 'connexion' ? null : value },
    });
  }
}
