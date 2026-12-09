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

Adjust the `CONFIG` object at the top of the inline script if your Keycloak or
gateway URLs differ.

## Build and deploy

Built by `k8s/build-images.ps1` / `k8s/build-images.sh`, or manually:

```bash
docker build -f frontend/Dockerfile -t springbootcloud/frontend:latest .
```

Kubernetes manifests: `k8s/frontend.yaml` (Deployment + Service, port 80).
`k8s/ingress.yaml` sends `/` here and `/api` to `api-gateway`.
