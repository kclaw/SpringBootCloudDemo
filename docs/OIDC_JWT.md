# OIDC + OAuth2 JWT security

**Not event sourcing / CQRS.** This adds authentication + authorization around commands and queries. 

## What is OIDC?

**OpenID Connect (OIDC)** is identity/authentication on top of OAuth2: issuer discovery, `openid`, standardized claims (`sub`, `iss`, `aud`, `exp`, `email`, `name`, roles), `id_token`, userinfo, and **JWKS**. **OAuth2** authorization and **JWT** token format are distinct. Here Spring acts as **OAuth2 Resource Server** validating **OAuth2 access tokens as JWT**; an external **OIDC provider** issues tokens. Spring does **not** implement the IdP.

**Should you install OIDC?** Not a Spring `openid` dependency; **provide an OIDC issuer**. Spring dependencies added: `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server` (+ `spring-security-test` for order-service tests). The **api-gateway** is API-only and runs only the resource server; the browser path is a **separate static React SPA** using Authorization Code + PKCE against Keycloak and Bearer tokens to the gateway. A **demo-only Keycloak** lives in [`keycloak/`](../keycloak/README.md) (realm `sbc` is imported from `keycloak/sbc-realm.json` on every start); it is not production configuration. 

Use an existing IdP or self-host **Keycloak separately**. Keycloak is one provider, not OIDC itself. The bundled `keycloak/` manifests are for local end-to-end testing only: in-memory DB, HTTP, demo users. For unit tests use `spring-security-test` / test JWTs; **no production test token endpoint or hardcoded secret**. No OIDC = no runtime tokens = apps can't validate JWT; this implementation is not a demo-auth fallback. 

## Implemented

- `api-gateway`: reactive `SecurityWebFilterChain`, `oauth2ResourceServer.jwt`, `anyExchange authenticated`, actuator health permitted. It is **API-only**: it serves no HTML and runs no login flow. The **static frontend** (public client `springbootcloud`, Authorization Code + PKCE) sends `Authorization: Bearer <access_token>`, which the gateway validates. `CustomerProvisioningFilter` strips any inbound `X-Customer-Id`, keeps the caller's token, and supplies a provisioned numeric customer id (see below). `csrf` disabled for this stateless Bearer demo; enable it if you switch to cookie sessions. 
- `order-service`: servlet `SecurityFilterChain`, `@EnableWebSecurity`, `@EnableMethodSecurity`, `@PreAuthorize`, scopes, object-level ownership, `SessionCreationPolicy.STATELESS`, `csrf` disabled. 
- `user-service`, `notification-service`, `delivery-service`: same resource-server approach; `user-service` + `order-service` defense in depth. `delivery-service` requires `SCOPE_notifications.read` on all its endpoints because it forwards the caller's token to notification-service. 
- **`customerId` no longer trusted from `PlaceOrderRequest`.** `PlaceOrderRequest(List<Item> items)`. `OrderController` `@AuthenticationPrincipal Jwt`, `CustomerIdResolver`, constructs `PlaceOrderCommand` with **`CustomerId` from JWT**. 
- `CustomerIdResolver`: `customer_id` / `customerId` numeric claim, else numeric `sub`; `AccessDenied` otherwise. **OIDC `sub=UUID` requires `customer_id`.**
- **JIT customer provisioning for self-registered users.** Registration-created users have a UUID `sub` and no `customer_id` attribute. The gateway's `CustomerProvisioningFilter` calls user-service `/internal/customers/by-sub/{sub}`, which maps `sub` deterministically to a numeric id in `[1000, 1000+1e9)` (SHA-256 of `sub`; ids ending in `9` bumped to avoid the legacy INACTIVE rule), caches it per subject, and forwards it as `X-Customer-Id`. order-service's `GatewayCustomerIdFilter` (only after bearer auth) merges that header into the JWT claims, so the same ownership checks run for browser and Bearer callers. 
- **Object-level authorization** `OrderSecurity` (`@orderSecurity`): caller `CustomerId==Order.customerId`, or admin `ROLE_ADMIN`, `ROLE_ORDERS_ADMIN`, `SCOPE_orders.admin`; uses write `OrderRepository`, not eventual read model. `CancelOrderService` rechecks ownership in tx. 
- `OrderNote` has no REST; aggregate invariants still enforced; CQRS projection not used for security. 
- `OrderCancelledInfo`, `OrderCreatedResponse`, `OrderCancelledResponse` unchanged as CQRS command results. 

## Configuration

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: ${OIDC_ISSUER_URI:https://idp.example.com/realms/sbc}
          jwk-set-uri: ${OIDC_JWKS_URI:https://idp.example.com/realms/sbc/protocol/openid-connect/certs}
          audiences: ${OIDC_AUDIENCE:springbootcloud}
```

`k8s/configmap.yaml` sets `OIDC_ISSUER_URI`, `OIDC_JWKS_URI`, `OIDC_AUDIENCE`. **No JWT secret in k8s**; OIDC uses JWKS public keys. External `OIDC` secrets only for clients, not resource servers. `springbootcloud-secret` remains **PostgreSQL**, not OIDC. 

Set `OIDC_ISSUER_URI`/`OIDC_JWKS_URI` to your real provider for `mvn`, Docker, kind. Defaults `idp.example.com` are **not a working provider**. 

The local demo values (see [`keycloak/README.md`](../keycloak/README.md)) are:

```text
OIDC_ISSUER_URI=http://localhost/realms/sbc
OIDC_JWKS_URI=http://keycloak.keycloak.svc.cluster.local:8080/realms/sbc/protocol/openid-connect/certs
OIDC_AUDIENCE=springbootcloud
```

The **issuer is the public URL** (what tokens actually say, and what the browser
is redirected to), while **JWKS is fetched in-cluster** so pods never need to
resolve the public host. Token `iss` must match `OIDC_ISSUER_URI`
exactly. Keycloak sets `KC_HOSTNAME=http://localhost`,
`KC_HOSTNAME_STRICT=false`, `KC_PROXY_HEADERS=xforwarded` so it trusts the
Ingress `X-Forwarded-*` headers.

The SPA client (`springbootcloud`) is **public** and uses **Authorization Code +
PKCE (S256)**: no client secret ships to the browser. Its Valid Redirect URIs are
`http://127.0.0.1/*`, `http://localhost/*`, and
`http://springbootcloud.local/*` (plus the local static dev server on port 3000)
with `webOrigins: ["+"]` (origins derived from the redirect URIs) so the browser
can call Keycloak's token endpoint cross-origin.
Default scopes are only `orders.read`, `orders.write`, `orders.cancel`,
`catalog.read`, `customer.read`; `orders.admin`, `users.read`,
`notifications.read` are optional, so a browser user cannot self-grant admin by
editing the authorization request.

The gateway is API-only: it serves no HTML and runs no `oauth2Login` flow. The
SPA is a separate static deployment (`frontend/`) and is the only web entry
point.

## Provider setup

- Register resource/audience `springbootcloud`, app `springbootcloud-gateway` (Bearer), plus the public SPA `springbootcloud` (Authorization Code + PKCE; direct access grants for tests).
- Browser: **React SPA → Keycloak Authorization Code + PKCE**, redirect back to the SPA origin, Bearer token to the gateway/API. API clients send `Authorization: Bearer <access_token>` too.
- **Service-to-service**: order-service **forwards incoming `Authorization`** to `user-service` `/legacy/users/{id}`; `delivery-service` forwards it to `notification-service` `/notifications`. `user-service` `/legacy/users/**` requires `SCOPE_customer.read`; `notification-service` `/notifications` and all `delivery-service` endpoints require `SCOPE_notifications.read`. Callers need the relevant scopes. This is not a full `oauth2-client`; production recommendation: OAuth2 `client_credentials` for service-to-service calls, `mTLS`, and don't blindly relay. **Client credentials not implemented.**
- Scopes: `orders.read`, `orders.write`, `orders.cancel`, `orders.admin`, `catalog.read`, `customer.read`, `users.read`, `notifications.read`. Roles separate. `openid` for OIDC identity; API requires OAuth2 access token. 

### Optional Facebook login (brokering, not a new issuer)

Facebook is **not** an alternative token issuer for this API. It is configured
as a Keycloak **identity provider** (`identityProviders` in
`keycloak/sbc-realm.json`). The SPA still runs Authorization Code + PKCE
against Keycloak; Keycloak brokers the Facebook login and then issues its own
tokens. Consequences:

- `iss`, `aud`, JWKS, scopes, and every resource-server rule are unchanged.
- A Facebook user gets a local Keycloak `sub` (UUID) and has no `customer_id`
  attribute. The existing gateway JIT provisioning (`sub` → numeric id →
  `X-Customer-Id`) handles order ownership, exactly like self-registration.
- Facebook users have no realm `ADMIN` role by default; assign roles/scopes
  explicitly if needed.
- The broker link is stored in Keycloak's database. The demo's `start-dev`
  in-memory DB loses it on restart, so `sub`/numeric customer id changes; use a
  persistent Keycloak DB for stable Facebook identities.
- Meta app credentials come from the git-ignored
  `keycloak/facebook-secret.yaml`; see
  [keycloak/README.md section 3d](../keycloak/README.md#3d-facebook-login-optional-identity-provider-brokering).

```bash
curl -X POST $ISSUER/protocol/openid-connect/token \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  -d 'grant_type=client_credentials&client_id=order-service&client_secret=...&scope=orders.write customer.read'
```

```bash
curl -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"items":[{"productId":"keyboard","quantity":2}]}' \
  http://localhost:8080/api/orders
```

Note gateway strips `/api`; service-local `/orders`. **`customerId` in JSON ignored; use JWT.** 

## Scope / authorization matrix

| Endpoint | Required |
|---|---|
| `POST /api/orders` | authenticated + `orders.write` + JWT `customer_id`/numeric `sub` + `customer.read` for user-service + active customer + stock |
| `POST /api/orders/{id}/cancel` | `orders.cancel` + owner/admin + `Order.cancel` state |
| `GET /api/orders/{id}` | `orders.read` + owner/admin |
| `GET /api/orders` | `orders.admin` or `ROLE_ADMIN` |
| `GET /api/catalog/**` | `catalog.read` |
| `GET /api/users/{id}` | `users.read` + self/admin |
| `GET /api/users/{id}` legacy `/legacy/users/{id}` service route via `order-service` | `customer.read`; `order-service` forwards token |
| `GET /api/notifications` | `notifications.read` |
| `GET /api/deliveries`, `GET /api/deliveries/{id}`, `POST /api/deliveries/sync` | `notifications.read` (forwarded to notification-service) |
| actuator health | public |

**`order-service` `OrderServiceSecurityConfig` scope matching + `@PreAuthorize`.** `OrderSecurity` admin can be `ROLE_ADMIN` + required scope unless your matcher is relaxed. `Customer.active`/`MembershipLevel` is **not** security; user-service ACL still checks active. 

## JWT details

`RS256`, `kid`, JWKS rotation, `iss`, `aud`, `exp`, `nbf`, no `alg=none`, `clockSkew` small. **CSRF disabled for the stateless Bearer path.** The demo SPA keeps tokens in `sessionStorage` for simplicity; production SPAs should prefer in-memory tokens (or a BFF with `HttpOnly` cookies), add a strict CSP against XSS, use short access-token lifetimes with refresh rotation, and send `Secure`/`SameSite` cookies when a BFF is used. HTTPS + internal `mTLS` + `NetworkPolicy`. 

**`OrderReadModel`/`CatalogReadModel`** projections protected at query service; **write invariants use `catalog_products` write table + `@Version` + transaction**, not eventual read. **Outbox/Redis events** require Redis auth/TLS; event payloads no secrets; consumers idempotent. **`Eureka`** not JWT-protected in this implementation; network restrict. The ACL and notification-feed calls use bounded timeouts, retries and Resilience4j circuit breakers; their fallbacks preserve the domain error (404 stays 404, outage becomes 503) rather than silently degrading authorization. 

## Kubernetes

- TLS ingress, no public direct service ports; `NetworkPolicy`.
- `secretKeyRef`; external secret manager; rotate PostgreSQL/Redis; no git secrets.
- `OIDC_*` non-secret issuer config; `openid`/scope IdP config external.
- protect actuator; least-privilege `ServiceAccount`, `RBAC`, `readOnlyRootFilesystem`, `runAsNonRoot`, image scanning/pinning.

## Not implemented

- The bundled `keycloak/` provider is **dev-only** (in-memory, HTTP, demo users, self-registration on, optional Facebook brokering whose links are lost with the in-memory DB); production needs a managed/HA IdP with a persistent DB, backups, HTTPS, and a reviewed Facebook app; no homegrown JWT issuer; the demo SPA keeps tokens in `sessionStorage` (XSS-sensitive) and CSRF is disabled on the Bearer API path; no **OAuth2 client-credentials `RestClient`** for order→user-service (forwarding incoming token currently); no mTLS; no Eureka JWT; no external secret manager; no k8s NetworkPolicy/TLS hardening in this security change.
