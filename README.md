# StayCore

A single-hotel reservation project for Java backend interviews. Java 21, Spring Boot 3.5, PostgreSQL 16, Redis, RabbitMQ, React and Nginx. One physical room per reservation, INR, Asia/Kolkata. This is a development implementation with a mock payment gateway, not a production deployment.

## Run on Kubuntu

Requirements are Docker Engine with the Compose v2 plugin, permission to use Docker, a network connection on the first build, and free local ports 8080, 8025, 15672, 9090 and 3000. The container builds supply Java, Maven and Node. Extract the ZIP and open a terminal in StayCore.

```bash
docker compose up --build
```

The first build downloads dependencies. Open a second terminal in the same folder.

```bash
docker compose ps
python3 smoke.py
```

Wait for both apps to be healthy and Nginx to start before running the smoke test. The smoke test uses Python 3's standard library and creates a cancelled test booking, a mock payment, a refund request and local emails. It checks authorization, search, quote, retry, conflict, confirmation and cancellation. Avoid running it more than five times per minute with default rate limits.

|Local service|Address|Development login|
|---|---|---|
|StayCore|http://localhost:8080|See below|
|Swagger|http://localhost:8080/swagger-ui/index.html|Authorize with accessToken|
|Mailpit|http://localhost:8025|Local mail only|
|RabbitMQ|http://localhost:15672|hotel / dev-only-mq|
|Prometheus|http://localhost:9090|Local only|
|Grafana|http://localhost:3000|admin / dev-only-charts|

Dev accounts all use **DemoHotel!2027**. They exist only in the dev/test seed migration.

|Email|Use|
|---|---|
|guest@stay.test|Search, coupon WELCOME, hold, mock payment, cancellation, invoices|
|receptionist@stay.test|Find guests by email, book on their behalf, manage stays and charges|
|admin@stay.test|Manage inventory, pricing, accounts and reports|

Use fake data only. Never expose the development stack on a public interface. The Compose file binds published ports to loopback. Keep the database, mail, monitoring and signing key volumes separate from any real installation. Never reuse the example secrets.

To stop without deleting data run `docker compose stop`. Diagnose startup using `docker compose logs --tail=100 app1 app2 postgres nginx`. If Docker reports an occupied port, stop the conflicting local service or edit the host side of that port mapping. For a smaller run use `docker compose up --build nginx mailpit` to omit the monitoring containers. Nginx still needs both app replicas. When app containers are recreated restart Nginx to refresh upstream DNS.

## Learning path

- [Seven checkpoints with run instructions and 21 interview questions](PHASES.md)
- [HTTP route index](API.md)
- [Verification record](VERIFICATION.md)
- [Load test design and interpretation](load-tests/README.md)

## Architecture

```mermaid
flowchart TD
  U["Browser"] --> N["Nginx and React"]
  N --> A["Spring Boot 1"]
  N --> B["Spring Boot 2"]
  A --> D[("PostgreSQL")]
  B --> D
  A --> R[("Redis")]
  B --> R
  D --> O["Outbox relay in each app"]
  O --> Q["RabbitMQ"]
  Q --> W["Consumers in each app"]
  W --> D
  W --> M["Mailpit"]
  P["Prometheus"] --> A
  P --> B
  G["Grafana"] --> P
```

The application is a modular monolith. Controllers bind validated inputs and call services. Services define transaction boundaries. Room types demonstrate Spring Data JPA, optimistic locking and MapStruct. The shared Db repository uses parameterized JdbcTemplate projections for PostgreSQL-specific queries, reports and the critical write path. No JPA entity is returned by a controller. Most SQL responses use column names and maps, so their OpenAPI schemas are less precise than typed DTOs. A useful follow-up is extracting the remaining SQL into typed feature repositories.

### Core data relationships

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : rotates
    USERS ||--o{ BOOKINGS : owns
    USERS ||--o{ IDEMPOTENCY_RECORDS : submits
    ROOM_TYPES ||--o{ ROOMS : classifies
    ROOM_TYPES ||--o{ PRICING_RULES : prices
    ROOMS ||--o{ ROOM_ALLOCATIONS : protects
    ROOM_ALLOCATIONS ||--o| MAINTENANCE_BLOCKS : blocks
    ROOM_ALLOCATIONS ||--o| BOOKINGS : reserves
    BOOKINGS ||--|{ BOOKING_NIGHTS : freezes
    BOOKINGS ||--o{ BOOKING_HISTORY : records
    BOOKINGS ||--o| COUPON_REDEMPTIONS : applies
    COUPONS ||--o{ COUPON_REDEMPTIONS : grants
    BOOKINGS ||--o{ PAYMENTS : settles
    PAYMENTS ||--o{ REFUNDS : returns
    BOOKINGS ||--o{ EXTRA_CHARGES : incurs
    BOOKINGS ||--o| INVOICES : issues
    INVOICES ||--|{ INVOICE_ITEMS : snapshots
```

## Read the booking path first

1. Look at `backend/src/main/resources/db/migration/V2__inventory.sql`. A stay uses [arrival, departure). The generated date range lets PostgreSQL reject two active allocations for one physical room whenever those ranges overlap. Maintenance uses the same index. Adjacent dates are valid.
2. Read `booking/Reservations.java`. A short per-room row lock queues contending inserts, including different dates for that room. There is no JVM lock. No network payment request is made under the lock. The exclusion constraint guards direct SQL writers as well. A conflict rolls back the entire reservation and maps SQLSTATE 23P01 to 409.
3. Open `common/Once.java`. The unique key is scoped by authenticated user and operation. PostgreSQL records the response inside the same transaction as the resource. Redis is a replay accelerator. Supply a new Idempotency-Key per intent and reuse it on network retries. Keys must contain 1–150 letters, numbers, dots, colons, hyphens or underscores. The development database retains them indefinitely.
4. Read `booking/StayState.java`. PostgreSQL stores the deadline. A worker releases expired holds every ten seconds and a competing request can clear stale holds sooner. Redis stores an expiring mirror. The payment callback and expiration worker lock booking then allocation in that order. A late capture triggers a mock refund. A Redis expiry notification cannot decide a payment race.
5. Follow `payment/Payments.java` into `notification/Events.java`. Signed mock webhooks verify HMAC-SHA256 over raw request bytes using hexadecimal X-Signature. A database event ID and payment status guard duplicate callbacks. Outbox workers claim rows with SKIP LOCKED and wait for broker confirmation. A consumer records its event key with database work. Spring acknowledges successful deliveries after processing. SMTP can repeat if a process dies after sending but before committing.
6. Inspect `billing/Billing.java`. The invoice worker snapshots the discounted room line and extras and stores PDF bytes in PostgreSQL so every replica can serve the same file. This trades database size for a simple shared store. Use private object storage at larger scale.

## Business rules

- Stays last 1–30 nights with arrivals up to 365 days ahead. Check-in starts at 14:00 local time. The nominal checkout time is 11:00. Actual checkout is a staff action. An existing checked-in guest blocks the next check-in.
- A room override takes precedence over base price. Per night the active highest-priority rule wins with UUID tie breaking. Weekend means Saturday or Sunday. The minimum nightly amount is INR 1. Coupon usage is serialized under the coupon row lock. Cancellation releases the redemption.
- The tax demo applies the sum of rates active at arrival after discounts. The fixture rate is illustrative. Extra charge tax is supplied separately. This is not tax-compliance software.
- Default cancellation windows are 48 hours for a full refund and 24 hours for half. Later cancellations receive zero. Staff may explicitly select a hotel cancellation. The policy windows are captured at booking. Partial manual refunds count against any subsequent cancellation refund.
- Payments are mock only. One open attempt is allowed per obligation. Reuse it after a lost response. A simulated failure allows a new attempt. Once extras are being settled the bill is locked. The reconciliation route shows local evidence. There is no external gateway query.
- Occupancy uses recorded check-in dates and active inventory, excluding maintenance dates. Historical results are approximate if inventory or maintenance history changes. Revenue reports are monthly net collections by payment and refund dates, not accrued revenue.
- Catalog cache keys use a global epoch and a query hash. Mutations increment the epoch after commit. Availability TTL is about 30 seconds, detail TTL about 30 minutes. A failed invalidation can leave stale reads until expiry. The database is always consulted for booking writes. Redis outage fails closed for auth rate checks and open for ordinary routes. This dev configuration shares memory between cache and counters.

## Configuration and tests

Compose activates dev with 100 sample rooms. Testcontainers activates test with disposable services and rate limits off. The default profile is prod and requires database, Redis, RabbitMQ, SMTP, RSA DER key files and a webhook secret. Keygen creates a shared development RSA pair. Use a secrets manager, separate database, private management network, secure cookies, TLS and a real payment integration before contemplating production. Production has no seed administrator or browser payment simulator. See `.env.example` and the application property files for overrides. Never point prod to the dev schema.

For backend tests use JDK 21 and a Docker daemon accessible from the terminal. The lightweight Linux Maven launcher uses an installed Maven or downloads Maven with curl and unzip. The CI job uses Maven on the runner.

```bash
cd backend
./mvnw verify
```

RaceTest sends 50 synchronized HTTP requests to one application with a real PostgreSQL container. It checks one 201, 49 specific conflicts and one committed active allocation. Other tests cover simultaneous retries, maintenance, direct SQL conflicts, adjacency, mock capture, cancellation and late capture. These tests need to pass before claiming verified concurrency. For separate load runs see load-tests/README.md.

The browser app uses access tokens in memory, a Strict HttpOnly refresh cookie and a same-origin custom header. It covers the main user journeys. Detailed updates, audit filtering, tax administration, password recovery and manual refunds are API-first. Use Swagger for those operations. PATCH requests for inventory and pricing expect complete input records. The UI does not implement every API action.

## Resume bullets to use after validation

- Built a Java 21 and Spring Boot reservation API with PostgreSQL range exclusion constraints, transactional idempotency and rotating JWT sessions.
- Designed an outbox workflow with RabbitMQ, retry handling and duplicate detection for booking emails, mock refunds and PDF invoices.
- Created a synchronized 50-client integration test and a k6 comparison harness for one versus three Nginx-balanced application replicas.

Only add throughput, p95 or success figures after running the corresponding tests. Preserve the test output and host specifications.

## Before real use

Review dependencies and pin image digests and an npm lockfile on a networked build host. Add managed credentials and key rotation, encrypted backups and tested restores, high availability, production mail, retention and redaction of pending reset messages, durable cache invalidation retries, verified gateway reconciliation, legally compliant invoices and full browser and operational failure testing. Two replicas on one machine do not provide host redundancy.
