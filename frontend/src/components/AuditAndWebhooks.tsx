import { useState, type FormEvent } from 'react';
import { CheckCircle2, Link2, Send, Shield, Trash2 } from 'lucide-react';
import { api, ApiProblemError } from '../api/client';
import type {
  AuditLogEntry,
  AuditVerificationReport,
  Role,
  WebhookDelivery,
  WebhookEndpointView,
} from '../types/settlegrid';
import { StatusBadge } from './StatusBadge';

interface Props {
  role: Role;
  auditLogs: AuditLogEntry[];
  auditReport: AuditVerificationReport | null;
  webhooks: WebhookEndpointView[];
  deliveries: WebhookDelivery[];
  onRefreshAll: () => Promise<void>;
}

export function AuditAndWebhooks({ role, auditLogs, auditReport, webhooks, deliveries, onRefreshAll }: Props) {
  const [targetUrl, setTargetUrl] = useState('https://webhook.site/settlegrid-demo');
  const [signingSecret, setSigningSecret] = useState('whsec_demo_signing_key_2026_32bytes');
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'ok' | 'err'; text: string } | null>(null);

  const canReadAudit = role === 'ADMIN' || role === 'AUDITOR' || role === 'OPERATOR';
  const canManageWebhooks = role === 'ADMIN' || role === 'OPERATOR' || role === 'MERCHANT';

  async function handleRegister(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setFeedback(null);
    try {
      await api.registerWebhook(targetUrl, signingSecret);
      setFeedback({ kind: 'ok', text: 'Webhook registered with AES-256-GCM encrypted secret.' });
      await onRefreshAll();
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setFeedback({ kind: 'err', text: `${err.status} ${err.errorCode}: ${err.message}` });
      } else {
        setFeedback({ kind: 'err', text: 'Webhook registration failed' });
      }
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

      {/* Cryptographic Hash-Chained Audit Trail */}
      {canReadAudit && (
        <div className="space-y-4 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-semibold text-zinc-100">
                <Shield className="h-4 w-4 text-emerald-400" />
                Tamper-Evident SHA-256 Audit Chain
              </h2>
              <p className="text-xs text-zinc-400">
                Sequential cryptographic linkage (seq_num, prev_hash, chain_hash) with PII-masked actors
              </p>
            </div>
            {auditReport && (
              <span
                className={`inline-flex items-center gap-1.5 rounded border px-3 py-1 font-mono text-xs ${
                  auditReport.valid
                    ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300'
                    : 'border-rose-500/30 bg-rose-500/10 text-rose-300'
                }`}
              >
                <CheckCircle2 className="h-3.5 w-3.5" />
                {auditReport.valid
                  ? `VERIFIED (${auditReport.totalRecordsVerified} records)`
                  : `BROKEN @ seq ${auditReport.firstBrokenSeqNum}`}
              </span>
            )}
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-zinc-800 bg-zinc-950/60 text-[11px] text-zinc-400">
                <tr>
                  <th className="px-3 py-2">#</th>
                  <th className="px-3 py-2">Event</th>
                  <th className="px-3 py-2">Masked Actor</th>
                  <th className="px-3 py-2">Prev Hash</th>
                  <th className="px-3 py-2">Chain Hash</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-zinc-800/70 font-mono text-[11px]">
                {auditLogs.slice(0, 12).map((log) => (
                  <tr key={log.id}>
                    <td className="tabular-nums px-3 py-2 text-zinc-400">{log.seqNum}</td>
                    <td className="px-3 py-2 text-zinc-200">{log.eventType}</td>
                    <td className="px-3 py-2 text-zinc-400">{log.actorMasked}</td>
                    <td className="px-3 py-2 text-zinc-500">{log.prevHash.slice(0, 14)}…</td>
                    <td className="px-3 py-2 text-emerald-400">{log.chainHash.slice(0, 14)}…</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* SSRF-Hardened Webhooks */}
      {(canManageWebhooks || canReadAudit) && (
        <div className="grid gap-6 lg:grid-cols-12">
          {canManageWebhooks ? (
            <form
              onSubmit={handleRegister}
              className="space-y-3 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-5"
            >
              <h3 className="flex items-center gap-2 text-sm font-semibold text-zinc-100">
                <Link2 className="h-4 w-4 text-indigo-400" />
                SSRF-Hardened Webhook Endpoint
              </h3>
              <p className="text-xs text-zinc-400">
                Secrets encrypted with AES-256-GCM; loopback, private &amp; metadata IPs are blocked.
              </p>
              <div>
                <label htmlFor="wh-url" className="mb-1 block text-xs text-zinc-400">
                  Target HTTPS URL
                </label>
                <input
                  id="wh-url"
                  required
                  value={targetUrl}
                  onChange={(e) => setTargetUrl(e.target.value)}
                  className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 font-mono text-xs text-zinc-100"
                />
              </div>
              <div>
                <label htmlFor="wh-sec" className="mb-1 block text-xs text-zinc-400">
                  HMAC Signing Secret (min 16 chars)
                </label>
                <input
                  id="wh-sec"
                  required
                  minLength={16}
                  value={signingSecret}
                  onChange={(e) => setSigningSecret(e.target.value)}
                  className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 font-mono text-xs text-zinc-100"
                />
              </div>
              <div className="flex flex-wrap gap-2 pt-1">
                <button
                  type="submit"
                  disabled={busy}
                  className="rounded-lg bg-indigo-600 px-3.5 py-2 text-xs font-medium text-white hover:bg-indigo-500 disabled:opacity-50"
                >
                  Register Webhook
                </button>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => setTargetUrl('http://169.254.169.254/latest/meta-data')}
                  className="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-200 disabled:opacity-50"
                >
                  Fill SSRF Probe URL
                </button>
                <button
                  type="button"
                  disabled={busy || webhooks.filter((w) => w.active).length === 0}
                  onClick={async () => {
                    setBusy(true);
                    setFeedback(null);
                    try {
                      await api.testWebhookDispatch();
                      setFeedback({ kind: 'ok', text: 'Test webhook ping dispatched to active endpoints.' });
                      await onRefreshAll();
                    } catch (err) {
                      if (err instanceof ApiProblemError) {
                        setFeedback({ kind: 'err', text: `${err.status} ${err.errorCode}: ${err.message}` });
                      } else {
                        setFeedback({ kind: 'err', text: 'Test webhook dispatch failed' });
                      }
                    } finally {
                      setBusy(false);
                    }
                  }}
                  className="inline-flex items-center gap-1 rounded-lg border border-zinc-700 px-3 py-2 text-xs text-zinc-200 disabled:opacity-40"
                >
                  <Send className="h-3 w-3" /> Test Ping
                </button>
              </div>
            </form>
          ) : (
            <div className="space-y-2 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-5">
              <h3 className="flex items-center gap-2 text-sm font-semibold text-zinc-100">
                <Link2 className="h-4 w-4 text-indigo-400" />
                Webhook Audit Inspection (Read-Only)
              </h3>
              <p className="text-xs text-zinc-400">
                Inspect registered merchant webhook targets and SSRF/HMAC delivery logs. Registering or mutating
                endpoints requires Merchant, Operator, or Admin privileges.
              </p>
            </div>
          )}

          <div className="space-y-4 rounded-xl border border-zinc-800 bg-zinc-900/50 p-5 lg:col-span-7">
            <h3 className="text-sm font-semibold text-zinc-100">Registered Endpoints &amp; Deliveries</h3>
            <div className="space-y-2">
              {webhooks.length === 0 ? (
                <div className="rounded-lg border border-zinc-800/70 bg-zinc-950/50 px-3 py-4 text-center text-xs text-zinc-500">
                  No webhook endpoints registered yet.
                </div>
              ) : (
                webhooks.map((w) => (
                  <div
                    key={w.id}
                    className="flex items-center justify-between rounded-lg border border-zinc-800 bg-zinc-950/70 px-3 py-2 text-xs"
                  >
                    <span className="truncate font-mono text-zinc-300">{w.targetUrl}</span>
                    <div className="flex items-center gap-2">
                      <StatusBadge value={w.active ? 'ACTIVE' : 'INACTIVE'} />
                      {w.active && canManageWebhooks && (
                        <button
                          type="button"
                          disabled={busy}
                          aria-label={`Deactivate ${w.targetUrl}`}
                          onClick={async () => {
                            setBusy(true);
                            setFeedback(null);
                            try {
                              await api.deactivateWebhook(w.id);
                              setFeedback({ kind: 'ok', text: `Deactivated webhook ${w.targetUrl}.` });
                              await onRefreshAll();
                            } catch (err) {
                              if (err instanceof ApiProblemError) {
                                setFeedback({ kind: 'err', text: `${err.status} ${err.errorCode}: ${err.message}` });
                              } else {
                                setFeedback({ kind: 'err', text: 'Failed to deactivate webhook' });
                              }
                            } finally {
                              setBusy(false);
                            }
                          }}
                          className="text-zinc-500 hover:text-rose-400 disabled:opacity-40"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>
                ))
              )}
            </div>
            <div className="space-y-1.5 pt-2">
              {deliveries.length === 0 ? (
                <div className="rounded border border-zinc-800/70 bg-zinc-950/40 px-3 py-3 text-center text-[11px] text-zinc-500">
                  No webhook deliveries recorded yet.
                </div>
              ) : (
                deliveries.slice(0, 6).map((d) => (
                  <div
                    key={d.id}
                    className="flex items-center justify-between gap-2 rounded border border-zinc-800/70 bg-zinc-950/50 px-3 py-1.5 font-mono text-[11px]"
                  >
                    <span className="text-zinc-300">{d.eventType}</span>
                    <StatusBadge value={d.status} />
                    <span className="truncate text-zinc-500">{d.httpStatus ?? d.errorMessage ?? '—'}</span>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
