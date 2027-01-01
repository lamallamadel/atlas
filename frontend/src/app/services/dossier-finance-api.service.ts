import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SILENT_HTTP_ERRORS } from '../interceptors/correlation-id.interceptor';

/** Module « Financement et solvabilité » : éteint, la fiche ne montre pas la carte. */
export const DOSSIER_FINANCE_FEATURE = 'module.dossier_finance';

/** Financement pour un achat, solvabilité pour une location. */
export type DossierFinanceKind = 'FINANCING' | 'SOLVENCY';
export type BankAgreement = 'NONE' | 'IN_PROGRESS' | 'OBTAINED';
export type EmploymentStatus =
  | 'PERMANENT' | 'FIXED_TERM' | 'CIVIL_SERVANT' | 'SELF_EMPLOYED' | 'BUSINESS_OWNER' | 'RETIRED' | 'STUDENT' | 'UNEMPLOYED' | 'OTHER';

/**
 * Ce que la fiche sait sans lire un montant (SF-03 EX-CRM-067). `kind` absent : ce type de
 * dossier n'a pas la carte. `filled` reste faux pour qui ne peut pas lire les données.
 */
export interface DossierFinanceState {
  dossierId: number;
  kind: DossierFinanceKind | null;
  canView: boolean;
  filled: boolean;
  updatedAt: string | null;
  updatedBy: string | null;
}

/** Les ratios sont calculés par le serveur sur le budget du projet du client. */
export interface DossierFinancing {
  downPayment: number | null;
  loanAmount: number | null;
  bankAgreement: BankAgreement | null;
  capacity: number | null;
  budget: number | null;
  /** Part de l'apport dans le budget, en pourcentage à une décimale. */
  downPaymentShare: number | null;
  coversBudget: boolean | null;
  shortfall: number | null;
}

export interface DossierSolvency {
  employmentStatus: EmploymentStatus | null;
  occupation: string | null;
  monthlyNetIncome: number | null;
  /** Loyer maximum du projet du locataire. */
  rent: number | null;
  /** Loyer sur revenu net, en pourcentage à une décimale. */
  effortRate: number | null;
  thresholdPercent: number;
  aboveThreshold: boolean | null;
}

export interface DossierFinance {
  dossierId: number;
  kind: DossierFinanceKind;
  filled: boolean;
  financing: DossierFinancing | null;
  solvency: DossierSolvency | null;
  updatedAt: string | null;
  updatedBy: string | null;
}

/** Un champ absent ou vide est vidé ; tout vide, les données sont effacées. */
export interface DossierFinanceRequest {
  downPayment?: number | null;
  loanAmount?: number | null;
  bankAgreement?: BankAgreement | null;
  employmentStatus?: EmploymentStatus | null;
  occupation?: string | null;
  monthlyNetIncome?: number | null;
}

export interface DossierFinanceSettings {
  effortThresholdPercent: number;
}

/**
 * Financement de l'acquéreur et solvabilité du locataire (SF-03 EX-CRM-064 à 069). Données
 * réservées à l'agent du dossier et aux managers ; lire les montants laisse une trace, lire
 * l'état de la carte n'en laisse pas.
 */
@Injectable({ providedIn: 'root' })
export class DossierFinanceApiService {
  private readonly http = inject(HttpClient);
  private readonly silent = { context: new HttpContext().set(SILENT_HTTP_ERRORS, true) };

  /** État de la carte, sans montant. */
  state(dossierId: number): Observable<DossierFinanceState> {
    return this.http.get<DossierFinanceState>(`/api/v1/dossiers/${dossierId}/finance/state`, this.silent);
  }

  /** Les montants et leurs ratios : chaque appel est noté dans le journal de l'agence. */
  read(dossierId: number): Observable<DossierFinance> {
    return this.http.get<DossierFinance>(`/api/v1/dossiers/${dossierId}/finance`, this.silent);
  }

  save(dossierId: number, request: DossierFinanceRequest): Observable<DossierFinance> {
    return this.http.put<DossierFinance>(`/api/v1/dossiers/${dossierId}/finance`, request, this.silent);
  }

  erase(dossierId: number): Observable<DossierFinanceState> {
    return this.http.delete<DossierFinanceState>(`/api/v1/dossiers/${dossierId}/finance`, this.silent);
  }

  settings(): Observable<DossierFinanceSettings> {
    return this.http.get<DossierFinanceSettings>('/api/v1/dossier-finance/settings', this.silent);
  }

  updateSettings(effortThresholdPercent: number): Observable<DossierFinanceSettings> {
    return this.http.put<DossierFinanceSettings>('/api/v1/dossier-finance/settings', { effortThresholdPercent }, this.silent);
  }
}
