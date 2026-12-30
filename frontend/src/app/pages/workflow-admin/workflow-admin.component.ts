import { Component } from '@angular/core';
import { DsCardComponent, PageHeaderComponent } from '../../design-system';
import { WorkflowRulesComponent } from './workflow-rules.component';

/**
 * Règles des dossiers (administrateur) : passages de statut permis dans l'agence, qui peut les
 * faire, ce qu'ils exigent. Les modèles WhatsApp sont dans Paramètres → Agence.
 */
@Component({
  selector: 'app-workflow-admin',
  standalone: true,
  templateUrl: './workflow-admin.component.html',
  styleUrls: ['./workflow-admin.component.scss'],
  imports: [DsCardComponent, PageHeaderComponent, WorkflowRulesComponent],
})
export class WorkflowAdminComponent {}
