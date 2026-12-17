"""Pseudonymisation des identifiants patients, à exécuter CHEZ L'ÉTABLISSEMENT (ADR-004, EF-ING-07).

Pseudonyme = « HX- » + 16 premiers caractères hexadécimaux (minuscules) de
HMAC-SHA256(clé de l'établissement, identifiant), l'identifiant étant d'abord débarrassé des espaces
de début et de fin puis normalisé en Unicode NFC et encodé en UTF-8. Un identifiant déjà au format
« HX-… » est laissé tel quel ; une valeur vide reste vide. Même algorithme que la classe Java
sn.sentinelle.ingestion.Pseudonymiseur ; vecteurs partagés : tools/vecteurs_pseudonymisation.json.

La clé (32 octets, en hexadécimal) est lue dans la variable d'environnement SENTINELLE_CLE_PSEUDO,
jamais en argument (elle resterait dans l'historique du shell).

Usage :
    SENTINELLE_CLE_PSEUDO=<64 caractères hex> python tools/pseudonymiser.py entree.csv sortie.csv
    python tools/pseudonymiser.py --colonnes patient_pseudo,autre entree.csv sortie.csv
    python tools/pseudonymiser.py --verifier          # contrôle des vecteurs de test

Un fichier qui contient une colonne de nom de patient (nom_patient, patient_nom, prenom_patient…)
est refusé : ces colonnes ne doivent jamais quitter l'établissement.
"""
import argparse
import csv
import hashlib
import hmac
import json
import os
import sys
import unicodedata
from pathlib import Path

PREFIXE = "HX-"
LONGUEUR = 16
VECTEURS = Path(__file__).resolve().parent / "vecteurs_pseudonymisation.json"


def pseudonymiser(identifiant: str, cle: bytes) -> str:
    valeur = unicodedata.normalize("NFC", identifiant.strip())
    if not valeur or valeur.startswith(PREFIXE):
        return valeur
    empreinte = hmac.new(cle, valeur.encode("utf-8"), hashlib.sha256).hexdigest()
    return PREFIXE + empreinte[:LONGUEUR]


def est_colonne_nom_patient(colonne: str) -> bool:
    """Même règle que Pseudonymiseur.estColonneNomPatient (Java)."""
    c = unicodedata.normalize("NFD", colonne.strip().lower())
    c = "".join(x for x in c if unicodedata.category(x) != "Mn")
    return "patient" in c and any(m in c for m in ("nom", "prenom", "name"))


def verifier() -> int:
    erreurs = 0
    for v in json.loads(VECTEURS.read_text(encoding="utf-8"))["vecteurs"]:
        obtenu = pseudonymiser(v["identifiant"], bytes.fromhex(v["cle_hex"]))
        ok = obtenu == v["pseudo"]
        erreurs += not ok
        print(f"{'OK ' if ok else 'ERR'} {v['identifiant']!r} -> {obtenu}" + ("" if ok else f" (attendu {v['pseudo']})"))
    for colonne, attendu in json.loads(VECTEURS.read_text(encoding="utf-8"))["colonnes_nom_patient"].items():
        ok = est_colonne_nom_patient(colonne) == attendu
        erreurs += not ok
        print(f"{'OK ' if ok else 'ERR'} colonne {colonne!r} nom de patient = {attendu}")
    return erreurs


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("entree", nargs="?")
    parser.add_argument("sortie", nargs="?")
    parser.add_argument("--colonnes", default="patient_pseudo", help="colonnes à pseudonymiser (séparées par des virgules)")
    parser.add_argument("--verifier", action="store_true", help="contrôle les vecteurs de test et s'arrête")
    args = parser.parse_args()
    if args.verifier:
        return 1 if verifier() else 0
    if not args.entree or not args.sortie:
        parser.error("entree et sortie sont obligatoires")
    cle_hex = os.environ.get("SENTINELLE_CLE_PSEUDO", "")
    try:
        cle = bytes.fromhex(cle_hex)
    except ValueError:
        cle = b""
    if len(cle) < 32:
        print("SENTINELLE_CLE_PSEUDO doit contenir une clé d'au moins 32 octets en hexadécimal.", file=sys.stderr)
        return 2
    colonnes = [c.strip() for c in args.colonnes.split(",") if c.strip()]
    with open(args.entree, encoding="utf-8-sig", newline="") as f:
        lecteur = csv.DictReader(f, delimiter=";")
        entetes = lecteur.fieldnames or []
        interdites = [c for c in entetes if est_colonne_nom_patient(c)]
        if interdites:
            print(f"Fichier refusé : colonne(s) de nom de patient {interdites}. Retirez-les avant l'envoi.", file=sys.stderr)
            return 3
        absentes = [c for c in colonnes if c not in entetes]
        if absentes:
            print(f"Colonne(s) absente(s) : {absentes}", file=sys.stderr)
            return 2
        lignes = list(lecteur)
    with open(args.sortie, "w", encoding="utf-8", newline="") as f:
        ecrivain = csv.DictWriter(f, fieldnames=entetes, delimiter=";", lineterminator="\n")
        ecrivain.writeheader()
        for ligne in lignes:
            for c in colonnes:
                ligne[c] = pseudonymiser(ligne[c] or "", cle)
            ecrivain.writerow(ligne)
    print(f"{len(lignes)} ligne(s) écrite(s) dans {args.sortie}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
