#!/bin/sh
# Installation depuis le paquet hors ligne (L8.2). Sur la machine cible, sans accès Internet,
# dans le répertoire extrait du paquet :
#   ./installer-hors-ligne.sh
# Vérifie les empreintes, charge les images dans Docker et contrôle qu'elles sont toutes présentes.
# Suite : docs/exploitation/installation.md (fichier .env, certificat, démarrage).
set -eu
cd "$(dirname "$0")"
echo "1/3 Empreintes du paquet"
sha256sum -c --quiet SHA256SUMS
echo "2/3 Chargement des images"
gunzip -c images.tar.gz | docker load
echo "3/3 Contrôle"
manquantes=0
while read -r image id; do
  if [ "$(docker image inspect --format '{{.Id}}' "$image" 2>/dev/null)" != "$id" ]; then
    echo "Image absente ou différente : $image" >&2
    manquantes=1
  fi
done < images.txt
[ "$manquantes" -eq 0 ]
echo "Images chargées. Suite : cd deploy/production && cp env.exemple .env (guide d'installation, étape 3)."
