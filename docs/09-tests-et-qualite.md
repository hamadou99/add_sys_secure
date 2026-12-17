# 09 — Tests et qualité

## 1. Pyramide

| Niveau | Outil | Ce qui est vérifié |
|---|---|---|
| Oracle sémantique | `tools/verifier_reference.py` (rdflib, pyshacl) | Règles, 15 détections, 5 consultations, formes SHACL, sur deux jeux dorés et le jeu synthétique réduit. Exécuté en CI avant Maven. |
| Unitaires Java | JUnit 5, AssertJ | Validation de lignes, pseudonymisation, mapping, machine à états, chaîne de hachage. |
| Jeux dorés Java | `GoldenDatasetTest`, `GoldenSampleTest`, `GoldenSyntheticTest`, `ApplicationGoldenTest` | Mêmes résultats que l'oracle, à travers les couches : moteur seul, ingestion + moteur, application complète. |
| Isomorphisme | `MappingIsomorphismTest` | Le mapping Java produit le même graphe que le mapping Python de référence. |
| Cohérence TBox | `OntologyConsistencyTest` (HermiT) | L'ontologie et l'extension restent cohérentes et toutes les classes satisfiables. |
| Intégration | Testcontainers (PostgreSQL, Keycloak) | API, sécurité, transactions, verrous. |
| Interface | Vitest, Playwright, axe | Composants, parcours de revue, accessibilité. |
| Performance | `BenchmarkPerformance`, profil `perf` (hors CI standard) | ENF-01 et rappel sur le jeu synthétique de 100 000 accès ; résultat dans `docs/perf/AAAA-MM-JJ.md`. Commande : `./mvnw -pl sentinelle-application -am -Pperf test`. |

## 2. Jeux dorés

| Jeu | Emplacement | Paramètres | Rôle |
|---|---|---|---|
| « cours » | `data/reference/` | `seuil`=50, `dateReference`=2026-12-01T00:00:00, `dateLimite`=2026-09-02T00:00:00 | Continuité avec le projet académique : R1–R4 et QC du cours restent vrais. |
| « échantillon » | `data/samples/pivot/` | `seuil`=5, mêmes dates en UTC `Z` | Chaque détection a au moins un cas positif ; cas limites : session à cheval sur deux mois, relation collective, unité rattachée, compte partagé, agent également patient. |
| « synthétique réduit » | `data/synthetique/mini/` (commande dans `generation.txt`) | paramètres par défaut : `seuil`=50, `joursInactivite`=90, `dateReference`=2026-12-01T00:00:00Z | Vérité terrain `attendu.csv` : les alertes doivent lui être égales (rappel 100 %, rien en plus). Oracle (qui vérifie aussi que le jeu est à jour) et `GoldenSyntheticTest`. |
| « synthétique » | généré dans `target/synthetique` par le profil `perf` | mêmes paramètres ; `--agents 1500 --patients 60000 --jours 30 --acces 100000 --graine 42 --taux-anomalies 0.02` | Volume (ENF-01) et rappel à l'échelle d'un hôpital (L4.3, L4.4). |

Résultats attendus : `docs/05-catalogue-detections.md` §5 (et dans `tools/verifier_reference.py`, qui fait foi).

### Générateur synthétique (`tools/generer_jeu_synthetique.py`)

Déterministe pour une graine donnée. Les accès normaux sont construits pour ne déclencher aucune détection (relation de soin valide à l'instant de l'accès, catégorie sensible seulement dans le service compétent, compte personnel, justification en urgence, au plus 40 dossiers distincts par jour, aucun accès après un départ, rôles techniques limités aux données administratives). Chaque anomalie déclenche son seul code, sauf A05 qui déclenche aussi A01 (cumul voulu, comme `A-0011`). Les taux sont décrits dans l'en-tête du script. Une modification du générateur ou des détections impose de régénérer le jeu réduit (l'oracle donne la commande).

## 3. Règles de modification

- Toute modification d'un fichier de `ontology/` ou de `tools/pivot_vers_rdf.py` : oracle mis à jour et vert **dans le même commit**, tests Java dorés verts.
- Un nouveau cas de test dans `data/samples/pivot` : mettre à jour les attendus de l'oracle, de `docs/05` §5 et des tests Java.
- Ne jamais affaiblir une assertion d'un jeu doré pour faire passer une modification : corriger la cause ou documenter le changement de spécification.

## 4. Définition de « terminé » pour une tâche

1. Critère d'acceptation couvert par un test qui échouait avant.
2. `python tools/verifier_reference.py` → conforme.
3. `./mvnw -q verify` → vert (format Spotless, tests, couverture du module).
4. Pas de `TODO` sans référence de tâche (`TODO(L5.3)`).
5. `ETAT.md` mis à jour.
