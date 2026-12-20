# Kubernetes deployment

This directory deploys the complete stack to Kubernetes:

- Eureka discovery server
- API gateway (API-only, Bearer JWT, Redis-backed per-user rate limiting; HorizontalPodAutoscaler 2–4 replicas)
- Static frontend (nginx SPA Deployment, 2 replicas)
- User service (HorizontalPodAutoscaler 2–4 replicas, so gateway load balancing is visible)
- Order service (DDD e-commerce bounded context + transactional outbox + pricing/stock domain services; HorizontalPodAutoscaler 1–3 replicas)
- Notification service (Redis Stream consumer; pinned to 1 replica because its notification list is in-memory)
- Delivery service (HTTP consumer of the notification feed; pinned to 1 replica because its delivery ledger is in-memory)
- HorizontalPodAutoscalers driven by CPU utilization and the metrics API
- PostgreSQL (replaces the local H2 file database)
- Redis with AOF persistence
- Ingress for `springbootcloud.local`

The application code stays the same. Kubernetes-specific values are supplied
with a `ConfigMap` (Eureka URL, Redis host, PostgreSQL URL) and a `Secret`
(PostgreSQL password). The frontend image is built from `frontend/Dockerfile`.

## Files

| File | Purpose |
|---|---|
| `kustomization.yaml` | Applies everything in one command |
| `namespace.yaml` | `springbootcloud` namespace |
| `configmap.yaml` | Non-secret environment configuration |
| `secret.yaml` | Demo PostgreSQL credentials |
| `postgres.yaml` | PostgreSQL `StatefulSet` + `Service` |
| `redis.yaml` | Redis `Deployment` + PVC + `Service` |
| `eureka-server.yaml` | Eureka `Deployment` + `Service` |
| `api-gateway.yaml` | Gateway `Deployment` + `Service` (API-only) |
| `frontend.yaml` | Static SPA `Deployment` + `Service` (nginx) |
| `user-service.yaml` | User service `Deployment` + `Service` |
| `order-service.yaml` | Order service `Deployment` + `Service` |
| `notification-service.yaml` | Notification consumer `Deployment` + `Service` |
| `delivery-service.yaml` | Delivery consumer `Deployment` + `Service` (pinned to 1 replica) |
| `hpa.yaml` | `HorizontalPodAutoscaler`s for four Spring services |
| `metrics-server.yaml` | metrics-server for kind/self-managed clusters (HPA metrics API) |
| `ingress.yaml` | Optional NGINX ingress for the SPA and the gateway |
| `kind-config.yaml` | kind cluster with host ports 80/443 for the ingress |
| `Dockerfile` | One generic multi-stage image build for every Spring module |
| `frontend/Dockerfile` | Static nginx image for the SPA (`frontend/`) |
| `build-images.ps1` / `build-images.sh` | Build all six Spring images plus the frontend image |

## Prerequisites

- Docker (or another container builder)
- `kubectl` 1.27+ (the HPAs use `autoscaling/v2`)
- A Kubernetes cluster: Docker Desktop, minikube, kind, or a real cluster
- A default `StorageClass`, because Redis and PostgreSQL use PVCs
- About 3 GiB of free memory for the default requests/limits
- metrics-server (or another metrics API) if you want the HPAs to act
- Optional: an NGINX ingress controller if you want to use `ingress.yaml`

The manifests request roughly 2.2 GiB of memory and cap the stack at roughly
3.8 GiB.

## Build the images

From the repository root.

Windows PowerShell:

```powershell
.\k8s\build-images.ps1
```

Bash:

```bash
chmod +x k8s/build-images.sh
./k8s/build-images.sh
```

The script builds these images:

```text
springbootcloud/eureka-server:latest
springbootcloud/api-gateway:latest
springbootcloud/frontend:latest
springbootcloud/user-service:latest
springbootcloud/order-service:latest
springbootcloud/notification-service:latest
springbootcloud/delivery-service:latest
```

Build one image manually:

```bash
docker build -f k8s/Dockerfile \
  --build-arg MODULE=order-service --build-arg PORT=8083 \
  -t springbootcloud/order-service:latest .

# The SPA has its own static Dockerfile:
docker build -f frontend/Dockerfile -t springbootcloud/frontend:latest .
```

The default Kubernetes manifests use `imagePullPolicy: IfNotPresent`, which
works with images built locally on Docker Desktop.

### minikube and kind

The cluster cannot see images that only exist in the host Docker daemon.

minikube, load each image:

```bash
minikube image load springbootcloud/eureka-server:latest
minikube image load springbootcloud/api-gateway:latest
minikube image load springbootcloud/frontend:latest
minikube image load springbootcloud/user-service:latest
minikube image load springbootcloud/order-service:latest
minikube image load springbootcloud/notification-service:latest
springbootcloud/delivery-service:latest
```

kind, load each image:

```bash
kind load docker-image springbootcloud/eureka-server:latest
kind load docker-image springbootcloud/api-gateway:latest
kind load docker-image springbootcloud/frontend:latest
kind load docker-image springbootcloud/user-service:latest
kind load docker-image springbootcloud/order-service:latest
kind load docker-image springbootcloud/notification-service:latest
springbootcloud/delivery-service:latest
```

For a real cluster, push the images to a registry and update the `images:`
section in `k8s/kustomization.yaml`:

```yaml
images:
  - name: springbootcloud/order-service
    newName: registry.example.com/springbootcloud/order-service
    newTag: "1.0.0"
```

## Deploy

The HPAs read the metrics API. Install metrics-server first; the bundled
manifest is the upstream one with `--kubelet-insecure-tls`, which kind needs
because its kubelet certificates are self-signed:

```bash
kubectl apply -f k8s/metrics-server.yaml
kubectl -n kube-system rollout status deployment/metrics-server --timeout=180s
kubectl top nodes
```

`kubectl top nodes` must return numbers; if it still says `Metrics API not
available`, wait a few seconds and retry.

> minikube: `minikube addons enable metrics-server` instead.
> Docker Desktop: enable **Metrics Server** in the Kubernetes settings.
> Managed clusters normally ship it already; skip this step.

Then deploy the application:

```bash
kubectl apply -k k8s
```

The four HPAs in `k8s/hpa.yaml` scale on CPU. They are included in the
kustomization, so this single apply creates them as well. Watch startup:

```bash
kubectl -n springbootcloud get pods -w
```

Wait for the application deployments:

```bash
kubectl -n springbootcloud wait \
  --for=condition=available \
  --timeout=300s \
  deployment/eureka-server deployment/api-gateway deployment/frontend \
  deployment/user-service deployment/order-service deployment/notification-service \
  deployment/delivery-service
```

Check everything:

```bash
kubectl -n springbootcloud get deploy,statefulset,svc,pvc,ingress
kubectl -n springbootcloud get hpa
kubectl -n springbootcloud get pods
```

Expected HPA output (the exact percentage depends on load):

```text
NAME                   REFERENCE                         TARGETS        MINPODS   MAXPODS   REPLICAS
api-gateway            Deployment/api-gateway            cpu: 2%/70%    2         4         2
notification-service   Deployment/notification-service   cpu: 22%/70%   1         1         1
order-service          Deployment/order-service          cpu: 17%/70%   1         3         1
user-service           Deployment/user-service           cpu: 2%/70%    2         4         2
```

`TARGETS` showing `<unknown>` means the metrics API is missing or too fresh;
see the metrics-server step above. The four HPA-managed Deployments have no
`replicas` field: after the first apply the HPAs own the replica count. The
`frontend` Deployment is not autoscaled and keeps `replicas: 2`;
`delivery-service` is not autoscaled and keeps `replicas: 1`.

## Access the app

With an ingress controller installed and `springbootcloud.local` in the hosts
file, use `http://springbootcloud.local` and skip port forwarding. See
[Ingress](#ingress) for the kind setup. `/` is the static SPA (`frontend`
Service); `/api` is the gateway. The host-less rule also serves the SPA at
`http://127.0.0.1/`.

For raw API checks (or if no ingress is installed), port-forward the gateway
only:

```bash
kubectl -n springbootcloud port-forward svc/api-gateway 8080:8080
```

Then call the API with a Bearer token. The gateway serves no HTML; the SPA is
only available through the `frontend` Service/Ingress, which must share an
origin with `/api`. To run the SPA locally against the forwarded gateway, use a
static server that proxies `/api` (see the root README) and keep Keycloak
reachable at `http://localhost/realms/sbc`.

All `/api/**` calls need a Bearer token; set `TOKEN` first (see
[`keycloak/README.md`](../keycloak/README.md) for a direct-access-grant example):

```bash
TOKEN=<access_token>
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/users/1
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/notifications

# Delivery consumer: pull unseen notifications, then read the ledger
curl -X POST -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/deliveries/sync
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/deliveries
```

The `TOKEN` must include `notifications.read`: delivery-service forwards it to
notification-service, whose `/notifications` endpoint requires that scope.

Place an order (customer 7 is active; `S` maps to `PLUS`):

```bash
curl -X POST http://localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"items":[{"productId":"keyboard","quantity":2},{"productId":"mouse","quantity":1}]}'
```

Expected: `201 Created`. Customer `7` is `PLUS`; catalog prices (keyboard 49.99, mouse 19.50); breakdown `subtotal 119.48, discount 5.97, shipping 0, tax 9.08, total 122.59 USD`.

Read the seeded catalog and cancel:

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/catalog
curl -X POST -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  http://localhost:8080/api/orders/<orderId>/cancel -d '{"reason":"test"}'
```

Eureka dashboard:

```bash
kubectl -n springbootcloud port-forward svc/eureka-server 8761:8761
```

Open `http://localhost:8761`.

### Ingress

Applying `ingress.yaml` creates a routing rule, but traffic only flows once a
controller with `ingressClassName: nginx` is running and the host name resolves
to it. Three checks confirm it is actually being used:

```bash
kubectl get ingressclass                       # nginx must exist
kubectl -n springbootcloud get ingress         # ADDRESS column must be filled
kubectl -n ingress-nginx logs deploy/ingress-nginx-controller --tail=5
```

The controller access log should show `[springbootcloud-frontend-80]` for `/`
and `[springbootcloud-api-gateway-8080]` for `/api/...`. A request for an unknown
host returns `404` from the controller's default backend, which is also
expected.

`ingress.yaml` also declares a host-less fallback rule, so
`http://127.0.0.1/` serves the SPA and `http://127.0.0.1/api/users/1` reaches the
gateway in local development. Remove that rule in a real environment and keep
only the named host. The gateway has no route for `/`, so the root URL is served
by `frontend`; the raw API stays under `/api/...`.

#### Generic cluster or minikube

Install an NGINX ingress controller first. On minikube:

```bash
minikube addons enable ingress
```

Then apply the stack and point `springbootcloud.local` at the ingress address:

```bash
kubectl apply -k k8s
kubectl -n springbootcloud get ingress springbootcloud
```

Add the returned address to your hosts file:

- Linux/macOS: `/etc/hosts`
- Windows: `C:\Windows\System32\drivers\etc\hosts`

```text
<INGRESS-IP> springbootcloud.local
```

For minikube:

```bash
echo "$(minikube ip) springbootcloud.local" | sudo tee -a /etc/hosts
```

Then:

```bash
curl http://springbootcloud.local/api/users/1
```

#### kind

k8s/kind-config.yaml creates a single-node cluster with ports 80/443
published to the host and the `ingress-ready` label already set, which is what
makes `http://springbootcloud.local` (no port, no tunnel) work.

Check what the current node publishes:

```bash
docker port my-cluster-control-plane
```

If you see `80/tcp -> 0.0.0.0:80` and `443/tcp -> 0.0.0.0:443`, the cluster is
ready; skip to installing the controller.

**Create the cluster with published ports.** This is destructive: it deletes
the cluster, the images loaded with `kind load`, and PVC data.

```bash
kind delete cluster --name my-cluster
kind create cluster --name my-cluster --config k8s/kind-config.yaml
```

Install the NGINX controller. The `ingress-ready` label from the config lets
the kind manifest schedule on the control-plane node:

```bash
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/controller-v1.15.1/deploy/static/provider/kind/deploy.yaml
kubectl -n ingress-nginx rollout status deployment/ingress-nginx-controller
```

Build and side-load the images, then apply the stack:

```bash
./k8s/build-images.sh
for image in eureka-server api-gateway frontend user-service order-service notification-service; do
  kind load docker-image --name my-cluster "springbootcloud/$image:latest"
done
kubectl apply -k k8s
```

Point `springbootcloud.local` at the host. In an **elevated** PowerShell:

```powershell
Add-Content -Path C:\Windows\System32\drivers\etc\hosts -Value "127.0.0.1 springbootcloud.local"
```

Or on Linux/macOS:

```bash
echo "127.0.0.1 springbootcloud.local" | sudo tee -a /etc/hosts
```

Then the normal URL works:

```bash
curl http://springbootcloud.local/api/users/1
```

If you cannot edit the hosts file, `--resolve` gives the same routing without
it:

```bash
curl --resolve springbootcloud.local:80:127.0.0.1 \
  http://springbootcloud.local/api/users/1
```

**Cluster without published ports.** If `docker port` only shows `6443`, keep
the cluster and tunnel the controller instead:

```bash
kubectl label node my-cluster-control-plane ingress-ready=true --overwrite
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/controller-v1.15.1/deploy/static/provider/kind/deploy.yaml
kubectl -n ingress-nginx port-forward svc/ingress-nginx-controller 8080:80
```

In another terminal, send both the right DNS name and port with `--resolve`:

```bash
curl --resolve springbootcloud.local:8080:127.0.0.1 \
  http://springbootcloud.local:8080/api/users/1
```

On Windows use `curl.exe`, not `Invoke-WebRequest`. To use a browser instead,
map `127.0.0.1 springbootcloud.local` and open
`http://springbootcloud.local:8080` (the port is part of the URL).

If you do not use ingress, delete `ingress.yaml` from the `resources:` list in
`kustomization.yaml` or ignore it; it has no effect without a controller.

## Verify discovery and load balancing

Gateway replicas use Eureka and Spring Cloud LoadBalancer. Scale the user
service:

```bash
kubectl -n springbootcloud scale deployment/user-service --replicas=4
kubectl -n springbootcloud get pods -l app=user-service
curl http://localhost:8080/api/users/1
```

All four user-service pods should register in Eureka. The gateway routes
`lb://user-service` across the registered instances.

## Verify the outbox in Kubernetes

Inspect the Redis Stream:

```bash
kubectl -n springbootcloud exec deploy/redis -- \
  redis-cli XRANGE orders:events - +
```

Watch consumer delivery:

```bash
kubectl -n springbootcloud logs deploy/notification-service
```

Look for `NOTIFICATION: received OrderPlaced`.

Check the order-service relay:

```bash
kubectl -n springbootcloud logs deploy/order-service
```

Look for `Published outbox event`.

Simulate a Redis outage:

```bash
# Redis goes away, but order-service and PostgreSQL stay up.
kubectl -n springbootcloud scale deployment/redis --replicas=0

# Place an order. Expected: still 201, because order + outbox commit locally.
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"items":[{"productId":"monitor","quantity":1,"unitPrice":199.00}]}'

# Bring Redis back. The relay publishes the pending row.
kubectl -n springbootcloud scale deployment/redis --replicas=1
kubectl -n springbootcloud logs deploy/order-service --tail=100
```

The order service can still accept orders while Redis is down because the
outbox row is committed to PostgreSQL in the same transaction as the order.
Redis is only needed by the asynchronous relay.

## Configuration changes

All runtime configuration is in `k8s/configmap.yaml`:

| Key | Value |
|---|---|
| `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` | `http://eureka-server:8761/eureka/` |
| `EUREKA_INSTANCE_PREFER_IP_ADDRESS` | `true` |
| `REDIS_HOST` / `REDIS_PORT` | `redis` / `6379` |
| `RATE_LIMIT_ENABLED` | `true` (gateway token bucket on/off) |
| `RATE_LIMIT_REPLENISH_RATE` | `10` (requests/second per route+user) |
| `RATE_LIMIT_BURST_CAPACITY` | `20` (bucket size) |
| `RATE_LIMIT_REQUESTED_TOKENS` | `1` (tokens per request) |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://postgres:5432/orders` |
| `SPRING_DATASOURCE_DRIVER_CLASS_NAME` | `org.postgresql.Driver` |
| `SPRING_DATASOURCE_USERNAME` | `orders` |
| `SPRING_JPA_HIBERNATE_DDL_AUTO` | `update` |
| `SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT` | PostgreSQL dialect |
| `MANAGEMENT_ENDPOINT_HEALTH_PROBES_ENABLED` | `true` |

The PostgreSQL password is in `k8s/secret.yaml`. Change it before using a real
cluster.

After editing configuration:

```bash
kubectl apply -k k8s
kubectl -n springbootcloud rollout restart deploy/order-service deploy/notification-service
```

## Rate limiting

`api-gateway` enforces a Redis token bucket per route and per user (key
`<routeId>:<user>`, or the client IP for unauthenticated calls). Because the
counters live in Redis, the limit is shared across all gateway replicas.
Override the budget with the `RATE_LIMIT_*` keys in `configmap.yaml`, then roll
only the gateway:

```bash
kubectl apply -k k8s
kubectl -n springbootcloud rollout restart deploy/api-gateway
```

When a bucket is empty the gateway returns `429 Too Many Requests` with
`Retry-After` and a JSON body; it never forwards the request to a backend. If
Redis is unavailable the limiter **fails open** (logs a warning and forwards),
so Redis is not a hard dependency for the API. Health probes are served by a
different handler mapping and are never throttled.

## Health probes

All Java services expose Spring Boot Actuator health groups:

- readiness: `/actuator/health/readiness`
- liveness: `/actuator/health/liveness`
- startup: `/actuator/health/liveness`, with up to 200 seconds for a slow JVM

Using the groups avoids restarting a pod just because Redis is temporarily
unavailable. That matters for `order-service`, whose outbox is designed to keep
accepting orders while Redis is down. The startup probe prevents a slow JVM from
being killed before Spring Boot has finished starting.

PostgreSQL and Redis use their own readiness/liveness checks. Init containers
use `pg_isready` and `redis-cli PING`, not a raw TCP check.

## Autoscaling and scaling notes

`k8s/hpa.yaml` defines one CPU-based `HorizontalPodAutoscaler` per Spring
service. Each targets **70% of the container's `resources.requests.cpu`**, so
the requests in the Deployments must stay in place.

| Deployment | Min | Max | Why it is safe to scale |
|---|---|---|---|
| `api-gateway` | 2 | 4 | Stateless: validates JWTs and proxies; no server-side session. |
| `user-service` | 2 | 4 | Stateless: numeric customer ids are derived deterministically from the JWT `sub`. |
| `order-service` | 1 | 3 | Shared PostgreSQL; the outbox relay claims rows with `SELECT … FOR UPDATE SKIP LOCKED`, so replicas do not publish the same row. |
| `notification-service` | 1 | 1 | Pinned to one replica: the notification list is in-memory per pod and the Redis consumer group sends each event to only one replica. With 2+ replicas, `GET /api/notifications` returns `[]` on pods that did not consume the event. Dedupe is also in-memory, so a crash + replay can duplicate a notification. |
| `delivery-service` | 1 | 1 | Pinned to one replica: the delivery ledger is in-memory per pod. `POST /api/deliveries/sync` is idempotent by notification `eventId` within that pod. Move the ledger to Redis before scaling out. |

Not autoscaled here:

- `eureka-server` is a single replica. Running 2+ requires peer-aware Eureka
  configuration (`eureka.client.serviceUrl.defaultZone` pointing at the peers).
- PostgreSQL and Redis are single-replica stateful workloads in this demo. Use
  managed services or production-grade Helm charts for real workloads.

The four HPA-managed Deployments deliberately have **no `replicas` field**: the
HPAs own the replica count, and re-applying the manifests will not fight them.
`delivery-service` is not autoscaled and declares `replicas: 1` directly.

### See a scale-out

Force the gateway HPA to react by temporarily lowering its target, then watch
the events and restore the target:

```bash
# scale up: target 1% of the CPU request instead of 70%
kubectl -n springbootcloud patch hpa api-gateway --type=merge \
  -p '{"spec":{"metrics":[{"type":"Resource","resource":{"name":"cpu","target":{"type":"Utilization","averageUtilization":1}}}]}}'

kubectl -n springbootcloud get hpa api-gateway -w
kubectl -n springbootcloud describe hpa api-gateway | tail -n 20
kubectl -n springbootcloud get pods -l app=api-gateway

# restore
kubectl -n springbootcloud patch hpa api-gateway --type=merge \
  -p '{"spec":{"metrics":[{"type":"Resource","resource":{"name":"cpu","target":{"type":"Utilization","averageUtilization":70}}}]}}'
```

The `describe` output should contain a `SuccessfulRescale` event. Scale-down is
intentionally slow: the HPAs use a 300-second stabilization window and halve
replicas at most every 60 seconds to avoid flapping.

> On PowerShell, inline JSON with `--patch` is often mangled. Put the JSON in a
> file and use `--patch-file` instead, as the kind walkthrough does.

### Real load test

`hey` runs in the cluster and drives the gateway Service with a real JWT:

```bash
kubectl -n springbootcloud run load-hey --image=williamyeh/hey --restart=Never -- \
  -z 90s -c 50 -q 4 -H "Authorization: Bearer $TOKEN" \
  http://api-gateway:8080/api/catalog

kubectl -n springbootcloud get hpa -w
kubectl -n springbootcloud logs load-hey
kubectl -n springbootcloud delete pod load-hey
```

Measured on a 12-core kind node with 50 virtual users: ~86 req/s, 100% HTTP
`200`, p50 0.3–0.5 s. The gateway HPA went 2→4 and the order-service HPA 2→3
(`SuccessfulRescale` events), i.e. the whole path scales, not just the gateway.

The demo sets `requests.cpu: 100m` and `limits.cpu: 500m` on the Spring
containers. Under load a pod uses up to 5× its request, so the HPA sees
300–500% utilization and pins at `maxReplicas`. That is expected for a demo; for
real capacity planning, set CPU requests close to the observed per-pod usage
and then pick `maxReplicas` from the throughput you need.

## Troubleshooting

### `ImagePullBackOff` / `ErrImageNeverPull`

The cluster cannot find the image. Build it, push it to a registry, or load it
into minikube/kind as described above.

### PVCs stay `Pending`

Your cluster has no default `StorageClass`. Install one or set
`storageClassName` in `redis.yaml` and `postgres.yaml`.

### Eureka shows no instances

```bash
kubectl -n springbootcloud logs deploy/eureka-server
kubectl -n springbootcloud logs deploy/user-service
kubectl -n springbootcloud exec deploy/user-service -- \
  printenv EUREKA_CLIENT_SERVICEURL_DEFAULTZONE
```

Check that `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE` points at
`http://eureka-server:8761/eureka/`.

### Gateway returns `503`

Eureka may not have registered the target yet, or the target pod is not ready:

```bash
kubectl -n springbootcloud get pods
kubectl -n springbootcloud logs deploy/api-gateway
kubectl -n springbootcloud get endpoints user-service order-service notification-service
```

### Order service cannot connect to PostgreSQL

```bash
kubectl -n springbootcloud get statefulset,pod -l app=postgres
kubectl -n springbootcloud logs postgres-0
kubectl -n springbootcloud get secret springbootcloud-secret -o yaml
```

The image includes the PostgreSQL JDBC driver, and the ConfigMap supplies
`SPRING_DATASOURCE_*`.

### Probe returns 404

The image was probably built from an older jar without Actuator. Rebuild the
image. Eureka now includes Actuator, and probes are enabled by the ConfigMap.

### Ingress returns 404

Check that an ingress controller exists, that `ingressClassName: nginx` matches
it, and that `springbootcloud.local` resolves to the ingress address. Without a
controller the ingress `ADDRESS` stays empty and the rule is inert; use
`kubectl port-forward` instead, or follow the kind instructions above.

A 404 from the controller's default backend usually means the request's `Host`
header does not match `springbootcloud.local` — for example `curl 127.0.0.1`
without `--resolve` or a `Host:` header. Confirm the controller received the
request in its access log before changing the application.

### 503 from the gateway right after startup

A `503 Service Unavailable` on the first request after a cold start is usually a
registry refresh race, not a crash. `order-service` can take ~90 seconds to
start, and the gateway fetches the Eureka registry every 30 seconds, so there is
a short window where the service is ready but the gateway has not seen it yet.
Check the registry, then retry:

```bash
kubectl -n springbootcloud port-forward svc/eureka-server 18761:8761
curl -H "Accept: application/json" http://127.0.0.1:18761/eureka/apps
```

Use a local port other than 8761 if a local development Eureka is already
running on the host.

## Cleanup

```bash
kubectl delete -k k8s
# optional: metrics-server is cluster-scoped and applied separately
kubectl delete -f k8s/metrics-server.yaml
```

This deletes the namespace and its PVCs. PostgreSQL and Redis data will be lost.

## Production checklist

- [ ] Replace the demo Secret with a real secret manager or sealed secret.
- [ ] Push versioned images and pin them in `kustomization.yaml`.
- [ ] Move PostgreSQL and Redis to managed services or HA charts.
- [ ] Replace `ddl-auto: update` with Flyway or Liquibase migrations.
- [x] Make the outbox relay safe for multiple replicas.
- [ ] Persist consumer dedupe keys.
- [ ] Run Eureka with 2+ replicas or switch to Kubernetes-native discovery.
- [x] Add HorizontalPodAutoscalers (`hpa.yaml`).
- [ ] Add NetworkPolicies and PodDisruptionBudgets.
- [ ] Add TLS to the ingress.
