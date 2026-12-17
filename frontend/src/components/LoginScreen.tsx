import { useState, type FormEvent } from 'react';
import { ShieldCheck, Lock, ArrowRight } from 'lucide-react';
import { api, ApiProblemError } from '../api/client';
import type { AuthResponse } from '../types/settlegrid';

const DEMO_ENABLED = import.meta.env.VITE_ENABLE_DEMO_PERSONAS === 'true';

const DEMO_PERSONAS = [
  { label: 'Admin', email: 'admin@settlegrid.dev', pass: 'Admin@SettleGrid2026!', role: 'ADMIN' },
  { label: 'Operator', email: 'operator@settlegrid.dev', pass: 'Operator@SettleGrid2026!', role: 'OPERATOR' },
  { label: 'Auditor', email: 'auditor@settlegrid.dev', pass: 'Auditor@SettleGrid2026!', role: 'AUDITOR' },
  { label: 'Merchant', email: 'merchant@settlegrid.dev', pass: 'Merchant@SettleGrid2026!', role: 'MERCHANT' },
  { label: 'Customer', email: 'alice@settlegrid.dev', pass: 'Customer@SettleGrid2026!', role: 'CUSTOMER' },
];

export function LoginScreen({ onAuthenticated }: { onAuthenticated: (session: AuthResponse) => void }) {
  const [mode, setMode] = useState<'login' | 'register'>('login');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fullName, setFullName] = useState('');
  const [regRole, setRegRole] = useState<'CUSTOMER' | 'MERCHANT'>('CUSTOMER');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setNotice(null);
    setLoading(true);
    try {
      if (mode === 'register') {
        await api.register(email, password, fullName, regRole);
        setNotice('Account registered. Sign in with your credentials.');
        setMode('login');
      } else {
        const session = await api.login(email, password);
        onAuthenticated(session);
      }
    } catch (err) {
      if (err instanceof ApiProblemError) {
        setError(`${err.errorCode}: ${err.message}`);
      } else {
        setError('Unable to reach orchestrator authentication service.');
      }
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-zinc-950 px-4 py-12">
      <div className="w-full max-w-md rounded-xl border border-zinc-800 bg-zinc-900/70 p-7 shadow-2xl">
        <div className="mb-6 flex items-center justify-between">
          <div>
            <div className="flex items-center gap-2 text-zinc-100">
              <ShieldCheck className="h-5 w-5 text-indigo-400" />
              <span className="text-lg font-semibold tracking-tight">SettleGrid</span>
            </div>
            <p className="mt-1 text-xs text-zinc-400">
              Distributed Payment Clearing, Saga Orchestration &amp; Multilateral Netting
            </p>
          </div>
          <span className="rounded border border-zinc-800 bg-zinc-950 px-2 py-1 font-mono text-[11px] text-zinc-400">
            ISO 20022
          </span>
        </div>

        <div className="mb-5 grid grid-cols-2 rounded-lg border border-zinc-800 bg-zinc-950 p-1 text-xs font-medium">
          <button
            type="button"
            onClick={() => {
              setMode('login');
              setError(null);
            }}
            className={`rounded-md py-1.5 transition ${
              mode === 'login' ? 'bg-zinc-800 text-zinc-100' : 'text-zinc-400 hover:text-zinc-200'
            }`}
          >
            Sign In
          </button>
          <button
            type="button"
            onClick={() => {
              setMode('register');
              setError(null);
            }}
            className={`rounded-md py-1.5 transition ${
              mode === 'register' ? 'bg-zinc-800 text-zinc-100' : 'text-zinc-400 hover:text-zinc-200'
            }`}
          >
            Register
          </button>
        </div>

        {error && (
          <div
            role="alert"
            className="mb-4 rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-200"
          >
            {error}
          </div>
        )}
        {notice && (
          <div className="mb-4 rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-3 py-2 text-xs text-emerald-200">
            {notice}
          </div>
        )}

        <form onSubmit={handleSubmit} className="space-y-4">
          {mode === 'register' && (
            <>
              <div>
                <label htmlFor="full-name" className="mb-1.5 block text-xs font-medium text-zinc-300">
                  Full Name / Organization
                </label>
                <input
                  id="full-name"
                  required
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  placeholder="Acme Settlement Desk"
                  className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-600 focus:border-indigo-500 focus:outline-none"
                />
              </div>
              <div>
                <label htmlFor="reg-role" className="mb-1.5 block text-xs font-medium text-zinc-300">
                  Account Type
                </label>
                <select
                  id="reg-role"
                  value={regRole}
                  onChange={(e) => setRegRole(e.target.value as 'CUSTOMER' | 'MERCHANT')}
                  className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 focus:border-indigo-500 focus:outline-none"
                >
                  <option value="CUSTOMER">Customer Wallet</option>
                  <option value="MERCHANT">Merchant Clearing Account</option>
                </select>
              </div>
            </>
          )}

          <div>
            <label htmlFor="email" className="mb-1.5 block text-xs font-medium text-zinc-300">
              Email Address
            </label>
            <input
              id="email"
              type="email"
              required
              autoComplete="username"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="operator@settlegrid.dev"
              className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-600 focus:border-indigo-500 focus:outline-none"
            />
          </div>

          <div>
            <label htmlFor="password" className="mb-1.5 block text-xs font-medium text-zinc-300">
              Password
            </label>
            <input
              id="password"
              type="password"
              required
              minLength={mode === 'register' ? 10 : 1}
              autoComplete={mode === 'login' ? 'current-password' : 'new-password'}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="••••••••••••"
              className="w-full rounded-lg border border-zinc-800 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 placeholder:text-zinc-600 focus:border-indigo-500 focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="flex w-full items-center justify-center gap-2 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-500 disabled:opacity-50"
          >
            <Lock className="h-4 w-4" />
            {loading ? 'Authenticating...' : mode === 'login' ? 'Sign In to Console' : 'Create Account'}
            <ArrowRight className="h-4 w-4" />
          </button>
        </form>

        {DEMO_ENABLED && mode === 'login' && (
          <div className="mt-6 border-t border-zinc-800 pt-4">
            <div className="mb-2 text-[11px] font-medium uppercase tracking-wider text-zinc-500">
              Local Dev Personas
            </div>
            <div className="flex flex-wrap gap-1.5">
              {DEMO_PERSONAS.map((p) => (
                <button
                  key={p.label}
                  type="button"
                  onClick={() => {
                    setEmail(p.email);
                    setPassword(p.pass);
                    setError(null);
                  }}
                  className="rounded border border-zinc-800 bg-zinc-950 px-2.5 py-1 text-xs text-zinc-300 transition hover:border-indigo-500/50 hover:text-white"
                >
                  {p.label}
                </button>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
