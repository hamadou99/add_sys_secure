# ADR-001 — Moteur sémantique : Apache Jena, règles SPARQL Update, pas de raisonneur DL à l'exécution

**Statut** : accepté.

**Contexte.** Le projet du cours utilisait HermiT (OWL 2 DL complet) et des règles SWRL via owlready2. Un hôpital produit des centaines de milliers d'accès par mois ; un raisonneur DL complet ne passe pas à cette échelle et n'apporte rien aux détections, qui sont des requêtes en monde fermé.

**Décision.**
- Apache Jena 5 en bibliothèque (ARQ, TDB2, SHACL), dans le même processus que l'application.
- Inférences de données limitées au profil OWL 2 RL, écrites en SPARQL Update (`ontology/rules/*.ru`). Les règles R1 à R4 du cours sont DL-safe et s'y traduisent directement.
- HermiT n'est utilisé qu'en test, pour vérifier la cohérence de la TBox à chaque modification.

**Conséquences.** Résultats déterministes et explicables ; les mêmes fichiers `.ru` et `.rq` tournent sur rdflib (oracle), Jena (production) et, plus tard, GraphDB ou Fuseki si le volume l'exige. Les inférences qui ne sont pas réécrites en règles n'existent pas : toute nouvelle classe définie utilisée par une détection doit avoir sa règle dans `00-inference.ru`.
