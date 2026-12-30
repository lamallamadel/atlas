import { Routes } from '@angular/router';
import { WorkflowAdminComponent } from './workflow-admin.component';
import { AuthGuard } from '../../guards/auth.guard';

export const WORKFLOW_ADMIN_ROUTES: Routes = [
  {
    path: '',
    component: WorkflowAdminComponent,
    canActivate: [AuthGuard],
    data: { animation: 'WorkflowAdminPage' }
  }
];
