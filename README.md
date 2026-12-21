# Spring Boot Microservices - Gateway, DDD, ACL & Transactional Outbox

Example stack showing:

- **Spring Cloud Gateway** as the API entry point (`/api/**`), with the React SPA deployed separately
- **Eureka** service discovery + **Spring Cloud LoadBalancer** (round-robin)
- **DDD / hexagonal architecture** inside `order-service`, modeled as an **e-commerce bounded context** with **domain services**
- An **Anti-Corruption Layer (ACL)** between `order-service` and a legacy `user-service` API
- A **transactional outbox** with **Redis Streams** (Redis via Docker Compose) and a consumer in `notification-service`
- A **delivery-service** that consumes the notification feed over HTTP (Eureka + load-balanced `RestClient`), forwards the caller's JWT, and records a delivery ledger
- **Redis-backed traffic limiting** at the gateway: a token bucket per route and per user that returns `429 Too Many Requests` with `Retry-After`
- A **Kubernetes deployment** with Dockerfiles, Kustomize, a separate static frontend, PostgreSQL, probes, an Ingress, and CPU-based **HorizontalPodAutoscalers**

## Modules

| Module | Port | Purpose |
|---|---:|---|
| `eureka-server` | 8761 | Service registry/discovery |
| `api-gateway` | 8080 | API routes + load balancing (API-only, Bearer JWT) |
| `frontend` | 80 (k8s) | Static React SPA (Authorization Code + PKCE); not served by the gateway |
| `user-service` | 8081 / 8082 | Sample downstream service (also exposes a "legacy" API) |
| `order-service` | 8083 | E-commerce domain (Order + Product, pricing & stock domain services), ACL, transactional outbox, H2/PostgreSQL |
| `notification-service` | 8084 | Redis Stream consumer (read model / notification feed) |
| `delivery-service` | 8085 | HTTP consumer of the notification feed + delivery ledger |
| Redis | 6379 | Event broker + gateway rate-limit counters (Docker Compose) |
| RedisInsight | 5540 | Optional Redis UI (Docker Compose) |

## Architecture

```
Browser (static React SPA in frontend/)
  |
  +-- /        -> frontend Service (nginx, static)
  +-- /api/**  -> API Gateway :8080
                    +-- lb://user-service          -> user-service :8081
                    +-- lb://order-service         -> order-service :8083 ---+
                    +-- lb://notification-service  -> notification-service  |
                    +-- lb://delivery-service      -> delivery-service      |
                                  |                                         |
                                  +-- GET /notifications (Bearer forwarded)-+
                                                                             |
order-service (ONE LOCAL TRANSACTION)                                        |
  +---------------------------------------------+   relay   +----------------+---------+
  | orders + order_lines + catalog_products     | --------> | Redis Stream orders:events |
  | + outbox_events  (H2 / PostgreSQL)          |           | notification-group         |
  +---------------------------------------------+           +---------------------------+

Eureka :8761  (all services register here)
```

The frontend is a separate codebase (`frontend/`) and a separate Deployment.
`api-gateway` only handles `/api/**`; it serves no HTML and runs no login flow.
The SPA requests `notifications.read` as well so its **Deliveries** card can call
`POST /api/deliveries/sync` (consume notifications) and `GET /api/deliveries`
(read the delivery ledger) with the PKCE token forwarded by delivery-service.

## Rate limiting

`api-gateway` applies a **Redis-backed token bucket** to every routed `/api/**`
request (`RateLimitFilter` + `RedisRateLimiter`). The bucket key is
`<routeId>:<user>` (or the client IP when unauthenticated), so a noisy user only
drains their own quota for that route, and all gateway replicas share the same
counters in Redis.

Defaults (overridable with the env vars shown):

| Setting | Env var | Default | Meaning |
|---|---|---|---|
| `app.rate-limit.enabled` | `RATE_LIMIT_ENABLED` | `true` | Turn limiting on/off |
| `app.rate-limit.replenish-rate` | `RATE_LIMIT_REPLENISH_RATE` | `10` | Sustained requests/second per key |
| `app.rate-limit.burst-capacity` | `RATE_LIMIT_BURST_CAPACITY` | `20` | Bucket size (allowed burst) |
| `app.rate-limit.requested-tokens` | `RATE_LIMIT_REQUESTED_TOKENS` | `1` | Tokens consumed per request |

When the bucket is empty the gateway returns:

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 1
Content-Type: application/json

{"timestamp":"...","status":429,"error":"Too Many Requests","message":"Rate limit exceeded. Retry after 1 second(s).","path":"/api/catalog"}
```

Actuator health/liveness endpoints are never throttled, so Kubernetes probes
keep working. If Redis is unreachable the limiter **fails open**: it logs a
warning and lets the request through, so a cache outage does not become an API
outage (the outbox path is likewise designed to survive a Redis outage).
Configure limits in [`k8s/configmap.yaml`](k8s/configmap.yaml) for the cluster.

## Circuit breaking

Rate limiting protects the gateway from *too many* requests; circuit breaking
protects a caller from a *failing* downstream. Two calls are guarded by
Resilience4j (Spring Boot 3 starter, version managed by the Spring Cloud BOM):

| Breaker | Caller → callee | On failure |
|---|---|---|
| `userService` | `order-service` → `user-service` `/legacy/users/{id}` (ACL) | fallback throws `CustomerDirectoryUnavailableException` → `503` |
| `notificationService` | `delivery-service` → `notification-service` `/notifications` | fallback throws `NotificationFeedUnavailableException` → `503 + Retry-After: 5` |

Each breaker uses a 5-call sliding window, opens after 2 of 3 calls fail
(`failureRateThreshold: 60`), waits 10 s, then allows 2 half-open probe calls.
A bounded retry (3 attempts, 100 ms → 200 ms exponential backoff) runs **inside**
the breaker, so a single user request is one CB outcome rather than three.
Client HTTP timeouts are 2 s connect / 3 s read, which also enables slow-call
detection (`slowCallDurationThreshold: 2s`).

`404` from the ACL is ignored by both the breaker and the retry: "customer not
found" is a business outcome, not a downstream outage.

Circuit state is in memory per pod. Inspect it through the (authenticated)
actuator endpoints:

```
GET /actuator/circuitbreakers          -> {"circuitBreakers":{"userService":{"state":"CLOSED",...}}}
GET /actuator/circuitbreakerevents     -> ERROR / NOT_PERMITTED / STATE_TRANSITION events
GET /actuator/metrics/resilience4j.circuitbreaker.calls
```

See [`TESTING.md`](TESTING.md#10-circuit-breaking-fail-fast-when-a-downstream-is-down)
for a live fail-fast demonstration.

## DDD structure in `order-service`

```
com.example.orderservice
+-- domain/                       # pure business model, no Spring/web/HTTP
|   +-- model/                    # Order + Product aggregates, value objects
|   |   +-- Money, ProductId, Quantity, OrderId, CustomerId
|   |   +-- OrderLine, OrderPricing, PricingPolicy, MembershipLevel, OrderStatus
|   +-- service/                  # domain services (stateless, pure logic)
|   |   +-- OrderPricingService, StockAllocationService
|   +-- event/                    # OrderPlacedEvent, OrderCancelledEvent, DomainEvent
|   +-- port/                     # CustomerDirectory, OrderRepository, ProductRepository
|   +-- exception/
+-- application/                  # use cases
|   +-- PlaceOrderService, CancelOrderService, CatalogQueryService, OrderEventOutbox
|   +-- port/                     # EventOutbox
+-- infrastructure/
|   +-- acl/                      # anti-corruption layer (HTTP client + translator)
|   +-- bootstrap/                # CatalogSeeder
|   +-- config/                   # DomainConfig (wires pure domain services)
|   +-- outbox/                   # outbox entity, repository, publisher
|   +-- persistence/              # JPA adapters for the domain repositories
+-- interfaces/rest/              # controllers + DTOs + error mapping
```

Key rules the example demonstrates:

1. **Ubiquitous language** - the domain uses `Customer`, `MembershipLevel.BASIC/PLUS/PREMIUM`, `Money`, `Product`, `Order`, `OrderLine`, `OrderPricing`, `PricingPolicy`, `Quantity`, `ProductId`.
2. **Aggregate invariants** - `Order` enforces at least one line, quantity > 0, single currency, a legal status transition and emits events; `Product` enforces non-negative stock and reserve/release rules.
3. **Domain services** - logic that spans entities/value objects lives in stateless domain services, not in any one entity: `OrderPricingService` (membership + bulk discounts, shipping, tax) and `StockAllocationService` (all-or-nothing reserve/release across products).
4. **Ports & adapters** - `CustomerDirectory`, `OrderRepository`, `ProductRepository` are owned by the domain; infrastructure implements them.
5. **No external model leakage** - `LegacyUserResponse` never leaves `infrastructure.acl`; the catalog speaks only domain types.
6. **Domain events** - `OrderPlaced` and `OrderCancelled` are raised by the aggregate and persisted through the transactional outbox.
7. **Bounded context autonomy** - services share events/contracts, not entities or databases.

### E-commerce model in `order-service`

**Bounded context: `order-service` ("Ordering").** Separate aggregates in one
context:

- `Order` (aggregate root): `OrderId`, `CustomerId`, `List<OrderLine>`, `OrderPricing`, `OrderStatus`, lifecycle `place`/`cancel`, `pullEvents`.
- `Product` (aggregate root, catalog + inventory): `ProductId`, name, `Money` price, `available` stock, `reserve`/`release`.

**Value objects:** `Money`, `ProductId`, `Quantity`, `OrderLine`, `OrderId`, `CustomerId`, `OrderPricing`, `PricingPolicy`, `MembershipLevel`.

**Domain services:** `OrderPricingService`, `StockAllocationService`.

**Application services (use cases):** `PlaceOrderService`, `CancelOrderService`, `CatalogQueryService`, `OrderEventOutbox`.

**Pricing rules** (`PricingPolicy.standardUsd()`, a domain object):

| Rule | Value |
|---|---|
| Membership discount | `BASIC` 0%, `PLUS` 5%, `PREMIUM` 10% |
| Bulk discount | extra 3% from **10** units |
| Free shipping | when net >= **100 USD**, otherwise 9.99 |
| Tax | **8%** on net + shipping |
| Currency | USD |

Example (`customer 7`, `PLUS`, keyboard x2 + mouse x1 @ catalog price):
`subtotal 119.48, discount 5.97, shipping 0.00, tax 9.08, total 122.59 USD`.

**Server-side pricing:** the `order-service` catalog is authoritative. Requests
only need `productId` + `quantity`. `unitPrice`, if sent, is validated against
the catalog (`PriceMismatchException`, 409). Unknown SKUs -> 404, no stock ->
409, empty order -> 400.

**Order lifecycle:** `PLACED` -> `CANCELLED`. Cancelling returns stock, emits
`OrderCancelled`, and rejects a second cancellation with 409.

**Catalog seed** (`CatalogSeeder`, idempotent; stock persists): `keyboard`
49.99 (100), `mouse` 19.50 (100), `monitor` 199.00 (25), `headset` 79.00 (40),
`usb-c-hub` 24.99 (2), `webcam` 129.00 (0).

## Anti-Corruption Layer

The legacy endpoint (`user-service`) speaks a foreign model:

```json
{
  "user_id": 7,
  "full_name": "Ada Lovelace",
  "account_status": "A",
  "subscription_code": "G"
}
```

The ACL translates it:

| External | Internal |
|---|---|
| `user_id` | `CustomerId` |
| `full_name` | `Customer.displayName` |
| `account_status` `A` / `I` | `Customer.active` `true` / `false` |
| `subscription_code` `N` / `S` / `G` | `MembershipLevel.BASIC` / `PLUS` / `PREMIUM` |
| HTTP 404 | `CustomerNotFoundException` |
| timeout / 5xx | `CustomerDirectoryUnavailableException` |

Because of the ACL:

- The external API can be renamed or replaced by editing only `infrastructure/acl`.
- Unknown codes are handled at the boundary (default to `BASIC`, logged).
- Domain tests run with no network.

## CQRS in order-service

**Full command/query separation, not event sourcing.** Commands (PlaceOrderService, CancelOrderService) mutate Order/Product + outbox in one tx and return minimal acks (OrderCreatedResponse, OrderCancelledResponse); queries (OrderQueryService, CatalogQueryService) read **separate read models** (order_read_model, catalog_read_model, OrderReadModel, CatalogReadModel) via OrderReadModelRepository/CatalogReadModelRepository, not write tables. OrderProjector/CatalogProjector project read models (synchronous in-tx here; async integration still uses outbox + Redis). POST /orders no longer returns OrderResponse; GET /orders/{id} does. See [docs/CQRS.md](docs/CQRS.md).

## Security (OIDC + OAuth2 JWT)

order-service, user-service, notification-service, delivery-service, and api-gateway use **Spring Security OAuth2 Resource Server**; no homegrown JWT. An external **OIDC provider** issues the JWT; services validate signature (RS256/JWKS), `iss`, `aud`, `exp`, and the gateway plus services both validate. **`customerId` is not trusted from JSON**: `CustomerId` comes from the JWT `customer_id` claim (or numeric `sub`), and `@orderSecurity` enforces object-level ownership. `user-service` `/legacy/users/**` requires `customer.read`; order-service forwards the incoming `Authorization` header. Scopes: `orders.read`, `orders.write`, `orders.cancel`, `orders.admin`, `catalog.read`, `customer.read`, `users.read`, `notifications.read`.

A local, demo-only **Keycloak** is included in [`keycloak/`](keycloak/README.md): realm `sbc` imported from `keycloak/sbc-realm.json`, public issuer `http://localhost/realms/sbc`, public SPA client `springbootcloud` (Authorization Code + PKCE, direct access grants for tests), demo users `alice` (`customer_id=7`, `ADMIN`) and `bob` (`customer_id=8`), **public self-registration** enabled, and a **custom login theme** (`keycloak/themes/sbc`) that replaces Keycloak's default login page. The **static frontend** (independent `frontend/` deployment) signs in through Keycloak with Authorization Code + PKCE, holds the access token in the browser tab, and calls `/api/**` as a Bearer client; `api-gateway` is API-only and validates those tokens. Self-registered users get a numeric `customer_id` provisioned on first request. **Optional Facebook login** is implemented as a Keycloak-brokered identity provider (`facebook`): Keycloak still issues the JWTs and enforces the same issuer/audience/scopes, while Facebook is only the login method. It stays disabled until real Meta app credentials are supplied in the git-ignored `keycloak/facebook-secret.yaml`; see [keycloak/README.md section 3d](keycloak/README.md#3d-facebook-login-optional-identity-provider-brokering). Live end-to-end was verified: `401` without a token, `201` on `POST /api/orders`, `200` on read/cancel, and a freshly self-registered user placing and reading an order while getting `403` on another user's order. See [docs/OIDC_JWT.md](docs/OIDC_JWT.md).

## Transactional outbox flow

1. `PlaceOrderService.place()` / `CancelOrderService.cancel()` run in one local transaction.
2. Order + stock changes + an `outbox_events` row (`OrderEventOutbox` -> `JpaEventOutbox`) commit together.
3. `OutboxPublisher` polls unpublished rows every second.
4. It appends each event to the Redis Stream `orders:events` (`XADD`).
5. Only after `XADD` succeeds does it set `published_at`.
6. `notification-service` reads the stream with consumer group `notification-group` (`XREADGROUP`) and dedupes by `eventId`.
7. `delivery-service` pulls `GET /notifications` over HTTP and records one delivery per unseen event id. Its API is `/api/deliveries/**` through the gateway; calling `POST /api/deliveries/sync` triggers a fetch.

Why this is safe:

- If the process dies after the order commit, the outbox row is still there and will be published later.
- If Redis is down, the order still succeeds; the publisher retries.
- If the process dies after `XADD` but before `published_at`, the event is sent again -> **at-least-once**. Consumers dedupe by `eventId`.

Outbox table:

```
outbox_events(id, aggregate_type, aggregate_id, event_type, payload,
              occurred_at, published_at, attempts)
```

## Build & demo

For the full local kind + Keycloak + React SPA walkthrough (build images, deploy, login, place orders, verify outbox, and publish to GitHub), see **[BUILDING.md](BUILDING.md)**.

## Run (local, without Kubernetes)

Prerequisites: Docker Compose, JDK 17.

```bash
# 1. Redis (and optional RedisInsight at http://localhost:5540)
docker compose up -d redis

# 2. Discovery
cd eureka-server && mvn spring-boot:run

# 3. Gateway
cd api-gateway && mvn spring-boot:run

# 4. User service (run twice to see load balancing)
cd user-service && mvn spring-boot:run -Dspring-boot.run.arguments="--server.port=8081"
cd user-service && mvn spring-boot:run -Dspring-boot.run.arguments="--server.port=8082"

# 5. Order service (DDD + ACL + outbox)
cd order-service && mvn spring-boot:run

# 6. Notification consumer (Redis Stream -> notification feed)
cd notification-service && mvn spring-boot:run

# 7. Delivery consumer (notification feed -> delivery ledger)
cd delivery-service && mvn spring-boot:run

# 8. Frontend SPA (independent static code in frontend/)
#    Serve it via a proxy so /api stays same-origin with the page.
#    In Kubernetes the Ingress does this: / -> frontend, /api -> gateway.
npx http-server frontend -p 3000 -P http://localhost:8080
```

Open `http://localhost:3000`. The static server proxies unresolved `/api/*`
requests to the gateway on port 8080, so the SPA can keep calling relative
`/api/**` URLs (the gateway does not enable CORS). Keycloak must still be
reachable at `http://localhost/realms/sbc`, because that is the
issuer/authority the SPA uses.

`order-service` uses an embedded H2 file database (`order-service/data/orders.mv.db`),
so orders and outbox rows survive restarts. Point `spring.datasource.url` at
PostgreSQL in production.

> Spring Boot 3 needs JDK 17. If your PATH `java` is older, set
> `JAVA_HOME` to a JDK 17 installation before running the JARs.

## Test

Place an order through the gateway (customer 7 -> active, `S` -> PLUS):

```bash
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"items":[{"productId":"keyboard","quantity":2},{"productId":"mouse","quantity":1}]}'
```

`unitPrice` is optional and, if sent, must match the catalog.

Expected `201 Created`. Customer `7` is `PLUS`, keyboard is `49.99`, mouse is `19.50`:

```json
{"subtotal":119.48,"discount":5.97,"shipping":0.00,"tax":9.08,"total":122.59,"currency":"USD"}
```

Read the catalog, re-read the order, and cancel it:

```bash
curl http://localhost:8080/api/catalog
curl http://localhost:8080/api/orders/<orderId>
curl -X POST http://localhost:8080/api/orders/<orderId>/cancel \
  -H "Content-Type: application/json" -d '{"reason":"changed my mind"}'
```

Cancellation restores stock and emits `OrderCancelled`; repeating it returns `409`.

Inspect the Redis Stream:

```bash
docker compose exec redis redis-cli XRANGE orders:events - +
```

Read the notification feed and let delivery-service consume it. Both APIs are
Bearer-protected and require the `notifications.read` scope (see the token
command in [TESTING.md](TESTING.md)):

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/notifications
curl -H "Authorization: Bearer $TOKEN" http://localhost:8084/notifications

# Pull unseen notifications into the delivery ledger, then read it
curl -X POST -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/deliveries/sync
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/deliveries
```

ACL behaviour:

```bash
# customer 1001 does not exist -> ACL maps HTTP 404 -> 404
curl -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" \
  -d '{"items":[{"productId":"keyboard","quantity":1}]}'

# customer 9 is inactive ("I") -> domain rejects with 409
curl -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" \
  -d '{"items":[{"productId":"keyboard","quantity":1}]}'
```

Failure scenario (outbox guarantee):

```bash
# 1. Stop Redis
docker compose stop redis

# 2. Place an order anyway -> still 201, outbox row stays unpublished
curl -X POST http://localhost:8080/api/orders -H "Content-Type: application/json" \
  -d '{"items":[{"productId":"monitor","quantity":1,"unitPrice":199.00}]}'

# 3. Start Redis again
docker compose start redis

# 4. Within a few seconds the publisher delivers the pending event
docker compose exec redis redis-cli XRANGE orders:events - +
```

Other checks:

```bash
# Gateway load balancing across user-service instances
curl http://localhost:8080/api/users/1

# Eureka dashboard
open http://localhost:8761
```

## Kubernetes

A complete Kubernetes deployment lives in [`k8s/`](k8s/README.md). It includes
Docker image builds, Deployments/Services for every Service plus the static SPA,
PostgreSQL instead of the local H2 file, Redis with AOF persistence, probes, an
Ingress, and Kustomize wiring. CPU-based HorizontalPodAutoscalers scale three of
the Spring services (gateway 2–4, user 2–4, order 1–3); `notification-service`
and `delivery-service` are pinned to 1 replica each because their lists/ledgers
are in-memory per pod. The `frontend` Deployment runs 2 replicas with no HPA.
`order-service` is safe to scale because its outbox relay claims rows with
`SELECT … FOR UPDATE SKIP LOCKED`.

```bash
# Build springbootcloud/*:latest images
./k8s/build-images.sh          # Windows: .\k8s\build-images.ps1

# Metrics API for the HPAs (kind; use the minikube addon or a managed
# metrics-server on other clusters)
kubectl apply -f k8s/metrics-server.yaml
kubectl -n kube-system rollout status deployment/metrics-server --timeout=180s

# Deploy
kubectl apply -k k8s

# Check autoscaling
kubectl -n springbootcloud get hpa

# Access the SPA through the Ingress:  http://127.0.0.1/
# For a raw API check, port-forward the gateway only:
kubectl -n springbootcloud port-forward svc/api-gateway 8080:8080
# curl http://localhost:8080/api/users/1 -H "Authorization: Bearer <token>"
```

See [`k8s/README.md`](k8s/README.md) for minikube/kind image loading, ingress
setup, outbox failure testing, scaling constraints, and troubleshooting.

## Production notes

- Replace H2 with PostgreSQL and keep order + outbox writes in one transaction.
- The demo relay already claims rows with `SELECT ... FOR UPDATE SKIP LOCKED`,
  so replicas do not publish the same row; consumers must still dedupe because
  delivery is at-least-once.
- Use Redis Streams with AOF (enabled in `docker-compose.yml`) and cap stream
  length (`MAXLEN`) plus periodic trimming.
- Persist consumer dedupe keys; in-memory dedupe is demo-only.
- Consider Debezium/CDC instead of polling once volume grows.
- Publish domain events from the application layer, not from controllers.
- Circuit breakers, bounded retries and timeouts around the ACL and notification
  feed calls are implemented (see [Circuit breaking](#circuit-breaking)); for a
  multi-pod deployment, export their metrics and alert on open circuits, and
  consider a shared state store before scaling notification/delivery beyond one
  replica.
