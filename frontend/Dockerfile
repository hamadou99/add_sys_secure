# Interface Sentinelle (lot 6). Contexte de construction : la racine du dépôt (le client
# TypeScript est généré depuis api/openapi.yaml).
FROM node:22-alpine AS construction
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY api/ /src/api/
COPY frontend/ ./
RUN npm run build

# nginx non root (port 8080) : fichiers statiques, relais /api vers l'application, en-têtes de
# sécurité (docs/07 §5). config.json est produit au démarrage depuis les variables OIDC_*.
FROM nginxinc/nginx-unprivileged:1.27-alpine
# Images versionnées (L8.1) : étiquette = version publiée (.github/workflows/publication.yml).
ARG VERSION=dev
ARG REVISION=inconnue
LABEL org.opencontainers.image.title="Sentinelle — interface" \
      org.opencontainers.image.version="$VERSION" \
      org.opencontainers.image.revision="$REVISION" \
      org.opencontainers.image.source="https://github.com/hamadou99/add_sys_secure" \
      org.opencontainers.image.licenses="LicenseRef-Proprietaire"
COPY frontend/deploy/nginx.conf.template /etc/nginx/templates/default.conf.template
COPY frontend/deploy/securite.inc.template /etc/nginx/templates/securite.inc.template
COPY --from=construction /src/frontend/dist /usr/share/nginx/html
ENV OIDC_AUTORITE=http://localhost:8180/auth/realms/sentinelle \
    OIDC_CLIENT=sentinelle-web \
    OIDC_ORIGINE=http://localhost:8180 \
    API_AMONT=http://application:8080
EXPOSE 8080
