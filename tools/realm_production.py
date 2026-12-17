"""Realms Keycloak de la pile de production, dérivés du realm de développement (L8.1, L8.5).

    python tools/realm_production.py              # écrit les deux fichiers ci-dessous
    python tools/realm_production.py --verifier   # code 1 si un fichier versionné n'est pas à jour

deploy/production/keycloak/realm-sentinelle.json (production) :
- aucun utilisateur fictif ; seul reste le compte de service du client sentinelle-annuaire ;
- pas de client sentinelle-demo (compte de service du chargement de démonstration) ;
- adresses de l'interface : ${SENTINELLE_URL_PUBLIQUE} (substitué par Keycloak à l'import) au
  lieu de http://localhost:3000.
deploy/production/keycloak-demo/realm-sentinelle.json (machine de démonstration, L8.5) : le realm
de développement tel quel (utilisateurs fictifs, client sentinelle-demo), adresses remplacées.

Rien d'autre ne change (rôles, clients, durées des jetons, TOTP obligatoire, profil utilisateur).
"""
import argparse
import json
import sys
from pathlib import Path

RACINE = Path(__file__).resolve().parent.parent
SOURCE = RACINE / "deploy/keycloak/realm-sentinelle.json"
CIBLES = {
    "production": RACINE / "deploy/production/keycloak/realm-sentinelle.json",
    "demo": RACINE / "deploy/production/keycloak-demo/realm-sentinelle.json",
}
URL_DEMO = "http://localhost:3000"
URL_PROD = "${SENTINELLE_URL_PUBLIQUE}"


def remplacer(valeur):
    if isinstance(valeur, str):
        return valeur.replace(URL_DEMO, URL_PROD)
    if isinstance(valeur, list):
        return [remplacer(v) for v in valeur]
    if isinstance(valeur, dict):
        return {k: remplacer(v) for k, v in valeur.items()}
    return valeur


def produire(variante: str) -> str:
    realm = json.loads(SOURCE.read_text(encoding="utf-8"))
    if variante == "production":
        realm["clients"] = [c for c in realm["clients"] if c["clientId"] != "sentinelle-demo"]
        realm["users"] = [u for u in realm["users"]
                          if u.get("serviceAccountClientId") == "sentinelle-annuaire"]
    realm = remplacer(realm)
    texte = json.dumps(realm, ensure_ascii=False, indent=2) + "\n"
    if URL_DEMO in texte:
        raise SystemExit("Adresse de développement restée dans le realm.")
    if variante == "production" and ("demo-a-changer" in texte or "sentinelle-demo" in texte):
        raise SystemExit("Le realm de production contient encore une valeur de démonstration.")
    return texte


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--verifier", action="store_true")
    a = p.parse_args()
    code = 0
    for variante, cible in CIBLES.items():
        texte = produire(variante)
        nom = cible.relative_to(RACINE)
        if a.verifier:
            if not cible.exists() or cible.read_text(encoding="utf-8") != texte:
                print(f"{nom} n'est pas à jour : python tools/realm_production.py")
                code = 1
            else:
                print(f"{nom} à jour.")
        else:
            cible.parent.mkdir(parents=True, exist_ok=True)
            cible.write_text(texte, encoding="utf-8")
            print(f"Écrit : {nom}")
    return code


if __name__ == "__main__":
    sys.exit(main())
