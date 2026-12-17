"""Oracle de référence : applique les règles et les détections à deux jeux de données
et compare aux résultats attendus (docs/09-tests-et-qualite.md, section « Jeux dorés »).

  1. « cours »      : le jeu de données du projet HealthAccessOnto (Turtle) ;
  2. « echantillon » : le jeu pivot CSV de data/samples/pivot, converti par pivot_vers_rdf.py.

  3. « synthétique » : le jeu réduit data/synthetique/mini (tools/generer_jeu_synthetique.py) ;
     les alertes doivent être exactement la vérité terrain attendu.csv (lot 4, L4.4).

Usage : python tools/verifier_reference.py   (depuis la racine du dépôt ; rdflib >= 7)
Les tests Java du module sentinelle-semantique doivent produire exactement les mêmes résultats.
"""
from pathlib import Path
import sys

from rdflib import Graph, Literal, Namespace
from rdflib.namespace import XSD

sys.path.insert(0, str(Path(__file__).resolve().parent))
from pivot_vers_rdf import convertir  # noqa: E402
import pseudonymiser  # noqa: E402
import generer_jeu_synthetique  # noqa: E402

RACINE = Path(__file__).resolve().parent.parent
# Graphe de référence du mapping, versionné pour MappingIsomorphismTest (Java, L2.5).
TURTLE_REFERENCE = RACINE / "sentinelle-ingestion/src/test/resources/reference/echantillon-demo.ttl"
# Jeu synthétique réduit versionné pour GoldenSyntheticTest (Java, L4.4) ; commande dans generation.txt.
SYNTHETIQUE = RACINE / "data/synthetique/mini"
HAO = Namespace("https://example.org/healthaccessonto#")
PROV = Namespace("http://www.w3.org/ns/prov#")

JEUX = {
    "cours": {
        "prefixe": "https://example.org/healthaccessonto/data#",
        "parametres": {"seuil": 50, "dateReference": "2026-12-01T00:00:00", "dateLimite": "2026-09-02T00:00:00"},
        "attendu": {
            "A01": {"da_08"},  # da_09 relève de A04 (dossier d'une collègue) : pas de doublon
            "A02": {"da_07"},
            "A03": {"da_06", "da_07"},
            "A04": {"da_09"},
            "A05": set(),
            "A06": set(),
            "A07": {"da_10"},
            "A08": set(),  # le jeu du cours ne porte pas de compte utilisé
            "B01": {"cpt_blanc"},
            "B02": {"cpt_root_dpi", "cpt_svc_backup"},
            "B03": {"adm_weber"},
            "B04": {"ses_03"},
            "B05": {"ses_02"},
            "B06": {"ses_02"},
            "B07": set(),
        },
    },
    "echantillon": {
        "prefixe": "https://sentinelle.example/id/demo/",
        "parametres": {"seuil": 5, "dateReference": "2026-12-01T00:00:00Z", "dateLimite": "2026-09-02T00:00:00Z"},
        "attendu": {
            "A01": {"acces/A-0005", "acces/A-0008", "acces/A-0011"},
            "A02": {"acces/A-0007"},
            "A03": {"acces/A-0006", "acces/A-0007"},
            "A04": {"acces/A-0009", "acces/A-0010"},
            "A05": {"acces/A-0011"},
            "A06": {"personne/P-INF-01"},
            "A07": {"acces/A-0008"},
            "A08": {"acces/A-0023"},
            "B01": {"compte/C-005"},
            "B02": {"compte/C-012", "compte/C-013"},
            "B03": {"personne/P-TEC-02"},
            "B04": {"session/S-003"},
            "B05": {"session/S-002"},
            "B06": {"session/S-002"},  # 330 min à cheval sur deux mois : prouve le calcul en Java
            "B07": {"compte/C-009"},
        },
    },
}


def charger_cours() -> Graph:
    g = Graph()
    for f in ["data/reference/healthaccessonto-data.ttl", "data/reference/roles-incompatibles.ttl"]:
        g.parse(RACINE / f)
    # Équivalent de DureeSessionEnricher (Java) pour le jeu du cours, qui ne porte pas la durée.
    for s in set(g.subjects(PROV.endedAtTime, None)):
        if (s, HAO.viaCompte, None) in g:
            minutes = (g.value(s, PROV.endedAtTime).toPython()
                       - g.value(s, PROV.startedAtTime).toPython()).total_seconds() // 60
            g.add((s, HAO.dureeEffectiveMinutes, Literal(int(minutes), datatype=XSD.integer)))
    return g


def preparer(donnees: Graph) -> Graph:
    g = Graph()
    for f in ["ontology/healthaccessonto.ttl", "ontology/sentinelle-ext.ttl"]:
        g.parse(RACINE / f)
    g += donnees
    for f in sorted((RACINE / "ontology/rules").glob("*.ru")):
        g.update(f.read_text(encoding="utf-8"))
    return g


def verifier(nom: str, g: Graph) -> int:
    jeu = JEUX[nom]
    p = jeu["parametres"]
    liaisons = {"seuil": Literal(p["seuil"], datatype=XSD.integer),
                "dateReference": Literal(p["dateReference"], datatype=XSD.dateTime),
                "dateLimite": Literal(p["dateLimite"], datatype=XSD.dateTime)}
    print(f"\n=== Jeu « {nom} » : {len(g)} triplets après règles")
    erreurs = 0
    for f in sorted((RACINE / "ontology/detections").glob("*.rq")):
        code = f.name[:3]
        res = list(g.query(f.read_text(encoding="utf-8"), initBindings=liaisons))
        sujets = {str(r.sujet).replace(jeu["prefixe"], "") for r in res}
        ok = sujets == jeu["attendu"][code]
        erreurs += not ok
        print(f"{'OK ' if ok else 'ERR'} {code} {sorted(sujets)}"
              + ("" if ok else f"   attendu : {sorted(jeu['attendu'][code])}"))
    return erreurs


def verifier_consultations_et_qualite(g: Graph) -> int:
    """Les consultations s'exécutent ; la qualité SHACL passe sur l'échantillon et échoue sur un lot abîmé."""
    from rdflib import URIRef
    import pyshacl
    base = JEUX["echantillon"]["prefixe"]
    liaisons = {"patient": URIRef(base + "patient/HX-0002"), "dossier": URIRef(base + "dossier/DOS-0002")}
    attendu = {"C01": 2, "C02": 3, "C03": 2, "C04": 9, "C05": 4}
    erreurs = 0
    print("\n=== Consultations (échantillon)")
    for f in sorted((RACINE / "ontology/consultations").glob("*.rq")):
        n = len(list(g.query(f.read_text(encoding="utf-8"), initBindings=liaisons)))
        ok = n == attendu[f.name[:3]]
        erreurs += not ok
        print(f"{'OK ' if ok else 'ERR'} {f.name[:3]} {n} ligne(s)" + ("" if ok else f"   attendu : {attendu[f.name[:3]]}"))
    formes = Graph().parse(RACINE / "ontology/shapes/sentinelle-shapes.ttl")
    conforme = pyshacl.validate(g, shacl_graph=formes, advanced=True)[0]
    abime = Graph() + g
    abime.remove((URIRef(base + "acces/A-0001"), HAO.demandeur, None))
    rejet = not pyshacl.validate(abime, shacl_graph=formes, advanced=True)[0]
    print(f"{'OK ' if conforme else 'ERR'} qualité SHACL : échantillon conforme")
    print(f"{'OK ' if rejet else 'ERR'} qualité SHACL : accès sans demandeur détecté")
    return erreurs + (not conforme) + (not rejet)


def verifier_artefacts_ingestion(donnees: Graph) -> int:
    """Le Turtle versionné pour le test Java est à jour ; les vecteurs de pseudonymisation passent."""
    from rdflib.compare import isomorphic
    print("\n=== Artefacts partagés avec le Java (lot 2)")
    # Les deux graphes passent par le même analyseur Turtle (rdflib normalise les dates à la lecture).
    a_jour = isomorphic(Graph().parse(TURTLE_REFERENCE),
                        Graph().parse(data=donnees.serialize(format="turtle"), format="turtle"))
    print(f"{'OK ' if a_jour else 'ERR'} {TURTLE_REFERENCE.relative_to(RACINE)} isomorphe au mapping"
          + ("" if a_jour else " : régénérer avec ./mvnw -pl sentinelle-ingestion -am -Pregenerer-reference "
                                "generate-test-resources"))
    vecteurs = pseudonymiser.verifier()
    return (not a_jour) + vecteurs


def verifier_synthetique() -> int:
    """Le jeu réduit est à jour (régénéré à l'identique) ; ses alertes = attendu.csv, avec les
    paramètres par défaut des détections (seuil 50, joursInactivite 90)."""
    import csv
    import filecmp
    import tempfile
    print("\n=== Jeu synthétique réduit (lot 4)")
    erreurs = 0
    commande = (SYNTHETIQUE / "generation.txt").read_text(encoding="utf-8").split()[2:]
    with tempfile.TemporaryDirectory() as tmp:
        jeu = generer_jeu_synthetique.Generateur(generer_jeu_synthetique.analyser(commande + ["--sortie", tmp]))
        generer_jeu_synthetique.ecrire_jeu(jeu.generer(), Path(tmp))
        versionnes = sorted(str(f.relative_to(SYNTHETIQUE)) for f in SYNTHETIQUE.rglob("*.csv"))
        regeneres = sorted(str(f.relative_to(tmp)) for f in Path(tmp).rglob("*.csv"))
        a_jour = versionnes == regeneres and all(
            filecmp.cmp(SYNTHETIQUE / f, Path(tmp) / f, shallow=False) for f in versionnes)
    erreurs += not a_jour
    print(f"{'OK ' if a_jour else 'ERR'} {SYNTHETIQUE.relative_to(RACINE)} identique au générateur"
          + ("" if a_jour else f" : régénérer avec python tools/generer_jeu_synthetique.py "
                                f"{' '.join(commande)} --sortie {SYNTHETIQUE.relative_to(RACINE)}"))
    attendu = {}
    with (SYNTHETIQUE / "attendu.csv").open(encoding="utf-8") as f:
        for r in csv.DictReader(f, delimiter=";"):
            attendu.setdefault(r["code"], set()).add(r["sujet_id"])
    g = preparer(convertir(SYNTHETIQUE, "synth"))
    liaisons = {"seuil": Literal(50, datatype=XSD.integer),
                "dateReference": Literal("2026-12-01T00:00:00Z", datatype=XSD.dateTime),
                "dateLimite": Literal("2026-09-02T00:00:00Z", datatype=XSD.dateTime)}
    for f in sorted((RACINE / "ontology/detections").glob("*.rq")):
        code = f.name[:3]
        sujets = {str(r.sujet).rsplit("/", 1)[1]
                  for r in g.query(f.read_text(encoding="utf-8"), initBindings=liaisons)}
        manquants, en_trop = attendu.get(code, set()) - sujets, sujets - attendu.get(code, set())
        ok = not manquants and not en_trop
        erreurs += not ok
        print(f"{'OK ' if ok else 'ERR'} {code} {len(sujets)} alerte(s) pour {len(attendu.get(code, ()))} attendue(s)"
              + ("" if ok else f"   non détectées : {sorted(manquants)[:5]} ; hors vérité terrain : "
                                f"{sorted(en_trop)[:5]}"))
    return erreurs


def main() -> int:
    erreurs = 0
    g = preparer(charger_cours())
    traite = len(set(g.subject_objects(HAO.traite)))
    peut_lire = len(set(g.subject_objects(HAO.peutLire)))
    print(f"R1 traite = {traite} (attendu 7) ; R2 peutLire = {peut_lire} (attendu 7)")
    erreurs += (traite != 7) + (peut_lire != 7)
    erreurs += verifier("cours", g)
    donnees_ech = convertir(RACINE / "data/samples/pivot", "demo")
    erreurs += verifier_artefacts_ingestion(donnees_ech)
    ech = preparer(donnees_ech)
    erreurs += verifier("echantillon", ech)
    erreurs += verifier_consultations_et_qualite(ech)
    erreurs += verifier_synthetique()
    print("\nRésultat :", "conforme" if erreurs == 0 else f"{erreurs} écart(s)")
    return 1 if erreurs else 0


if __name__ == "__main__":
    sys.exit(main())
