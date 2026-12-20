# Build & Demo Guide

This guide builds and runs the full **Spring Boot / Spring Cloud e-commerce microservices demo** locally: React SPA (`frontend/`) + API Gateway (resource server) + microservices + Eureka + PostgreSQL + Redis + Keycloak (OIDC), deployed to a local **kind** Kubernetes cluster.

> Demo only. The bundled Keycloak uses `start-dev` (in-memory), demo users/passwords, HTTP, and sample secrets. Do not use as-is for production.

## What you will demonstrate

- Spring Cloud Gateway routing + Eureka service discovery / load balancing
- DDD order domain (pricing/stock domain services, aggregate invariants)
- CQRS-style command/query separation (separate read models)
- Transactional outbox → Redis Streams → notification consumer → **delivery consumer** (`delivery-service`, HTTP via Eureka)
- OIDC/OAuth2 JWT security (no homegrown JWT)
- React SPA login via **Authorization Code + PKCE** (Keycloak), Bearer token calls to the gateway
- **Independent frontend deployment**: the SPA lives in `frontend/`, is served by its own nginx image, and `api-gateway` is API-only (no HTML/login)
- Optional **Facebook login** brokered by Keycloak (same issuer, audience, scopes, and JWT validation)
- Self-registration and JIT numeric `customer_id` provisioning (no `customerId` trusted from request body)
- Object-level authorization (a user can only read/cancel their own order; admin scope can list all)

## Architecture

```text
Browser (React SPA in frontend/, PKCE)
  -> http://127.0.0.1/                  (nginx ingress -> frontend, static nginx)
  -> /api/**                            (nginx ingress -> api-gateway)
  -> http://localhost/                  (nginx ingress -> Keycloak)

frontend (nginx, static)
  -> serves index.html; the browser holds the Bearer token (sessionStorage)

api-gateway (Spring Cloud Gateway, JWT resource server, API-only)
  -> /api/catalog, /api/orders  -> order-service   (PostgreSQL + outbox + read models)
  -> /api/users                 -> user-service    (ACL / JIT customer provisioning)
  -> /api/notifications         -> notification-service (Redis Stream consumer)
  -> /api/deliveries            -> delivery-service     (HTTP consumer of /notifications)
  -> Eureka service discovery

order-service --outbox--> Redis Streams (orders:events) --> notification-service
                                                            --> delivery-service (GET /notifications)
```

## Prerequisites

Install these and make sure they are on your `PATH`:

| Tool | Tested with | Notes |
|---|---|---|
| Docker Desktop | Docker Engine 20+ | Kubernetes not required; kind creates its own cluster |
| kind | v0.20+ | Local Kubernetes in Docker |
| kubectl | v1.27+ | Cluster admin access to the kind cluster |
| Java (JDK) | 17 | `java -version` should show 17 |
| Maven | 3.9+ | Used by the image build (`mvnw` is not included) |
| Git | 2.40+ | For cloning/publishing |
| GitHub CLI (`gh`) | optional | Convenient for `gh repo create` / auth |

Verify:

```powershell
docker version
kind version
kubectl version --client
java -version
mvn -version
git --version
```

> Windows note: run the commands in **PowerShell**. If a local port-forward to `8761`/`8080` is already in use, stop that process first.

## 1. Get the source

```powershell
git clone https://github.com/<your-username>/SpringBootCloud.git
cd SpringBootCloud
```

If you already have this folder, just `cd` into it.

## 2. (Optional) Run unit tests

```powershell
mvn -f order-service/pom.xml test
```

The core domain tests (pricing, stock, aggregate, ACL translation, security rules) live in `order-service`.

## 3. Build container images

The Dockerfile is a multi-stage build (Maven build inside Docker), so you do not need a local Maven build for packaging — but Docker must be running.

```powershell
.\k8s\build-images.ps1
```

This builds:

```text
springbootcloud/eureka-server:latest
springbootcloud/api-gateway:latest
springbootcloud/frontend:latest
springbootcloud/user-service:latest
springbootcloud/order-service:latest
springbootcloud/notification-service:latest
springbootcloud/delivery-service:latest
```

Confirm:

```powershell
docker images "springbootcloud/*"
```

## 4. Create the local Kubernetes cluster

The repo includes a kind config that publishes ports 80/443 (needed for ingress on Windows):

```powershell
kind create cluster --name my-cluster --config k8s/kind-config.yaml
kubectl cluster-info --context kind-my-cluster
```

If the cluster already exists, reuse it (do **not** delete it unless you want a clean slate).

## 5. Install ingress-nginx

```powershell
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/controller-v1.15.1/deploy/static/provider/kind/deploy.yaml
kubectl label node my-cluster-control-plane ingress-ready=true --overwrite
kubectl -n ingress-nginx rollout status deployment/ingress-nginx-controller --timeout=300s
```

## 6. Load images into kind

kind nodes cannot see your host Docker images unless you load them:

```powershell
$images = @('eureka-server','api-gateway','frontend','user-service','order-service','notification-service','delivery-service')
foreach ($img in $images) { kind load docker-image --name my-cluster "springbootcloud/${img}:latest" }
```

## 7. Deploy Keycloak and the application

Deploy Keycloak first (it imports the `sbc` realm), then the app. The HPAs need
the metrics API, so install the bundled metrics-server first (kind uses
self-signed kubelet certs, hence `--kubelet-insecure-tls` in the manifest):

```powershell
kubectl apply -f k8s/metrics-server.yaml
kubectl -n kube-system rollout status deployment/metrics-server --timeout=180s
kubectl top nodes   # must return numbers before the HPAs can act

kubectl apply -k keycloak
kubectl -n keycloak rollout status deployment/keycloak --timeout=300s

kubectl apply -k k8s
kubectl -n springbootcloud rollout status deployment/eureka-server --timeout=300s
kubectl -n springbootcloud rollout status deployment/user-service --timeout=300s
kubectl -n springbootcloud rollout status deployment/order-service --timeout=300s
kubectl -n springbootcloud rollout status deployment/notification-service --timeout=300s
kubectl -n springbootcloud rollout status deployment/delivery-service --timeout=300s
kubectl -n springbootcloud rollout status deployment/api-gateway --timeout=300s
kubectl -n springbootcloud rollout status deployment/frontend --timeout=300s
```

Check:

```powershell
kubectl -n keycloak get pods
kubectl -n springbootcloud get pods
kubectl -n springbootcloud get hpa
kubectl -n springbootcloud get ingress
```

`get hpa` should show `cpu: n%/70%` (not `<unknown>`) for all four HPAs.

## 8. (Optional) Configure local DNS

Keycloak is served on `http://localhost/`, which needs no hosts entry, and the
SPA is reachable at `http://127.0.0.1/`. If you also want the prettier
`http://springbootcloud.local/` SPA host, add this line to
`C:\Windows\System32\drivers\etc\hosts` **as Administrator**:

```text
127.0.0.1 springbootcloud.local
```

PowerShell (elevated):

```powershell
Add-Content -Path C:\Windows\System32\drivers\etc\hosts -Value "127.0.0.1 springbootcloud.local"
```

Keycloak deliberately uses `localhost`: Facebook's legacy OAuth endpoint (used
by Keycloak's built-in `facebook` provider) only accepts a `localhost` redirect
without a Meta App Domains entry. On Windows `localhost` may resolve to `::1`
while the ingress listens on IPv4 only; browsers normally fall back to
`127.0.0.1`.

Flush DNS (optional):

```powershell
ipconfig /flushdns
```

## 9. Verify the demo

### 9.1 Browser (React SPA + PKCE)

The SPA is a separate static Deployment (`frontend/`); `/` is served by
`frontend:80` and `/api` by `api-gateway:8080`.

1. Open `http://127.0.0.1/` (or `http://springbootcloud.local/`).
2. Click **Sign in with Keycloak**.
3. Sign in with a demo user:
   - `alice` / `password` (has `customer_id=7`, realm role `ADMIN`)
   - `bob` / `password` (has `customer_id=8`, no admin)
4. Click **Load catalog** (200) and **Place order** (201 + order details).
5. Try **List orders (admin)**: `alice` gets 200; `bob` gets 403.
6. In the **Deliveries** card, click **Sync deliveries** to consume the
   notification feed, then **Load deliveries** to see the ledger table
   (event, order, recipient, channel, status). This requires the
   `notifications.read` scope; if your session predates it, use **Sign in again
   for deliveries**.

The gateway is API-only: `http://127.0.0.1/index.html` or `/` on port 8080 is
not a web UI, and there is no server-side login on the gateway. Only the
`frontend` Service serves HTML.

Self-registration:
- Click **Create account**, register a new user, then sign in. The first order triggers JIT provisioning of a numeric `customer_id` (visible in the order response).

Expected security behavior:
- No token / not signed in -> API returns 401
- User can read/cancel only their own orders (403 on someone else’s)
- `customerId` in a request body is ignored; identity comes from the JWT

### 9.2 API smoke test (Bearer token)

```powershell
$body = "grant_type=password&client_id=springbootcloud&username=alice&password=password&scope=openid%20orders.read%20orders.write%20orders.cancel%20catalog.read%20customer.read%20notifications.read"
[System.IO.File]::WriteAllText("$env:TEMP\token-body.txt", $body, [System.Text.UTF8Encoding]::new($false))
$token = (curl.exe -s --resolve "localhost:80:127.0.0.1" -X POST "http://localhost/realms/sbc/protocol/openid-connect/token" -H "Content-Type: application/x-www-form-urlencoded" --data-binary "@$env:TEMP\token-body.txt" | ConvertFrom-Json).access_token

curl.exe -s -i -H "Authorization: Bearer $token" http://127.0.0.1/api/catalog
```

After placing an order, let delivery-service consume the notification feed and
read its ledger (the same token must include `notifications.read`):

```powershell
curl.exe -s -i -H "Authorization: Bearer $token" http://127.0.0.1/api/notifications
curl.exe -s -i -X POST -H "Authorization: Bearer $token" http://127.0.0.1/api/deliveries/sync
curl.exe -s -i -H "Authorization: Bearer $token" http://127.0.0.1/api/deliveries
```

Place an order (send JSON from a file; PowerShell quoting can mangle inline JSON):

```powershell
'{"items":[{"productId":"keyboard","quantity":1}]}' | Set-Content "$env:TEMP\order.json" -NoNewline -Encoding ascii
curl.exe -s -i -X POST http://127.0.0.1/api/orders -H "Authorization: Bearer $token" -H "Content-Type: application/json" --data-binary "@$env:TEMP\order.json"
```

### 9.3 Outbox / event flow

```powershell
kubectl -n springbootcloud logs deploy/order-service --tail=100
kubectl -n springbootcloud logs deploy/notification-service --tail=100
kubectl -n springbootcloud logs deploy/delivery-service --tail=100
kubectl -n springbootcloud exec deploy/redis -- redis-cli XRANGE orders:events - +
```

Look for `Published outbox event` (order-service), `NOTIFICATION: received OrderPlaced` (notification-service), and `DELIVERY: DELIVERED ...` (delivery-service, after `POST /api/deliveries/sync`).

### 9.4 Optional: Facebook login via Keycloak

Facebook is **not** a replacement for Keycloak here. Keycloak stays the OIDC
issuer; Facebook is a brokered identity provider, so the API keeps validating
the same `iss`, `aud`, JWKS, scopes, and `customer_id`/`sub` ownership rules.

1. Create a Meta app with the **Facebook Login** product. Set the valid OAuth
   redirect URI to
   `http://localhost/realms/sbc/broker/facebook/endpoint`
   and turn off **Enforce HTTPS** for this local HTTP demo.
2. Copy and fill in the credentials, then restart Keycloak:

   ```powershell
   Copy-Item keycloak/facebook-secret.example.yaml keycloak/facebook-secret.yaml
   notepad keycloak/facebook-secret.yaml   # App ID + App Secret
   kubectl apply -f keycloak/facebook-secret.yaml
   kubectl -n keycloak rollout restart deployment/keycloak
   kubectl -n keycloak rollout status deployment/keycloak --timeout=300s
   ```

3. Open `http://127.0.0.1/` and click **Continue with Facebook**, or click
   **Sign in with Keycloak** and use the Facebook button on the login page.
   On first login Keycloak creates/links a local user and the gateway provisions
   a numeric `customer_id` from its `sub`.

`keycloak/facebook-secret.yaml` is git-ignored. Without it, Facebook stays
disabled and the normal username/password and self-registration flows work
unchanged. Full details, limits (in-memory Keycloak loses broker links on
restart), and troubleshooting: [keycloak/README.md section 3d](keycloak/README.md#3d-facebook-login-optional-identity-provider-brokering).

### 9.5 Autoscaling

```powershell
kubectl -n springbootcloud get hpa
kubectl -n springbootcloud describe hpa api-gateway
```

Four HPAs target 70% CPU (`api-gateway`/`user-service` 2–4 replicas,
`order-service` 1–3, `notification-service` pinned to 1 because its notification
list is in-memory per replica). `delivery-service` has no HPA and is also pinned
to 1 replica because its delivery ledger is in-memory. To force a visible
scale-out without a load generator, temporarily lower the gateway target to 1%:

```powershell
'{"spec":{"metrics":[{"type":"Resource","resource":{"name":"cpu","target":{"type":"Utilization","averageUtilization":1}}}]}}' |
  Set-Content "$env:TEMP\hpa-scale.json" -NoNewline -Encoding ascii
kubectl -n springbootcloud patch hpa api-gateway --type=merge --patch-file "$env:TEMP\hpa-scale.json"

kubectl -n springbootcloud get hpa api-gateway -w
```

In another shell, check for the `SuccessfulRescale` event and the new pods:

```powershell
kubectl -n springbootcloud describe hpa api-gateway | Select-Object -Last 20
kubectl -n springbootcloud get pods -l app=api-gateway
```

Restore the 70% target afterwards (same patch file, `averageUtilization` 70).
Scale-down waits 300 seconds, so the replica count stays high for a few
minutes. `order-service` is safe to scale because its outbox relay claims rows
with `FOR UPDATE SKIP LOCKED`. `notification-service` and `delivery-service` stay
at one replica until their state moves to a shared store.

## 10. Useful endpoints

| URL | Purpose |
|---|---|
| `http://127.0.0.1/` | React SPA (static `frontend` Deployment) |
| `http://localhost/realms/sbc/.well-known/openid-configuration` | OIDC discovery |
| `http://localhost/admin/master/console/` | Keycloak admin (`myadmin` / `CHANGE-ME-STRONG`) |
| `http://localhost/realms/sbc/account/` | Keycloak user account console |
| `http://127.0.0.1:8761` (port-forward) | Eureka dashboard |

Port-forward Eureka if needed:

```powershell
kubectl -n springbootcloud port-forward svc/eureka-server 8761:8761
```

## Troubleshooting

- **`401` with a token**: `iss` must be exactly `http://localhost/realms/sbc`; make sure you requested the token from that issuer.
- **`http://localhost/` does not connect**: the browser resolved `localhost` to `::1` while the ingress listens on IPv4 only; use a browser that falls back to IPv4, or map `localhost` to `127.0.0.1` in the hosts file.
- **Facebook error `191`**: Keycloak's `facebook` provider uses Facebook's legacy endpoint, which needs an App Domains entry for non-localhost hosts. Keep the `localhost` issuer, or configure App Domains in the Meta app.
- **`Invalid scopes` on login**: hard reload the SPA (`Ctrl+F5`) — an old cached page may request scopes the realm does not define.
- **`503`/`500` right after rollout**: Eureka/LB cache warm-up; retry for 30–90s.
- **`ImagePullBackOff` / `ErrImageNeverPull`**: image not loaded into kind; re-run the `kind load docker-image` step.
- **PVC Pending**: kind provides a default StorageClass; check `kubectl get storageclass`.
- **Keycloak changes disappear**: expected (`start-dev`, in-memory). Edit `keycloak/sbc-realm.json` and re-apply.
- **Facebook button missing / Facebook rejects the redirect**: apply the `keycloak-facebook` Secret and restart Keycloak; the exact redirect URI must be registered in the Meta app and **Enforce HTTPS** must be off for local HTTP. See [keycloak/README.md](keycloak/README.md#3d-facebook-login-optional-identity-provider-brokering).
- **Facebook login creates a new customer id after a Keycloak restart**: expected with the in-memory demo DB; use a persistent Keycloak database for stable broker links.
- **PowerShell JSON parse errors**: send JSON with `--data-binary "@file"`.

More detail: [`README.md`](README.md), [`TESTING.md`](TESTING.md), [`k8s/README.md`](k8s/README.md), [`keycloak/README.md`](keycloak/README.md), [`docs/OIDC_JWT.md`](docs/OIDC_JWT.md).

## Cleanup

```powershell
kubectl delete -k k8s
kubectl delete -k keycloak
kind delete cluster --name my-cluster
```

Remove the hosts entry if you no longer need it.

## Publishing to GitHub (demonstration)

This folder is not a git repo yet. To publish it as a demo repository:

```powershell
# 1) (once) authenticate GitHub CLI, or use a PAT/SSH remote
gh auth login -h github.com

# 2) initialize and commit
git init
git add .
git commit -m "Initial demo: Spring Cloud microservices + CQRS + OIDC/PKCE"

# 3) create a GitHub repo and push (public demo)
gh repo create SpringBootCloud --public --source=. --remote=origin --push
```

If you prefer manual remote setup:

```powershell
git remote add origin https://github.com/<your-username>/SpringBootCloud.git
git branch -M main
git push -u origin main
```

Before pushing, confirm you are comfortable publishing demo secrets/config in `k8s/secret.yaml` and `keycloak/` (they are intentionally demo values). For a real project, move secrets to a secret manager and rotate credentials.