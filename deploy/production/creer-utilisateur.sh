#!/bin/sh
# Crée un utilisateur du realm sentinelle (L8.3), avec un mot de passe temporaire affiché une fois
# (changé à la première connexion ; TOTP imposé aux rôles DPO, RSSI et administrateurs).
#   ./creer-utilisateur.sh UTILISATEUR ROLE COURRIEL [ETABLISSEMENTS] [PERSONNE_ID]
#   ./creer-utilisateur.sh admin.plateforme ADMIN_PLATEFORME dsi@hopital.sn
#   ./creer-utilisateur.sh dpo.hpd DPO dpo@hopital.sn hpd
#   ./creer-utilisateur.sh adiop PROFESSIONNEL a.diop@hopital.sn hpd P-00123
# Rôles : ADMIN_PLATEFORME, ADMIN_ETABLISSEMENT, DPO, RSSI, AUDITEUR, PROFESSIONNEL.
# ETABLISSEMENTS : codes séparés par des virgules. PERSONNE_ID : identifiant de la personne dans
# personnes.csv (professionnels : lien avec « Mes alertes »).
set -eu
cd "$(dirname "$0")"
utilisateur="${1:?Usage : ./creer-utilisateur.sh UTILISATEUR ROLE COURRIEL [ETABLISSEMENTS] [PERSONNE_ID]}"
role="${2:?rôle manquant}"
courriel="${3:?courriel manquant}"
etablissements="${4:-}"
personne="${5:-}"
case "$role" in
  ADMIN_PLATEFORME|ADMIN_ETABLISSEMENT|DPO|RSSI|AUDITEUR|PROFESSIONNEL) ;;
  *) echo "Rôle inconnu : $role" >&2; exit 2 ;;
esac
admin=$(sed -n 's/^KEYCLOAK_ADMIN=//p' .env)
mdp_admin=$(sed -n 's/^KEYCLOAK_ADMIN_PASSWORD=//p' .env)
temporaire=$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 16)

attributs=""
if [ -n "$etablissements" ]; then
  liste=$(printf '%s' "$etablissements" | sed 's/[^,][^,]*/"&"/g')
  attributs="-s attributes.etablissements=[${liste}]"
fi
if [ -n "$personne" ]; then
  attributs="$attributs -s attributes.personne_id=[\"${personne}\"]"
fi

docker compose exec -T \
  -e KC_ADMIN="${admin:-admin}" -e KC_MDP="$mdp_admin" -e U="$utilisateur" -e R="$role" \
  -e C="$courriel" -e T="$temporaire" -e A="$attributs" keycloak sh -euf -c '
  k=/opt/keycloak/bin/kcadm.sh
  cfg="--config /tmp/kcadm-$$.config"
  $k config credentials $cfg --server http://localhost:8080/auth --realm master \
    --user "$KC_ADMIN" --password "$KC_MDP" >/dev/null
  $k create users $cfg -r sentinelle -s username="$U" -s email="$C" -s emailVerified=true \
    -s enabled=true -s firstName="$U" -s lastName="-" $A >/dev/null
  $k add-roles $cfg -r sentinelle --uusername "$U" --rolename "$R"
  $k set-password $cfg -r sentinelle --username "$U" --new-password "$T" --temporary
  rm -f /tmp/kcadm-$$.config'
echo "Utilisateur $utilisateur créé ($role${etablissements:+, établissements $etablissements})."
echo "Mot de passe temporaire (à transmettre par un canal sûr, changé à la première connexion) : $temporaire"
