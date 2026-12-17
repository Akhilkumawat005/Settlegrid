export type Role = 'CUSTOMER' | 'MERCHANT' | 'OPERATOR' | 'AUDITOR' | 'ADMIN';
export type CurrencyCode = 'USD' | 'EUR' | 'INR' | 'GBP';
export type RailType = 'RTGS_INSTANT' | 'MULTILATERAL_NETTED' | 'CROSS_RAIL_ACH';

export type SagaState =
  | 'INITIATED'
  | 'GUARDS_PASSED'
  | 'FUNDS_RESERVED'
  | 'CLEARING_SUBMITTED'
  | 'BATCH_QUEUED'
  | 'COMPENSATING'
  | 'SETTLED'
  | 'COMPENSATED'
  | 'FAILED';

export interface UserProfile {
  id: string;
  email: string;
  fullName: string;
  role: Role;
  institutionCode: string;
}

export interface AuthResponse {
  accessToken: string;
  expiresInSeconds: number;
  user: UserProfile;
}

export interface AccountSnapshot {
  id: string;
  accountNumber: string;
  ownerUserId: string | null;
  institutionCode: string;
  accountType: string;
  currency: CurrencyCode;
  balance: number;
  reservedBalance: number;
  status: string;
}

export interface RecipientDirectoryEntry {
  id: string;
  accountNumber: string;
  institutionCode: string;
  accountType: string;
  currency: CurrencyCode;
  status: string;
}

export interface SagaView {
  id: string;
  idempotencyKey: string;
  correlationId: string;
  sourceAccountId: string;
  targetAccountId: string;
  sourceAccountNumber: string;
  targetAccountNumber: string;
  sourceInstitution: string;
  targetInstitution: string;
  amount: number;
  feeAmount: number;
  currency: CurrencyCode;
  railType: RailType;
  state: SagaState;
  clearingShardIndex: number | null;
  reservationJournalId: string | null;
  settlementJournalId: string | null;
  compensationJournalId: string | null;
  clearingInstructionId: string | null;
  failureCode: string | null;
  failureReason: string | null;
  idempotentReplay: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface OutboxEventView {
  id: string;
  aggregateId: string;
  eventType: string;
  status: 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'DEAD_LETTER';
  attemptCount: number;
  nextAttemptAt: string;
  lastError: string | null;
  createdAt: string;
}

export interface ChaosConfigDto {
  injectTimeout: boolean;
  injectRejection: boolean;
  injectDuplicateCallback: boolean;
  simulatedLatencyMs: number;
  rejectionReasonCode: string;
  updatedAt?: string;
}

export interface DirectedObligation {
  payerInstitution: string;
  receiverInstitution: string;
  amount: number;
}

export interface NettingResult {
  algorithmCode: string;
  obligationCount: number;
  grossVolume: number;
  netTransferCount: number;
  netVolume: number;
  liquiditySavingsPct: number;
  zeroSumVerified: boolean;
  netPositions: Record<string, number>;
  legs: DirectedObligation[];
}

export interface NettingPreview {
  currency: CurrencyCode;
  grossObligations: DirectedObligation[];
  multilateralResult: NettingResult;
  bilateralBaseline: NettingResult;
  queuedSagaIds: string[];
}

export interface NettingBatchSummary {
  batchId: string;
  currency: CurrencyCode;
  algorithmUsed: string;
  obligationCount: number;
  grossVolume: number;
  netTransferCount: number;
  netVolume: number;
  liquiditySavingsPct: number;
  bilateralTransferCount: number;
  bilateralVolume: number;
  zeroSumVerified: boolean;
  ledgerJournalId: string | null;
  executedBy: string;
  createdAt: string;
  netSettlementLegs: DirectedObligation[];
}

export interface ReconciliationReport {
  fullyReconciled: boolean;
  totalJournals: number;
  totalPostings: number;
  totalAccountsChecked: number;
  driftedAccountCount: number;
  layer1CurrencyTotals: {
    currency: string;
    totalDebits: number;
    totalCredits: number;
    netDiscrepancy: number;
  }[];
  layer2DriftedAccounts: {
    accountId: string;
    accountNumber: string;
    currency: string;
    storedBalance: number;
    derivedBalance: number;
    drift: number;
  }[];
  hotShardDistribution: {
    shardType: string;
    currency: string;
    shardIndex: number;
    accountNumber: string;
    balance: number;
    postingCount: number;
  }[];
  checkedAt: string;
}

export interface JournalWithPostings {
  id: string;
  idempotencyKey: string;
  correlationId: string;
  sagaId: string | null;
  entryType: string;
  currency: string;
  description: string;
  createdAt: string;
  postings: {
    id: string;
    accountId: string;
    direction: 'DEBIT' | 'CREDIT';
    amount: number;
    currency: string;
  }[];
}

export interface AuditLogEntry {
  id: string;
  seqNum: number;
  eventType: string;
  actorMasked: string;
  correlationId: string;
  payloadHash: string;
  prevHash: string;
  chainHash: string;
  createdAt: string;
}

export interface AuditVerificationReport {
  valid: boolean;
  totalRecordsVerified: number;
  firstBrokenSeqNum: number | null;
  summary: string;
  verifiedAt: string;
}

export interface WebhookEndpointView {
  id: string;
  targetUrl: string;
  active: boolean;
  createdAt: string;
}

export interface WebhookDelivery {
  id: string;
  endpointId: string;
  eventType: string;
  correlationId: string;
  signatureHeader: string;
  httpStatus: number | null;
  status: string;
  errorMessage: string | null;
  createdAt: string;
}

export interface TriageReport {
  sagaId: string;
  classification: string;
  analyzerMode: string;
  analysis: string;
  redactedTrace: string;
  piiRedacted: boolean;
  analyzedAt: string;
}
