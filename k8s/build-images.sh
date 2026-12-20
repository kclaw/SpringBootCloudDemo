#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

declare -A ports=(
  [eureka-server]=8761
  [api-gateway]=8080
  [user-service]=8081
  [order-service]=8083
  [notification-service]=8084
  [delivery-service]=8085
)

for service in "${!ports[@]}"; do
  echo "Building springbootcloud/${service}:latest ..."
  docker build \
    -f k8s/Dockerfile \
    --build-arg "MODULE=${service}" \
    --build-arg "PORT=${ports[$service]}" \
    -t "springbootcloud/${service}:latest" \
    .
done

echo "Building springbootcloud/frontend:latest ..."
docker build -f frontend/Dockerfile -t springbootcloud/frontend:latest .

echo "All images built."
