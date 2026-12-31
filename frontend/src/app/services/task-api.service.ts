import { Injectable } from '@angular/core';
import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

export enum TaskPriority {
  LOW = 'LOW',
  MEDIUM = 'MEDIUM',
  HIGH = 'HIGH'
}

export enum TaskStatus {
  TODO = 'TODO',
  IN_PROGRESS = 'IN_PROGRESS',
  COMPLETED = 'COMPLETED'
}

export interface TaskResponse {
  id: number;
  title: string;
  description?: string;
  assignedTo?: string;
  assignedToName?: string;
  dueDate?: string;
  priority: TaskPriority;
  status: TaskStatus;
  completedAt?: string;
  completedBy?: string;
  createdAt: string;
  updatedAt: string;
  createdBy?: string;
  updatedBy?: string;
}

export interface TaskCreateRequest {
  title: string;
  /** Dossier auquel la tâche se rattache : elle devient sa prochaine action. */
  dossierId?: number;
  description?: string;
  assignedTo?: string;
  dueDate?: string;
  priority: TaskPriority;
}

export interface TaskUpdateRequest {
  title?: string;
  description?: string;
  assignedTo?: string;
  dueDate?: string;
  /** Retire l'échéance (une date absente ne change rien). */
  clearDueDate?: boolean;
  priority?: TaskPriority;
  status?: TaskStatus;
}

export interface TaskListParams {
  assignedTo?: string;
  status?: TaskStatus;
  priority?: TaskPriority;
  dueDateFrom?: string;
  dueDateTo?: string;
  page?: number;
  size?: number;
  sort?: string;
}

export interface Page<T> {
  content: T[];
  pageable: {
    sort: {
      empty: boolean;
      sorted: boolean;
      unsorted: boolean;
    };
    offset: number;
    pageNumber: number;
    pageSize: number;
    paged: boolean;
    unpaged: boolean;
  };
  last: boolean;
  totalPages: number;
  totalElements: number;
  size: number;
  number: number;
  sort: {
    empty: boolean;
    sorted: boolean;
    unsorted: boolean;
  };
  first: boolean;
  numberOfElements: number;
  empty: boolean;
}

@Injectable({
  providedIn: 'root'
})
export class TaskApiService {
  private readonly apiUrl = '/api/v1/tasks';

  constructor(private http: HttpClient) { }

  list(params: TaskListParams = {}): Observable<Page<TaskResponse>> {
    let httpParams = new HttpParams();

    if (params.assignedTo !== undefined) {
      httpParams = httpParams.set('assignedTo', params.assignedTo);
    }
    if (params.status !== undefined) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params.priority !== undefined) {
      httpParams = httpParams.set('priority', params.priority);
    }
    if (params.dueDateFrom !== undefined) {
      httpParams = httpParams.set('dueDateFrom', params.dueDateFrom);
    }
    if (params.dueDateTo !== undefined) {
      httpParams = httpParams.set('dueDateTo', params.dueDateTo);
    }
    if (params.page !== undefined) {
      httpParams = httpParams.set('page', params.page.toString());
    }
    if (params.size !== undefined) {
      httpParams = httpParams.set('size', params.size.toString());
    }
    if (params.sort !== undefined) {
      httpParams = httpParams.set('sort', params.sort);
    }

    return this.http.get<Page<TaskResponse>>(this.apiUrl, { params: httpParams });
  }

  getById(id: number): Observable<TaskResponse> {
    return this.http.get<TaskResponse>(`${this.apiUrl}/${id}`);
  }

  create(request: TaskCreateRequest): Observable<TaskResponse> {
    return this.http.post<TaskResponse>(this.apiUrl, request, this.shownByTheForm());
  }

  update(id: number, request: TaskUpdateRequest): Observable<TaskResponse> {
    return this.http.put<TaskResponse>(`${this.apiUrl}/${id}`, request, this.shownByTheForm());
  }

  /** Le formulaire dit lui-même pourquoi la tâche est refusée. */
  private shownByTheForm() {
    return { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };
  }

  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${this.apiUrl}/${id}`);
  }

  complete(id: number): Observable<TaskResponse> {
    return this.http.post<TaskResponse>(`${this.apiUrl}/${id}/complete`, {});
  }

  uncomplete(id: number): Observable<TaskResponse> {
    return this.http.post<TaskResponse>(`${this.apiUrl}/${id}/reopen`, {});
  }
}
