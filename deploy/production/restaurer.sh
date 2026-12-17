#!/bin/sh
# Restauration complète d'une sauvegarde (L8.1, L8.3). À lancer depuis deploy/production :
#   ./restaurer.sh sauvegardes/20261217T020000Z
# Arrête la pile, remplace les bases sentinelle et keycloak, le magasin TDB2 et les lots, compare
# les comptages à ceux de la sauvegarde, puis redémarre tout. Toutes les données actuelles sont
# remplacées : à réserver à une reprise après sinistre ou à un exercice sur une machine de test.
set -eu
cd "$(dirname "$0")"
dossier="${1:?Usage : ./restaurer.sh CHEMIN/VERS/AAAAMMJJTHHMMSSZ}"
dossier=$(cd "$dossier" && pwd)
dc() { docker compose "$@"; }

echo "1/7 Empreintes de la sauvegarde"
(cd "$dossier" && sha256sum -c --quiet SHA256SUMS)
tdb2=$(cd "$dossier" && ls -1 tdb2-*.nq.gz | head -n 1)

echo "2/7 Arrêt de la pile (PostgreSQL reste démarré)"
dc stop relais interface application keycloak sauvegarde
dc up -d --wait postgres

echo "3/7 Bases sentinelle et keycloak"
psql_admin() { dc exec -T postgres psql -v ON_ERROR_STOP=1 -U postgres "$@"; }
psql_admin -d postgres <<'SQL'
DROP DATABASE IF EXISTS sentinelle WITH (FORCE);
DROP DATABASE IF EXISTS keycloak WITH (FORCE);
CREATE DATABASE sentinelle OWNER sentinelle_proprietaire;
CREATE DATABASE keycloak OWNER keycloak;
REVOKE ALL ON DATABASE sentinelle FROM PUBLIC;
REVOKE ALL ON DATABASE keycloak FROM PUBLIC;
GRANT CONNECT ON DATABASE sentinelle TO sentinelle_application;
\connect sentinelle
ALTER SCHEMA public OWNER TO sentinelle_proprietaire;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
\connect keycloak
ALTER SCHEMA public OWNER TO keycloak;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
SQL
dc exec -T postgres pg_restore -U postgres -d sentinelle --no-owner --role=sentinelle_proprietaire \
  --exit-on-error < "$dossier/sentinelle.dump"
dc exec -T postgres pg_restore -U postgres -d keycloak --no-owner --role=keycloak \
  --exit-on-error < "$dossier/keycloak.dump"
# Droits du compte de l'application (afterMigrate.sql), schéma vérifié par Flyway.
dc run --rm migration

echo "4/7 Magasin TDB2"
dc run --rm --no-deps -v "$dossier:/restauration:ro" --entrypoint java application \
  -cp /opt/sentinelle/app.jar -Dloader.main=sn.sentinelle.exploitation.RestaurationTdb2 \
  org.springframework.boot.loader.launch.PropertiesLauncher \
  --source "/restauration/$tdb2" --tdb2 /var/lib/sentinelle/tdb2 --remplacer

echo "5/7 Lots reçus"
dc run --rm --no-deps -v "$dossier:/restauration:ro" --entrypoint sh application -c \
  'find /var/lib/sentinelle/lots -mindepth 1 -delete && tar -xzf /restauration/lots.tar.gz -C /var/lib/sentinelle/lots'

echo "6/7 Comptages"
dc exec -T postgres psql -U postgres -d sentinelle -At -F ' ' -c "
  SELECT format('SELECT %L, count(*) FROM %I', tablename, tablename)
  FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename" \
  | while read -r requete; do
      dc exec -T postgres psql -U postgres -d sentinelle -At -F ' ' -c "$requete" </dev/null
    done \
  > /tmp/sentinelle-comptages-restaures.txt
dc exec -T postgres psql -U postgres -d sentinelle -At -F ' ' -c \
  "SELECT 'journal_dernier', id, hachage FROM journal_audit_outil ORDER BY id DESC LIMIT 1" \
  >> /tmp/sentinelle-comptages-restaures.txt
if diff -u "$dossier/comptages.txt" /tmp/sentinelle-comptages-restaures.txt; then
  echo "Comptages identiques à la sauvegarde."
else
  echo "ÉCART entre la sauvegarde et la base restaurée (ci-dessus)." >&2
  exit 1
fi

echo "7/7 Redémarrage"
dc up -d
echo "Restauration terminée. Contrôle final : Administration > Journal d'audit, bouton « Vérifier »,"
echo "puis redéposer les lots reçus après $(echo "$tdb2" | sed 's/^tdb2-//; s/\.nq\.gz$//') (voir le guide d'exploitation)."
