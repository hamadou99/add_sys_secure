"""Conversion de référence : format pivot CSV -> RDF (HealthAccessOnto + extension Sentinelle).

Ce script est la SPÉCIFICATION EXÉCUTABLE du mapping décrit dans docs/04-modele-donnees.md.
L'implémentation Java (module sentinelle-ingestion) doit produire un graphe isomorphe
pour les mêmes fichiers. En cas de doute, ce script fait foi ; toute évolution du mapping
se fait ici ET en Java, dans le même commit.

Usage :
    python tools/pivot_vers_rdf.py data/samples/pivot demo > /tmp/demo.ttl
"""
import csv
import sys
import unicodedata
from datetime import datetime
from pathlib import Path

from rdflib import Graph, Literal, Namespace, URIRef
from rdflib.namespace import FOAF, OWL, RDF, RDFS, XSD

HAO = Namespace("https://example.org/healthaccessonto#")
PROV = Namespace("http://www.w3.org/ns/prov#")
ODRL = Namespace("http://www.w3.org/ns/odrl/2/")

# Identifiants du référentiel qui correspondent à des individus de l'ontologie.
CATEGORIES_ONTO = {"donnees_administratives", "donnees_cliniques", "donnees_psychiatriques",
                   "donnees_genetiques", "donnees_vih"}
ROLES_ONTO = {"role_medecin", "role_infirmier", "role_admin_systeme", "role_auditeur"}
ACTIONS = {"read": ODRL.read, "modify": ODRL.modify, "export": HAO.exporter, "admin": HAO.administrer}
CONTEXTES = {"NORMAL": HAO.soinNormal, "URGENCE": HAO.urgence}
DECISIONS = {"ACCORDE": HAO.accorde, "REFUSE": HAO.refuse}


def encoder(ident: str) -> str:
    """Identifiant pivot -> segment d'IRI (RFC 3987), règle partagée avec le Java (IriPivot).

    Normalisation NFC, puis on garde les lettres et chiffres ASCII, « - . _ ~ » et les caractères
    non ASCII autorisés par la RFC 3987 (ucschar : accents…) ; tout le reste (espace, « / », « # »,
    « ? », « % »…) est encodé en %XX octet par octet (UTF-8, hexadécimal majuscule).
    """
    sortie = []
    for c in unicodedata.normalize("NFC", ident):
        o = ord(c)
        garde = (c.isascii() and (c.isalnum() or c in "-._~")) or (
            0xA0 <= o <= 0xD7FF or 0xF900 <= o <= 0xFDCF or 0xFDF0 <= o <= 0xFFEF
            or (0x10000 <= o <= 0xEFFFD and (o & 0xFFFF) <= 0xFFFD))
        sortie.append(c if garde else "".join(f"%{b:02X}" for b in c.encode("utf-8")))
    return "".join(sortie)


def lire(dossier: Path, nom: str):
    chemin = dossier / nom
    if not chemin.exists():
        return []
    with chemin.open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter=";"))


def dt(valeur: str) -> Literal:
    """Horodatage ISO 8601 normalisé en UTC avec suffixe Z (obligatoire dans le pivot)."""
    if not valeur.endswith("Z"):
        raise ValueError(f"Horodatage sans fuseau UTC 'Z' : {valeur}")
    # normalize=False : rdflib réécrirait « Z » en « +00:00 » ; on garde le texte du pivot, comme le Java
    # (même valeur XSD, mais l'isomorphisme Java/Python compare les formes lexicales).
    return Literal(valeur, datatype=XSD.dateTime, normalize=False)


def convertir(dossier: Path, etablissement: str) -> Graph:
    base = Namespace(f"https://sentinelle.example/id/{etablissement}/")
    g = Graph()
    g.bind("hao", HAO); g.bind("prov", PROV); g.bind("odrl", ODRL); g.bind("foaf", FOAF); g.bind("e", base)

    def iri(type_, ident):
        return base[f"{type_}/{encoder(ident)}"]

    def categorie(cid):
        return HAO[cid] if cid in CATEGORIES_ONTO else iri("categorie", cid)

    def role(rid):
        return HAO[rid] if rid in ROLES_ONTO else iri("role", rid)

    ref = dossier / "referentiel"
    for r in lire(ref, "services.csv"):
        s = iri("service", r["service_id"])
        if not r["rattache_a"]:
            g.add((s, RDF.type, HAO.Hopital))
        else:
            g.add((s, RDF.type, HAO.ServiceHospitalier))
            g.add((s, HAO.estRattacheA, iri("service", r["rattache_a"])))
        g.add((s, RDFS.label, Literal(r["libelle"], lang="fr")))
    for r in lire(ref, "categories.csv"):
        c = categorie(r["categorie_id"])
        g.add((c, RDF.type, HAO.CategorieDonnees))
        g.add((c, RDFS.label, Literal(r["libelle"], lang="fr")))
        g.add((c, HAO.niveauSensibilite, Literal(int(r["niveau_sensibilite"]), datatype=XSD.integer)))
        if r["service_id"]:
            g.add((c, HAO.relevantDuService, iri("service", r["service_id"])))
    for r in lire(ref, "roles.csv"):
        ro = role(r["role_id"])
        g.add((ro, RDF.type, HAO.RoleClinique if r["type"] == "CLINIQUE" else HAO.RoleTechnique))
        g.add((ro, RDFS.label, Literal(r["libelle"], lang="fr")))
    for r in lire(ref, "roles_incompatibles.csv"):
        g.add((role(r["role_a"]), HAO.incompatibleAvec, role(r["role_b"])))
    for r in lire(ref, "politiques.csv"):
        po = iri("politique", r["politique_id"])
        g.add((po, RDF.type, HAO.Permission if r["type"] == "PERMISSION" else HAO.Interdiction))
        g.add((po, RDFS.label, Literal(r["libelle"], lang="fr")))
        g.add((po, HAO.assigneA, role(r["role_id"])))
        g.add((po, HAO.porteSur, categorie(r["categorie_id"])))
        g.add((po, HAO.autoriseAction, ACTIONS[r["action"]]))
    for r in lire(ref, "systemes.csv"):
        s = iri("systeme", r["systeme_id"])
        g.add((s, RDF.type, HAO.SystemeInformatique))
        g.add((s, RDFS.label, Literal(r["libelle"], lang="fr")))

    # Un membre du personnel qui est aussi patient : son IRI de personne sert d'IRI de patient.
    patient_iri = {}
    for r in lire(dossier, "personnes.csv"):
        p = iri("personne", r["personne_id"])
        g.add((p, RDF.type, HAO.Personne))
        g.add((p, FOAF.name, Literal(r["nom"])))
        g.add((p, HAO.identifiantSource, Literal(r["personne_id"])))
        g.add((p, HAO.membreDe, iri("service", r["service_id"])))
        for rid in filter(None, r["roles"].split("|")):
            g.add((p, HAO.occupeRole, role(rid)))
        if r["date_arrivee"]:
            g.add((p, HAO.dateArrivee, dt(r["date_arrivee"])))
        if r["date_depart"]:
            g.add((p, HAO.dateDepart, dt(r["date_depart"])))
        if r.get("patient_pseudo"):
            # Le lien agent <-> dossier personnel (A04) est écrit dès personnes.csv : il doit survivre
            # à une ingestion fichier par fichier (patients.csv arrive après) et au remplacement
            # des personnes lors d'un nouveau dépôt.
            patient_iri[r["patient_pseudo"]] = p
            g.add((p, RDF.type, HAO.Patient))
            g.add((p, HAO.identifiantPatient, Literal(r["patient_pseudo"])))

    def patient(pseudo):
        return patient_iri.get(pseudo, iri("patient", pseudo))

    dossiers = {}
    for r in lire(dossier, "patients.csv"):
        pa, do = patient(r["patient_pseudo"]), iri("dossier", r["dossier_id"])
        dossiers[r["patient_pseudo"]] = (do, r["dossier_id"])
        g.add((pa, RDF.type, HAO.Patient))
        g.add((pa, HAO.identifiantPatient, Literal(r["patient_pseudo"])))
        g.add((do, RDF.type, HAO.DossierPatient))
        g.add((do, RDFS.label, Literal(f"Dossier {r['dossier_id']}", lang="fr")))
        g.add((do, HAO.dossierDe, pa))

    for r in lire(dossier, "relations_soin.csv"):
        rs = iri("relation", r["relation_id"])
        g.add((rs, RDF.type, HAO.RelationDeSoin))
        g.add((rs, HAO.concernePatient, patient(r["patient_pseudo"])))
        if r["professionnel_id"]:
            g.add((rs, HAO.concerneProfessionnel, iri("personne", r["professionnel_id"])))
        else:
            g.add((rs, HAO.concerneService, iri("service", r["service_id"])))
        g.add((rs, PROV.startedAtTime, dt(r["debut"])))
        if r["fin"]:
            g.add((rs, PROV.endedAtTime, dt(r["fin"])))
        # estActif conservé pour la règle R1 du cours : relation sans date de fin.
        g.add((rs, HAO.estActif, Literal(not r["fin"])))

    for r in lire(dossier, "comptes.csv"):
        c = iri("compte", r["compte_id"])
        g.add((c, RDF.type, HAO.ComptePrivilegie if r["privilegie"] == "true" else HAO.Compte))
        g.add((c, RDFS.label, Literal(r["login"], lang="fr")))
        g.add((c, HAO.identifiantSource, Literal(r["compte_id"])))
        g.add((c, HAO.estActif, Literal(r["actif"] == "true")))
        if r["privilegie"] == "true":
            g.add((c, HAO.donneAccesA, iri("systeme", r["systeme_id"])))
        if r["proprietaire_id"]:
            g.add((c, HAO.proprietaire, iri("personne", r["proprietaire_id"])))
        if r["derniere_connexion"]:
            g.add((c, HAO.derniereConnexion, dt(r["derniere_connexion"])))

    for r in lire(dossier, "sessions_privilegiees.csv"):
        s = iri("session", r["session_id"])
        g.add((s, RDF.type, HAO.SessionPrivilegiee))
        g.add((s, HAO.viaCompte, iri("compte", r["compte_id"])))
        g.add((s, PROV.startedAtTime, dt(r["debut"])))
        g.add((s, HAO.dureeMaxMinutes, Literal(int(r["duree_max_min"]), datatype=XSD.positiveInteger)))
        if r["fin"]:
            g.add((s, PROV.endedAtTime, dt(r["fin"])))
            debut = datetime.fromisoformat(r["debut"].replace("Z", "+00:00"))
            fin = datetime.fromisoformat(r["fin"].replace("Z", "+00:00"))
            g.add((s, HAO.dureeEffectiveMinutes,
                   Literal(int((fin - debut).total_seconds() // 60), datatype=XSD.integer)))
        if r["approbateur_id"]:
            g.add((s, HAO.approuvePar, iri("personne", r["approbateur_id"])))

    for r in lire(dossier, "acces.csv"):
        a = iri("acces", r["acces_id"])
        do, dossier_id = dossiers[r["patient_pseudo"]]
        # Granularité de l'élément : un élément par (dossier, catégorie).
        el = iri("element", f"{dossier_id}-{r['categorie_id']}")
        g.add((el, RDF.type, HAO.ElementDeDonnees))
        g.add((el, HAO.aPourCategorie, categorie(r["categorie_id"])))
        g.add((el, RDFS.label, Literal(f"{r['categorie_id']} du dossier {dossier_id}", lang="fr")))
        g.add((do, HAO.contientElement, el))
        g.add((a, RDF.type, HAO.DemandeAcces))
        g.add((a, HAO.identifiantSource, Literal(r["acces_id"])))
        g.add((a, PROV.startedAtTime, dt(r["horodatage"])))
        g.add((a, HAO.demandeur, iri("personne", r["personne_id"])))
        if r["compte_id"]:
            g.add((a, HAO.compteUtilise, iri("compte", r["compte_id"])))
        g.add((a, HAO.cible, el))
        g.add((a, HAO.actionDemandee, ACTIONS[r["action"]]))
        g.add((a, HAO.dansContexte, CONTEXTES[r["contexte"]]))
        g.add((a, HAO.aPourDecision, DECISIONS[r["decision"]]))
        if r["justification"]:
            g.add((a, HAO.justification, Literal(r["justification"])))
        if r["poste"]:
            g.add((a, HAO.posteTravail, Literal(r["poste"])))
    return g


if __name__ == "__main__":
    graphe = convertir(Path(sys.argv[1]), sys.argv[2] if len(sys.argv) > 2 else "demo")
    sys.stdout.write(graphe.serialize(format="turtle"))
