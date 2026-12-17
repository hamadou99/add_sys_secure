"""Charge la démonstration en une commande (L8.5).

    SENTINELLE_DEMO_SECRET=… python tools/charger_demo.py --url https://sentinelle.local

1. génère un hôpital fictif de 10 000 accès sur les 30 derniers jours (generer_jeu_synthetique.py,
   date de référence = maintenant, aucune donnée réelle) ;
2. obtient un jeton du compte de service « sentinelle-demo » (realm de démonstration seulement :
   deploy/keycloak/realm-sentinelle.json) ;
3. crée l'établissement « demo » s'il n'existe pas ;
4. dépose les 12 fichiers dans l'ordre recommandé et attend chaque lot ;
5. lance une exécution des 15 détections et attend son rapport ;
6. compare les alertes produites à la vérité terrain du générateur (attendu.csv) ;
7. relie le compte professionnel.demo à l'auteur d'un accès hors relation de soin (A01), pour
   jouer la demande de justification (API d'administration de Keycloak : sur la pile de
   production, --keycloak-admin https://localhost:9443/auth, port réservé à l'hôte).

Sans dépendance hors de la bibliothèque standard. Code 0 si toutes les alertes attendues sont là
et aucune autre. Refuse de recharger un établissement qui a déjà des lots (installation vierge ou
--etablissement autre code).
"""
import argparse
import csv
import json
import os
import ssl
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from datetime import datetime, timezone
from pathlib import Path

OUTILS = Path(__file__).resolve().parent
# Ordre de dépôt recommandé (docs/04 §2) : référentiels, puis événements.
FICHIERS = [
    ("SERVICES", "referentiel/services.csv"),
    ("CATEGORIES", "referentiel/categories.csv"),
    ("ROLES", "referentiel/roles.csv"),
    ("ROLES_INCOMPATIBLES", "referentiel/roles_incompatibles.csv"),
    ("POLITIQUES", "referentiel/politiques.csv"),
    ("SYSTEMES", "referentiel/systemes.csv"),
    ("PERSONNES", "personnes.csv"),
    ("COMPTES", "comptes.csv"),
    ("PATIENTS", "patients.csv"),
    ("RELATIONS_SOIN", "relations_soin.csv"),
    ("SESSIONS", "sessions_privilegiees.csv"),
    ("ACCES", "acces.csv"),
]


class Client:
    def __init__(self, url, keycloak, realm, client_id, secret, contexte):
        self.api = url.rstrip("/") + "/api/v1"
        self.jetons = f"{keycloak.rstrip('/')}/realms/{realm}/protocol/openid-connect/token"
        self.client_id = client_id
        self.secret = secret
        self.contexte = contexte
        self.jeton = None
        self.obtenu = 0.0

    def _jeton(self):
        if self.jeton is None or time.time() - self.obtenu > 200:
            corps = urllib.parse.urlencode({
                "grant_type": "client_credentials",
                "client_id": self.client_id,
                "client_secret": self.secret,
            }).encode()
            limite = time.time() + 180  # Keycloak peut finir de démarrer après l'application
            while True:
                try:
                    with urllib.request.urlopen(urllib.request.Request(self.jetons, data=corps),
                                                context=self.contexte, timeout=30) as r:
                        self.jeton = json.load(r)["access_token"]
                    break
                except urllib.error.HTTPError as e:
                    if e.code not in (502, 503, 504) or time.time() > limite:
                        raise SystemExit(f"Jeton refusé par Keycloak : HTTP {e.code}"
                                         " (secret du client sentinelle-demo ?)")
                except urllib.error.URLError:
                    if time.time() > limite:
                        raise
                time.sleep(3)
            self.obtenu = time.time()
        return self.jeton

    def appel(self, methode, chemin, corps=None, type_contenu="application/json", attendus=(200,)):
        donnees = None
        if corps is not None:
            donnees = corps if isinstance(corps, bytes) else json.dumps(corps).encode()
        req = urllib.request.Request(self.api + chemin, data=donnees, method=methode)
        req.add_header("Authorization", "Bearer " + self._jeton())
        req.add_header("Accept", "application/json")
        if donnees is not None:
            req.add_header("Content-Type", type_contenu)
        try:
            with urllib.request.urlopen(req, context=self.contexte, timeout=600) as r:
                statut, texte = r.status, r.read()
        except urllib.error.HTTPError as e:
            statut, texte = e.code, e.read()
        if statut not in attendus:
            raise SystemExit(f"{methode} {chemin} : HTTP {statut} {texte[:400].decode(errors='replace')}")
        return json.loads(texte) if texte else None

    def deposer(self, etab, type_fichier, chemin):
        borne = uuid.uuid4().hex
        corps = b"".join([
            f"--{borne}\r\nContent-Disposition: form-data; name=\"type\"\r\n\r\n{type_fichier}\r\n".encode(),
            f"--{borne}\r\nContent-Disposition: form-data; name=\"fichier\"; filename=\"{chemin.name}\"\r\n"
            "Content-Type: text/csv\r\n\r\n".encode(),
            chemin.read_bytes(),
            f"\r\n--{borne}--\r\n".encode(),
        ])
        return self.appel("POST", f"/etablissements/{etab}/lots", corps,
                          f"multipart/form-data; boundary={borne}", attendus=(202,))


def attendre(lire, fini, quoi, delai=900):
    debut = time.time()
    while True:
        valeur = lire()
        if fini(valeur):
            return valeur
        if time.time() - debut > delai:
            raise SystemExit(f"{quoi} : délai dépassé ({delai} s)")
        time.sleep(1)


def lier_professionnel(client, a, jeu):
    """Donne à professionnel.demo le personne_id de l'auteur d'un accès A01 du jeu généré."""
    with open(jeu / "attendu.csv", encoding="utf-8") as f:
        attendu = list(csv.DictReader(f, delimiter=";"))
    # Un accès A01 seul (pas aussi A05, rôle technique) : le cas d'un soignant, le plus parlant.
    a05 = {l["sujet_id"] for l in attendu if l["code"] == "A05"}
    a01 = sorted(l["sujet_id"] for l in attendu if l["code"] == "A01" and l["sujet_id"] not in a05)
    with open(jeu / "personnes.csv", encoding="utf-8") as f:
        noms = {l["personne_id"]: l["nom"] for l in csv.DictReader(f, delimiter=";")}
    with open(jeu / "acces.csv", encoding="utf-8") as f:
        auteur = next(l["personne_id"] for l in csv.DictReader(f, delimiter=";")
                      if l["acces_id"] == a01[0])
    racine = (a.keycloak_admin or a.keycloak or a.url.rstrip("/") + "/auth").rstrip("/")
    base = f"{racine}/admin/realms/{a.realm}/users"

    def admin(methode, url, corps=None):
        req = urllib.request.Request(url, method=methode,
                                     data=None if corps is None else json.dumps(corps).encode())
        req.add_header("Authorization", "Bearer " + client._jeton())
        req.add_header("Content-Type", "application/json")
        with urllib.request.urlopen(req, context=client.contexte, timeout=30) as r:
            texte = r.read()
        return json.loads(texte) if texte else None

    try:
        trouves = admin("GET", f"{base}?exact=true&username={urllib.parse.quote(a.professionnel)}")
        if not trouves:
            print(f"    compte {a.professionnel} absent : étape sautée")
            return
        utilisateur = admin("GET", f"{base}/{trouves[0]['id']}")
        attributs = utilisateur.get("attributes") or {}
        attributs["personne_id"] = [auteur]
        utilisateur["attributes"] = attributs
        admin("PUT", f"{base}/{trouves[0]['id']}", utilisateur)
    except (urllib.error.URLError, OSError) as e:
        print(f"    API d'administration de Keycloak injoignable ({e}) : étape sautée ;"
              " sur la pile de production, ajouter --keycloak-admin https://localhost:9443/auth")
        return
    print(f"    {a.professionnel} = {noms.get(auteur, auteur)} ({auteur}), auteur de l'accès {a01[0]} (A01)")


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--url", required=True, help="adresse de Sentinelle (ex. https://sentinelle.local)")
    p.add_argument("--keycloak", help="racine de Keycloak (défaut : URL + /auth)")
    p.add_argument("--realm", default="sentinelle")
    p.add_argument("--client", default="sentinelle-demo")
    p.add_argument("--etablissement", default="demo")
    p.add_argument("--acces", type=int, default=10000)
    p.add_argument("--agents", type=int, default=300)
    p.add_argument("--patients", type=int, default=6000)
    p.add_argument("--jours", type=int, default=30)
    p.add_argument("--graine", type=int, default=42)
    p.add_argument("--keycloak-admin", help="racine de Keycloak pour l'API d'administration"
                   " (défaut : --keycloak ; pile de production : https://localhost:9443/auth)")
    p.add_argument("--professionnel", default="professionnel.demo")
    p.add_argument("--cacert", help="certificat d'autorité (certificat auto-signé de la pile)")
    a = p.parse_args()
    secret = os.environ.get("SENTINELLE_DEMO_SECRET")
    if not secret:
        print("Définir SENTINELLE_DEMO_SECRET (secret du client sentinelle-demo).", file=sys.stderr)
        return 2
    contexte = ssl.create_default_context(cafile=a.cacert) if a.cacert else ssl.create_default_context()
    client = Client(a.url, a.keycloak or a.url.rstrip("/") + "/auth", a.realm, a.client, secret, contexte)
    etab = a.etablissement
    debut = time.time()

    # Minuit UTC : A06 compte les dossiers par jour civil ; une référence en cours de journée
    # couperait les journées anormales du générateur en deux dates.
    reference = datetime.now(timezone.utc).replace(hour=0, minute=0, second=0, microsecond=0)
    jeu = Path(tempfile.mkdtemp(prefix="sentinelle-demo-"))
    print(f"1/6 Génération : {a.acces} accès, {a.agents} agents, {a.jours} jours jusqu'au "
          f"{reference:%d/%m/%Y %H:%M} UTC")
    subprocess.run([sys.executable, str(OUTILS / "generer_jeu_synthetique.py"),
                    "--agents", str(a.agents), "--patients", str(a.patients), "--jours", str(a.jours),
                    "--acces", str(a.acces), "--graine", str(a.graine), "--sortie", str(jeu),
                    "--reference", reference.strftime("%Y-%m-%dT%H:%M:%SZ")],
                   check=True, stdout=subprocess.DEVNULL)

    print("2/6 Établissement")
    existants = {e["code"] for e in client.appel("GET", "/etablissements")}
    if etab in existants:
        lots = client.appel("GET", f"/etablissements/{etab}/lots?taille=1")
        if lots.get("total", 0) > 0:
            print(f"L'établissement « {etab} » a déjà {lots['total']} lot(s) : démonstration déjà "
                  "chargée. Choisir un autre --etablissement (déclaré dans le jeton) ou repartir "
                  "d'une installation vierge.", file=sys.stderr)
            return 3
    else:
        client.appel("POST", "/etablissements",
                     {"code": etab, "nom": "Centre hospitalier de démonstration",
                      "fuseau": "Africa/Dakar", "conservationMois": 24}, attendus=(201,))
        print(f"    « {etab} » créé")

    print("3/6 Dépôt des 12 fichiers")
    for type_fichier, relatif in FICHIERS:
        lot = client.deposer(etab, type_fichier, jeu / relatif)
        lot = attendre(lambda: client.appel("GET", f"/etablissements/{etab}/lots/{lot['id']}"),
                       lambda l: l["statut"] not in ("RECU", "EN_COURS"), relatif)
        print(f"    {relatif:<34} {lot['statut']:<20} {lot.get('nbLignes', 0):>7} lignes, "
              f"{lot.get('nbRejets', 0)} rejet(s)")
        if lot["statut"] not in ("IMPORTE", "IMPORTE_AVEC_REJETS"):
            raise SystemExit(f"Lot {relatif} : {lot['statut']}")

    print("4/6 Exécution des 15 détections")
    execution = client.appel("POST", f"/etablissements/{etab}/executions", attendus=(202, 409))
    if "id" not in execution:  # 409 : une exécution planifiée tourne déjà, on la suit
        execution = client.appel("GET", f"/etablissements/{etab}/executions")[0]
    execution = attendre(
        lambda: client.appel("GET", f"/etablissements/{etab}/executions/{execution['id']}"),
        lambda e: e["statut"] != "EN_COURS", "exécution")
    if execution["statut"] != "TERMINEE":
        raise SystemExit(f"Exécution : {execution['statut']}")
    duree = sum((execution.get("rapport") or {}).get("dureesMs", {}).values()) / 1000
    print(f"    terminée en {duree:.1f} s")

    print("5/6 Alertes")
    obtenues, page = set(), 0
    while True:
        r = client.appel("GET", f"/etablissements/{etab}/alertes?taille=200&page={page}")
        obtenues |= {(x["code"], x["sujetIdSource"]) for x in r["contenu"]}
        page += 1
        if page * 200 >= r["total"]:
            break
    with open(jeu / "attendu.csv", encoding="utf-8") as f:
        attendues = {(l["code"], l["sujet_id"]) for l in csv.DictReader(f, delimiter=";")}
    manquantes, en_trop = attendues - obtenues, obtenues - attendues
    par_code = {}
    for code, _ in obtenues:
        par_code[code] = par_code.get(code, 0) + 1
    print("    " + ", ".join(f"{c} {n}" for c, n in sorted(par_code.items())))
    print(f"    {len(obtenues)} alertes ; attendues {len(attendues)} ; manquantes {len(manquantes)} ;"
          f" en trop {len(en_trop)}")

    print("6/6 Compte du professionnel")
    lier_professionnel(client, a, jeu)

    print(f"Démonstration prête en {time.time() - debut:.0f} s. Scénario : docs/demo/scenario-10-minutes.md")
    print(f"    Interface : {a.url.rstrip('/')}/  (comptes dpo.demo, rssi.demo, professionnel.demo…)")
    return 0 if not manquantes and not en_trop else 1


if __name__ == "__main__":
    sys.exit(main())
