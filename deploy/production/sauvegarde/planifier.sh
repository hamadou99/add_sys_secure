#!/bin/sh
# Service « sauvegarde » (L8.1) : lance sauvegarder.sh chaque jour à SAUVEGARDE_HEURE (UTC, HH:MM).
# Une boucle plutôt que crond : les tâches de crond ne reçoivent pas les variables du conteneur.
set -eu
heure="${SAUVEGARDE_HEURE:-02:00}"
echo "Sauvegarde planifiée chaque jour à ${heure} UTC."
while true; do
  maintenant=$(date -u +%s)
  cible=$(date -u -d "$(date -u +%Y-%m-%d) ${heure}" +%s)
  if [ "$cible" -le "$maintenant" ]; then
    cible=$((cible + 86400))
  fi
  sleep $((cible - maintenant))
  /bin/sh /sauvegarde/sauvegarder.sh || echo "ÉCHEC de la sauvegarde ($(date -u +%FT%TZ))" >&2
done
