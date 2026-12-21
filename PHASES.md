# Guided build and verification

Run these from the extracted root with Docker Compose v2. The repository contains all seven phases together. Each checkpoint exercises a slice of that final stack. Use localhost only. Commands are for a clean development database. See README for sample accounts.

## 1 · Identity and infrastructure

Run `docker compose up --build -d`, then `docker compose ps` and `docker compose logs app1 app2`. Open http://localhost:8080/swagger-ui/index.html. POST /api/v1/auth/login with {"email":"guest@stay.test","password":"DemoHotel!2027"}. Send the access token as Authorization: Bearer TOKEN to /api/v1/auth/me (200), then /api/v1/users (403). Repeat as admin (200). Refresh via same-origin cookie and X-StayCore header. Use only dummy data.

1. How can two instances verify the same JWT? Both read the same RSA keys. No sticky session is needed.
2. Why rotate refresh tokens? Reuse of the previous token reveals possible theft and revokes the family.
3. Why check token versions? Immediate revocation costs an indexed lookup but prevents stale permissions.

Suggested commit · Bootstrap identity, role checks and reproducible development services.

## 2 · Inventory and pricing

Run `docker compose up -d`. In Swagger call GET /api/v1/rooms/availability with tomorrow and the following date, guests=2 and size=5. Compare GET /rooms/{id} and POST /bookings/quote for that room. As admin schedule maintenance for it. After invalidation repeat search and verify the conflict disappears after cancelling maintenance.

1. Why use a date range? A room can be occupied today but free next week.
2. How do we avoid N+1? SQL projections fetch the requested fields together, without lazy lookups in a loop.
3. Why use @Version? A stale room type edit fails instead of overwriting a newer price.

Suggested commit · Add inventory, indexed dates and nightly rates.

## 3 · Reservations

Run `cd backend && ./mvnw -Dtest=RaceTest test` with Docker and JDK 21. In Swagger submit POST /bookings with roomId, checkIn, checkOut, guests and Idempotency-Key. Repeat with the same key (same booking), a new key (409), then adjacent dates (201). Wait five minutes and retry expired inventory with a fresh key.

1. Why isn't @Transactional enough? Two transactions can both observe no reservation before inserting separate rows.
2. What decides the winner? PostgreSQL enforces the exclusion constraint at the write, even across JVMs.
3. Why store idempotency in PostgreSQL? A Redis restart cannot lose a committed result. A failed transaction releases its claim.

Suggested commit · Protect inventory with GiST and durable retry semantics.

## 4 · Money and billing

Start with `docker compose up -d`. Create a hold, POST /bookings/{id}/payments with a new key, then POST /mock-payments/{paymentId}/simulate. Check CONFIRMED and Mailpit at http://localhost:8025. Repeat the simulation. There must be one capture. Try an expired hold with an existing attempt and verify that a refund is queued. For a same-day stay after 14:00 hotel time, check in as staff, add a charge, settle it using the same payment flow, then check out and fetch the PDF after processing.

1. Why sign the raw body? Parsing and reserializing can change the signed bytes.
2. Why lock payment rows? Two refund requests must not jointly exceed the captured amount.
3. Why snapshot invoice items? Later catalog edits must not rewrite an issued bill.

Suggested commit · Add mock capture, refunds and statement generation.

## 5 · Redis and messaging

Run `docker compose up -d`. Repeat an identical search, then inspect `docker compose exec redis redis-cli --scan --pattern 'catalog:*'`. Six rapid invalid login attempts from one address should end in 429. Stop the broker with `docker compose stop rabbit`, cancel a booking and check the outbox. Run `docker compose start rabbit` and verify eventual mail. Inspect stay.dead in the RabbitMQ UI. Use the supplied local accounts only.

1. Why publish after commit? A rolled-back booking must never send a confirmation.
2. What happens on broker redelivery? A processed-event primary key protects database effects. SMTP delivery can still repeat after a crash.
3. Why increment a cache epoch? It invalidates many date combinations without scanning Redis. TTL bounds staleness if invalidation fails.

Suggested commit · Introduce post-commit caching, limits and durable event processing.

## 6 · Dashboards and load

Run `docker compose up -d` and open http://localhost:3000. Use admin / dev-only-charts. Open the StayCore dashboard and generate searches. Use the admin account in the application to review collections. Stop the ordinary stack with `docker compose stop` before running `bash load-tests/compare.sh`. This creates two separate temporary Compose projects and removes only their test volumes. See load-tests/README.md.

1. Why p95? Averages hide slow requests experienced by a meaningful fraction of users.
2. Why might three replicas be slower? The host, database, connection pool and load generator share finite resources.
3. Why count conflicts separately? An expected 409 is correct inventory enforcement. Compare accepted writes as well as total throughput.

Suggested commit · Add reports, metrics and reproducible local benchmarks.

## 7 · React and interview preparation

Run `docker compose up --build`. Open http://localhost:8080. Use the guest account, choose dates, view a room, check the quote, hold the room and simulate payment. Verify the receptionist can find the reservation and the guest cannot open admin APIs. Review collections in Management. With Node 22 installed run `cd frontend && npm install && npm run build && node test-render.mjs` for the independent UI check.

1. Why keep the access token in memory? It reduces persistent browser exposure. XSS can still act as the user, so CSP and output safety matter.
2. How do you handle a lost HTTP response? The transport retries once with the same intent key. The API rejects changed payloads under that key.
3. Are hidden admin tabs sufficient authorization? No. Spring Security and resource ownership checks enforce access on the server.

Suggested commit · Connect guest, front desk and management interfaces and record verification limits.
