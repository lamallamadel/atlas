export interface ApiKey {
  id: number;
  name: string;
  description?: string;
  keyPrefix: string;
  status: ApiKeyStatus;
  tier: ApiTier;
  scopes?: string;
  lastUsedAt?: string;
  expiresAt?: string;
  createdAt: string;
  plainTextKey?: string;
  /** Limite par minute appliquée à la clé. */
  requestsPerMinute?: number;
  /** Vrai si la clé peut créer (leads, notes) ; sinon lecture seule. */
  canWrite?: boolean;
}

/** Portée et limite d'une clé (SF-20). `scopes` : `READ` ou `READ,WRITE`. */
export interface UpdateApiKeyRequest {
  scopes: string;
  requestsPerMinute?: number | null;
}

export enum ApiKeyStatus {
  ACTIVE = 'ACTIVE',
  REVOKED = 'REVOKED',
  EXPIRED = 'EXPIRED'
}

export enum ApiTier {
  FREE = 'FREE',
  PRO = 'PRO',
  ENTERPRISE = 'ENTERPRISE'
}

export interface CreateApiKeyRequest {
  name: string;
  description?: string;
  /** Ignoré pour une agence : le niveau suit l'offre (seule la plateforme le fixe). */
  tier?: ApiTier;
  scopes?: string;
  expiresAt?: string;
  /** Vide = le plafond de l'agence (60 par minute, 600 au palier Réseau). */
  requestsPerMinute?: number | null;
}

export interface WebhookSubscription {
  id: number;
  name: string;
  url: string;
  eventType: string;
  status: WebhookStatus;
  description?: string;
  retryPolicy?: RetryPolicy;
  lastTriggeredAt?: string;
  lastSuccessAt?: string;
  lastFailureAt?: string;
  failureCount: number;
  successCount: number;
  /** 'API' : créé par un outil avec sa clé (Zapier, Make). */
  createdVia?: 'UI' | 'API';
  /** Échecs à la suite ; 50 mettent l'abonnement en pause. */
  consecutiveFailures?: number;
  createdAt: string;
  secret?: string;
}

export enum WebhookStatus {
  ACTIVE = 'ACTIVE',
  PAUSED = 'PAUSED',
  DISABLED = 'DISABLED'
}

export interface RetryPolicy {
  maxRetries: number;
  retryDelaySeconds: number;
  backoffStrategy: 'exponential' | 'fixed';
}

export interface CreateWebhookRequest {
  name: string;
  url: string;
  eventType: string;
  description?: string;
  retryPolicy?: RetryPolicy;
}

export interface WebhookDelivery {
  id: number;
  eventType: string;
  status: DeliveryStatus;
  attemptCount: number;
  lastAttemptAt?: string;
  responseStatusCode?: number;
  errorMessage?: string;
}

export enum DeliveryStatus {
  PENDING = 'PENDING',
  SUCCESS = 'SUCCESS',
  FAILED = 'FAILED',
  RETRY = 'RETRY'
}

export interface ApiUsage {
  date: string;
  endpoint: string;
  requestCount: number;
  successCount: number;
  errorCount: number;
  avgResponseTimeMs: number;
}

export interface ApiUsageSummary {
  totalRequests: number;
  successRate: number;
  avgResponseTime: number;
  topEndpoints: { endpoint: string; count: number }[];
}
