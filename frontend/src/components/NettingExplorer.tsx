import { useState } from 'react';
import { ArrowRight, CheckCircle2, GitMerge, Play } from 'lucide-react';
import { api, ApiProblemError } from '../api/client';
import type { DirectedObligation, NettingBatchSummary, NettingPreview, Role } from '../types/settlegrid';

interface Props {
  role: Role;
  preview: NettingPreview | null;
  batches: NettingBatchSummary[];
  onRefreshAll: () => Promise<void>;
}

function ObligationGraphSvg({
  title,
  edges,
  netPositions,
  strokeColor,
}: {
  title: string;
  edges: DirectedObligation[];
  netPositions: Record<string, number>;
  strokeColor: string;
}) {
  const nodes = Array.from(
    new Set([
      ...Object.keys(netPositions),
      ...edges.flatMap((e) => [e.payerInstitution, e.receiverInstitution]),
    ]),
  ).sort();

  const cx = 180;
  const cy = 115;
  const r = 74;
  const coords = new Map<string, { x: number; y: number }>();
  nodes.forEach((n, idx) => {
    const angle = (2 * Math.PI * idx) / Math.max(nodes.length, 1) - Math.PI / 2;
    coords.set(n, { x: cx + r * Math.cos(angle), y: cy + r * Math.sin(angle) });
  });

  const markerId = `arrow-${title.replace(/\s+/g, '-').toLowerCase()}`;

  return (
    <div className="rounded-lg border border-zinc-800 bg-zinc-950/70 p-3">
      <div className="mb-2 flex items-center justify-between text-xs">
        <span className="font-medium text-zinc-200">{title}</span>
        <span className="tabular-nums font-mono text-[11px] text-zinc-400">{edges.length} edge(s)</span>
      </div>
      {nodes.length === 0 ? (
        <div className="flex h-52 items-center justify-center text-xs text-zinc-500">
          No pending obligations in netting window
        </div>
      ) : (
        <svg viewBox="0 0 360 230" className="h-52 w-full" role="img" aria-label={title}>
          <defs>
            <marker
              id={markerId}
              markerWidth="7"
              markerHeight="7"
              refX="18"
              refY="3.5"
              orient="auto"
            >
              <polygon points="0 0, 7 3.5, 0 7" fill={strokeColor} />
            </marker>
          </defs>
          {edges.map((e, idx) => {
            const p1 = coords.get(e.payerInstitution);
            const p2 = coords.get(e.receiverInstitution);
            if (!p1 || !p2) {
              return null;
            }
            const hasReverse = edges.some(
              (other) =>
                other.payerInstitution === e.receiverInstitution &&
                other.receiverInstitution === e.payerInstitution,
            );
            const dx = p2.x - p1.x;
            const dy = p2.y - p1.y;
            const len = Math.hypot(dx, dy) || 1;
            const nx = -dy / len;
            const ny = dx / len;
            const offset = hasReverse ? 10 : 0;
            const x1 = p1.x + nx * offset;
            const y1 = p1.y + ny * offset;
            const x2 = p2.x + nx * offset;
            const y2 = p2.y + ny * offset;
            const mx = (x1 + x2) / 2 + nx * 6;
            const my = (y1 + y2) / 2 + ny * 6 - 3;
            return (
              <g key={`${e.payerInstitution}-${e.receiverInstitution}-${idx}`}>
                <line
                  x1={x1}
                  y1={y1}
                  x2={x2}
                  y2={y2}
                  stroke={strokeColor}
                  strokeWidth="1.75"
                  strokeOpacity="0.85"
                  markerEnd={`url(#${markerId})`}
                />
                <text
                  x={mx}
                  y={my}
                  textAnchor="middle"
                  className="fill-zinc-300 font-mono text-[9px]"
                >
                  ${Number(e.amount).toFixed(0)}
                </text>
              </g>
            );
          })}
          {nodes.map((node) => {
            const pt = coords.get(node)!;
            const net = Number(netPositions[node] ?? 0);
            return (
              <g key={node}>
                <circle
                  cx={pt.x}
                  cy={pt.y}
                  r="19"
                  fill="#09090b"
                  stroke={net > 0 ? '#10b981' : net < 0 ? '#f59e0b' : '#52525b'}
                  strokeWidth="2"
                />
                <text x={pt.x} y={pt.y - 1} textAnchor="middle" className="fill-zinc-100 font-mono text-[8px] font-semibold">
                  {node.replace('INST_', '')}
                </text>
                <text
                  x={pt.x}
                  y={pt.y + 9}
                  textAnchor="middle"
                  className={`font-mono text-[7px] ${
                    net > 0 ? 'fill-emerald-400' : net < 0 ? 'fill-amber-400' : 'fill-zinc-400'
                  }`}
                >
                  {net >= 0 ? `+${net.toFixed(0)}` : net.toFixed(0)}
                </text>
              </g>
            );
          })}
        </svg>
      )}
    </div>
  );
}

export function NettingExplorer({ role, preview, batches, onRefreshAll }: Props) {
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);

  const isOps = role === 'ADMIN' || role === 'OPERATOR';
  const multi = preview?.multilateralResult;
  const bilateral = preview?.bilateralBaseline;

  async function executeBatch() {
    setBusy(true);
    setFeedback(null);
    try {
      const res = await api.executeNetting('USD');
      setFeedback({
        kind: 'ok',
        text: `Batch ${res.batchId.slice(0, 8)} settled ${res.obligationCount} obligations in ${res.netTransferCount} net leg(s), saving ${Number(res.liquiditySavingsPct).toFixed(2)}% liquidity.`,
      });
      await onRefreshAll();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setFeedback({ kind: 'err', text: `${err.errorCode}: ${err.message}` });
      } else {
        setFeedback({ kind: 'err', text: 'Failed to execute netting batch' });
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="space-y-6">
      {feedback && (
        <div
          className={`rounded-lg border px-4 py-2.5 text-xs ${
            feedback.kind === 'ok'
              ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-200'
              : 'border-rose-500/30 bg-rose-500/10 text-rose-200'
          }`}
        >
          {feedback.text}
        </div>
      )}

      {/* Header & Execute Control */}
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5">
        <div>
          <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-100">
            <GitMerge className="h-4 w-4 text-emerald-400" />
            Multilateral Liquidity Netting Engine (USD Queue)
          </h2>
          <p className="mt-0.5 text-xs text-zinc-400">
            Compares Gross Settlement vs Pairwise Bilateral Offset vs O(N log N) Multilateral Graph Min-Transfer
          </p>
        </div>
        {isOps && (
          <button
            type="button"
            disabled={busy || !multi || multi.obligationCount === 0}
            onClick={executeBatch}
            className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 px-4 py-2 text-xs font-medium text-white transition hover:bg-emerald-500 disabled:opacity-40"
          >
            <Play className="h-3.5 w-3.5" />
            Execute Netting Batch ({multi?.obligationCount ?? 0} queued)
          </button>
        )}
      </div>

      {/* Quantitative Comparison Cards */}
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <div className="rounded-xl border border-zinc-800 bg-zinc-900/40 p-4">
          <div className="text-[11px] text-zinc-400">Gross Pending Volume</div>
          <div className="tabular-nums mt-1 font-mono text-xl font-semibold text-zinc-100">
            ${Number(multi?.grossVolume ?? 0).toFixed(2)}
          </div>
          <div className="mt-1 text-[11px] text-zinc-500">{multi?.obligationCount ?? 0} gross transfers</div>
        </div>
        <div className="rounded-xl border border-zinc-800 bg-zinc-900/40 p-4">
          <div className="text-[11px] text-zinc-400">Bilateral Baseline</div>
          <div className="tabular-nums mt-1 font-mono text-xl font-semibold text-amber-300">
            ${Number(bilateral?.netVolume ?? 0).toFixed(2)}
          </div>
          <div className="mt-1 text-[11px] text-zinc-500">
            {bilateral?.netTransferCount ?? 0} legs · {Number(bilateral?.liquiditySavingsPct ?? 0).toFixed(1)}% saved
          </div>
        </div>
        <div className="rounded-xl border border-emerald-500/30 bg-emerald-950/15 p-4">
          <div className="text-[11px] text-emerald-300">Multilateral Net Volume</div>
          <div className="tabular-nums mt-1 font-mono text-xl font-semibold text-emerald-400">
            ${Number(multi?.netVolume ?? 0).toFixed(2)}
          </div>
          <div className="mt-1 text-[11px] text-emerald-300/80">
            {multi?.netTransferCount ?? 0} leg(s) · {Number(multi?.liquiditySavingsPct ?? 0).toFixed(1)}% liquidity saved
          </div>
        </div>
        <div className="rounded-xl border border-zinc-800 bg-zinc-900/40 p-4">
          <div className="text-[11px] text-zinc-400">Zero-Sum Conservation Proof</div>
          <div className="mt-1 flex items-center gap-1.5 font-mono text-sm font-semibold text-emerald-400">
            <CheckCircle2 className="h-4 w-4" />
            {multi?.zeroSumVerified ? 'VERIFIED (Σ net = 0)' : 'PENDING'}
          </div>
          <div className="mt-1 text-[11px] text-zinc-500">Min-heap debt simplification</div>
        </div>
      </div>

      {/* Directed Graph Visualization */}
      <div className="grid gap-4 lg:grid-cols-2">
        <ObligationGraphSvg
          title="Before Netting: Gross Obligations"
          edges={preview?.grossObligations ?? []}
          netPositions={multi?.netPositions ?? {}}
          strokeColor="#f59e0b"
        />
        <ObligationGraphSvg
          title="After Netting: Minimum Settlement Legs"
          edges={multi?.legs ?? []}
          netPositions={multi?.netPositions ?? {}}
          strokeColor="#10b981"
        />
      </div>

      {/* Historical Batches Table */}
      <div className="overflow-hidden rounded-xl border border-zinc-800 bg-zinc-900/40">
        <div className="border-b border-zinc-800 px-5 py-3">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-zinc-400">
            Executed Multilateral Netting Batches ({batches.length})
          </h3>
        </div>
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-zinc-800 bg-zinc-950/60 text-[11px] text-zinc-400">
              <tr>
                <th className="px-4 py-2.5">Batch ID</th>
                <th className="px-4 py-2.5">Obligations → Net Legs</th>
                <th className="px-4 py-2.5 text-right">Gross vs Net</th>
                <th className="px-4 py-2.5 text-right">Bilateral Baseline</th>
                <th className="px-4 py-2.5 text-right">Liquidity Saved</th>
                <th className="px-4 py-2.5">Net Settlement Legs</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-zinc-800/70">
              {batches.length === 0 ? (
                <tr>
                  <td colSpan={6} className="px-4 py-8 text-center text-zinc-500">
                    No executed batches yet. Queue MULTILATERAL_NETTED payments and execute a batch above.
                  </td>
                </tr>
              ) : (
                batches.map((b) => (
                  <tr key={b.batchId} className="hover:bg-zinc-900/60">
                    <td className="px-4 py-2.5 font-mono text-[11px] text-zinc-300">
                      {b.batchId.slice(0, 8)}…
                      <div className="text-[10px] text-zinc-500">
                        {b.ledgerJournalId ? `JRN ${b.ledgerJournalId.slice(0, 8)}` : '—'}
                      </div>
                    </td>
                    <td className="tabular-nums px-4 py-2.5 font-mono text-zinc-200">
                      {b.obligationCount} → {b.netTransferCount}
                    </td>
                    <td className="tabular-nums px-4 py-2.5 text-right font-mono">
                      <span className="text-zinc-400">${Number(b.grossVolume).toFixed(2)}</span>{' '}
                      <ArrowRight className="inline h-3 w-3 text-zinc-500" />{' '}
                      <span className="text-emerald-400">${Number(b.netVolume).toFixed(2)}</span>
                    </td>
                    <td className="tabular-nums px-4 py-2.5 text-right font-mono text-zinc-400">
                      {b.bilateralTransferCount} legs (${Number(b.bilateralVolume).toFixed(2)})
                    </td>
                    <td className="tabular-nums px-4 py-2.5 text-right font-mono font-semibold text-emerald-400">
                      {Number(b.liquiditySavingsPct).toFixed(2)}%
                    </td>
                    <td className="px-4 py-2.5 font-mono text-[11px] text-zinc-300">
                      {b.netSettlementLegs.length === 0
                        ? 'Perfect zero-transfer cycle offset'
                        : b.netSettlementLegs
                            .map((l) => `${l.payerInstitution}→${l.receiverInstitution} $${Number(l.amount).toFixed(2)}`)
                            .join(', ')}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
