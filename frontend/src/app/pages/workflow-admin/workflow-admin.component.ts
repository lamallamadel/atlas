import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { DsCardComponent, DsIconComponent, DsTabsComponent, DsTab, PageHeaderComponent } from '../../design-system';
import { WorkflowRulesComponent } from './workflow-rules.component';

/**
 * Règles et modèles (administrateur) : les règles des dossiers de l'agence (passages de statut
 * permis, qui peut les faire, ce qu'ils exigent) et les modèles de messages WhatsApp.
 */
@Component({
  selector: 'app-workflow-admin',
  standalone: true,
  templateUrl: './workflow-admin.component.html',
  styleUrls: ['./workflow-admin.component.scss'],
  imports: [DsCardComponent, DsIconComponent, DsTabsComponent, RouterLink, PageHeaderComponent, WorkflowRulesComponent],
})
export class WorkflowAdminComponent {
  readonly tabs: DsTab[] = [
    { value: 'rules', label: 'Règles des dossiers' },
    { value: 'whatsapp', label: 'Modèles WhatsApp' },
  ];
  activeTab = 'rules';
}
