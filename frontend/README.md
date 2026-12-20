# Frontend (static SPA)

This folder is the React SPA and is deployed independently of `api-gateway`.
The gateway is API-only (`/api/**`, Bearer JWT); this SPA performs the browser
login itself.

## Files

| File | Purpose |
|---|---|
| `index.html` | The whole SPA (React from esm.sh, PKCE helpers, UI) |
| `nginx.conf` | nginx server config: SPA fallback + asset caching |
| `Dockerfile` | Static nginx image (`springbootcloud/frontend:latest`) |

## Auth and API calls

- OIDC issuer/authority: `http://localhost/realms/sbc`
- Client: public `springbootcloud` (Authorization Code + PKCE, no secret)
- Redirect URI: `window.location.origin + '/'`
- Tokens are kept in `sessionStorage` for the tab (demo only; see
  [`../docs/OIDC_JWT.md`](../docs/OIDC_JWT.md) for production notes)
- API base: same-origin `/api/**` (the Ingress routes `/api` to the gateway).
  For a standalone static server, use one that proxies `/api` to the gateway,
  for example: `npx http-server frontend -p 3000 -P http://localhost:8080`.
- Requested scopes: `openid orders.read orders.write orders.cancel catalog.read
  customer.read notifications.read`. The last one is needed by the **Deliveries**
  card: `delivery-service` forwards the caller's token to `notification-service`.
  A session created before this scope was added shows a "Sign in again for
  deliveries" button instead of disabled delivery buttons.

Adjust the `CONFIG` object at the top of the inline script if your Keycloak or
gateway URLs differ.

## Deliveries card

The SPA calls the new `delivery-service` through the gateway:

- **Sync deliveries** → `POST /api/deliveries/sync` — pulls unseen notifications
  from `notification-service` and records deliveries (idempotent by `eventId`).
- **Load deliveries** → `GET /api/deliveries` — shows the ledger as a table with
  event type, order id, recipient, channel, and status.

No new frontend service is introduced; the SPA remains a static nginx deployment.

## Build and deploy

Built by `k8s/build-images.ps1` / `k8s/build-images.sh`, or manually:

```bash
docker build -f frontend/Dockerfile -t springbootcloud/frontend:latest .
```

Kubernetes manifests: `k8s/frontend.yaml` (Deployment + Service, port 80).
`k8s/ingress.yaml` sends `/` here and `/api` to `api-gateway`.
