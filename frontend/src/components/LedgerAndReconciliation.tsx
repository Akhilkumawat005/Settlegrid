import { CheckCircle2, Database, Layers, ShieldAlert } from 'lucide-react';
import type { AccountSnapshot, JournalWithPostings, ReconciliationReport } from '../types/settlegrid';

interface Props {
  accounts: AccountSnapshot[];
  reconciliation: ReconciliationReport | null;
  journals: JournalWithPostings[];
}

export function LedgerAndReconciliation({ accounts, reconciliation, journals }: Props) {
  const externalAccounts = accounts.filter((a) => !a.accountType.startsWith('SYSTEM_'));
  const clearingShards = (reconciliation?.hotShardDistribution ?? []).filter(
    (s) => s.shardType === 'SYSTEM_CLEARING_SHARD' && s.currency === 'USD',
  );
  const maxShardCount = Math.max(1, ...clearingShards.map((s) => s.postingCount));

  return (
    <div className="space-y-6">
      {/* Accounts Overview */}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {externalAccounts.map((a) => (
          <div key={a.id} className="rounded-xl border border-zinc-800 bg-zinc-900/50 p-4">
            <div className="flex items-center justify-between text-xs">
              <span className="font-mono font-semibold text-zinc-200">{a.accountNumber}</span>
              <span className="rounded border border-zinc-800 bg-zinc-950 px-1.5 py-0.5 font-mono text-[10px] text-zinc-400">
                {a.institutionCode}
              </span>
            </div>
            <div className="tabular-nums mt-2 font-mono text-2xl font-semibold text-zinc-100">
              ${Number(a.balance).toFixed(2)}{' '}
              <span className="text-xs font-normal text-zinc-500">{a.currency}</span>
            </div>
            <div className="mt-1 flex items-center justify-between text-[11px] text-zinc-500">
              <span>{a.accountType}</span>
              <span className="tabular-nums font-mono">Reserved: ${Number(a.reservedBalance).toFixed(2)}</span>
            </div>
          </div>
        ))}
      </div>

      {/* Dual-Layer Reconciliation */}
      {reconciliation && (
        <div className="grid gap-6 lg:grid-cols-12">
          <div className="space-y-4 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-6">
            <div className="flex items-center justify-between">
              <h3 className="flex items-center gap-2 text-sm font-semibold text-zinc-100">
                <Layers className="h-4 w-4 text-indigo-400" />
                Dual-Layer Reconciliation Proof
              </h3>
              {reconciliation.fullyReconciled ? (
                <span className="inline-flex items-center gap-1 rounded border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 font-mono text-[11px] text-emerald-300">
                  <CheckCircle2 className="h-3.5 w-3.5" /> ZERO DRIFT
                </span>
              ) : (
                <span className="inline-flex items-center gap-1 rounded border border-rose-500/30 bg-rose-500/10 px-2.5 py-0.5 font-mono text-[11px] text-rose-300">
                  <ShieldAlert className="h-3.5 w-3.5" /> DRIFT DETECTED
                </span>
              )}
            </div>

            <div className="grid grid-cols-3 gap-2 text-xs">
              <div className="rounded-lg border border-zinc-800 bg-zinc-950 p-3">
                <div className="text-[11px] text-zinc-500">Journals</div>
                <div className="tabular-nums mt-0.5 font-mono text-base font-semibold text-zinc-100">
                  {reconciliation.totalJournals}
                </div>
              </div>
              <div className="rounded-lg border border-zinc-800 bg-zinc-950 p-3">
                <div className="text-[11px] text-zinc-500">Immutable Postings</div>
                <div className="tabular-nums mt-0.5 font-mono text-base font-semibold text-zinc-100">
                  {reconciliation.totalPostings}
                </div>
              </div>
              <div className="rounded-lg border border-zinc-800 bg-zinc-950 p-3">
                <div className="text-[11px] text-zinc-500">Layer 2 Drifted Accts</div>
                <div className="tabular-nums mt-0.5 font-mono text-base font-semibold text-emerald-400">
                  {reconciliation.driftedAccountCount}
                </div>
              </div>
            </div>

            <div className="space-y-1.5 text-xs">
              {reconciliation.layer1CurrencyTotals.map((c) => (
                <div
                  key={c.currency}
                  className="flex items-center justify-between rounded-lg border border-zinc-800/80 bg-zinc-950/60 px-3 py-2 font-mono text-[11px]"
                >
                  <span className="text-zinc-300">Layer 1 [{c.currency}]</span>
                  <span className="tabular-nums text-zinc-400">
                    DR ${Number(c.totalDebits).toFixed(4)} / CR ${Number(c.totalCredits).toFixed(4)}
                  </span>
                  <span className="tabular-nums text-emerald-400">Δ {Number(c.netDiscrepancy).toFixed(4)}</span>
                </div>
              ))}
            </div>
          </div>

          {/* Hot-Account Sharding Load Monitor */}
          <div className="space-y-3 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-6">
            <div>
              <h3 className="flex items-center gap-2 text-sm font-semibold text-zinc-100">
                <Database className="h-4 w-4 text-emerald-400" />
                Hot-Account Clearing Shard Distribution (S0–S7)
              </h3>
              <p className="text-xs text-zinc-400">
                Consistent-hashed sub-ledger buckets eliminating single-row FOR UPDATE contention
              </p>
            </div>
            <div className="space-y-2 pt-1">
              {clearingShards.map((s) => {
                const widthPct = Math.round((s.postingCount / maxShardCount) * 100);
                return (
                  <div key={s.accountNumber} className="space-y-1">
                    <div className="flex justify-between font-mono text-[11px]">
                      <span className="text-zinc-300">{s.accountNumber}</span>
                      <span className="tabular-nums text-zinc-400">
                        {s.postingCount} postings · bal ${Number(s.balance).toFixed(2)}
                      </span>
                    </div>
                    <div className="h-2 overflow-hidden rounded-full bg-zinc-950">
                      <div
                        className="h-full rounded-full bg-indigo-500/80 transition-all"
                        style={{ width: `${Math.max(widthPct, s.postingCount > 0 ? 6 : 0)}%` }}
                      />
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        </div>
      )}

      {/* Immutable Journal Ledger */}
      {reconciliation ? (
        <div className="overflow-hidden rounded-xl border border-zinc-800 bg-zinc-900/40">
          <div className="border-b border-zinc-800 px-5 py-3">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-zinc-400">
              Double-Entry Immutable Journals ({journals.length})
            </h3>
          </div>
          <div className="divide-y divide-zinc-800/70">
            {journals.slice(0, 15).map((j) => (
              <div key={j.id} className="px-5 py-3 text-xs">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="rounded border border-zinc-700 bg-zinc-950 px-2 py-0.5 font-mono text-[10px] text-zinc-300">
                      {j.entryType}
                    </span>
                    <span className="text-zinc-200">{j.description}</span>
                  </div>
                  <span className="font-mono text-[11px] text-zinc-500">{j.correlationId}</span>
                </div>
                <div className="mt-2 grid gap-1.5 sm:grid-cols-2 lg:grid-cols-3">
                  {j.postings.map((p) => (
                    <div
                      key={p.id}
                      className="flex items-center justify-between rounded border border-zinc-800/80 bg-zinc-950/60 px-2.5 py-1 font-mono text-[11px]"
                    >
                      <span className={p.direction === 'DEBIT' ? 'text-amber-300' : 'text-emerald-300'}>
                        {p.direction}
                      </span>
                      <span className="text-zinc-500">{p.accountId.slice(0, 8)}</span>
                      <span className="tabular-nums text-zinc-200">${Number(p.amount).toFixed(2)}</span>
                    </div>
                  ))}
                </div>
              </div>
            ))}
          </div>
        </div>
      ) : (
        <div className="rounded-xl border border-zinc-800 bg-zinc-900/40 p-5 text-xs text-zinc-400">
          System-wide dual-layer reconciliation, hot-shard metrics, and global journals are restricted to{' '}
          <span className="font-mono text-zinc-200">AUDITOR</span>,{' '}
          <span className="font-mono text-zinc-200">OPERATOR</span>, or{' '}
          <span className="font-mono text-zinc-200">ADMIN</span> roles.
        </div>
      )}
    </div>
  );
}
