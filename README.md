# Distributed Digital Banking Platform

Spring Boot 3 / Java 21 · PostgreSQL · Redis · Kafka (KRaft) · Prometheus · Grafana

## Run
    docker compose up --build        # whole stack incl. UI at http://localhost:5173
- API + Swagger UI: http://localhost:8080/swagger-ui/index.html
- Prometheus: http://localhost:9090  ·  Grafana: http://localhost:3000 (add Prometheus datasource `http://prometheus:9090`)
- Register `admin@bank.dev` to get the ADMIN role.

## Try the transfer flow
1. POST /api/auth/register, POST /api/auth/login (copy token), POST /api/auth/kyc {"documentNumber":"ABCDE12345"}
2. POST /api/wallets (x2 users), POST /api/wallets/{id}/topup {"amount":5000}
3. POST /api/transfers with header `Idempotency-Key: abc-1` — repeat it: same txRef, no double debit.
4. Watch the `NOTIFY` log line from the Kafka consumer; GET /api/wallets/{id}/statement downloads CSV.

## Design notes
- Transfers: idempotency check -> KYC/ownership/frozen checks -> `SELECT ... FOR UPDATE` on both wallets in id order (no deadlocks) -> debit/credit -> two ledger rows sharing one txRef -> outbox row, all in ONE DB transaction.
- `OutboxPublisher` relays outbox rows to Kafka (at-least-once); `NotificationConsumer` is the notification service stub.
- Redis caches admin stats (30s TTL). Metrics: `transfers_completed_total`, `transfers_failed_total`.
- `mvn verify` in `backend/` runs unit tests plus Testcontainers concurrency tests (needs Docker): 50 parallel transfers can't overdraw, a repeated idempotency key moves money once, opposite-direction transfers don't deadlock.

## Frontend (React + TS + Tailwind)
    cd frontend && npm install && npm run dev      # http://localhost:5173, proxies /api -> :8080
Register in the UI (KYC is submitted automatically). Use `admin@bank.dev` to see the Admin tab.

## Database migrations
Schema is owned by Flyway (`backend/src/main/resources/db/migration`); Hibernate only *validates* it (`ddl-auto=validate`). Add `V2__...sql` for every change. Wallet balance has a `CHECK (balance >= 0)` as a last-line overdraft guard.

## Monitoring
`docker compose up` auto-provisions Grafana (http://localhost:3000, admin/admin) with a Prometheus datasource and a **Bank Platform** dashboard: transfer counts and rates, failures, HTTP traffic and latency, JVM heap, DB pool.

## Deploy to Render
1. Push to GitHub, then Render > New > Blueprint > select the repo (`render.yaml`).
2. Kafka: Render has no managed Kafka. Create a free cluster (e.g. Upstash or Redpanda Cloud) and set on `bank-backend`:
   `KAFKA_SERVERS=<host:port>`, `SPRING_KAFKA_PROPERTIES_SECURITY_PROTOCOL=SASL_SSL`, `SPRING_KAFKA_PROPERTIES_SASL_MECHANISM=SCRAM-SHA-256` (or PLAIN),
   `SPRING_KAFKA_PROPERTIES_SASL_JAAS_CONFIG=<provider's jaas string>`, and create topic `bank-events`.
3. Set `ADMIN_EMAIL` to the address you'll register as admin.
4. If `bank-backend` is renamed or its URL differs, update the `/api/*` rewrite destination for `bank-frontend` in `render.yaml`.
Free-tier services sleep when idle, so the first request may take about a minute.

## Rate limiting & recipient search
- `RateLimiter` (Redis fixed window): login 5/min per email + 20/min per IP, transfers 20/min per user, recipient lookups 20/min per user. Over the limit -> HTTP 429. It fails open if Redis is down (logged) so a cache outage doesn't stop payments; switch to fail-closed in `RateLimiter` if you prefer.
- `GET /api/recipients?email=` returns the recipient's name + first active wallet (exact email match only). The UI shows "Send to <name>" so users confirm who they're paying.
