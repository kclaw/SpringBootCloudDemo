# How to test it works

Tested procedure for the gateway + DDD + ACL + transactional outbox stack.

For the Kubernetes version, see [`k8s/README.md`](k8s/README.md).

> **Security is enabled.** Every `/api/**` endpoint (except actuator health)
> requires `Authorization: Bearer <access_token>`, and `customerId` is no longer
> accepted in request bodies (it comes from the JWT `customer_id` claim). The
> local issuer, user, scopes, and token instructions live in
> [`keycloak/README.md`](keycloak/README.md). The examples below that call `/api/**`
> without a token will return `401` until you add the header. The bundled
> issuer advertises its in-cluster name, so the verified secured flow is the
> kind stack in **section 8**, not local `mvn spring-boot:run`.

## 0. Start infra

From the project root:

```powershell
docker compose up -d redis
docker compose ps
docker compose exec -T redis redis-cli PING
```

Expected: `springbootcloud-redis` is `healthy` and Redis replies `PONG`.

Optional UI: http://localhost:5540 (RedisInsight).

## 1. Start the services

Start in this order (separate terminals or your IDE):

```powershell
cd eureka-server;        mvn spring-boot:run
cd api-gateway;          mvn spring-boot:run
cd user-service;         mvn spring-boot:run
cd order-service;        mvn spring-boot:run
cd notification-service; mvn spring-boot:run
cd delivery-service;    mvn spring-boot:run
# The frontend is static code (frontend/), not a Spring service. Serve it through
# a proxy so /api stays same-origin with the page (http-server proxies misses).
npx http-server frontend -p 3000 -P http://localhost:8080
```

Wait until Eureka shows all services:

```powershell
Start-Process http://localhost:8761
```

Readiness checks:

```powershell
Invoke-RestMethod http://localhost:8083/actuator/health
Invoke-RestMethod http://localhost:8084/actuator/health
Invoke-RestMethod http://localhost:8085/actuator/health
Invoke-RestMethod http://localhost:8080/api/users/1
```

Expected: `status = UP`, and the user response contains `"servedBy": "user-service:8081"`.

## 2. Happy path: order -> outbox -> Redis -> consumer

Place an order through the gateway:

```powershell
$body = @{
  items = @(
    @{ productId = "keyboard"; quantity = 2; unitPrice = 49.99 },
    @{ productId = "mouse";    quantity = 1; unitPrice = 19.50 }
  )
} | ConvertTo-Json -Depth 5

$order = Invoke-RestMethod -Method Post `
  -Uri http://localhost:8080/api/orders `
  -ContentType 'application/json' `
  -Body $body

$order | ConvertTo-Json -Depth 5
```

Expected:

- HTTP `201`
- `status = PLACED`
- `subtotal = 119.48`, `discount = 5.97`, `shipping = 0.00`, `tax = 9.08`
- `total = 122.59`, `currency = USD` (customer `7` is `PLUS`, 5% off + 8% tax, free shipping over 100)
- order `unitPrice` comes from the catalog; `unitPrice` in the request is optional and must match

Prove the order was persisted by the JPA adapter:

```powershell
Invoke-RestMethod "http://localhost:8080/api/orders/$($order.orderId)" | ConvertTo-Json -Depth 5
```

Check the outbox was published to Redis:

```powershell
docker compose exec -T redis redis-cli XREVRANGE orders:events + - COUNT 1
```

Expected: one entry with `eventType=OrderPlaced`, `aggregateId=<orderId>`, and the JSON payload.

Check the consumer:

```powershell
Invoke-RestMethod http://localhost:8080/api/notifications | ConvertTo-Json -Depth 5
```

Expected: the same `eventId` and `payload`.

Let `delivery-service` consume that feed and read the ledger (local HTTP without
a token is only usable when you run the services without OAuth2; with the bundled
Keycloak, use the token flow in section 8):

```powershell
Invoke-RestMethod -Method Post http://localhost:8080/api/deliveries/sync | ConvertTo-Json -Depth 5
Invoke-RestMethod http://localhost:8080/api/deliveries | ConvertTo-Json -Depth 5
```

Expected: one delivery per unseen notification with `status = DELIVERED`,
`channel = EMAIL` for `OrderPlaced`, and a recipient derived from `customerId`.
Calling `/sync` again returns `[]` (idempotent by `eventId`).

Check the consumer group has no lag:

```powershell
docker compose exec -T redis redis-cli XINFO GROUPS orders:events
```

Expected: `lag 0`, `pending 0`.

## 3. ACL checks

Missing external customer (`user-service` returns 404, ACL maps it):

```powershell
$body = '{"items":[{"productId":"x","quantity":1,"unitPrice":1.00}]}'
try {
  Invoke-WebRequest -Method Post -Uri http://localhost:8080/api/orders `
    -ContentType 'application/json' -Body $body -ErrorAction Stop
} catch { "HTTP $([int]$_.Exception.Response.StatusCode)" }
```

Expected: `HTTP 404`.

Inactive external customer (`account_status = I`):

```powershell
$body = '{"items":[{"productId":"x","quantity":1,"unitPrice":1.00}]}'
try {
  Invoke-WebRequest -Method Post -Uri http://localhost:8080/api/orders `
    -ContentType 'application/json' -Body $body -ErrorAction Stop
} catch { "HTTP $([int]$_.Exception.Response.StatusCode)" }
```

Expected: `HTTP 409` (the external status was translated to `active=false` and the domain rejected the order).

## 4. Outbox guarantee: Redis down, order still succeeds

Stop the broker:

```powershell
docker compose stop redis
```

Place an order while Redis is down:

```powershell
$body = '{"items":[{"productId":"monitor","quantity":1,"unitPrice":199.00}]}'
$order = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/orders `
  -ContentType 'application/json' -Body $body
"status=$($order.status) total=$($order.total)"
```

Expected: **still `201` / `PLACED`**. The order and outbox row committed in H2; the event is just waiting to be published.

Check the retry in the order-service log:

```powershell
Select-String -Path order-service\logs\order.log -Pattern "Could not publish" | Select-Object -Last 3
```

Start Redis again:

```powershell
docker compose start redis
Start-Sleep -Seconds 10
```

Verify delivery:

```powershell
Select-String -Path order-service\logs\order.log -Pattern "Published outbox" | Select-Object -Last 3
docker compose exec -T redis redis-cli XREVRANGE orders:events + - COUNT 1
Invoke-RestMethod http://localhost:8080/api/notifications | ConvertTo-Json -Depth 5
Invoke-RestMethod -Method Post http://localhost:8080/api/deliveries/sync | ConvertTo-Json -Depth 5
docker compose exec -T redis redis-cli XINFO GROUPS orders:events
```

Expected:

- publisher log now shows `Published outbox event ...`
- Redis has the pending event
- `/api/notifications` contains it
- `/api/deliveries/sync` creates a delivery for it
- consumer group `lag 0`

## 5. Optional: restart the consumer

```powershell
# stop and restart notification-service, then place a new order
```

Expected: it rejoins `notification-group`, resumes from the last delivered offset,
and does not re-deliver already-acknowledged events. The in-memory `/notifications`
feed resets on restart, but the Redis consumer group keeps the real offset.

## 6. Automated tests

```powershell
cd order-service
mvn test
```

Expected: `BUILD SUCCESS` (aggregate invariants + ACL translation tests).

## 7. E-commerce domain: catalog, stock, cancellation

**Catalog + server-side pricing.** Requests need only `productId` + `quantity`;
the `order-service` catalog sets the price. Seeded stock: `keyboard` 49.99
(100), `mouse` 19.50 (100), `monitor` 199.00 (25), `headset` 79.00 (40),
`usb-c-hub` 24.99 (2), `webcam` 129.00 (0).

```powershell
Invoke-RestMethod http://localhost:8080/api/catalog | ConvertTo-Json -Depth 5   # GET /catalog
```

**Stock is reserved atomically.** Placing an order decrements `available`
(units are returned on cancellation); over-ordering fails and changes nothing:

```powershell
# webcam has 0 stock -> HTTP 409 InsufficientStockException
Invoke-RestMethod -Method Post http://localhost:8080/api/orders -ContentType 'application/json' `
  -Body (@{ items=@(@{ productId="webcam"; quantity=1 }) } | ConvertTo-Json -Depth 5)
# unknown productId -> HTTP 404 UnknownProductException
```

**Cancellation.** `POST /orders/{id}/cancel` (optional `{"reason": "..."}`):
`PLACED` -> `CANCELLED`, stock is released, `OrderCancelled` is emitted to the
outbox, second cancellation returns `409`. `OrderPlaced` / `OrderCancelled`
payloads include the priced snapshot (`pricing.subtotal/discount/shipping/tax/
total/currency`).

```powershell
Invoke-RestMethod -Method Post "http://localhost:8080/api/orders/$($order.orderId)/cancel" `
  -ContentType 'application/json' -Body '{"reason":"changed my mind"}'
```

**Run the domain tests:** `cd order-service; mvn test` -> pricing, stock,
aggregate, cancellation, event-pulling and ACL translation tests.

## 8. Secured end-to-end: Keycloak + JWT (kind)

The local `mvn spring-boot:run` flow in section 1 has no working issuer, so JWT
validation fails unless you point `OIDC_*` at a matching issuer. The verified
setup is the kind stack with the bundled Keycloak (see
[`keycloak/README.md`](keycloak/README.md)).

Keycloak, the static SPA, and the gateway are exposed through the nginx Ingress on
port 80. Keycloak is on `http://localhost/` (no hosts entry needed); the SPA is
on `http://127.0.0.1/` and `/api/**` on the same origin goes to the gateway.
Optionally add `127.0.0.1 springbootcloud.local` to
`C:\Windows\System32\drivers\etc\hosts` (as Administrator) to use the
`springbootcloud.local` SPA host too.

Then:

```powershell
kubectl apply -k keycloak
kubectl apply -k k8s
kubectl -n keycloak rollout status deployment/keycloak --timeout=300s
```

No port-forward is required. The SPA is on `http://127.0.0.1/` (served by the
`frontend` Service, not the gateway); Keycloak is on `http://localhost/`.

Get tokens (alice = customer 7 + `ADMIN`, bob = customer 8, no admin):

```powershell
$resolve = 'localhost:80:127.0.0.1'
function Get-SbcToken([string]$user, [string]$scope) {
  $raw = curl.exe -sS --resolve $resolve -X POST `
    http://localhost/realms/sbc/protocol/openid-connect/token `
    -H 'Content-Type: application/x-www-form-urlencoded' `
    --data-urlencode 'grant_type=password' --data-urlencode 'client_id=springbootcloud' `
    --data-urlencode "username=$user" --data-urlencode 'password=password' `
    --data-urlencode "scope=$scope"
  ($raw | ConvertFrom-Json).access_token
}
$alice = Get-SbcToken 'alice' 'openid orders.read orders.write orders.cancel orders.admin catalog.read customer.read users.read notifications.read'
$bob   = Get-SbcToken 'bob'   'openid'
```

`orders.read/write/cancel`, `catalog.read`, `customer.read` are **default**
client scopes; `orders.admin`, `users.read`, `notifications.read` are
**optional**, so a plain `scope=openid` token (bob) does not get them.

### 8a. Self-registration + React SPA login (Authorization Code + PKCE)

This is the public-user path: register through Keycloak from the SPA, then call
the API with a Bearer token held by the browser tab.

1. Open `http://127.0.0.1/` (or `http://springbootcloud.local/`)
2. Click **Sign in with Keycloak** → **Register** → create a user (e.g. `dave`)
3. Keycloak redirects back to `/` with an authorization code; the SPA exchanges
   it using PKCE against the **public** `springbootcloud` client
4. The SPA stores tokens in `sessionStorage` for that tab and sends
   `Authorization: Bearer ...`
5. Click **Load catalog** → `GET /api/catalog` → `200`
6. Click **Place order** → `POST /api/orders` → `201`, then `GET` the order → `200`

Expected: the response `customerId` is a large numeric id (e.g. `803385497`),
not a UUID. Keycloak's user has no `customer_id` attribute; the gateway asked
user-service to provision one and forwarded it as `X-Customer-Id`.

The access token refreshes automatically shortly before it expires. **Sign out**
clears the tab and uses RP-initiated logout, which also ends the Keycloak SSO
session; the next API call without a token returns `401`.

### 8b. Facebook-brokered login (optional)

Facebook is a Keycloak identity provider here, not a separate token issuer. The
SPA still uses Authorization Code + PKCE against Keycloak; Keycloak brokers the
Facebook login and issues the same tokens.

Setup (details in
[keycloak/README.md section 3d](keycloak/README.md#3d-facebook-login-optional-identity-provider-brokering)):

1. Create a Meta app with the Facebook Login product and register the exact
   redirect URI
   `http://localhost/realms/sbc/broker/facebook/endpoint`
   (Enforce HTTPS off for local HTTP).
2. Create the git-ignored Secret and restart Keycloak:

   ```powershell
   Copy-Item keycloak/facebook-secret.example.yaml keycloak/facebook-secret.yaml
   # edit SBC_FACEBOOK_CLIENT_ID / SBC_FACEBOOK_CLIENT_SECRET
   kubectl apply -f keycloak/facebook-secret.yaml
   kubectl -n keycloak rollout restart deployment/keycloak
   kubectl -n keycloak rollout status deployment/keycloak --timeout=300s
   ```

3. Open `http://127.0.0.1/`, click **Continue with Facebook**, authorize the
   Meta app, and complete the Keycloak **first broker login** profile review.

Expected:

- You return to the SPA with normal Keycloak tokens.
- The token `iss` is still `http://localhost/realms/sbc` and
  `aud` still contains `springbootcloud`.
- `sub` is a Keycloak UUID and there is no `customer_id` claim; the first
  order provisions a numeric customer id through the gateway.
- The Facebook user can place/read only their own orders and gets `403` on
  `/api/orders` (no `orders.admin`) and on another user's order.
- A Keycloak restart (in-memory DB) loses the broker link: the next Facebook
  login gets a new `sub` and customer id. Use a persistent Keycloak DB for
  stable identities.

### Expected matrix

| Request | Token | Expected |
|---|---|---|
| `GET /api/orders` | none | `401` |
| `POST /api/orders` | none | `401` |
| `POST /api/orders` valid body | alice | `201` |
| `GET /api/orders/{id}` own order | alice | `200` |
| `POST /api/orders/{id}/cancel` own order | alice | `200`, total restored |
| cancel the same order twice | alice | `409` |
| `GET /api/orders` | alice (`orders.admin`) | `200` |
| `GET /api/orders` | bob (no `orders.admin`) | `403` |
| `GET /api/orders/{aliceOrderId}` | bob | `403` |
| `POST /api/orders/{aliceOrderId}/cancel` | bob | `403` |
| `GET /api/users/7` | bob (no `users.read`) | `403` |
| `GET /api/users/7` | alice (`users.read`) | `200` |
| `GET /api/catalog` | alice/bob | `200` |
| `POST /api/orders` valid body | self-registered SPA (Bearer) | `201`, numeric `customerId` |
| `GET /api/orders/{id}` own order | self-registered SPA (Bearer) | `200` |
| `GET /api/orders/{aliceOrderId}` | self-registered SPA (Bearer) | `403` |
| `GET /api/orders` | self-registered SPA (Bearer) | `403` (no `orders.admin`) |
| `POST /api/orders` valid body | Facebook-brokered SPA (Bearer) | `201`, numeric `customerId` |
| `GET /api/orders/{id}` own order | Facebook-brokered SPA (Bearer) | `200` |
| `GET /api/orders/{aliceOrderId}` | Facebook-brokered SPA (Bearer) | `403` |
| `GET /api/orders` | Facebook-brokered SPA (Bearer) | `403` (no `orders.admin`) |
| `GET /user-service/legacy/users/7` | alice | `404` (Eureka locator disabled) |
| logout (RP-initiated) then `/api/**` | self-registered SPA | `401` |
| `POST /api/orders` unknown product | alice | `404` |
| `POST /api/orders` out-of-stock (`webcam`) | alice | `409` |
| malformed JSON body | alice | `400` |

Verified live:

```text
bob POST own order                         201 PLACED
bob GET all orders (no orders.admin)       403
alice GET all orders (orders.admin)        200
bob GET user 7 (no users.read)             403
alice GET user 7 (users.read)              200
bob GET alice order                        403
bob cancel alice order                     403
alice cancel alice order                   200
self-registered user POST order            201, customerId=803385497
self-registered user GET own order         200
self-registered user GET alice order       403
self-registered user GET all orders        403
SPA logout then /api/catalog no token      401
raw service path /user-service/...         404 (locator off)
```

Order body (send from a file on Windows):

```powershell
Set-Content "$env:TEMP\order.json" '{"items":[{"productId":"keyboard","quantity":2},{"productId":"mouse","quantity":1}]}' -NoNewline -Encoding ascii
curl.exe -sS --noproxy '*' -X POST http://localhost:8080/api/orders `
  -H "Authorization: Bearer $alice" -H 'Content-Type: application/json' `
  --data-binary "@$env:TEMP\order.json"
```

Expected total for that basket: `122.59` (PLUS pricing, free shipping, 8% tax).

### Outbox / consumer check

After placing and cancelling an order:

```powershell
kubectl -n springbootcloud exec deploy/redis -- redis-cli XLEN orders:events
kubectl -n springbootcloud exec deploy/redis -- redis-cli XINFO GROUPS orders:events
kubectl -n springbootcloud logs deploy/notification-service --tail=20
kubectl -n springbootcloud exec postgres-0 -- env PGPASSWORD=orders-change-me psql -U orders -d orders -t -A -F'|' -c "select count(*), count(*) filter (where published_at is null) from outbox_events;"
```

Then let the delivery consumer pull the feed with the same `alice` token:

```powershell
curl.exe -sS -H "Authorization: Bearer $alice" http://127.0.0.1/api/notifications
curl.exe -sS -X POST -H "Authorization: Bearer $alice" http://127.0.0.1/api/deliveries/sync
curl.exe -sS -H "Authorization: Bearer $alice" http://127.0.0.1/api/deliveries
kubectl -n springbootcloud logs deploy/delivery-service --tail=20
```

Expected: stream grows, group `notification-group` lag `0`, notification logs
show `OrderPlaced`/`OrderCancelled`, delivery logs show `DELIVERY: DELIVERED ...`,
`/api/deliveries` contains the events, and the outbox query returns
`<total>|0` (no unpublished rows).

### 8c. Autoscaling (kind)

The HPAs need the metrics API:

```powershell
kubectl apply -f k8s/metrics-server.yaml
kubectl -n kube-system rollout status deployment/metrics-server --timeout=180s
kubectl top nodes
```

Then check the autoscalers:

```powershell
kubectl -n springbootcloud get hpa
```

Expected: four HPAs with `TARGETS` like `cpu: 2%/70%` (not `<unknown>`).
To force a visible scale-out and restore the target afterwards, see
[k8s/README.md Autoscaling](k8s/README.md#autoscaling-and-scaling-notes).

Multi-replica outbox check (the relay uses `FOR UPDATE SKIP LOCKED`): keep
`order-service` at 2+ replicas, place N orders, then verify:

- `XLEN orders:events` grows by exactly N (no duplicate publishes).
- Each `orderId` appears exactly once in the notification logs.
- `kubectl logs -l app=order-service` shows `Published outbox event` lines from
  more than one pod.

Verified live: 6 orders with 2 replicas → `XLEN` delta 6, both pods published,
each order notified once.

### 8d. Load test + HPA (kind)

`hey` runs inside the cluster so the target is the gateway Service. Get an
`alice` token first with the `Get-SbcToken` helper from the start of section 8,
then:

```powershell
$tok = $alice   # access_token from 9.2

# The load test reuses one token at ~200 req/s. That would share a single
# 10 req/s bucket, so turn the limiter off while measuring HPA scale-out.
kubectl -n springbootcloud set env deploy/api-gateway RATE_LIMIT_ENABLED=false
kubectl -n springbootcloud rollout status deploy/api-gateway

kubectl -n springbootcloud run load-hey --image=williamyeh/hey --restart=Never -- `
  -z 90s -c 50 -q 4 -H "Authorization: Bearer $tok" `
  http://api-gateway:8080/api/catalog

# in another shell while it runs
kubectl -n springbootcloud get hpa -w
kubectl -n springbootcloud get pods -l 'app in (api-gateway,order-service)'
kubectl -n springbootcloud describe hpa api-gateway | Select-String SuccessfulRescale

kubectl -n springbootcloud logs load-hey | Select-Object -Last 25
kubectl -n springbootcloud delete pod load-hey

# Restore the limiter from the ConfigMap after the test.
kubectl -n springbootcloud set env deploy/api-gateway RATE_LIMIT_ENABLED-
kubectl -n springbootcloud rollout status deploy/api-gateway
```

The numbers below were measured with rate limiting disabled, so they reflect
HPA scale-out rather than the limiter:

Verified live on a 12-core kind node (all responses HTTP `200`, no 5xx):

| Run | Load | Throughput | avg | p50 | p95 | p99 | Replicas |
|---|---|---|---|---|---|---|---|
| cold, includes scale-out | 50 VUs, 90s | 86.5 req/s | 555 ms | 485 ms | 1.30 s | 2.44 s | gateway 2→4, order 2→3 |
| steady state | 50 VUs, 60s | 85.7 req/s | 541 ms | 300 ms | 1.90 s | 4.68 s | gateway 4, order 3 |

Control plane confirmed `SuccessfulRescale ... cpu resource utilization above
target` for both HPAs. Both Deployments reached `maxReplicas`, because the demo
sets `requests.cpu: 100m` but `limits.cpu: 500m`: under load a pod burns up to
5× its request, so utilization shows ~300–500% and the HPA saturates. Raise the
requests (or limits) if you want the HPA to scale further/higher; the current
numbers demonstrate the mechanism, not a capacity plan.

## 9. Rate limiting: `429` when the bucket is empty

The gateway keeps a Redis token bucket per route and per user. With the defaults
(`10` req/s replenish, burst `20`) a burst from one user eventually gets `429`.
Reuse `$alice` (an access token from section 8), then fire 40 requests:

```powershell
1..40 | ForEach-Object {
  try {
    $r = Invoke-WebRequest -UseBasicParsing http://127.0.0.1/api/catalog `
      -Headers @{ Authorization = "Bearer $alice" }
    "{0} remaining={1}" -f $r.StatusCode, $r.Headers['X-RateLimit-Remaining']
  } catch {
    $resp = $_.Exception.Response
    "{0} remaining={1}" -f [int]$resp.StatusCode, $resp.Headers['X-RateLimit-Remaining']
  }
}
```

Expected: the first requests return `200` with a falling
`X-RateLimit-Remaining`, then responses become `429` with a `Retry-After`
header and a JSON body:

```json
{"timestamp":"...","status":429,"error":"Too Many Requests","message":"Rate limit exceeded. Retry after 1 second(s).","path":"/api/catalog"}
```

Wait about a second and a request succeeds again as the bucket refills. The
limit is per user: repeat with a different token and that user still has a full
bucket (proves one user cannot exhaust another's quota).

Notes:

- Requests without a valid token stop at `401` (security) and do not consume the
  bucket.
- `/actuator/health/**` is never throttled, so Kubernetes probes keep passing.
- If Redis is down the limiter **fails open** (logs a warning and forwards), so
  the API stays usable and the outbox guarantee in section 4 still holds;
  limiting is best-effort.
- Tune the budget with `RATE_LIMIT_*`: `k8s/configmap.yaml` in the cluster, or
  environment variables for `mvn spring-boot:run`. See
  [README.md Rate limiting](README.md#rate-limiting).

## 10. Circuit breaking: fail fast when a downstream is down

Both service-to-service HTTP calls are wrapped in Resilience4j circuit breakers
with a bounded retry. The breakers are named `userService` (order-service →
user-service ACL) and `notificationService` (delivery-service →
notification-service feed). Each logical call gets up to 3 attempts with
exponential backoff (100 ms base); once 2 of the last 3 calls fail, the breaker
opens for 10 s and later calls are rejected immediately.

With the kind stack running, expose the actuator endpoints locally:

```powershell
kubectl -n springbootcloud port-forward svc/delivery-service 8085:8085
kubectl -n springbootcloud port-forward svc/order-service 8083:8083
```

Reuse `$alice` from section 8 and list the breakers (endpoints require a token):

```powershell
curl.exe -sS -H "Authorization: Bearer $alice" http://localhost:8085/actuator/circuitbreakers
curl.exe -sS -H "Authorization: Bearer $alice" http://localhost:8083/actuator/circuitbreakers
```

Expected: a `circuitBreakers` map containing `notificationService` (delivery)
and `userService` (order), both with `state: CLOSED`.

Now take the notification feed away and sync a few times. Use the direct
port-forward URL for a deterministic test; calling through the ingress can hit
its 30 s read timeout while Eureka still caches a stale instance.

```powershell
kubectl -n springbootcloud scale deploy/notification-service --replicas=0
1..4 | ForEach-Object {
  try {
    Invoke-RestMethod -Method Post http://localhost:8085/deliveries/sync `
      -Headers @{ Authorization = "Bearer $alice" } | Out-Null
  } catch {
    "HTTP {0} Retry-After={1}" -f [int]$_.Exception.Response.StatusCode, `
      $_.Exception.Response.Headers['Retry-After']
  }
}
curl.exe -sS -H "Authorization: Bearer $alice" http://localhost:8085/actuator/circuitbreakerevents
```

Expected: `503` with `Retry-After: 5`; the breaker reports `state: OPEN` with
`notPermittedCalls > 0`, and the event log shows `ERROR` entries followed by
`FAILURE_RATE_EXCEEDED`, `STATE_TRANSITION: CLOSED_TO_OPEN` and `NOT_PERMITTED`.
That last event is the proof that calls are rejected without touching the
downstream. Restore the feed with
`kubectl -n springbootcloud scale deploy/notification-service --replicas=1`.
Eureka's local cache needs a refresh (up to ~30 s). After the breaker's 10 s
wait, the first successful sync moves it to `HALF_OPEN`; a second successful
sync returns it to `CLOSED` (2 half-open probe calls are required).

The ACL breaker behaves the same way: scale `user-service` to `0`, place a few
orders, and expect `503 Customer directory unavailable` plus a `userService`
breaker in the order-service event log. A `404` from `/legacy/users/{id}` is
deliberately **not** counted as a failure and is not retried, because it is a
business result ("customer not found"), not an outage.

Notes:

- Breakers are per pod, in-memory; restarting a pod resets the circuit state.
- Timeouts on the HTTP clients (2 s connect / 3 s read) let the breaker detect
  slow calls as well as connection failures.
- Retry is inside the breaker (`circuitBreakerAspectOrder: 1`,
  `retryAspectOrder: 2`), so one user request is recorded as one CB outcome,
  not three.

## Troubleshooting

| Symptom | Check |
|---|---|
| `503` from gateway | Service not registered yet: open Eureka `:8761`, wait, retry |
| `429 Too Many Requests` | Expected per-user/route token bucket empty: wait for `Retry-After` or raise `RATE_LIMIT_REPLENISH_RATE`/`RATE_LIMIT_BURST_CAPACITY` |
| `404` on `/legacy/users/{id}` | Running an old `user-service` build: rebuild and restart it |
| `Connection refused` on order placement | Redis stopped: `docker compose start redis` |
| Notifications stay empty | `notification-service` log must show `Listening to Redis Stream orders:events`; check `XINFO GROUPS` |
| `Database may be already in use` | Two `order-service` instances on the same H2 file; stop one |
| Docker daemon unavailable | Start Docker Desktop, then `docker compose up -d redis` |
