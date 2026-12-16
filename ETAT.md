# ETAT.md — Avancement

Tenu à jour par Claude Code à la fin de chaque tâche (voir `CLAUDE.md` §7).

**Lot en cours** : Lot 1 — Moteur sémantique (réalisé, en revue) ; prochain : Lot 2 — Ingestion
**Dernière mise à jour** : 2026-12-16 (lot 1 réalisé, PR ouverte)

## Déjà fait avant le lot 0

- [x] Ontologie HealthAccessOnto 0.2 et extension Sentinelle (`ontology/`)
- [x] Règles SPARQL Update (inférences + R1–R4), 15 détections, 5 consultations, formes SHACL qualité
- [x] Format pivot spécifié, jeu d'exemple `data/samples/pivot`, exemple FHIR
- [x] Mapping de référence `tools/pivot_vers_rdf.py`
- [x] Oracle `tools/verifier_reference.py` : conforme sur les jeux « cours » et « échantillon »
- [x] Contrat d'API `api/openapi.yaml` (validé OpenAPI 3.1)

## Lot 0 — Fondations
- [x] L0.1 POM parent et modules — 2026-12-16. Spring Boot 3.5.16 (BOM), Jena 5.6.0 (BOM), Testcontainers via le BOM Spring Boot, JaCoCo 0.8.13, Spotless + google-java-format 1.28.0, Maven Wrapper (Maven 3.9.16).
- [x] L0.2 Copie des actifs `ontology/` dans les ressources — 2026-12-16. `maven-resources-plugin` vers `sentinelle/ontology/` ; `ActifsOntologieClasspathTest` vérifie la copie octet pour octet et l'absence de duplication dans Git.
- [x] L0.3 Fichiers de dépôt, Docker Compose vérifié — 2026-12-16. `docker compose config` valide (vérifié aussi en CI) ; `sentinelle-application/Dockerfile` multi-étapes, non root ; `docker compose up postgres application` → `/actuator/health` = UP (vérifié en local avec l'image de l'application).
- [x] L0.4 CI verte — 2026-12-16. Le workflow était invalide (`hashFiles()` dans le `if:` d'un job) et échouait sans lancer de job : corrigé. Jobs : oracle → Maven `verify` → Compose + construction de l'image ; frontend sauté tant que `frontend/` est absent.
- [x] L0.5 Squelette Spring Boot, santé UP — 2026-12-16. `SentinelleApplicationTest` (`@SpringBootTest` + Testcontainers PostgreSQL 16) : `/actuator/health` = UP et indicateur `db` = UP.

## Lot 1 — Moteur sémantique
- [x] L1.1 `ActifsSemantiques` — 2026-12-16. TBox en lecture seule, règles triées, 15 détections (code, libellé, gravité, SHA-256, paramètres lus dans l'en-tête), 5 consultations, formes SHACL. Lecture depuis un répertoire ou un JAR. Échec (`SemantiqueException`) si fichier absent, illisible, Turtle/SPARQL invalide, en-tête hors contrat ou code dupliqué (`ActifsSemantiquesTest`).
- [x] L1.2 `OntologyConsistencyTest` — 2026-12-16. OWL API 5.1 + HermiT 1.4.5.519 en scope test ; TBox cohérente, aucune classe insatisfiable ; un second test prouve qu'une classe insatisfiable est bien détectée.
- [x] L1.3 `MoteurRegles` — 2026-12-16. Durée et triplets ajoutés par fichier ; idempotence vérifiée.
- [x] L1.4 `MoteurDetection` — 2026-12-16. `ParameterizedSparqlString` ; `ResultatDetection(code, sujet, personne, horodatage, details, variables)` ; refus d'une ligne sans `?sujet` IRI ou sans `?details`, d'une `?personne` non IRI, d'un `?horodatage` non `xsd:dateTime`.
- [x] L1.5 `MoteurConsultation` — 2026-12-16. `Tableau(colonnes, lignes)` ; paramètre attendu manquant refusé.
- [x] L1.6 `ValidateurQualite` — 2026-12-16. Jena SHACL → `ViolationQualite(noeud, chemin, message, severite)` ; jeu du cours conforme, accès sans demandeur détecté (comme l'oracle).
- [x] L1.7 `MagasinFaits` — 2026-12-16. TDB2 sur disque (ou en mémoire pour les tests), graphe `urn:sentinelle:etab:{code}:faits`, ajout transactionnel, remplacement des sujets, copie mémoire, purge par établissement.
- [x] L1.8 `GoldenDatasetTest` — 2026-12-16. Jeu « cours » : 7 `traite`, 7 `peutLire`, sujets des 15 détections identiques à l'oracle ; `DureeSessionEnricher` placé dans `sentinelle-semantique`.
- **CA du lot 1** : couverture des lignes du module 98 % (seuil JaCoCo 80 % posé dans le module) ; `GoldenDatasetTest` vert ; HermiT confirme la cohérence ; absence de Spring imposée par une règle `bannedDependencies` de l'enforcer ; oracle conforme ; `./mvnw verify` vert.

## Lot 2 — Ingestion
- [ ] L2.1 · [ ] L2.2 · [ ] L2.3 · [ ] L2.4 · [ ] L2.5 · [ ] L2.6 · [ ] L2.7 · [ ] L2.8

## Lot 3 — Application
- [ ] L3.1 · [ ] L3.2 · [ ] L3.3 · [ ] L3.4 · [ ] L3.5 · [ ] L3.6 · [ ] L3.7 · [ ] L3.8 · [ ] L3.9

## Lot 4 — Synthétique et performance
- [ ] L4.1 · [ ] L4.2 · [ ] L4.3 · [ ] L4.4 · [ ] L4.5

## Lot 5 — Sécurité et revue
- [ ] L5.1 · [ ] L5.2 · [ ] L5.3 · [ ] L5.4 · [ ] L5.5 · [ ] L5.6

## Lot 6 — Interface
- [ ] L6.1 · [ ] L6.2 · [ ] L6.3 · [ ] L6.4 · [ ] L6.5 · [ ] L6.6 · [ ] L6.7 · [ ] L6.8

## Lot 7 — Confort
- [ ] L7.1 · [ ] L7.2 · [ ] L7.3 · [ ] L7.4

## Lot 8 — Pilote
- [ ] L8.1 · [ ] L8.2 · [ ] L8.3 · [ ] L8.4 · [ ] L8.5

## Décisions prises en cours de route

| Date | Tâche | Décision | Raison |
|---|---|---|---|
| 2026-12-16 | L0.1 | Spring Boot 3.5.x et Jena 5.6.0, pas Spring Boot 4 ni Jena 6 (déjà publiés). | La pile est figée pour le MVP (CLAUDE.md §4 : Boot 3.3+, Jena 5). Une montée de version majeure mérite un ADR. |
| 2026-12-16 | L0.1 | Seuils JaCoCo (≥ 80 %) non posés au lot 0 : rapport seulement. | Les modules sont vides ; les seuils arrivent avec les CA des lots 1 et 2. |
| 2026-12-16 | L0.3 | `.editorconfig` : indentation Java à 2 espaces (au lieu de 4). | google-java-format, imposé par Spotless, indente à 2 ; les deux règles se contredisaient. |
| 2026-12-16 | L0.3 | Commande Compose : `docker compose --env-file .env -f deploy/docker-compose.yml up -d` (CLAUDE.md §6 mis à jour). | Sans `--env-file`, Compose cherche `.env` dans `deploy/`, pas à la racine où se trouve `.env.example`. |
| 2026-12-16 | L0.4 | Ajout d'un job CI « Docker Compose et image » (`compose config` + `docker build`). | Vérifie L0.3 et le Dockerfile à chaque PR ; le démarrage complet reste un test manuel. |
| 2026-12-16 | L0.5 | `spring-boot-starter-jdbc` seulement (pas JPA ni Flyway) ; pas de Spring Security. | JPA/Flyway arrivent au lot 3 (L3.1), la sécurité au lot 5 ; le lot 0 ne demande que la connexion PostgreSQL. |

| 2026-12-16 | L1.1 | commons-lang3 3.19.0 et commons-codec 1.19.0 déclarés dans le POM parent. | Le BOM Spring Boot 3.5 impose 3.17 / 1.18, trop anciens pour Jena 5.6 (`NoClassDefFoundError: org/apache/commons/lang3/Strings`). |
| 2026-12-16 | L1.1 | Libellé d'une consultation = texte de sa première ligne après le code ; paramètres d'une détection ou consultation = variables citées sur les lignes d'en-tête « Paramètre ». | Les en-têtes des consultations n'ont pas de contrat écrit ; on lit ce qui existe sans modifier `ontology/`. |
| 2026-12-16 | L1.6 | `ValidateurQualite` applique `shapes/sentinelle-shapes.ttl` seulement ; `healthaccessonto-shapes.ttl` (S1–S6 du cours) est chargé mais pas appliqué. | Le fichier de formes le dit : S1–S5 sont couvertes par les détections. Même choix que l'oracle. |
| 2026-12-16 | L1.6 | Les données validées doivent contenir TBox et inférences (`sh:class hao:Personne`). | Sur les faits bruts, `sh:class` échoue faute de types inférés (vérifié aussi avec pyshacl). À prendre en compte au lot 2 (L2.x, validation du lot). |
| 2026-12-16 | L1.7 | `remplacerSujets` ne remplace que les sujets IRI ; les nœuds anonymes d'un référentiel sont ajoutés. | Un nœud anonyme n'a pas d'identité stable entre deux lots. |
| 2026-12-16 | L1.8 | `DureeSessionEnricher` est dans `sentinelle-semantique` (paquet `sn.sentinelle.semantique`), pas dans l'ingestion comme l'indique `docs/03` §2. | Demandé par L1.8 ; l'ingestion en dépend déjà. |
| 2026-12-16 | L1.8 | Jeu « cours » : dates de paramètres sans fuseau (`2026-12-01T00:00:00`), comme l'oracle ; `docs/05` §5 indique `Z`. | Les dates du jeu du cours n'ont pas de fuseau ; comparer une date avec et sans fuseau est indéterminé en XSD. L'oracle fait foi. Un `xsd:dateTime` sans fuseau est lu en UTC côté Java. |

## Écarts et problèmes ouverts
- Keycloak n'a pas été démarré lors de la vérification locale de `docker compose up` (image `quay.io` inaccessible depuis l'environnement de travail) ; l'application ne dépend pas encore de Keycloak.
- Licence : le README parle de code propriétaire alors que `LICENSE` est la GPL-3.0. Question ouverte avec le porteur du projet, non traitée ici.

## Idées pour plus tard
- Décision d'accès en temps réel (point de décision ABAC) : hors MVP, risque clinique.
- Connecteur direct à l'API du DPI national quand son format sera connu.
- Score de risque par personne combinant plusieurs détections.
- Délai de grâce paramétrable après la fin d'une relation de soin (A01).
- Notifications SMS / WhatsApp pour les demandes de justification.
- Rapport PDF signé électroniquement pour la CDP.
