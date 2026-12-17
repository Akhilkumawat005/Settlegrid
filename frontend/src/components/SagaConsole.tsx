import { useEffect, useState, type FormEvent } from 'react';
import { AlertTriangle, Play, RefreshCw, Repeat, ShieldAlert, Sparkles, Zap } from 'lucide-react';
import { api, ApiProblemError } from '../api/client';
import type {
  AccountSnapshot,
  ChaosConfigDto,
  OutboxEventView,
  RailType,
  RecipientDirectoryEntry,
  Role,
  SagaView,
  TriageReport,
} from '../types/settlegrid';
import { StatusBadge } from './StatusBadge';

interface Props {
  role: Role;
  accounts: AccountSnapshot[];
  directory: RecipientDirectoryEntry[];
  sagas: SagaView[];
  outbox: OutboxEventView[];
  chaos: ChaosConfigDto | null;
  onRefreshAll: () => Promise<void>;
}

export function SagaConsole({ role, accounts, directory, sagas, outbox, chaos, onRefreshAll }: Props) {
  const transferableAccounts = accounts.filter((a) => !a.accountType.startsWith('SYSTEM_'));
  const [sourceId, setSourceId] = useState('');
  const [targetId, setTargetId] = useState('');
  const [amount, setAmount] = useState('125.00');
  const [railType, setRailType] = useState<RailType>('RTGS_INSTANT');
  const [idempKey, setIdempKey] = useState(() => `sg-${crypto.randomUUID().slice(0, 8)}`);
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);
  const [triage, setTriage] = useState<TriageReport | null>(null);
  const [chaosDraft, setChaosDraft] = useState<ChaosConfigDto>(
    chaos ?? {
      injectTimeout: false,
      injectRejection: false,
      injectDuplicateCallback: false,
      simulatedLatencyMs: 0,
      rejectionReasonCode: 'AC04',
    },
  );

  const isOps = role === 'ADMIN' || role === 'OPERATOR';

  useEffect(() => {
    if (chaos) {
      setChaosDraft(chaos);
    }
  }, [chaos]);
  const effectiveSource =
    (sourceId && transferableAccounts.some((a) => a.id === sourceId) ? sourceId : transferableAccounts[0]?.id) ?? '';
  const effectiveTarget =
    (targetId && targetId !== effectiveSource && directory.some((d) => d.id === targetId)
      ? targetId
      : directory.find((d) => d.id !== effectiveSource)?.id) ?? '';

  async function submitTransfer(key: string, overrideAmount?: number) {
    setBusy(true);
    setFeedback(null);
    try {
      const res = await api.initiatePayment(key, {
        sourceAccountId: effectiveSource,
        targetAccountId: effectiveTarget,
        amount: overrideAmount ?? Number(amount),
        currency: 'USD',
        railType,
      });
      setFeedback({
        kind: 'ok',
        text: `${res.idempotentReplay ? '[IDEMPOTENT REPLAY] ' : ''}Saga ${res.id.slice(0, 8)} → ${res.state} (${res.railType}, shard S${res.clearingShardIndex ?? '-'})`,
      });
      await onRefreshAll();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setFeedback({ kind: 'err', text: `${err.status} ${err.errorCode}: ${err.message}` });
      } else {
        setFeedback({ kind: 'err', text: 'Unexpected request error' });
      }
    } finally {
      setBusy(false);
    }
  }

  async function handleFormSubmit(e: FormEvent) {
    e.preventDefault();
    await submitTransfer(idempKey);
  }

  async function seedMultilateralCycle() {
    const uniqueByInst = Array.from(
      new Map(directory.map((d) => [d.institutionCode, d])).values(),
    );
    if (uniqueByInst.length < 4) {
      setFeedback({ kind: 'err', text: 'Need at least 4 distinct institutions in directory.' });
      return;
    }
    setBusy(true);
    setFeedback(null);
    try {
      const nodes = uniqueByInst.slice(0, 4);
      const amounts = [240, 190, 175, 160];
      for (let i = 0; i < 4; i++) {
        const src = nodes[i];
        const dst = nodes[(i + 1) % 4];
        await api.initiatePayment(`cycle-${Date.now()}-${i}`, {
          sourceAccountId: src.id,
          targetAccountId: dst.id,
          amount: amounts[i],
          currency: 'USD',
          railType: 'MULTILATERAL_NETTED',
        });
      }
      setFeedback({
        kind: 'ok',
        text: 'Seeded 4-institution cyclic obligations into MULTILATERAL_NETTED queue. Open Netting Explorer to inspect savings.',
      });
      await onRefreshAll();
    } catch (err) {
      setFeedback({ kind: 'err', text: err instanceof Error ? err.message : 'Failed to seed netting cycle' });
    } finally {
      setBusy(false);
    }
  }

  async function saveChaos() {
    setBusy(true);
    try {
      const updated = await api.updateChaos(chaosDraft);
      setChaosDraft(updated);
      setFeedback({ kind: 'ok', text: 'Chaos fault injection configuration updated.' });
      await onRefreshAll();
    } catch (err) {
      setFeedback({ kind: 'err', text: err instanceof Error ? err.message : 'Failed to save chaos config' });
    } finally {
      setBusy(false);
    }
  }

  async function runTriage(sagaId: string) {
    setBusy(true);
    try {
      const report = await api.triageSaga(sagaId);
      setTriage(report);
    } catch (err) {
      setFeedback({ kind: 'err', text: err instanceof Error ? err.message : 'Triage failed' });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-6">
      {feedback && (
        <div
          role="status"
          className={`rounded-lg border px-4 py-2.5 text-xs ${
            feedback.kind === 'ok'
              ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-200'
              : 'border-rose-500/30 bg-rose-500/10 text-rose-200'
          }`}
        >
          {feedback.text}
        </div>
      )}

      <div className="grid gap-6 lg:grid-cols-12">
        {/* Payment Initiation & Idempotency Lab */}
        <form
          onSubmit={handleFormSubmit}
          className="space-y-4 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-7"
        >
          <div className="flex items-center justify-between">
            <div>
              <h2 className="text-sm font-semibold text-zinc-100">Payment Saga &amp; Idempotency Console</h2>
              <p className="text-xs text-zinc-400">
                Chain-of-Responsibility Guards → Hot-Sharded Reservation → Outbox Dispatch
              </p>
            </div>
            {isOps && (
              <button
                type="button"
                disabled={busy}
                onClick={seedMultilateralCycle}
                className="inline-flex items-center gap-1.5 rounded-lg border border-indigo-500/40 bg-indigo-500/10 px-3 py-1.5 text-xs font-medium text-indigo-300 transition hover:bg-indigo-500/20"
              >
                <Zap className="h-3.5 w-3.5" />
                Seed 4-Party Netting Cycle
              </button>
            )}
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <label htmlFor="src-acct" className="mb-1 block text-xs text-zinc-400">
                Source Account
              </label>
              <select
                id="src-acct"
                value={effectiveSource}
                onChange={(e) => setSourceId(e.target.value)}
                className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100"
              >
                {transferableAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.accountNumber} ({a.institutionCode}) — ${Number(a.balance).toFixed(2)}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label htmlFor="dst-acct" className="mb-1 block text-xs text-zinc-400">
                Target Account
              </label>
              <select
                id="dst-acct"
                value={effectiveTarget}
                onChange={(e) => setTargetId(e.target.value)}
                className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100"
              >
                {directory.map((d) => (
                  <option key={d.id} value={d.id}>
                    {d.accountNumber} ({d.institutionCode} · {d.accountType})
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="grid gap-3 sm:grid-cols-3">
            <div>
              <label htmlFor="pay-amt" className="mb-1 block text-xs text-zinc-400">
                Amount (USD)
              </label>
              <input
                id="pay-amt"
                type="number"
                step="0.01"
                min="0.01"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                className="tabular-nums w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100"
              />
            </div>
            <div>
              <label htmlFor="pay-rail" className="mb-1 block text-xs text-zinc-400">
                Clearing Rail Strategy
              </label>
              <select
                id="pay-rail"
                value={railType}
                onChange={(e) => setRailType(e.target.value as RailType)}
                className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-xs text-zinc-100"
              >
                <option value="RTGS_INSTANT">RTGS Instant (pacs.008)</option>
                <option value="MULTILATERAL_NETTED">Multilateral Netted Batch</option>
                <option value="CROSS_RAIL_ACH">Cross-Rail ACH</option>
              </select>
            </div>
            <div>
              <label htmlFor="idemp-key" className="mb-1 block text-xs text-zinc-400">
                Idempotency-Key
              </label>
              <div className="flex gap-1.5">
                <input
                  id="idemp-key"
                  value={idempKey}
                  onChange={(e) => setIdempKey(e.target.value)}
                  className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-2.5 py-2 font-mono text-xs text-zinc-100"
                />
                <button
                  type="button"
                  title="New Idempotency Key"
                  onClick={() => setIdempKey(`sg-${crypto.randomUUID().slice(0, 8)}`)}
                  className="rounded-lg border border-zinc-800 bg-zinc-950 px-2.5 text-zinc-400 hover:text-zinc-100"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                </button>
              </div>
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2 pt-1">
            <button
              type="submit"
              disabled={busy || !effectiveSource || !effectiveTarget}
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-4 py-2 text-xs font-medium text-white transition hover:bg-indigo-500 disabled:opacity-50"
            >
              <Play className="h-3.5 w-3.5" />
              Execute Payment
            </button>
            <button
              type="button"
              disabled={busy || !effectiveSource || !effectiveTarget || !idempKey.trim()}
              onClick={() => submitTransfer(idempKey)}
              className="inline-flex items-center gap-1.5 rounded-lg border border-zinc-700 bg-zinc-900 px-3 py-2 text-xs text-zinc-200 hover:border-zinc-500 disabled:opacity-50"
            >
              <Repeat className="h-3.5 w-3.5" />
              Replay Same Key
            </button>
            <button
              type="button"
              disabled={busy || !effectiveSource || !effectiveTarget || !idempKey.trim()}
              onClick={() => submitTransfer(idempKey, Number(amount) + 1)}
              className="inline-flex items-center gap-1.5 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-200 hover:bg-rose-500/20 disabled:opacity-50"
            >
              <ShieldAlert className="h-3.5 w-3.5" />
              Test Tamper (422)
            </button>
          </div>
        </form>

        {/* Chaos Fault Injection Panel */}
        <div className="space-y-4 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-5">
          <div className="flex items-center justify-between">
            <div>
              <h2 className="flex items-center gap-1.5 text-sm font-semibold text-zinc-100">
                <AlertTriangle className="h-4 w-4 text-amber-400" />
                Clearing Chaos Fault Injector
              </h2>
              <p className="text-xs text-zinc-400">
                Inject rail faults to trigger Saga automatic compensating reversals
              </p>
            </div>
          </div>

          <div className="space-y-2.5 text-xs">
            {[
              { key: 'injectRejection', label: 'Inject ISO 20022 pacs.002 RJCT (triggers compensation)' },
              { key: 'injectTimeout', label: 'Inject Gateway Timeout (TIMO → compensation)' },
              { key: 'injectDuplicateCallback', label: 'Inject Duplicate pacs.002 Callback Probe' },
            ].map((item) => (
              <label
                key={item.key}
                className="flex cursor-pointer items-center justify-between rounded-lg border border-zinc-800/80 bg-zinc-950/70 px-3 py-2"
              >
                <span className="text-zinc-300">{item.label}</span>
                <input
                  type="checkbox"
                  disabled={!isOps}
                  checked={Boolean(chaosDraft[item.key as keyof ChaosConfigDto])}
                  onChange={(e) => setChaosDraft({ ...chaosDraft, [item.key]: e.target.checked })}
                  className="h-4 w-4 accent-indigo-500"
                />
              </label>
            ))}

            <div className="grid grid-cols-2 gap-2.5 pt-1">
              <div>
                <label htmlFor="chaos-code" className="mb-1 block text-[11px] text-zinc-400">
                  Rejection Code
                </label>
                <input
                  id="chaos-code"
                  disabled={!isOps}
                  value={chaosDraft.rejectionReasonCode}
                  onChange={(e) => setChaosDraft({ ...chaosDraft, rejectionReasonCode: e.target.value })}
                  className="w-full rounded border border-zinc-800 bg-zinc-950 px-2.5 py-1.5 font-mono text-xs text-zinc-100"
                />
              </div>
              <div>
                <label htmlFor="chaos-lat" className="mb-1 block text-[11px] text-zinc-400">
                  Simulated Delay (ms)
                </label>
                <input
                  id="chaos-lat"
                  type="number"
                  min={0}
                  max={5000}
                  disabled={!isOps}
                  value={chaosDraft.simulatedLatencyMs}
                  onChange={(e) => setChaosDraft({ ...chaosDraft, simulatedLatencyMs: Number(e.target.value) })}
                  className="tabular-nums w-full rounded border border-zinc-800 bg-zinc-950 px-2.5 py-1.5 font-mono text-xs text-zinc-100"
                />
              </div>
            </div>
          </div>

          {isOps ? (
            <button
              type="button"
              disabled={busy}
              onClick={saveChaos}
              className="w-full rounded-lg border border-amber-500/40 bg-amber-500/10 py-2 text-xs font-medium text-amber-200 transition hover:bg-amber-500/20"
            >
              Apply Chaos Profile
            </button>
          ) : (
            <p className="text-[11px] text-zinc-500">Sign in as Operator or Admin to modify chaos settings.</p>
          )}
        </div>
      </div>

      {/* Triage Dossier */}
      {triage && (
        <div className="rounded-xl border border-indigo-500/30 bg-indigo-950/20 p-4">
          <div className="mb-2 flex items-center justify-between">
            <div className="flex items-center gap-2 text-xs font-semibold text-indigo-300">
              <Sparkles className="h-4 w-4" />
              Incident Triage Report ({triage.analyzerMode}) — {triage.classification}
            </div>
            <button
              type="button"
              onClick={() => setTriage(null)}
              className="text-xs text-zinc-400 hover:text-zinc-200"
            >
              Dismiss
            </button>
          </div>
          <p className="whitespace-pre-wrap text-xs text-zinc-200">{triage.analysis}</p>
          <p className="mt-2 font-mono text-[11px] text-zinc-500">PII-Redacted Trace: {triage.redactedTrace}</p>
        </div>
      )}

      {/* Sagas Table */}
      <div className="overflow-hidden rounded-xl border border-zinc-800 bg-zinc-900/40">
        <div className="flex items-center justify-between border-b border-zinc-800 px-5 py-3">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-zinc-400">
            Distributed Payment Sagas ({sagas.length})
          </h3>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-zinc-800 bg-zinc-950/60 text-[11px] text-zinc-400">
              <tr>
                <th className="px-4 py-2.5">Saga / Corr ID</th>
                <th className="px-4 py-2.5">Route</th>
                <th className="px-4 py-2.5">Rail &amp; Shard</th>
                <th className="px-4 py-2.5 text-right">Amount</th>
                <th className="px-4 py-2.5">State</th>
                <th className="px-4 py-2.5">Journals</th>
                <th className="px-4 py-2.5 text-right">Inspect</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-800/70">
              {sagas.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-4 py-8 text-center text-zinc-500">
                    No sagas recorded yet. Initiate a payment or seed a 4-party netting cycle above.
                  </td>
                </tr>
              ) : (
                sagas.map((s) => (
                  <tr key={s.id} className="hover:bg-zinc-900/60">
                    <td className="px-4 py-2.5 font-mono text-[11px] text-zinc-300">
                      <div>{s.id.slice(0, 8)}…</div>
                      <div className="text-zinc-500">{s.correlationId.slice(0, 12)}</div>
                    </td>
                    <td className="px-4 py-2.5 text-zinc-300">
                      <div className="font-medium">
                        {s.sourceInstitution} → {s.targetInstitution}
                      </div>
                      <div className="font-mono text-[11px] text-zinc-500">
                        {s.sourceAccountNumber} → {s.targetAccountNumber}
                      </div>
                    </td>
                    <td className="px-4 py-2.5 font-mono text-[11px] text-zinc-300">
                      <div>{s.railType}</div>
                      <div className="text-zinc-500">Shard S{s.clearingShardIndex ?? '-'}</div>
                    </td>
                    <td className="tabular-nums px-4 py-2.5 text-right font-mono text-zinc-100">
                      ${Number(s.amount).toFixed(2)}
                      <div className="text-[10px] text-zinc-500">fee ${Number(s.feeAmount).toFixed(2)}</div>
                    </td>
                    <td className="px-4 py-2.5">
                      <StatusBadge value={s.state} />
                      {s.failureCode && (
                        <div className="mt-1 font-mono text-[10px] text-rose-400">{s.failureCode}</div>
                      )}
                    </td>
                    <td className="px-4 py-2.5 font-mono text-[10px] text-zinc-400">
                      {s.reservationJournalId && <div>R: {s.reservationJournalId.slice(0, 8)}</div>}
                      {s.settlementJournalId && <div className="text-emerald-400">S: {s.settlementJournalId.slice(0, 8)}</div>}
                      {s.compensationJournalId && <div className="text-rose-400">C: {s.compensationJournalId.slice(0, 8)}</div>}
                    </td>
                    <td className="px-4 py-2.5 text-right">
                      {(isOps || role === 'AUDITOR') && (
                        <button
                          type="button"
                          onClick={() => runTriage(s.id)}
                          className="rounded border border-zinc-700 px-2 py-1 text-[11px] text-zinc-300 hover:border-indigo-500 hover:text-indigo-300"
                        >
                          Diagnose
                        </button>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Transactional Outbox Queue */}
      {(isOps || role === 'AUDITOR') && (
        <div className="overflow-hidden rounded-xl border border-zinc-800 bg-zinc-900/40">
          <div className="border-b border-zinc-800 px-5 py-3">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-zinc-400">
              Transactional Outbox Events ({outbox.length})
            </h3>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-zinc-800 bg-zinc-950/60 text-[11px] text-zinc-400">
                <tr>
                  <th className="px-4 py-2">Event ID</th>
                  <th className="px-4 py-2">Type</th>
                  <th className="px-4 py-2">Status</th>
                  <th className="px-4 py-2">Attempts</th>
                  <th className="px-4 py-2">Error</th>
                  <th className="px-4 py-2 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-zinc-800/70">
                {outbox.slice(0, 10).map((ev) => (
                  <tr key={ev.id}>
                    <td className="px-4 py-2 font-mono text-[11px] text-zinc-400">{ev.id.slice(0, 8)}</td>
                    <td className="px-4 py-2 font-mono text-[11px] text-zinc-200">{ev.eventType}</td>
                    <td className="px-4 py-2">
                      <StatusBadge value={ev.status} />
                    </td>
                    <td className="tabular-nums px-4 py-2 font-mono text-zinc-300">{ev.attemptCount}</td>
                    <td className="px-4 py-2 text-[11px] text-rose-400">{ev.lastError ?? '—'}</td>
                    <td className="px-4 py-2 text-right">
                      {ev.status === 'DEAD_LETTER' && isOps && (
                        <button
                          type="button"
                          onClick={async () => {
                            await api.replayOutbox(ev.id);
                            await onRefreshAll();
                          }}
                          className="rounded border border-amber-500/40 px-2 py-0.5 text-[11px] text-amber-300"
                        >
                          Replay DLQ
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}
