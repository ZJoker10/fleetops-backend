# FleetOps Backend

[![CI](https://github.com/ZJoker10/fleetops-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/ZJoker10/fleetops-backend/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Java 21](https://img.shields.io/badge/Java-21-orange.svg)](pom.xml)
[![Spring Boot 3.5](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen.svg)](pom.xml)
[![Docker Compose](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)](docker-compose.yml)

**FleetOps suite:** **Backend** · [Infrastructure](https://github.com/ZJoker10/fleetops-infra) · [Inference](https://github.com/ZJoker10/fleetops-inference)

Robot-fleet telemetry, alerting and operations API built with **Java 21** and **Spring Boot 3.5**.
Devices stream sensor samples over REST or MQTT, server-side rules turn those samples into
alerts, operators acknowledge them, and every state change is pushed to connected clients over
Server-Sent Events.

This is the backend service of a three-part portfolio suite (backend → infrastructure →
inference), designed around a realistic robotics scenario: a small fleet of arms, mobile robots
or exoskeleton test benches that needs central telemetry, threshold alerting and an audit trail.

## Features

- **Device registry** — register, list, filter by status, change lifecycle state, delete (admin).
- **Telemetry ingestion** — REST (`POST /api/v1/telemetry`) or optional MQTT subscription;
  samples are addressed by device UUID or serial number.
- **Alert rules** — fleet-wide or per-device; four metrics, four comparison operators, four
  severities; rules are evaluated synchronously on every ingested sample.
- **Alerts** — list/filter by device and status, acknowledge with conflict detection
  (`409` when already acknowledged), full audit fields.
- **Live events** — Server-Sent Events stream (`/api/v1/events`) with `telemetry` and `alert`
  events.
- **Security** — stateless HS256 JWT, BCrypt password hashing, `ADMIN` / `OPERATOR` role split,
  bean validation and RFC 9457 `ProblemDetail` errors.
- **Operations** — Flyway migrations, Actuator health probes, Prometheus metrics, structured
  configuration, graceful shutdown, non-root container, Compose stack with PostgreSQL and
  Mosquitto.
- **Docs** — OpenAPI 3 / Swagger UI at `/swagger-ui.html`.

## Architecture

```mermaid
graph TD
    subgraph Edge["Robot fleet / bench"]
        SIM["Telemetry simulator<br/>scripts/simulator.py"]
        ROBOT["ROS 2 robots / exoskeleton"]
    end

    subgraph Platform["FleetOps backend — Spring Boot 3.5 / Java 21"]
        API["REST API<br/>/api/v1/*"]
        MQTT["MQTT adapter<br/>(optional, Paho)"]
        EVAL["Alert evaluator<br/>rules engine"]
        SSE["SSE broadcaster<br/>/api/v1/events"]
    end

    subgraph Data["Data and observability"]
        PG[("PostgreSQL 16<br/>Flyway schema")]
        PROM["Prometheus scrape<br/>/actuator/prometheus"]
    end

    CLIENT["Operator client<br/>(Flutter app — next project)"]
    INFER["Inference service<br/>(FastAPI — integration planned)"]

    ROBOT -->|"MQTT JSON"| MQTT
    SIM -->|"HTTPS JSON"| API
    MQTT --> API
    API --> EVAL
    EVAL --> PG
    API --> PG
    API --> SSE
    SSE -->|"telemetry + alert events"| CLIENT
    CLIENT -->|"REST + JWT"| API
    API -.->|"optional anomaly score"| INFER
    API --> PROM

    classDef Primary fill:#00ffff,color:#000,stroke:#080d1a
    classDef Gateway fill:#ee82ff,color:#fff,stroke:#080d1a
    classDef DataLayer fill:#ff1493,color:#fff,stroke:#080d1a
    classDef External fill:#444,color:#ccc,stroke:#666
    classDef EdgeLayer fill:#080d1a,color:#00ffff,stroke:#00ffff

    class API,EVAL,SSE Primary
    class MQTT Gateway
    class PG,PROM DataLayer
    class SIM,ROBOT,CLIENT,INFER External
```

**Legend:** cyan = core application services; magenta = gateways/adapters; pink = data and
observability stores; grey = clients, robots and future services.

## Tech stack

| Layer | Choice |
|---|---|
| Language / runtime | Java 21 (records, pattern matching, virtual-thread-ready stack) |
| Framework | Spring Boot 3.5, Spring MVC, Spring Security, Spring Data JPA |
| Database | PostgreSQL 16, Flyway migrations, Hibernate `ddl-auto: validate` |
| Auth | Spring Security OAuth2 Resource Server, HS256 JWT, BCrypt |
| Realtime | Server-Sent Events (`SseEmitter`) |
| Messaging | Eclipse Paho MQTT v3 client (optional adapter) |
| Observability | Spring Boot Actuator, Micrometer, Prometheus registry |
| Docs | springdoc-openapi 2.8 / Swagger UI |
| Testing | JUnit 5, AssertJ, MockMvc, Zonky embedded PostgreSQL |
| Packaging | Maven Wrapper, multi-stage Dockerfile, Docker Compose |

## Quick start

```bash
cp .env.example .env          # change the passwords/secrets for anything beyond local use
docker compose up --build -d
docker compose ps
curl -fsS http://localhost:8080/actuator/health
```

- API: <http://localhost:8080/api/v1>
- Swagger UI: <http://localhost:8080/swagger-ui.html>
- Health: <http://localhost:8080/actuator/health>
- Prometheus metrics: <http://localhost:8080/actuator/prometheus>

The Compose stack seeds an admin account (`admin` / `admin-local-password` by default) and starts
Mosquitto with the MQTT ingestion adapter enabled.

Stream fake telemetry from four simulated robots:

```bash
docker compose --profile demo up simulator
```

Stop everything (add `-v` to drop the database volume):

```bash
docker compose down
```

### Run locally without Docker

Requires Java 21 and a reachable PostgreSQL 14+ instance.

```bash
createdb fleetops
export DB_URL=jdbc:postgresql://localhost:5432/fleetops
export DB_USERNAME=fleetops
export DB_PASSWORD=fleetops
export JWT_SECRET=local-development-secret-at-least-32-bytes
./mvnw spring-boot:run
```

## Five-minute API walkthrough

```bash
BASE=http://localhost:8080

TOKEN=$(curl -s -X POST "$BASE/api/v1/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin-local-password"}' \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])')

DEVICE_ID=$(curl -s -X POST "$BASE/api/v1/devices" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Arm-01","model":"UR5e","serialNumber":"ARM-0001","location":"Lab A"}' \
  | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')

curl -s -X POST "$BASE/api/v1/alert-rules" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"High vibration","metric":"VIBRATION_MM_S","operator":"GT","threshold":10.0,"severity":"HIGH"}'

# Ingest one sample; the response contains any alerts triggered by this sample.
curl -s -X POST "$BASE/api/v1/telemetry" \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"deviceId\":\"$DEVICE_ID\",\"temperatureC\":52.5,\"vibrationMmS\":14.2,\"batteryPct\":88}"

curl -s "$BASE/api/v1/alerts?status=OPEN" -H "Authorization: Bearer $TOKEN"

# Live stream (curl can send the Authorization header; browser EventSource cannot).
curl -N "$BASE/api/v1/events" -H "Authorization: Bearer $TOKEN"
```

Publish telemetry over MQTT (payload is the same JSON as the REST endpoint):

```bash
docker compose exec mosquitto mosquitto_pub \
  -t fleetops/telemetry/ARM-0001 \
  -m '{"serialNumber":"ARM-0001","temperatureC":80.5,"vibrationMmS":3.1}'
```

## API surface

| Method | Path | Role | Purpose |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | public | Register an operator account |
| `POST` | `/api/v1/auth/login` | public | Issue a JWT |
| `GET` | `/api/v1/auth/me` | any | Current identity and token expiry |
| `POST` | `/api/v1/devices` | operator | Register a device |
| `GET` | `/api/v1/devices` | any | Paged device list, optional `status` filter |
| `GET` | `/api/v1/devices/{id}` | any | Device details |
| `PATCH` | `/api/v1/devices/{id}/status` | operator | Set `ONLINE` / `OFFLINE` / `MAINTENANCE` |
| `DELETE` | `/api/v1/devices/{id}` | admin | Remove a device and its telemetry |
| `POST` | `/api/v1/telemetry` | operator | Ingest a sample, evaluate rules |
| `GET` | `/api/v1/devices/{id}/telemetry` | any | Paged history with `from` / `to` |
| `POST` | `/api/v1/alert-rules` | admin | Create a rule |
| `GET` | `/api/v1/alert-rules` | any | List rules |
| `PATCH` | `/api/v1/alert-rules/{id}/enabled` | admin | Enable/disable a rule |
| `DELETE` | `/api/v1/alert-rules/{id}` | admin | Delete a rule |
| `GET` | `/api/v1/alerts` | any | Paged alerts, filters `deviceId`, `status` |
| `POST` | `/api/v1/alerts/{id}/acknowledge` | operator | Acknowledge an open alert |
| `GET` | `/api/v1/events` | any | SSE stream of telemetry and alerts |

Metrics exposed to Prometheus include `fleetops_telemetry_ingested_total` and
`fleetops_alerts_triggered_total`.

## Alert semantics

- Metrics: `TEMPERATURE_C`, `CURRENT_A`, `VIBRATION_MM_S`, `BATTERY_PCT`.
- Operators: `GT`, `GTE`, `LT`, `LTE` (strict where named strict; `GTE` fires at the threshold).
- A rule with no `deviceId` applies to the whole fleet; a rule with a `deviceId` only evaluates
  samples from that device.
- A rule only fires when the sample contains the metric it watches; missing metrics are skipped.
- Every sample above a threshold creates a new alert. Deduplication/cooldown windows are a known
  limitation (see roadmap) — deliberately kept out of v1 to keep the evaluation path explicit.
- A device becomes `ONLINE` on its first accepted sample and is moved back to `OFFLINE` by the
  heartbeat monitor when no sample arrives within `app.devices.offline-after` (default 10 min).

## Configuration

| Variable | Default | Notes |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/fleetops` | JDBC URL |
| `DB_USERNAME` / `DB_PASSWORD` | `fleetops` / `fleetops` | Database credentials |
| `SERVER_PORT` | `8080` | HTTP port |
| `JWT_SECRET` | dev placeholder | **Must be ≥ 32 bytes**; HS256 key |
| `JWT_TTL` | `PT8H` | Token lifetime (ISO-8601 duration) |
| `APP_SEED_ADMIN_ENABLED` | `false` | Create an admin at startup |
| `APP_SEED_ADMIN_USERNAME` / `APP_SEED_ADMIN_PASSWORD` | `admin` / — | Required when seeding is on; weak passwords are rejected |
| `APP_MQTT_ENABLED` | `false` | Turn on MQTT ingestion |
| `APP_MQTT_BROKER_URL` | `tcp://localhost:1883` | Broker URL |
| `APP_MQTT_TOPIC` | `fleetops/telemetry/#` | Subscription |
| `APP_MQTT_USERNAME` / `APP_MQTT_PASSWORD` | — | Broker credentials |
| `APP_MQTT_QOS` | `1` | Subscription QoS |
| `APP_DEVICES_OFFLINE_AFTER` | `PT10M` | Heartbeat window |
| `APP_DEVICES_HEARTBEAT_CHECK_INTERVAL` | `PT1M` | Sweep interval |

## Testing

```bash
./mvnw test        # unit + integration tests
./mvnw verify      # tests + JaCoCo report at target/site/jacoco/index.html
```

Current suite: **14 tests, all green** — 8 unit tests for the rule evaluator and 6 integration
tests covering authentication, RBAC, device lifecycle, ingestion, alert evaluation,
acknowledgement conflicts, validation errors, pagination and time-range filtering.

Coverage from the last `verify`: **84.0% instructions / 64.1% branches**.

The integration tests run against a real PostgreSQL started in-process by
[Zonky embedded PostgreSQL](https://github.com/zonkyio/embedded-postgres). That was chosen over
Testcontainers so the suite runs on machines where the Docker daemon is unavailable (including
the WSL2 development box this was built on) while still exercising the same SQL, Flyway
migrations and Hibernate mappings as production. CI runs the identical suite.

### Load test

`scripts/loadtest.py` is a dependency-free concurrent load generator for the ingest path.

```bash
python3 scripts/loadtest.py --url http://localhost:8080 \
  --username admin --password admin-local-password \
  --workers 20 --duration 15
```

Measured on the development machine (WSL2, 15 GB RAM, app and PostgreSQL on the same host,
20 concurrent workers, 3 active rules evaluated per sample):

```
requests  : 12631 in 15.02s across 20 worker(s)
throughput: 840.9 req/s, success=12631, errors=0
latency   : mean=23.8ms p50=18.7ms p95=49.3ms p99=72.1ms max=160.8ms
```

This is a smoke benchmark, not capacity planning: a single JVM and a single database on one
laptop. It demonstrates that the ingest path (validation → insert → rule evaluation → SSE
fan-out) behaves predictably under concurrent load.

## Design decisions and trade-offs

- **Synchronous rule evaluation.** Rules run in the ingest transaction, so an accepted sample and
  its alerts are consistent. The cost is ingest latency as rules grow; a production version
  would publish samples to a queue and evaluate asynchronously.
- **SSE instead of WebSocket.** Alert/telemetry push is one-way, so SSE is simpler than STOMP and
  needs no extra broker. The trade-off is that browser `EventSource` cannot set an
  `Authorization` header; a browser client should consume the stream with `fetch` streaming or a
  cookie-based token (not implemented here).
- **Embedded PostgreSQL in tests.** See above: portability over Docker dependency, with the same
  database engine and migrations.
- **UUID keys for entities, identity for telemetry.** Devices, rules, users and alerts benefit
  from client-visible UUIDs; telemetry is append-heavy and uses a `bigint` identity.
- **Flyway + `ddl-auto: validate`.** Schema changes are explicit migrations; Hibernate fails fast
  if the mapping drifts from the schema.
- **Open registration by default.** Convenient for a demo; a real deployment should gate
  registration behind an invite/admin flow.

## Security notes

Implemented: stateless JWT with expiry, BCrypt password hashing, role checks on configuration and
deletion endpoints, bean validation on all request bodies, centralized error responses that do
not leak stack traces, secrets only via environment variables, non-root container user, and
health probes separated from business endpoints.

Before exposing this publicly: terminate TLS in front of the service, store `JWT_SECRET` in a
secret manager, add rate limiting and account lockout, enable MQTT authentication/TLS (the
Compose broker allows anonymous clients for local development only), restrict CORS, add refresh
tokens/revocation, and put the database on a private network.

## Project layout

```
src/main/java/com/zeyad/fleetops/
├── alert/       alert rules, alerts, evaluator, REST API
├── common/      ProblemDetail exception handling
├── config/      OpenAPI definition
├── device/      device registry and heartbeat monitor
├── realtime/    SSE broadcaster and event endpoint
├── security/    users, JWT, RBAC, admin seeding
├── telem/       telemetry ingest/history, MQTT adapter
└── FleetopsApplication.java

src/main/resources/
├── application.yml
└── db/migration/V1__init.sql

scripts/         simulator.py, loadtest.py
infra/           local Mosquitto configuration
```

## Roadmap

This repo is project **A** of a three-part suite:

- **A. `fleetops-backend` (this repo)** — Java/Spring Boot telemetry and alerting API.
- **B. `fleetops-infra`** — hardened Linux host, TLS reverse proxy, Ansible provisioning,
  Prometheus/Grafana/Loki, backups with a tested restore drill, GitHub Actions deployment.
- **C. `fleetops-inference`** — FastAPI anomaly/RUL service called by the alert pipeline, with
  ONNX export, latency/accuracy benchmarks and container packaging.
- **D. `fleetops-app`** *(optional)* — Flutter operator client for devices, live telemetry and
  alert acknowledgement.

Backend hardening ideas: alert deduplication/cooldown, rule preview endpoint, refresh tokens,
rate limiting, multi-tenancy, WebSocket fallback, and a Testcontainers profile for teams that
prefer Docker-based integration tests.

## License

MIT — see [LICENSE](LICENSE).
