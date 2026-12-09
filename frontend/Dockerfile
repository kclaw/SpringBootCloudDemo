# Static React SPA for the demo. The app calls /api/* (routed to api-gateway by
# the ingress) and authenticates directly with Keycloak using PKCE.
FROM nginx:1.27-alpine

COPY frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY frontend/index.html /usr/share/nginx/html/index.html

EXPOSE 80
