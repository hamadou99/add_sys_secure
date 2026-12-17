#!/bin/sh
# Une sauvegarde complète (L8.1), dans /sauvegardes/AAAAMMJJTHHMMSSZ/ :
#   sentinelle.dump, keycloak.dump   pg_dump au format personnalisé (pg_restore)
#   tdb2-….nq.gz (+ .sha256, .quads)  dernière sauvegarde TDB2 écrite par l'application
#   lots.tar.gz                       fichiers reçus (répertoire des lots)
#   comptages.txt                     lignes par table et dernière entrée du journal d'audit,
#                                     comparés après une restauration (restaurer.sh)
#   SHA256SUMS                        empreintes de tous les fichiers
# Lancé chaque nuit par planifier.sh, ou à la main :
#   docker compose exec sauvegarde sh /sauvegarde/sauvegarder.sh
set -eu
# Sauvegardes lisibles par root seulement (noms du personnel, journal d'audit).
umask 077
horodatage=$(date -u +%Y%m%dT%H%M%SZ)
cible="/sauvegardes/${horodatage}"
partiel="${cible}.partiel"
mkdir -p "$partiel"
cd "$partiel"

pg_dump -Fc -d sentinelle -f sentinelle.dump
pg_dump -Fc -d keycloak -f keycloak.dump

# Comptages : une ligne « table nombre » par table de la base sentinelle, puis le journal.
psql -d sentinelle -At -F ' ' -c "
  SELECT format('SELECT %L, count(*) FROM %I', tablename, tablename)
  FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename" \
  | while read -r requete; do psql -d sentinelle -At -F ' ' -c "$requete"; done > comptages.txt
psql -d sentinelle -At -F ' ' -c \
  "SELECT 'journal_dernier', id, hachage FROM journal_audit_outil ORDER BY id DESC LIMIT 1" \
  >> comptages.txt

# Dernière sauvegarde TDB2 de l'application (SENTINELLE_SAUVEGARDE_TDB2_CRON, avant cette heure).
tdb2=$(ls -1 /tdb2/tdb2-*.nq.gz 2>/dev/null | sort | tail -n 1 || true)
if [ -z "$tdb2" ]; then
  echo "Aucune sauvegarde TDB2 dans /tdb2 : vérifier SENTINELLE_SAUVEGARDE_TDB2_CRON." >&2
  exit 1
fi
age=$(( $(date -u +%s) - $(stat -c %Y "$tdb2") ))
if [ "$age" -gt 93600 ]; then
  echo "Sauvegarde TDB2 de plus de 26 h ($tdb2) : l'application l'écrit-elle ?" >&2
  exit 1
fi
cp "$tdb2" "$tdb2.sha256" "$tdb2.quads" .

tar -C /lots -czf lots.tar.gz .

sha256sum -- * > SHA256SUMS
cd /
mv "$partiel" "$cible"
echo "Sauvegarde écrite : $cible ($(du -sh "$cible" | cut -f1))"

# Conservation : supprime les sauvegardes plus anciennes que SAUVEGARDE_CONSERVATION_JOURS.
find /sauvegardes -mindepth 1 -maxdepth 1 -type d -name '20*Z' \
  -mtime +"${SAUVEGARDE_CONSERVATION_JOURS:-14}" -exec rm -rf {} +
find /sauvegardes -mindepth 1 -maxdepth 1 -type d -name '*.partiel' -mmin +360 -exec rm -rf {} +
