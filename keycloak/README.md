# Local Keycloak (demo OIDC provider)

Demo-only OIDC provider for this repository. It is **not** production
configuration: in-memory database, HTTP (no TLS), demo passwords.

Everything is declarative:

| File | Purpose |
|---|---|
| `sbc-realm.json` | Realm `sbc`: clients, scopes, mappers, demo users, registration, `loginTheme`, Facebook identity provider |
| `keycloak.yaml` | Namespace, admin Secret, Facebook defaults ConfigMap, Deployment, Service, theme mount |
| `ingress.yaml` | Exposes Keycloak at `localhost` |
| `themes/sbc/` | Custom login theme (`login.ftl` + CSS), including the social login button |
| `facebook-secret.example.yaml` | Template for the optional Facebook app credentials (copy to git-ignored `facebook-secret.yaml`) |
| `kustomization.yaml` | Applies the above + realm/theme ConfigMaps |

Keycloak runs with `start-dev --import-realm`. On every start it imports
`sbc-realm.json`, so an in-memory restart **recreates the realm automatically**.

---

## 1. Apply

```powershell
kubectl apply -k keycloak
kubectl -n keycloak rollout status deployment/keycloak --timeout=300s
```

Logs should contain:

```text
Realm 'sbc' imported
Import finished successfully
```

## 2. What gets created

| Item | Value |
|---|---|
| Realm | `sbc` |
| Public issuer | `http://localhost/realms/sbc` |
| In-cluster JWKS | `http://keycloak.keycloak.svc.cluster.local:8080/realms/sbc/protocol/openid-connect/certs` |
| Ingress host | `localhost` (nginx, port 80) |
| Client | `springbootcloud` (public SPA: Authorization Code + PKCE; direct access grants on for tests) |
| Client | `springbootcloud-bff` (confidential, Authorization Code; optional redirect BFF, not used by the SPA) |
| Audience | `springbootcloud` (audience mapper) |
| Scopes (default) | `orders.read`, `orders.write`, `orders.cancel`, `catalog.read`, `customer.read` |
| Scopes (optional) | `orders.admin`, `users.read`, `notifications.read`, `offline_access` |
| User | `alice` / `password`, `customer_id=7`, realm role `ADMIN` |
| User | `bob` / `password`, `customer_id=8`, no admin role (used for 403 tests) |
| Self-registration | Enabled, login with email or username, no email verification |
| Login page | Custom theme `sbc` (`themes/sbc`), replaces Keycloak's default login page |
| Identity provider | `facebook` (brokered; disabled until `keycloak-facebook` Secret is applied) |
| `customer_id` claim | user attribute + user-attribute mapper, JSON type `long` |
| Admin (master) | `myadmin` / `CHANGE-ME-STRONG` (bootstrap env on each start) |

Default scopes are attached to every token automatically. Optional scopes must
be requested explicitly (`scope=... orders.admin`), which is how alice gets
admin access while bob does not. Enforcement is then done by the services'
`@PreAuthorize` rules; the demo shows both `403` (missing scope) and object-level
ownership `403`.

Only `localhost` is browser-facing. Pods validate the token
`iss` against `OIDC_ISSUER_URI` (the public issuer) but fetch signing keys from
the in-cluster Service via `OIDC_JWKS_URI`, so they never need to resolve the
public name. `k8s/configmap.yaml` sets both plus `OIDC_AUDIENCE=springbootcloud`.

Users created through the registration page have **no `customer_id`
attribute**; `sub` is a UUID. The gateway provisions a stable numeric
customer id on first API request (user-service `sub` → id mapping) and forwards
it as an internal header. Demo users 7/8 keep their explicit attribute.

## 3. Reach Keycloak and the gateway

Both are exposed through the nginx Ingress on port 80 (no port-forward needed).

- **Keycloak**: `http://localhost/` — no hosts entry required.
- **SPA/gateway**: `http://127.0.0.1/` (the gateway Ingress has a host-less
  rule) or `http://springbootcloud.local/` if you add
  `127.0.0.1 springbootcloud.local` to the hosts file as Administrator.

Keycloak uses the `localhost` host **on purpose**: Facebook's legacy OAuth
endpoint (`graph.facebook.com/oauth/authorize`, which Keycloak's built-in
`facebook` provider calls) rejects any other redirect domain unless it is listed
in the Meta app's **App Domains**. `localhost` bypasses that check.

On Windows `localhost` may resolve to `::1` while the ingress listens on IPv4
only. Browsers normally fall back to `127.0.0.1`; if yours does not, map
`localhost` to `127.0.0.1` in the hosts file.

The SPA uses `window.location.origin + '/'` as its redirect URI, and all three
origins are registered on the `springbootcloud` client.

If you cannot edit the hosts file, use curl's `--resolve` for scripted checks:

```powershell
$resolve = 'localhost:80:127.0.0.1'
curl.exe -s --resolve $resolve http://localhost/realms/sbc/.well-known/openid-configuration
```

### 3a. Browser SPA login (Authorization Code + PKCE) and self-registration

1. Open `http://127.0.0.1/` (or `http://springbootcloud.local/`)
2. Click **Sign in with Keycloak** or **Create account**
3. You are redirected to Keycloak, then back to `/` with an authorization code;
   the SPA exchanges it (PKCE, public client, no secret) for tokens
4. Tokens stay in that browser tab (`sessionStorage`) and are sent as
   `Authorization: Bearer` to the same-origin gateway; the SPA refreshes them
   shortly before they expire
5. The page can call `GET /api/catalog` and `POST /api/orders`

This is real Keycloak SSO: other apps in realm `sbc` reuse the Keycloak session,
and **Sign out** uses RP-initiated logout (the `id_token_hint` ends the Keycloak
session too).

Registration is enabled in the realm, so a new user can sign up, is logged in
immediately, and gets a numeric customer id on first order (no admin step).

### 3b. Bearer token (API clients and tests)

Request an access token from the public issuer (PowerShell-safe):

```powershell
$body = @{
  grant_type = 'password'
  client_id  = 'springbootcloud'
  username   = 'alice'
  password   = 'password'
  scope      = 'openid orders.read orders.write orders.cancel orders.admin catalog.read customer.read users.read notifications.read'
}
$resp  = curl.exe -sS --resolve 'localhost:80:127.0.0.1' -X POST `
  http://localhost/realms/sbc/protocol/openid-connect/token `
  -H 'Content-Type: application/x-www-form-urlencoded' `
  --data-urlencode "grant_type=$($body.grant_type)" `
  --data-urlencode "client_id=$($body.client_id)" `
  --data-urlencode "username=$($body.username)" `
  --data-urlencode "password=$($body.password)" `
  --data-urlencode "scope=$($body.scope)" | ConvertFrom-Json
$token = $resp.access_token
```

Write the JSON body to a file — do **not** inline `'{"items":...}'` in PowerShell,
the inner quotes get stripped and the server returns `JSON parse error: Unexpected
character ('i' ...)`:

```powershell
Set-Content "$env:TEMP\order.json" '{"items":[{"productId":"keyboard","quantity":2},{"productId":"mouse","quantity":1}]}' -NoNewline -Encoding ascii

curl.exe -sS --noproxy '*' -X POST http://127.0.0.1/api/orders `
  -H "Authorization: Bearer $token" `
  -H 'Content-Type: application/json' `
  --data-binary "@$env:TEMP\order.json"

curl.exe -sS --noproxy '*' http://127.0.0.1/api/orders -H "Authorization: Bearer $token"
curl.exe -sS --noproxy '*' http://127.0.0.1/api/catalog -H "Authorization: Bearer $token"
```

No `customerId` in the body. order-service takes `CustomerId` from the JWT
(`customer_id=7`) or from the gateway-provisioned header for self-registered users.

Expected: `401` without the token, `201` on create, `200` on read/cancel,
catalog returns the six seeded products.

For the full matrix (401/403/404/409, object-level ownership with `bob`,
outbox/consumer checks) see [TESTING.md section 8](../TESTING.md#8-secured-end-to-end-keycloak--jwt-kind).

### 3c. Custom login page (theme `sbc`)

The default Keycloak login page is replaced by a custom theme. It is still a
normal Keycloak Freemarker login page — same `url.loginAction` form POST, CSRF
token, `credentialId`, `rememberMe`, `messagesPerField` errors and
registration/reset links — so the OIDC Authorization Code flow is unchanged.

| Path | Purpose |
|---|---|
| `themes/sbc/login/theme.properties` | `parent=keycloak.v2`, loads `css/sbc.css` |
| `themes/sbc/login/login.ftl` | The new page (brand panel + sign-in card) |
| `themes/sbc/login/resources/css/sbc.css` | Styling, responsive layout, dark mode |

How it is wired:

- `kustomization.yaml` generates ConfigMap `keycloak-theme` from those files.
- `keycloak.yaml` mounts it at `/opt/keycloak/themes/sbc` with an `items` map
  (`theme.properties` → `login/theme.properties`, `login.ftl` →
  `login/login.ftl`, `sbc.css` → `login/resources/css/sbc.css`).
- `sbc-realm.json` sets `"loginTheme": "sbc"` and `"displayName":
  "SpringBootCloud"`.

Only `login.ftl` is overridden. Registration, forgot-password and OTP pages still
come from the parent `keycloak.v2` theme, so they keep working (and inherit the
shared dark page background from `sbc.css`).

To change the page:

```powershell
# edit keycloak/themes/sbc/login/*
kubectl apply -k keycloak
kubectl -n keycloak rollout restart deploy/keycloak
kubectl -n keycloak rollout status deploy/keycloak --timeout=300s
```

A restart is required because Keycloak caches compiled themes.

### 3d. Facebook login (optional identity provider brokering)

Keycloak stays the **only OIDC issuer for the API**; Facebook is a **brokered
identity provider**. The browser flow is:

```text
SPA -> Keycloak (Authorization Code + PKCE) -> Facebook -> Keycloak -> tokens
```

The JWT contract is unchanged: `iss` stays
`http://localhost/realms/sbc`, `aud` stays
`springbootcloud`, and the services still validate signature/JWKS/scopes.
Facebook users have no `customer_id` attribute, so the gateway provisions a
numeric customer id from the Keycloak `sub`, exactly like a self-registered
user.

#### 1. Create a Meta app

1. Open <https://developers.facebook.com/apps> and create an app
   (use case **Other** → type **Consumer**).
2. Add the **Facebook Login** product, choose **Web**.
3. In **Facebook Login → Settings**, set:
   - **Valid OAuth Redirect URIs**:
     `http://localhost/realms/sbc/broker/facebook/endpoint`
   - **Enforce HTTPS**: off for this local HTTP demo.
   - **Strict Mode**: on, with the exact URI above.
4. In **App settings → Basic**, copy the **App ID** and **App Secret**.
   **No App Domain entry is needed**: the `localhost` redirect bypasses that
   check. (Keycloak's built-in provider calls Facebook's legacy OAuth endpoint,
   which rejects every non-localhost domain that is not in App Domains — the
   error is `OAuthException 191`, "domain not in app domains".)
5. While the app is in **Development** mode, only app admins/testers can log
   in. Add testers, or switch the app to **Live**.

> Facebook normally requires HTTPS for OAuth redirects. Turn off **Enforce
> HTTPS** for this local HTTP demo. If your app forces HTTPS, expose Keycloak
> through an HTTPS tunnel/reverse proxy and use
> `https://<host>/realms/sbc/broker/facebook/endpoint`; then `KC_HOSTNAME`,
> `OIDC_ISSUER_URI`, and the SPA authority must all use that HTTPS host.

#### 2. Put the credentials in a Kubernetes Secret

```powershell
Copy-Item keycloak/facebook-secret.example.yaml keycloak/facebook-secret.yaml
notepad keycloak/facebook-secret.yaml   # set the App ID / App Secret
kubectl apply -f keycloak/facebook-secret.yaml
kubectl -n keycloak rollout restart deployment/keycloak
kubectl -n keycloak rollout status deployment/keycloak --timeout=300s
```

`keycloak/facebook-secret.yaml` is git-ignored. `keycloak.yaml` defines
`keycloak-facebook-defaults` with `SBC_FACEBOOK_ENABLED=false`, so the demo
works without Facebook credentials and the login page simply has no Facebook
button. The Secret overrides those defaults through `envFrom`; the restart
re-imports `sbc-realm.json` with the real values. `sbc-realm.json` reads them
through `${SBC_FACEBOOK_ENABLED}`, `${SBC_FACEBOOK_CLIENT_ID}`, and
`${SBC_FACEBOOK_CLIENT_SECRET}` placeholders.

Verify the pod sees them:

```powershell
kubectl -n keycloak exec deploy/keycloak -- env | Select-String SBC_FACEBOOK
```

#### 3. Sign in

1. Open `http://127.0.0.1/` and click **Continue with Facebook** (direct
   `kc_idp_hint=facebook`), or click **Sign in with Keycloak** and use the
   **Continue with Facebook** button on the Keycloak login page.
2. Authorize the Facebook app.
3. On first login Keycloak runs its **first broker login** flow (review
   profile) and creates a local Keycloak user linked to the Facebook identity.
4. You land back in the SPA with normal Keycloak tokens; place an order and
   verify that the response `customerId` is a large numeric id.

The access token still has `iss=http://localhost/realms/sbc`
and `aud=springbootcloud`; `sub` is the local Keycloak user id (a UUID), not
the Facebook user id.

#### Identity mapping and limits

- Keycloak creates/links a local user on first broker login. `sub` is stable
  only while the Keycloak database persists. This demo uses the in-memory
  `start-dev` database, so **a Keycloak restart loses the link and generates a
  new `sub`/numeric customer id** (previous orders will not belong to the new
  Facebook login). Use PostgreSQL-backed Keycloak, or pre-create and link
  users, if you need persistent Facebook identities.
- Facebook users get the client's default scopes but **no realm `ADMIN`
  role**. Assign roles/scopes explicitly in Keycloak if they need admin
  endpoints.
- The IdP requests only `public_profile` (set as `defaultScope` in
  `sbc-realm.json`). Many Meta app types reject the `email` permission with
  **Invalid Scopes: email**; the demo does not need it, and Keycloak falls back
  to the Facebook numeric id as the brokered username. If you want the
  Facebook email, add the classic **Facebook Login** product to a Consumer app
  and set `defaultScope` to `public_profile,email`.
- To turn Facebook login off again, set `SBC_FACEBOOK_ENABLED: "false"` in the
  Secret (or delete `keycloak-facebook`) and restart Keycloak.

## 4. Verify the token claims

```powershell
$t = $token.Split('.')[1].Replace('-','+').Replace('_','/')
switch ($t.Length % 4) { 2 { $t += '==' } 3 { $t += '=' } }
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($t)) | ConvertFrom-Json |
  Select-Object iss, aud, azp, customer_id, scope, @{n='roles';e={$_.realm_access.roles}}
```

Required: `iss` = `http://localhost/realms/sbc`, `aud` contains
`springbootcloud`, `customer_id` = `7`, `scope` contains
`orders.write customer.read`, `roles` contains `ADMIN`.

## 5. Admin UI (optional)

The console is exposed through the Keycloak Ingress. Open:

```text
http://localhost/admin/master/console/
```

Log in as `myadmin` / `CHANGE-ME-STRONG`. No port-forward is needed.

If the browser cannot connect to `http://localhost/`, see the IPv4/`::1` note
in section 3, or use the CLI below.

CLI configuration (no console needed):

```powershell
kubectl -n keycloak exec deploy/keycloak -- /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user myadmin --password CHANGE-ME-STRONG
kubectl -n keycloak exec deploy/keycloak -- /opt/keycloak/bin/kcadm.sh get realms -r sbc
kubectl -n keycloak exec deploy/keycloak -- /opt/keycloak/bin/kcadm.sh get clients -r sbc -q clientId=springbootcloud
```

## 6. Change the realm

`start-dev` keeps everything in memory. **Changes made in the console or with
`kcadm` are lost when the pod restarts.** Edit `sbc-realm.json` instead, then:

```powershell
kubectl apply -k keycloak
kubectl -n keycloak rollout restart deployment/keycloak
kubectl -n keycloak rollout status deployment/keycloak --timeout=300s
```

## 7. Redeploy the applications after a Keycloak change

`OIDC_*` comes from `k8s/configmap.yaml`; changing it requires a pod restart:

```powershell
kubectl apply -k k8s
kubectl -n springbootcloud rollout restart `
  deployment/api-gateway deployment/order-service `
  deployment/user-service deployment/notification-service
kubectl -n springbootcloud rollout status deployment/order-service --timeout=300s
```

The images must be built with the OIDC code (see `k8s/build-images.ps1`):

```powershell
docker build -f k8s/Dockerfile --build-arg MODULE=api-gateway --build-arg PORT=8080 -t springbootcloud/api-gateway:latest .
kind load docker-image --name my-cluster springbootcloud/api-gateway:latest
```

## 8. Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `401` with a valid-looking token | `iss` mismatch. Token `iss` must equal `OIDC_ISSUER_URI` exactly: `http://localhost/realms/sbc`. |
| Pods log `connection refused` fetching JWKS | `OIDC_JWKS_URI` must use the in-cluster Service and port `:8080`. |
| `Realm does not exist` | Keycloak restarted before the import was mounted. `kubectl apply -k keycloak`, then `rollout status`. |
| Browser returns from Keycloak with `redirect_uri` error | Add the SPA origin (`http://127.0.0.1/` or `http://springbootcloud.local/`) to the `springbootcloud` client's Valid Redirect URIs and Web Origins (`+` derives both from the redirect URIs). |
| `Login state mismatch` after the redirect | The PKCE `state`/`verifier` in `sessionStorage` was lost (different tab, storage cleared, or the page was reloaded in a fresh context). Start sign-in again. |
| Token endpoint blocked by CORS | The SPA origin must be allowed by the client's Web Origins; `+` covers the registered redirect origins. |
| `http://localhost/` does not connect | The browser resolved `localhost` to `::1` while the ingress listens on IPv4 only. Use a browser that falls back to IPv4, or map `localhost` to `127.0.0.1` in the hosts file. |
| Facebook error `191` ("domain not in app domains") | Keycloak's built-in `facebook` provider calls the legacy `graph.facebook.com/oauth/authorize` endpoint, which requires an App Domains entry. This demo uses the `localhost` issuer to avoid it; do not change `KC_HOSTNAME` to another host without also setting Facebook App Domains. |
| `500` on the Keycloak login page | Theme error. `kubectl -n keycloak logs deploy/keycloak` shows the FreeMarker line. Fix `themes/sbc/login/login.ftl` (no `?html` built-in), then `apply -k keycloak` and restart Keycloak. |
| Self-registered user gets `403 JWT must contain numeric sub or customer_id claim` | Old `api-gateway`/`order-service` image; rebuild and roll out. |
| Self-registered order fails with `customer … not found` | Old `user-service` image still rejecting id > 1000; rebuild and roll out. |
| `500`/`504` for ~60–90s after restarting order-service | Gateway load-balancer still holds the old pod IP until Eureka evicts it. Wait, then retry. |
| `customerId must be positive` | Old order-service image. Rebuild/load/restart order-service. |
| `JSON parse error: Unexpected character ('i' ...)` | PowerShell stripped quotes; send the body with `--data-binary "@file"`. |
| Facebook button missing | `keycloak-facebook` Secret missing, `SBC_FACEBOOK_ENABLED=false`, or Keycloak was not restarted after applying the Secret. Check `kubectl -n keycloak exec deploy/keycloak -- env | Select-String SBC_FACEBOOK`. |
| Facebook `URL Blocked` / redirect error | The exact URI `http://localhost/realms/sbc/broker/facebook/endpoint` is not in **Valid OAuth Redirect URIs**, or **Enforce HTTPS** is on. |
| Facebook `App not active` | Meta app is in Development mode; add the Facebook account as a tester or switch the app Live. |
| Facebook login gets a new customer id after a Keycloak restart | In-memory Keycloak lost the broker link. Use a persistent Keycloak database for stable `sub`/`customer_id`. |

## 9. Production

Replace all of this with a real IdP. Minimum for self-hosted Keycloak:
`start` (not `start-dev`), PostgreSQL + PVC/backups, TLS, `KC_HOSTNAME` on a real
DNS name, confidential clients + PKCE, no direct access grants, short token
lifetimes, brute-force protection, and secrets from a secret manager.

For the optional redirect BFF, replace the in-memory HTTP session with Spring
Session + Redis (or sticky sessions with a shared session store), keep the client
secret out of git, enable CSRF, and set `SameSite`/`Secure` cookies behind HTTPS.
For the SPA, keep tokens in memory rather than `sessionStorage`/`localStorage`,
add a strict CSP, and prefer short access-token lifetimes with refresh rotation.
