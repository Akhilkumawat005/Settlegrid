import { useCallback, useEffect, useState } from 'react';
import { Activity, BookOpen, GitMerge, LogOut, RefreshCw, Shield, ShieldCheck } from 'lucide-react';
import { api } from './api/client';
import { AuditAndWebhooks } from './components/AuditAndWebhooks';
import { LedgerAndReconciliation } from './components/LedgerAndReconciliation';
import { LoginScreen } from './components/LoginScreen';
import { NettingExplorer } from './components/NettingExplorer';
import { SagaConsole } from './components/SagaConsole';
import type {
  AccountSnapshot,
  AuditLogEntry,
  AuditVerificationReport,
  AuthResponse,
  ChaosConfigDto,
  JournalWithPostings,
  NettingBatchSummary,
  NettingPreview,
  OutboxEventView,
  RecipientDirectoryEntry,
  ReconciliationReport,
  SagaView,
  UserProfile,
  WebhookDelivery,
  WebhookEndpointView,
} from './types/settlegrid';

type TabKey = 'sagas' | 'netting' | 'ledger' | 'security';

export function App() {
  const [user, setUser] = useState<UserProfile | null>(null);
  const [booting, setBooting] = useState(true);
  const [tab, setTab] = useState<TabKey>('sagas');
  const [refreshing, setRefreshing] = useState(false);

  const [accounts, setAccounts] = useState<AccountSnapshot[]>([]);
  const [directory, setDirectory] = useState<RecipientDirectoryEntry[]>([]);
  const [sagas, setSagas] = useState<SagaView[]>([]);
  const [outbox, setOutbox] = useState<OutboxEventView[]>([]);
  const [chaos, setChaos] = useState<ChaosConfigDto | null>(null);
  const [nettingPreview, setNettingPreview] = useState<NettingPreview | null>(null);
  const [nettingBatches, setNettingBatches] = useState<NettingBatchSummary[]>([]);
  const [reconciliation, setReconciliation] = useState<ReconciliationReport | null>(null);
  const [journals, setJournals] = useState<JournalWithPostings[]>([]);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [auditReport, setAuditReport] = useState<AuditVerificationReport | null>(null);
  const [webhooks, setWebhooks] = useState<WebhookEndpointView[]>([]);
  const [deliveries, setDeliveries] = useState<WebhookDelivery[]>([]);

  const loadWorkspaceData = useCallback(async (profile: UserProfile) => {
    setRefreshing(true);
    try {
      const isPrivileged =
        profile.role === 'ADMIN' || profile.role === 'OPERATOR' || profile.role === 'AUDITOR';
      const canReadWebhooks =
        profile.role === 'ADMIN' ||
        profile.role === 'OPERATOR' ||
        profile.role === 'MERCHANT' ||
        profile.role === 'AUDITOR';

      const [acctRes, dirRes, sagaRes, chaosRes, previewRes, batchRes] = await Promise.all([
        api.getAccounts(),
        api.getDirectory(),
        api.getSagas(),
        api.getChaos(),
        api.previewNetting('USD'),
        api.getNettingBatches(),
      ]);
      setAccounts(acctRes);
      setDirectory(dirRes);
      setSagas(sagaRes);
      setChaos(chaosRes);
      setNettingPreview(previewRes);
      setNettingBatches(batchRes);

      if (isPrivileged) {
        const [outboxRes, reconRes, journalRes, logRes, verifyRes] = await Promise.all([
          api.getOutbox(),
          api.getReconciliation(),
          api.getJournals(),
          api.getAuditLogs(),
          api.verifyAuditChain(),
        ]);
        setOutbox(outboxRes);
        setReconciliation(reconRes);
        setJournals(journalRes);
        setAuditLogs(logRes);
        setAuditReport(verifyRes);
      } else {
        setOutbox([]);
        setReconciliation(null);
        setJournals([]);
        setAuditLogs([]);
        setAuditReport(null);
      }
      if (canReadWebhooks) {
        const [whRes, delRes] = await Promise.all([api.getWebhooks(), api.getWebhookDeliveries()]);
        setWebhooks(whRes);
        setDeliveries(delRes);
      } else {
        setWebhooks([]);
        setDeliveries([]);
      }
    } finally {
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    api
      .refresh()
      .then((session) => {
        if (!active) {
          return;
        }
        setUser(session.user);
        return loadWorkspaceData(session.user);
      })
      .catch(() => {
        // No active refresh session cookie
      })
      .finally(() => {
        if (active) {
          setBooting(false);
        }
      });
    return () => {
      active = false;
    };
  }, [loadWorkspaceData]);

  async function handleAuthenticated(session: AuthResponse) {
    setTab('sagas');
    setUser(session.user);
    await loadWorkspaceData(session.user);
  }

  async function handleLogout() {
    await api.logout();
    setUser(null);
    setTab('sagas');
    setAccounts([]);
    setDirectory([]);
    setSagas([]);
    setOutbox([]);
    setChaos(null);
    setNettingPreview(null);
    setNettingBatches([]);
    setReconciliation(null);
    setJournals([]);
    setAuditLogs([]);
    setAuditReport(null);
    setWebhooks([]);
    setDeliveries([]);
  }

  if (booting) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-zinc-950 text-xs text-zinc-400">
        Restoring SettleGrid session…
      </div>
    );
  }

  if (!user) {
    return <LoginScreen onAuthenticated={handleAuthenticated} />;
  }

  const allTabs: { key: TabKey; label: string; icon: typeof Activity; visible: boolean }[] = [
    { key: 'sagas', label: 'Saga & Chaos Lab', icon: Activity, visible: true },
    { key: 'netting', label: 'Multilateral Netting', icon: GitMerge, visible: true },
    { key: 'ledger', label: 'Ledger & Hot Shards', icon: BookOpen, visible: true },
    { key: 'security', label: 'Audit & Webhooks', icon: Shield, visible: user.role !== 'CUSTOMER' },
  ];
  const tabs = allTabs.filter((t) => t.visible);

  return (
    <div className="min-h-screen bg-zinc-950 text-zinc-100">
      <header className="sticky top-0 z-20 border-b border-zinc-800 bg-zinc-950/90 backdrop-blur">
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-4 py-3 sm:px-6">
          <div className="flex items-center gap-3">
            <ShieldCheck className="h-5 w-5 text-indigo-400" />
            <div>
              <div className="flex items-center gap-2">
                <span className="text-sm font-semibold tracking-tight">SettleGrid</span>
                <span className="rounded border border-zinc-800 bg-zinc-900 px-1.5 py-0.5 font-mono text-[10px] text-zinc-400">
                  {user.institutionCode}
                </span>
                <span className="rounded border border-indigo-500/30 bg-indigo-500/10 px-1.5 py-0.5 font-mono text-[10px] text-indigo-300">
                  {user.role}
                </span>
              </div>
            </div>
          </div>

          <nav aria-label="Primary sections" className="flex flex-wrap items-center gap-1">
            {tabs.map((t) => {
              const Icon = t.icon;
              const active = tab === t.key;
              return (
                <button
                  key={t.key}
                  type="button"
                  onClick={() => setTab(t.key)}
                  className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition ${
                    active
                      ? 'bg-zinc-800 text-white'
                      : 'text-zinc-400 hover:bg-zinc-900 hover:text-zinc-200'
                  }`}
                >
                  <Icon className="h-3.5 w-3.5" />
                  {t.label}
                </button>
              );
            })}
          </nav>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => loadWorkspaceData(user)}
              disabled={refreshing}
              className="inline-flex items-center gap-1.5 rounded-lg border border-zinc-800 bg-zinc-900 px-2.5 py-1.5 text-xs text-zinc-300 hover:border-zinc-600"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${refreshing ? 'animate-spin' : ''}`} />
              Sync
            </button>
            <button
              type="button"
              onClick={handleLogout}
              className="inline-flex items-center gap-1 rounded-lg border border-zinc-800 px-2.5 py-1.5 text-xs text-zinc-400 hover:border-rose-500/40 hover:text-rose-300"
            >
              <LogOut className="h-3.5 w-3.5" />
              Sign Out
            </button>
          </div>
        </div>
      </header>

      <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6">
        {tab === 'sagas' && (
          <SagaConsole
            role={user.role}
            accounts={accounts}
            directory={directory}
            sagas={sagas}
            outbox={outbox}
            chaos={chaos}
            onRefreshAll={() => loadWorkspaceData(user)}
          />
        )}
        {tab === 'netting' && (
          <NettingExplorer
            role={user.role}
            preview={nettingPreview}
            batches={nettingBatches}
            onRefreshAll={() => loadWorkspaceData(user)}
          />
        )}
        {tab === 'ledger' && (
          <LedgerAndReconciliation
            accounts={accounts}
            reconciliation={reconciliation}
            journals={journals}
          />
        )}
        {tab === 'security' && (
          <AuditAndWebhooks
            role={user.role}
            auditLogs={auditLogs}
            auditReport={auditReport}
            webhooks={webhooks}
            deliveries={deliveries}
            onRefreshAll={() => loadWorkspaceData(user)}
          />
        )}
      </main>
    </div>
  );
}

export default App;
