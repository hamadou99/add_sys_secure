#!/bin/sh
# Contrôles après installation (L8.1, L8.2, guide d'installation étape 7). Depuis deploy/production :
#   ./verifier-installation.sh
# Code 0 si tout est conforme. Lit SENTINELLE_HOTE et les ports dans .env. Les requêtes HTTPS
# visent 127.0.0.1 avec le nom d'hôte public (--resolve) : à lancer sur le serveur.
set -u
cd "$(dirname "$0")" || exit 1
lire() { sed -n "s/^$1=//p" .env | tail -n 1; }
hote=$(lire SENTINELLE_HOTE)
port=$(lire SENTINELLE_PORT_HTTPS); port=${port:-443}
base="https://${hote}:${port}"
# Certificat auto-signé : SENTINELLE_CA=certificats/fullchain.pem ./verifier-installation.sh
curl_() {
  if [ -n "${SENTINELLE_CA:-}" ]; then
    curl -sS --resolve "${hote}:${port}:127.0.0.1" --cacert "$SENTINELLE_CA" "$@"
  else
    curl -sS --resolve "${hote}:${port}:127.0.0.1" "$@"
  fi
}
echecs=0
ok() { echo "  ok   $1"; }
ko() { echo "  ÉCHEC $1"; echecs=$((echecs + 1)); }
verifier() { if eval "$2" >/dev/null 2>&1; then ok "$1"; else ko "$1"; fi; }

echo "Services"
for s in postgres keycloak application interface relais sauvegarde; do
  etat=$(docker compose ps --format '{{.State}}' "$s" 2>/dev/null | head -n 1)
  if [ "$etat" = "running" ]; then ok "$s démarré"; else ko "$s : ${etat:-absent}"; fi
done
etat=$(docker compose ps -a --format '{{.State}} {{.ExitCode}}' migration | head -n 1)
if [ "$etat" = "exited 0" ]; then ok "migration terminée sans erreur"; else ko "migration : $etat"; fi

echo "Accès public ($base)"
verifier "interface servie en HTTPS, avec CSP et HSTS" \
  "curl_ -fsSI $base/ | grep -qi '^content-security-policy:' && curl_ -fsSI $base/ | grep -qi '^strict-transport-security:'"
verifier "HTTP redirigé vers HTTPS" \
  "curl -sSI --resolve ${hote}:$(lire SENTINELLE_PORT_HTTP | grep . || echo 80):127.0.0.1 http://${hote}:$(lire SENTINELLE_PORT_HTTP | grep . || echo 80)/ | grep -q '^HTTP/1.1 301'"
verifier "TLS 1.1 refusé" \
  "! echo | openssl s_client -connect 127.0.0.1:${port} -servername ${hote} -tls1_1"
verifier "realm sentinelle publié" \
  "curl_ -fsS $base/auth/realms/sentinelle/.well-known/openid-configuration | grep -q '\"issuer\":\"${base%:443}/auth/realms/sentinelle\"'"
verifier "adresses OpenID publiques (aucun port interne dans le point de jeton)" \
  "curl_ -fsS $base/auth/realms/sentinelle/.well-known/openid-configuration | grep -q '\"token_endpoint\":\"${base%:443}/auth/realms/sentinelle/protocol'"
verifier "API refusée sans jeton (401)" \
  "[ \"\$(curl_ -s -o /dev/null -w '%{http_code}' $base/api/v1/etablissements)\" = 401 ]"
verifier "console d'administration Keycloak non publiée (404)" \
  "[ \"\$(curl_ -s -o /dev/null -w '%{http_code}' $base/auth/admin/)\" = 404 ]"

echo "Cloisonnement"
verifier "aucune sortie vers Internet depuis l'application" \
  "! docker compose exec -T application curl -sS -m 5 -o /dev/null https://www.google.com"
verifier "aucune sortie vers Internet depuis Keycloak" \
  "! docker compose exec -T keycloak bash -c 'exec 3<>/dev/tcp/1.1.1.1/443' "
verifier "application en lecture seule hors volumes" \
  "! docker compose exec -T application touch /opt/sentinelle/essai"
verifier "compte de l'application : journal d'audit en ajout seul" \
  "docker compose exec -T postgres psql -U postgres -d sentinelle -Atc \"SELECT has_table_privilege('sentinelle_application','journal_audit_outil','INSERT') AND NOT has_table_privilege('sentinelle_application','journal_audit_outil','UPDATE') AND NOT has_table_privilege('sentinelle_application','journal_audit_outil','DELETE')\" | grep -qx t"

echo
if [ "$echecs" -eq 0 ]; then echo "Installation conforme."; else echo "$echecs contrôle(s) en échec."; fi
[ "$echecs" -eq 0 ]
