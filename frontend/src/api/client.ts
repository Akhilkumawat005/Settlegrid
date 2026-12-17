import type {
  AccountSnapshot,
  AuditLogEntry,
  AuditVerificationReport,
  AuthResponse,
  ChaosConfigDto,
  CurrencyCode,
  JournalWithPostings,
  NettingBatchSummary,
  NettingPreview,
  OutboxEventView,
  RailType,
  RecipientDirectoryEntry,
  ReconciliationReport,
  SagaView,
  TriageReport,
  WebhookDelivery,
  WebhookEndpointView,
} from '../types/settlegrid';

export class ApiProblemError extends Error {
  readonly status: number;
  readonly errorCode: string;
  readonly correlationId: string | null;

  constructor(status: number, message: string, errorCode = 'API_ERROR', correlationId: string | null = null) {
    super(message);
    this.status = status;
    this.errorCode = errorCode;
    this.correlationId = correlationId;
  }
}

// Access JWT is kept strictly in memory (never localStorage or sessionStorage).
let memoryAccessToken: string | null = null;

export function setMemoryToken(token: string | null): void {
  memoryAccessToken = token;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (!headers.has('Content-Type') && init.body) {
    headers.set('Content-Type', 'application/json');
  }
  if (memoryAccessToken) {
    headers.set('Authorization', `Bearer ${memoryAccessToken}`);
  }

  const res = await fetch(path, {
    ...init,
    headers,
    credentials: 'include',
  });

  const corrId = res.headers.get('X-Correlation-Id');
  if (res.status === 204) {
    return undefined as T;
  }

  const text = await res.text();
  let parsed: Record<string, string | undefined> | null = null;
  if (text) {
    try {
      parsed = JSON.parse(text);
    } catch {
      parsed = null;
    }
  }

  if (!res.ok) {
    const detail = parsed?.detail || parsed?.title || `HTTP ${res.status}`;
    const code = parsed?.errorCode || parsed?.title || 'HTTP_ERROR';
    throw new ApiProblemError(res.status, detail, code, parsed?.correlationId || corrId);
  }
  return parsed as unknown as T;
}

export const api = {
  login: async (email: string, password: string): Promise<AuthResponse> => {
    const data = await request<AuthResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
    setMemoryToken(data.accessToken);
    return data;
  },

  register: (email: string, password: string, fullName: string, role: 'CUSTOMER' | 'MERCHANT') =>
    request('/api/v1/auth/register', {
      method: 'POST',
      body: JSON.stringify({ email, password, fullName, role }),
    }),

  refresh: async (): Promise<AuthResponse> => {
    const data = await request<AuthResponse>('/api/v1/auth/refresh', { method: 'POST' });
    setMemoryToken(data.accessToken);
    return data;
  },

  logout: async (): Promise<void> => {
    try {
      await request<void>('/api/v1/auth/logout', { method: 'POST' });
    } finally {
      setMemoryToken(null);
    }
  },

  getAccounts: () => request<AccountSnapshot[]>('/api/v1/accounts'),
  getDirectory: () => request<RecipientDirectoryEntry[]>('/api/v1/accounts/directory'),

  initiatePayment: (
    idempotencyKey: string,
    payload: {
      sourceAccountId: string;
      targetAccountId: string;
      amount: number;
      currency: CurrencyCode;
      railType: RailType;
      memo?: string;
    },
  ) =>
    request<SagaView>('/api/v1/payments', {
      method: 'POST',
      headers: { 'Idempotency-Key': idempotencyKey },
      body: JSON.stringify(payload),
    }),

  getSagas: () => request<SagaView[]>('/api/v1/sagas'),
  getOutbox: () => request<OutboxEventView[]>('/api/v1/sagas/outbox'),
  replayOutbox: (id: string) => request<void>(`/api/v1/sagas/outbox/${id}/replay`, { method: 'POST' }),
  triageSaga: (id: string) => request<TriageReport>(`/api/v1/triage/sagas/${id}`, { method: 'POST' }),

  getChaos: () => request<ChaosConfigDto>('/api/v1/chaos'),
  updateChaos: (cfg: ChaosConfigDto) =>
    request<ChaosConfigDto>('/api/v1/chaos', { method: 'PUT', body: JSON.stringify(cfg) }),

  previewNetting: (currency: CurrencyCode = 'USD') =>
    request<NettingPreview>(`/api/v1/netting/preview?currency=${currency}`),
  executeNetting: (currency: CurrencyCode = 'USD') =>
    request<NettingBatchSummary>(`/api/v1/netting/execute?currency=${currency}`, { method: 'POST' }),
  getNettingBatches: () => request<NettingBatchSummary[]>('/api/v1/netting/batches'),

  getReconciliation: () => request<ReconciliationReport>('/api/v1/reconciliation'),
  getJournals: () => request<JournalWithPostings[]>('/api/v1/ledger/journals'),

  getAuditLogs: () => request<AuditLogEntry[]>('/api/v1/audit/logs'),
  verifyAuditChain: () => request<AuditVerificationReport>('/api/v1/audit/verify'),

  getWebhooks: () => request<WebhookEndpointView[]>('/api/v1/webhooks'),
  registerWebhook: (targetUrl: string, signingSecret: string) =>
    request<WebhookEndpointView>('/api/v1/webhooks', {
      method: 'POST',
      body: JSON.stringify({ targetUrl, signingSecret }),
    }),
  deactivateWebhook: (id: string) => request<void>(`/api/v1/webhooks/${id}`, { method: 'DELETE' }),
  getWebhookDeliveries: () => request<WebhookDelivery[]>('/api/v1/webhooks/deliveries'),
  testWebhookDispatch: () => request<void>('/api/v1/webhooks/test-dispatch', { method: 'POST' }),
};
