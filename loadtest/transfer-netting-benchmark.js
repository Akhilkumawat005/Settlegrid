import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 20,
  duration: '15s',
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<400'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://orchestrator-service:8081';
const LEDGER_URL = __ENV.LEDGER_URL || 'http://ledger-service:8082';

export function setup() {
  const loginRes = http.post(
    `${BASE_URL}/api/v1/auth/login`,
    JSON.stringify({
      email: __ENV.OPERATOR_EMAIL || 'operator@settlegrid.dev',
      password: __ENV.OPERATOR_PASSWORD || 'Operator@SettleGrid2026!',
    }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(loginRes, { 'operator login 200': (r) => r.status === 200 });
  const token = loginRes.json('accessToken');

  const dirRes = http.get(`${LEDGER_URL}/api/v1/accounts/directory`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  const accts = dirRes.json();
  return { token, accts };
}

export default function (data) {
  if (!data.accts || data.accts.length < 2) {
    return;
  }
  const src = data.accts[__VU % data.accts.length];
  const dst = data.accts[(__VU + 1) % data.accts.length];
  const key = `k6-${__VU}-${__ITER}-${Date.now()}`;

  const res = http.post(
    `${BASE_URL}/api/v1/payments`,
    JSON.stringify({
      sourceAccountId: src.id,
      targetAccountId: dst.id,
      amount: 1.25,
      currency: 'USD',
      railType: __ITER % 2 === 0 ? 'RTGS_INSTANT' : 'MULTILATERAL_NETTED',
    }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${data.token}`,
        'Idempotency-Key': key,
      },
    },
  );
  check(res, {
    'payment accepted (201 or 200)': (r) => r.status === 201 || r.status === 200,
    'no 5xx': (r) => r.status < 500,
  });
}
