#!/usr/bin/env python3
"""Telemetry simulator for fleetOps-backend (Python standard library only).

Logs in (or registers) an account, registers simulated robots, makes sure a few
demonstration alert rules exist when the account is an ADMIN, then streams
realistic telemetry samples with occasional faults that trigger alerts.
"""

from __future__ import annotations

import argparse
import json
import random
import signal
import sys
import time
import urllib.error
import urllib.request
import uuid

_STOP = False


def _handle_signal(signum, frame):  # noqa: ARG001
    global _STOP
    _STOP = True


class ApiError(RuntimeError):
    def __init__(self, status: int, body: str):
        super().__init__(f"HTTP {status}: {body}")
        self.status = status
        self.body = body


class Api:
    def __init__(self, base_url: str):
        self.base_url = base_url.rstrip("/")
        self.token: str | None = None

    def request(self, method: str, path: str, body: dict | None = None, token: bool = True):
        data = json.dumps(body).encode("utf-8") if body is not None else None
        request = urllib.request.Request(self.base_url + path, data=data, method=method)
        request.add_header("Content-Type", "application/json")
        request.add_header("Accept", "application/json")
        if token and self.token:
            request.add_header("Authorization", f"Bearer {self.token}")
        try:
            with urllib.request.urlopen(request, timeout=10) as response:
                raw = response.read().decode("utf-8")
                return response.status, (json.loads(raw) if raw else None)
        except urllib.error.HTTPError as exc:
            raise ApiError(exc.code, exc.read().decode("utf-8", "replace")) from None
        except urllib.error.URLError as exc:
            raise ApiError(0, f"cannot reach {self.base_url}: {exc.reason}") from None


def authenticate(api: Api, username: str, password: str) -> dict:
    try:
        _, payload = api.request(
            "POST", "/api/v1/auth/login", {"username": username, "password": password}, token=False
        )
    except ApiError as exc:
        if exc.status != 401:
            raise
        _, payload = api.request(
            "POST",
            "/api/v1/auth/register",
            {"username": username, "password": password},
            token=False,
        )
    api.token = payload["accessToken"]
    return payload


def ensure_rules(api: Api, role: str) -> None:
    if role != "ADMIN":
        print("note: account is not ADMIN, using existing alert rules only", flush=True)
        return
    _, existing = api.request("GET", "/api/v1/alert-rules")
    names = {rule["name"] for rule in existing}
    demo_rules = [
        {
            "name": "Sim: high joint temperature",
            "metric": "TEMPERATURE_C",
            "operator": "GT",
            "threshold": 75.0,
            "severity": "HIGH",
        },
        {
            "name": "Sim: excessive vibration",
            "metric": "VIBRATION_MM_S",
            "operator": "GT",
            "threshold": 10.0,
            "severity": "CRITICAL",
        },
        {
            "name": "Sim: low battery",
            "metric": "BATTERY_PCT",
            "operator": "LTE",
            "threshold": 20.0,
            "severity": "MEDIUM",
        },
    ]
    for rule in demo_rules:
        if rule["name"] not in names:
            api.request("POST", "/api/v1/alert-rules", rule)
            print(f"created alert rule: {rule['name']}", flush=True)


def register_devices(api: Api, count: int) -> list[dict]:
    devices = []
    for index in range(count):
        serial = f"SIM-{uuid.uuid4().hex[:8].upper()}"
        _, device = api.request(
            "POST",
            "/api/v1/devices",
            {
                "name": f"SimBot-{index + 1:02d}",
                "model": "fleetops-sim-v1",
                "serialNumber": serial,
                "location": f"Lab {index % 3 + 1}",
            },
        )
        devices.append({"id": device["id"], "serial": serial, "battery": 100.0})
        print(f"registered device {device['name']} ({serial})", flush=True)
    return devices


def sample(device: dict) -> dict:
    fault = random.random() < 0.04
    temperature = random.gauss(48.0, 4.0) + (32.0 if fault else 0.0)
    current = max(0.0, random.gauss(4.2, 0.8) + (5.0 if fault else 0.0))
    vibration = abs(random.gauss(2.2, 0.7)) + (10.0 if fault else 0.0)
    device["battery"] -= random.uniform(0.2, 0.9)
    if device["battery"] <= 8.0:
        device["battery"] = 100.0
    return {
        "deviceId": device["id"],
        "temperatureC": round(temperature, 2),
        "currentA": round(current, 2),
        "vibrationMmS": round(vibration, 2),
        "batteryPct": round(max(0.0, device["battery"]), 2),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://localhost:8080", help="backend base URL")
    parser.add_argument("--username", default=f"sim-{uuid.uuid4().hex[:6]}")
    parser.add_argument("--password", default="simulator-password")
    parser.add_argument("--devices", type=int, default=3)
    parser.add_argument("--interval", type=float, default=1.0, help="seconds between rounds")
    parser.add_argument("--duration", type=float, default=0.0, help="seconds to run; 0 = forever")
    parser.add_argument("--once", action="store_true", help="send one sample per device and exit")
    args = parser.parse_args()

    signal.signal(signal.SIGINT, _handle_signal)
    signal.signal(signal.SIGTERM, _handle_signal)

    api = Api(args.url)
    session = authenticate(api, args.username, args.password)
    print(f"authenticated as {session['username']} ({session['role']})", flush=True)
    ensure_rules(api, session["role"])
    devices = register_devices(api, args.devices)

    deadline = time.monotonic() + args.duration if args.duration > 0 else None
    rounds = 0
    while not _STOP:
        for device in devices:
            payload = sample(device)
            try:
                _, result = api.request("POST", "/api/v1/telemetry", payload)
            except ApiError as exc:
                print(f"ingest failed: {exc}", file=sys.stderr, flush=True)
                continue
            alerts = result.get("triggeredAlerts") or []
            for alert in alerts:
                print(
                    f"ALERT [{alert['severity']}] device={alert['deviceId'][:8]} "
                    f"{alert['message']}",
                    flush=True,
                )
            if args.once:
                print(
                    f"telemetry id={result['telemetry']['id']} temp={payload['temperatureC']} "
                    f"alerts={len(alerts)}",
                    flush=True,
                )
        rounds += 1
        if args.once or _STOP or (deadline is not None and time.monotonic() >= deadline):
            break
        time.sleep(args.interval)

    print(f"simulator stopped after {rounds} round(s)", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
