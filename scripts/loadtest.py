#!/usr/bin/env python3
"""Small dependency-free load generator for the telemetry ingest endpoint.

Example:
    python3 scripts/loadtest.py --url http://localhost:8080 \
        --username admin --password admin-local-password \
        --workers 20 --duration 15
"""

from __future__ import annotations

import argparse
import json
import statistics
import threading
import time
import urllib.error
import urllib.request
import uuid


def http_json(method: str, url: str, body: dict | None = None, token: str | None = None):
    data = json.dumps(body).encode("utf-8") if body is not None else None
    request = urllib.request.Request(url, data=data, method=method)
    request.add_header("Content-Type", "application/json")
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(request, timeout=10) as response:
        raw = response.read().decode("utf-8")
        return response.status, (json.loads(raw) if raw else None)


def percentile(sorted_values: list[float], fraction: float) -> float:
    if not sorted_values:
        return 0.0
    index = min(len(sorted_values) - 1, max(0, round(fraction * (len(sorted_values) - 1))))
    return sorted_values[index]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://localhost:8080")
    parser.add_argument("--username", default="admin")
    parser.add_argument("--password", default="admin-local-password")
    parser.add_argument("--workers", type=int, default=20)
    parser.add_argument("--duration", type=float, default=10.0)
    args = parser.parse_args()

    base = args.url.rstrip("/")
    _, session = http_json(
        "POST", base + "/api/v1/auth/login", {"username": args.username, "password": args.password}
    )
    token = session["accessToken"]
    _, device = http_json(
        "POST",
        base + "/api/v1/devices",
        {
            "name": f"LoadBot-{uuid.uuid4().hex[:6]}",
            "model": "loadtest",
            "serialNumber": f"LOAD-{uuid.uuid4().hex[:10].upper()}",
            "location": "bench",
        },
        token,
    )
    device_id = device["id"]

    latencies: list[float] = []
    errors: list[int] = []
    lock = threading.Lock()
    stop_at = time.monotonic() + args.duration

    def worker(worker_id: int) -> None:
        local_latencies: list[float] = []
        local_errors: list[int] = []
        seq = 0
        while time.monotonic() < stop_at:
            seq += 1
            payload = {
                "deviceId": device_id,
                "temperatureC": round(40.0 + (seq % 10) * 0.5, 2),
                "currentA": 4.0,
                "vibrationMmS": 2.0,
                "batteryPct": 80.0,
            }
            started = time.perf_counter()
            try:
                status, _ = http_json("POST", base + "/api/v1/telemetry", payload, token)
                if status != 201:
                    local_errors.append(status)
            except urllib.error.HTTPError as exc:
                local_errors.append(exc.code)
            except Exception:  # noqa: BLE001
                local_errors.append(0)
            local_latencies.append((time.perf_counter() - started) * 1000.0)
        with lock:
            latencies.extend(local_latencies)
            errors.extend(local_errors)

    threads = [threading.Thread(target=worker, args=(i,), daemon=True) for i in range(args.workers)]
    started = time.monotonic()
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    elapsed = time.monotonic() - started

    latencies.sort()
    total = len(latencies)
    ok = total - len(errors)
    print(f"requests : {total} in {elapsed:.2f}s across {args.workers} worker(s)")
    print(f"throughput: {total / elapsed:.1f} req/s, success={ok}, errors={len(errors)}")
    print(
        "latency  : "
        f"mean={statistics.fmean(latencies):.1f}ms "
        f"p50={percentile(latencies, 0.50):.1f}ms "
        f"p95={percentile(latencies, 0.95):.1f}ms "
        f"p99={percentile(latencies, 0.99):.1f}ms "
        f"max={latencies[-1]:.1f}ms"
        if latencies
        else "latency  : no samples"
    )
    return 0 if not errors else 1


if __name__ == "__main__":
    raise SystemExit(main())
