import type { SagaState } from '../types/settlegrid';

const STYLES: Record<string, string> = {
  SETTLED: 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300',
  DELIVERED: 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300',
  COMPLETED: 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300',
  BATCH_QUEUED: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  PENDING: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  COMPENSATED: 'border-rose-500/30 bg-rose-500/10 text-rose-300',
  FAILED: 'border-rose-500/30 bg-rose-500/10 text-rose-300',
  DEAD_LETTER: 'border-rose-500/30 bg-rose-500/10 text-rose-300',
  BLOCKED_SSRF: 'border-rose-500/30 bg-rose-500/10 text-rose-300',
  FUNDS_RESERVED: 'border-indigo-500/30 bg-indigo-500/10 text-indigo-300',
  CLEARING_SUBMITTED: 'border-indigo-500/30 bg-indigo-500/10 text-indigo-300',
  COMPENSATING: 'border-orange-500/30 bg-orange-500/10 text-orange-300',
};

export function StatusBadge({ value }: { value: SagaState | string }) {
  const cls = STYLES[value] ?? 'border-zinc-700 bg-zinc-800/70 text-zinc-300';
  return (
    <span
      className={`inline-flex items-center rounded border px-2 py-0.5 font-mono text-[11px] font-medium tracking-tight ${cls}`}
    >
      {value}
    </span>
  );
}
