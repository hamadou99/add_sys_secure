#!/bin/sh
# Paquet d'installation hors ligne (L8.2, ENF-06). Sur une machine connectée :
#   ./paquet-hors-ligne.sh 0.8.0
# produit sentinelle-0.8.0-hors-ligne.tar : toutes les images Docker de la pile (docker save),
# deploy/production (realms de production et de démonstration compris), les guides et outils, la liste des images avec
# leurs empreintes, et SHA256SUMS. Sur la machine cible, sans Internet :
#   tar -xf sentinelle-0.8.0-hors-ligne.tar && cd sentinelle-0.8.0 && ./installer-hors-ligne.sh
set -eu
cd "$(dirname "$0")"
version="${1:?Usage : ./paquet-hors-ligne.sh VERSION}"
registre="${SENTINELLE_REGISTRE:-ghcr.io/hamadou99}"
racine=$(cd ../.. && pwd)
travail=$(mktemp -d)
paquet="$travail/sentinelle-$version"
mkdir -p "$paquet"

images=$(SENTINELLE_VERSION="$version" SENTINELLE_REGISTRE="$registre" \
  docker compose --env-file env.exemple -f docker-compose.yml config --images | sort -u)
for image in $images; do
  docker image inspect "$image" >/dev/null 2>&1 || docker pull "$image"
done
: > "$paquet/images.txt"
for image in $images; do
  echo "$image $(docker image inspect --format '{{.Id}}' "$image")" >> "$paquet/images.txt"
done
echo "Images : $(echo $images)"
# shellcheck disable=SC2086
docker save $images | gzip -1 > "$paquet/images.tar.gz"

mkdir -p "$paquet/deploy" "$paquet/docs" "$paquet/tools"
cp -R "$racine/deploy/production" "$paquet/deploy/production"
rm -rf "$paquet/deploy/production/.env" "$paquet/deploy/production/sauvegardes" \
  "$paquet/deploy/production/certificats"/*.pem
cp -R "$racine/docs/exploitation" "$racine/docs/utilisateur" "$racine/docs/conformite" "$racine/docs/demo" \
  "$paquet/docs/"
cp "$racine/tools/charger_demo.py" "$racine/tools/generer_jeu_synthetique.py" "$paquet/tools/"
sed -i "s/^SENTINELLE_VERSION=.*/SENTINELLE_VERSION=$version/" "$paquet/deploy/production/env.exemple"
cp installer-hors-ligne.sh "$paquet/"
(cd "$paquet" && find . -type f ! -name SHA256SUMS -print0 | sort -z | xargs -0 sha256sum > SHA256SUMS)

tar -C "$travail" -cf "sentinelle-$version-hors-ligne.tar" "sentinelle-$version"
rm -rf "$travail"
echo "Paquet : $(pwd)/sentinelle-$version-hors-ligne.tar ($(du -h "sentinelle-$version-hors-ligne.tar" | cut -f1))"
