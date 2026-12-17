#!/bin/sh
# Certificat auto-signé pour un essai ou une démonstration (L8.1). En production, déposer dans
# certificats/ le certificat de l'établissement (fullchain.pem) et sa clé (privkey.pem).
#   ./certificat-autosigne.sh sentinelle.hopital.sn
set -eu
cd "$(dirname "$0")"
hote="${1:?Usage : ./certificat-autosigne.sh NOM_D_HOTE}"
mkdir -p certificats
openssl req -x509 -newkey rsa:3072 -sha256 -days 365 -nodes \
  -keyout certificats/privkey.pem -out certificats/fullchain.pem \
  -subj "/CN=${hote}" -addext "subjectAltName=DNS:${hote},DNS:localhost,IP:127.0.0.1"
chmod 644 certificats/fullchain.pem
# Clé lisible par le seul utilisateur du relais nginx (uid 101 dans l'image nginx-unprivileged).
if chown 101:101 certificats/privkey.pem 2>/dev/null; then
  chmod 600 certificats/privkey.pem
else
  chmod 644 certificats/privkey.pem
  echo "Attention : lancer en root (sudo) pour réserver la clé privée au relais (uid 101)." >&2
fi
echo "Certificat auto-signé écrit dans certificats/ pour ${hote} (365 jours)."
