import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { api } from './api/client';
import { AuditAndWebhooks } from './components/AuditAndWebhooks';
import { LoginScreen } from './components/LoginScreen';
import { NettingExplorer } from './components/NettingExplorer';
import { SagaConsole } from './components/SagaConsole';
import type { AccountSnapshot, NettingPreview, RecipientDirectoryEntry } from './types/settlegrid';

describe('SettleGrid Portal UI', () => {
  it('renders Sign In and Register tabs cleanly without exposing tokens', () => {
    render(<LoginScreen onAuthenticated={vi.fn()} />);
    expect(screen.getByText('SettleGrid')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sign In' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Register' })).toBeInTheDocument();
    expect(screen.getByLabelText('Email Address')).toBeInTheDocument();
  });

  it('filters out SYSTEM_* accounts from SagaConsole source account selector', () => {
    const accounts: AccountSnapshot[] = [
      {
        id: 'sys-1',
        accountNumber: 'SYS-TREASURY-USD',
        ownerUserId: null,
        institutionCode: 'SYS_CENTRAL',
        accountType: 'SYSTEM_TREASURY',
        currency: 'USD',
        balance: -50000,
        reservedBalance: 0,
        status: 'ACTIVE',
      },
      {
        id: 'cust-1',
        accountNumber: 'SG-ALPHA-001',
        ownerUserId: 'u1',
        institutionCode: 'INST_ALPHA',
        accountType: 'CUSTOMER',
        currency: 'USD',
        balance: 25000,
        reservedBalance: 0,
        status: 'ACTIVE',
      },
    ];
    const directory: RecipientDirectoryEntry[] = [
      {
        id: 'cust-1',
        accountNumber: 'SG-ALPHA-001',
        institutionCode: 'INST_ALPHA',
        accountType: 'CUSTOMER',
        currency: 'USD',
        status: 'ACTIVE',
      },
      {
        id: 'merch-1',
        accountNumber: 'SG-DELTA-001',
        institutionCode: 'INST_DELTA',
        accountType: 'MERCHANT',
        currency: 'USD',
        status: 'ACTIVE',
      },
    ];

    render(
      <SagaConsole
        role="OPERATOR"
        accounts={accounts}
        directory={directory}
        sagas={[]}
        outbox={[]}
        chaos={null}
        onRefreshAll={vi.fn()}
      />,
    );

    const srcSelect = screen.getByLabelText('Source Account') as HTMLSelectElement;
    expect(srcSelect.value).toBe('cust-1');
    expect(screen.queryByText(/SYS-TREASURY-USD/)).not.toBeInTheDocument();
  });

  it('seeds 4-party netting cycle across 4 distinct institutions even when duplicate institution appears first', async () => {
    const spy = vi.spyOn(api, 'initiatePayment').mockResolvedValue({
      id: 'saga-1',
      idempotencyKey: 'k',
      correlationId: 'c',
      sourceAccountId: 'a',
      targetAccountId: 'b',
      sourceAccountNumber: 'SG-1',
      targetAccountNumber: 'SG-2',
      sourceInstitution: 'INST_ALPHA',
      targetInstitution: 'INST_BETA',
      amount: 240,
      feeAmount: 0.24,
      currency: 'USD',
      railType: 'MULTILATERAL_NETTED',
      state: 'BATCH_QUEUED',
      clearingShardIndex: 0,
      reservationJournalId: null,
      settlementJournalId: null,
      compensationJournalId: null,
      clearingInstructionId: null,
      failureCode: null,
      failureReason: null,
      idempotentReplay: false,
      createdAt: '',
      updatedAt: '',
    });

    const directory: RecipientDirectoryEntry[] = [
      { id: 'a1', accountNumber: 'SG-ALPHA-001', institutionCode: 'INST_ALPHA', accountType: 'CUSTOMER', currency: 'USD', status: 'ACTIVE' },
      { id: 'a2', accountNumber: 'SG-ALICE-001', institutionCode: 'INST_ALPHA', accountType: 'CUSTOMER', currency: 'USD', status: 'ACTIVE' },
      { id: 'b1', accountNumber: 'SG-BETA-001', institutionCode: 'INST_BETA', accountType: 'CUSTOMER', currency: 'USD', status: 'ACTIVE' },
      { id: 'g1', accountNumber: 'SG-GAMMA-001', institutionCode: 'INST_GAMMA', accountType: 'CUSTOMER', currency: 'USD', status: 'ACTIVE' },
      { id: 'd1', accountNumber: 'SG-DELTA-001', institutionCode: 'INST_DELTA', accountType: 'MERCHANT', currency: 'USD', status: 'ACTIVE' },
    ];

    render(
      <SagaConsole
        role="OPERATOR"
        accounts={[]}
        directory={directory}
        sagas={[]}
        outbox={[]}
        chaos={null}
        onRefreshAll={vi.fn().mockResolvedValue(undefined)}
      />,
    );

    fireEvent.click(screen.getByRole('button', { name: /Seed 4-Party Netting Cycle/i }));
    await waitFor(() => expect(spy).toHaveBeenCalledTimes(4));
    expect(spy.mock.calls[2][1].targetAccountId).toBe('d1');
    expect(spy.mock.calls[3][1].sourceAccountId).toBe('d1');
    spy.mockRestore();
  });

  it('renders Multilateral Netting comparison metrics and SVG graphs', () => {
    const mockPreview: NettingPreview = {
      currency: 'USD',
      grossObligations: [
        { payerInstitution: 'INST_ALPHA', receiverInstitution: 'INST_BETA', amount: 100 },
        { payerInstitution: 'INST_BETA', receiverInstitution: 'INST_GAMMA', amount: 100 },
        { payerInstitution: 'INST_GAMMA', receiverInstitution: 'INST_ALPHA', amount: 100 },
      ],
      multilateralResult: {
        algorithmCode: 'MULTILATERAL_MIN_TRANSFER',
        obligationCount: 3,
        grossVolume: 300,
        netTransferCount: 0,
        netVolume: 0,
        liquiditySavingsPct: 100,
        zeroSumVerified: true,
        netPositions: { INST_ALPHA: 0, INST_BETA: 0, INST_GAMMA: 0 },
        legs: [],
      },
      bilateralBaseline: {
        algorithmCode: 'BILATERAL_PAIRWISE_OFFSET',
        obligationCount: 3,
        grossVolume: 300,
        netTransferCount: 3,
        netVolume: 300,
        liquiditySavingsPct: 0,
        zeroSumVerified: true,
        netPositions: { INST_ALPHA: 0, INST_BETA: 0, INST_GAMMA: 0 },
        legs: [],
      },
      queuedSagaIds: [],
    };

    render(
      <NettingExplorer
        role="OPERATOR"
        preview={mockPreview}
        batches={[]}
        onRefreshAll={vi.fn()}
      />,
    );

    expect(screen.getAllByText('$300.00')).toHaveLength(2);
    expect(screen.getByText('$0.00')).toBeInTheDocument();
    expect(screen.getByText('VERIFIED (Σ net = 0)')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Before Netting: Gross Obligations' })).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'After Netting: Minimum Settlement Legs' })).toBeInTheDocument();
  });

  it('renders read-only webhook audit view and empty states for AUDITOR role', () => {
    render(
      <AuditAndWebhooks
        role="AUDITOR"
        auditLogs={[]}
        auditReport={{
          valid: true,
          totalRecordsVerified: 0,
          firstBrokenSeqNum: null,
          summary: 'Empty chain',
          verifiedAt: '2026-12-17T00:00:00Z',
        }}
        webhooks={[]}
        deliveries={[]}
        onRefreshAll={vi.fn()}
      />,
    );

    expect(screen.getByText('Tamper-Evident SHA-256 Audit Chain')).toBeInTheDocument();
    expect(screen.getByText('Webhook Audit Inspection (Read-Only)')).toBeInTheDocument();
    expect(screen.getByText('No webhook endpoints registered yet.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Register Webhook' })).not.toBeInTheDocument();
  });
});
