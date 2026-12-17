#!/usr/bin/env python3
"""
End-to-end live verification and concurrency/netting benchmark suite for SettleGrid.
Uses only the Python standard library; exercises real PostgreSQL, Redis, and all 3 services.
"""

import concurrent.futures
import http.cookiejar
import json
import os
import statistics
import sys
import time
import urllib.error
import urllib.request
import uuid

ORCH_URL = os.environ.get("ORCH_URL", "http://127.0.0.1:8081")
LEDGER_URL = os.environ.get("LEDGER_URL", "http://127.0.0.1:8082")
CLEARING_URL = os.environ.get("CLEARING_URL", "http://127.0.0.1:8083")


def make_opener():
    jar = http.cookiejar.CookieJar()
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))


def api_call(opener, url, method="GET", token=None, body=None, headers=None):
    hdrs = {"Content-Type": "application/json"}
    if token:
        hdrs["Authorization"] = f"Bearer {token}"
    if headers:
        hdrs.update(headers)
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, headers=hdrs, method=method)
    try:
        with opener.open(req, timeout=15) as resp:
            raw = resp.read().decode("utf-8")
            return resp.status, (json.loads(raw) if raw else None)
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8")
        try:
            parsed = json.loads(raw) if raw else None
        except Exception:
            parsed = raw
        return err.code, parsed


def assert_eq(actual, expected, label):
    if actual != expected:
        raise AssertionError(f"{label}: expected {expected!r}, got {actual!r}")


def main():
    opener = make_opener()

    # 1. Wait for health checks
    for name, url in [("orchestrator", ORCH_URL), ("ledger", LEDGER_URL), ("clearing", CLEARING_URL)]:
        for _ in range(30):
            code, payload = api_call(opener, f"{url}/actuator/health")
            if code == 200 and isinstance(payload, dict) and payload.get("status") == "UP":
                break
            time.sleep(1)
        else:
            raise RuntimeError(f"Service {name} failed health check at {url}")
    print("[PASS] All 3 services healthy")

    # 2. Unauthenticated & Privilege Escalation security checks
    code, _ = api_call(opener, f"{LEDGER_URL}/api/v1/reconciliation")
    assert_eq(code, 401, "Unauthenticated reconciliation blocked")
    code, _ = api_call(opener, f"{LEDGER_URL}/internal/ledger/accounts/{uuid.uuid4()}")
    assert_eq(code, 401, "Unauthenticated internal endpoint blocked")

    code, err_body = api_call(
        opener,
        f"{ORCH_URL}/api/v1/auth/register",
        method="POST",
        body={
            "email": f"escalate-{uuid.uuid4().hex[:6]}@evil.dev",
            "password": "StrongPassword123!",
            "fullName": "Attacker",
            "role": "ADMIN",
        },
    )
    assert_eq(code, 403, "Public ADMIN signup blocked")
    print("[PASS] Edge & internal auth boundaries verified (401/403)")

    # 3. Login as Operator and verify Cookie Refresh Rotation
    code, login = api_call(
        opener,
        f"{ORCH_URL}/api/v1/auth/login",
        method="POST",
        body={"email": "operator@settlegrid.dev", "password": "Operator@SettleGrid2026!"},
    )
    assert_eq(code, 200, "Operator login")
    token = login["accessToken"]

    code, refreshed = api_call(opener, f"{ORCH_URL}/api/v1/auth/refresh", method="POST")
    assert_eq(code, 200, "Refresh cookie rotation")
    token = refreshed["accessToken"]
    print("[PASS] JWT + HttpOnly Refresh Rotation verified")

    # 4. Fetch institutional accounts
    code, accounts = api_call(opener, f"{LEDGER_URL}/api/v1/accounts/directory", token=token)
    assert_eq(code, 200, "Directory fetch")
    if len(accounts) < 4:
        raise AssertionError(f"Expected >=4 seeded accounts, got {len(accounts)}")
    by_inst = {a["institutionCode"]: a for a in accounts}
    inst_list = [by_inst["INST_ALPHA"], by_inst["INST_BETA"], by_inst["INST_GAMMA"], by_inst["INST_DELTA"]]

    # 5. RTGS Payment + Idempotency Replay + Tamper Rejection (422)
    idem_key = f"e2e-rtgs-{uuid.uuid4().hex[:8]}"
    pay_body = {
        "sourceAccountId": inst_list[0]["id"],
        "targetAccountId": inst_list[1]["id"],
        "amount": 50.00,
        "currency": "USD",
        "railType": "RTGS_INSTANT",
    }
    code, saga1 = api_call(opener, f"{ORCH_URL}/api/v1/payments", "POST", token, pay_body, {"Idempotency-Key": idem_key})
    assert_eq(code, 201, "RTGS payment created")
    assert_eq(saga1["state"], "SETTLED", "RTGS payment settled")

    code, replay = api_call(opener, f"{ORCH_URL}/api/v1/payments", "POST", token, pay_body, {"Idempotency-Key": idem_key})
    assert_eq(code, 200, "Idempotent replay status")
    assert_eq(replay["idempotentReplay"], True, "Idempotent replay flag")

    tamper_body = dict(pay_body, amount=999.00)
    code, _ = api_call(opener, f"{ORCH_URL}/api/v1/payments", "POST", token, tamper_body, {"Idempotency-Key": idem_key})
    assert_eq(code, 422, "Idempotency tamper rejected")
    print("[PASS] RTGS Settlement + Idempotent Replay + 422 Tamper Defense verified")

    # 6. Chaos Fault Injection -> Automatic Compensating Reversal
    chaos_on = {
        "injectTimeout": False,
        "injectRejection": True,
        "injectDuplicateCallback": False,
        "simulatedLatencyMs": 0,
        "rejectionReasonCode": "AC04",
    }
    code, _ = api_call(opener, f"{CLEARING_URL}/api/v1/chaos", "PUT", token, chaos_on)
    assert_eq(code, 200, "Enable chaos rejection")

    chaos_key = f"e2e-chaos-{uuid.uuid4().hex[:8]}"
    code, comp_saga = api_call(
        opener, f"{ORCH_URL}/api/v1/payments", "POST", token, pay_body, {"Idempotency-Key": chaos_key}
    )
    assert_eq(code, 201, "Chaos saga created")
    assert_eq(comp_saga["state"], "COMPENSATED", "Chaos fault auto-compensated")
    assert_eq(comp_saga["failureCode"], "AC04", "Failure code recorded")

    # Disable chaos
    chaos_off = dict(chaos_on, injectRejection=False)
    api_call(opener, f"{CLEARING_URL}/api/v1/chaos", "PUT", token, chaos_off)

    # Verify Triage Copilot (deterministic/Gemini)
    code, triage = api_call(opener, f"{ORCH_URL}/api/v1/triage/sagas/{comp_saga['id']}", "POST", token)
    assert_eq(code, 200, "Saga triage report")
    assert_eq(triage["piiRedacted"], True, "Triage PII redacted")
    print("[PASS] Chaos Injection -> Automatic Compensation + Triage Report verified")

    # 7. Multilateral Netting Cycle Benchmark (4-institution cyclic obligations)
    cycle_amounts = [240.00, 190.00, 175.00, 160.00]
    for idx, amt in enumerate(cycle_amounts):
        src = inst_list[idx]
        dst = inst_list[(idx + 1) % 4]
        code, queued = api_call(
            opener,
            f"{ORCH_URL}/api/v1/payments",
            "POST",
            token,
            {
                "sourceAccountId": src["id"],
                "targetAccountId": dst["id"],
                "amount": amt,
                "currency": "USD",
                "railType": "MULTILATERAL_NETTED",
            },
            {"Idempotency-Key": f"net-cycle-{uuid.uuid4().hex[:8]}"},
        )
        assert_eq(code, 201, f"Queued obligation {idx}")
        assert_eq(queued["state"], "BATCH_QUEUED", "Obligation queued for netting")

    code, batch = api_call(opener, f"{CLEARING_URL}/api/v1/netting/execute?currency=USD", "POST", token)
    assert_eq(code, 200, "Netting batch execution")
    assert_eq(batch["zeroSumVerified"], True, "Netting zero-sum invariant")
    print(
        f"[BENCHMARK] Multilateral Netting: obligations={batch['obligationCount']}, "
        f"gross=${batch['grossVolume']}, bilateral={batch['bilateralTransferCount']} legs (${batch['bilateralVolume']}), "
        f"multilateral={batch['netTransferCount']} legs (${batch['netVolume']}), "
        f"liquiditySaved={batch['liquiditySavingsPct']}%"
    )

    # 8. SSRF Webhook Defense Check
    for bad_url in ["http://127.0.0.1:8082/internal/ledger", "http://169.254.169.254/latest/meta-data"]:
        code, _ = api_call(
            opener,
            f"{CLEARING_URL}/api/v1/webhooks",
            "POST",
            token,
            {"targetUrl": bad_url, "signingSecret": "whsec_test_signing_secret_32bytes!"},
        )
        assert_eq(code, 422, f"SSRF blocked for {bad_url}")
    print("[PASS] SSRF webhook defenses verified")

    # 9. Concurrent Burst Test across Hot Shards (40 parallel requests, 8 threads)
    latencies_ms = []
    errors = []

    def send_one(i):
        local_opener = make_opener()
        src = inst_list[i % 4]
        dst = inst_list[(i + 1) % 4]
        t0 = time.perf_counter()
        c, resp = api_call(
            local_opener,
            f"{ORCH_URL}/api/v1/payments",
            "POST",
            token,
            {
                "sourceAccountId": src["id"],
                "targetAccountId": dst["id"],
                "amount": 2.50,
                "currency": "USD",
                "railType": "RTGS_INSTANT",
            },
            {"Idempotency-Key": f"burst-{i}-{uuid.uuid4().hex[:8]}"},
        )
        dt = (time.perf_counter() - t0) * 1000.0
        return c, dt, resp

    with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(send_one, range(40)))

    for c, dt, resp in results:
        latencies_ms.append(dt)
        if c not in (200, 201):
            errors.append((c, resp))

    if errors:
        raise AssertionError(f"Concurrent burst had errors: {errors[:3]}")
    latencies_sorted = sorted(latencies_ms)
    p50 = statistics.median(latencies_sorted)
    p95 = latencies_sorted[int(0.95 * len(latencies_sorted)) - 1]
    print(f"[BENCHMARK] 40 concurrent opposing transfers (8 threads): 0 failures, p50={p50:.1f}ms, p95={p95:.1f}ms")

    # 10. Dual-Layer Reconciliation & Audit Hash-Chain Proof
    code, recon = api_call(opener, f"{LEDGER_URL}/api/v1/reconciliation", token=token)
    assert_eq(code, 200, "Reconciliation report")
    assert_eq(recon["fullyReconciled"], True, "Ledger fully reconciled")
    assert_eq(recon["driftedAccountCount"], 0, "Zero drifted accounts")

    code, audit = api_call(opener, f"{LEDGER_URL}/api/v1/audit/verify", token=token)
    assert_eq(code, 200, "Audit verification")
    assert_eq(audit["valid"], True, "Cryptographic audit chain intact")

    shards = [s for s in recon["hotShardDistribution"] if s["shardType"] == "SYSTEM_CLEARING_SHARD" and s["currency"] == "USD"]
    active_shards = sum(1 for s in shards if s["postingCount"] > 0)
    print(
        f"[PASS] Dual-Layer Reconciliation: fullyReconciled={recon['fullyReconciled']}, "
        f"journals={recon['totalJournals']}, postings={recon['totalPostings']}, "
        f"drifted={recon['driftedAccountCount']}, activeClearingShards={active_shards}/{len(shards)}, "
        f"auditChainRecords={audit['totalRecordsVerified']}"
    )


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"[FAIL] {exc}", file=sys.stderr)
        sys.exit(1)
