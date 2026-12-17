# ETAT.md — Avancement

Tenu à jour par Claude Code à la fin de chaque tâche (voir `CLAUDE.md` §7).

**Lot en cours** : Lot 4 — Synthétique et performance (réalisé, en revue) ; prochain : Lot 5 — Sécurité et revue
**Dernière mise à jour** : 2026-12-17 (lot 4 réalisé, PR ouverte)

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
- [x] L2.1 Lecteurs CSV en flux — 2026-12-16. `LecteurPivot` (Commons CSV 1.14) ; `TypeFichier` (12 fichiers dans l'ordre de dépôt, colonnes, obligatoires, mode de stockage) ; un `record` par fichier dans `LignePivot`. Fichier refusé en entier si colonne inconnue, manquante, en double, de nom de patient, ou contenu non UTF-8 (`LecteurPivotTest`).
- [x] L2.2 Validation ligne à ligne — 2026-12-16. `ValidateurLignes` : obligatoires, horodatage UTC `Z`, listes, entiers, booléens, références connues dans le graphe, `fin < debut`, relation professionnel XOR service, nombre de champs, patient sans dossier ; motifs en français. `IngesteurPivot` : seuil de rejet paramétrable (défaut 5 %), statuts `IMPORTE`, `IMPORTE_AVEC_REJETS`, `REFUSE` (`IngesteurPivotTest`).
- [x] L2.3 `Pseudonymiseur` — 2026-12-16. HMAC-SHA256 tronqué à 16 hex, préfixe `HX-`, identité pour `HX-…`, clé ≥ 32 octets ; appliqué à toutes les colonnes `patient_pseudo`. Script `tools/pseudonymiser.py` (clé dans `SENTINELLE_CLE_PSEUDO`, refuse les colonnes de nom de patient).
- [x] L2.4 `PivotRdfMapper` — 2026-12-16. IRI déterministes et encodées (`IriPivot`) ; patient et dossier résolus dans le graphe existant (`ContexteIngestion`) ; durée des sessions par `DureeSessionEnricher` ; `IngesteurPivot.stocker` : référentiels en remplacement, événements en ajout.
- [x] L2.5 `MappingIsomorphismTest` — 2026-12-16. Ingestion Java fichier par fichier de `data/samples/pivot` isomorphe au Turtle du script Python, versionné dans `sentinelle-ingestion/src/test/resources/reference/echantillon-demo.ttl` ; profil Maven `regenerer-reference` (exec → `python3`) ; l'oracle signale un fichier périmé. Réimport idempotent.
- [x] L2.6 `FhirAuditEventAdapter` — 2026-12-16. Jackson simple ; `Bundle`, `AuditEvent` seul ou NDJSON ; `auditevent-A-0006.json` donne exactement la ligne `A-0006` ; événement inexploitable écarté avec avertissement ; catégorie par défaut avec avertissement.
- [x] L2.7 `GoldenSampleTest` — 2026-12-16. Pivot → RDF (Java) → règles → 15 détections : sujets identiques à l'oracle (`seuil` = 5) ; SHACL conforme ; S-002 = 330 min.
- [x] L2.8 Vecteurs partagés — 2026-12-16. `tools/vecteurs_pseudonymisation.json` (9 vecteurs, dont accents, NFD, espaces, `HX-…`, vide ; règle des colonnes de nom de patient), vérifiés par `PseudonymiseurTest` et par l'oracle (`pseudonymiser.py --verifier`).
- **CA du lot 2** : isomorphisme Java/Python vert ; FHIR → pivot exact ; `GoldenSampleTest` vert ; fichier avec `nom_patient` refusé ; couverture des lignes du module 97,8 % (seuil JaCoCo 80 % posé dans le module) ; oracle conforme ; `./mvnw verify` vert.

## Lot 3 — Application
- [x] L3.1 Schéma et persistance — 2026-12-17. `V1__schema.sql` = `docs/04` §6 à l'identique + triggers qui refusent `UPDATE`, `DELETE` et `TRUNCATE` sur `journal_audit_outil` ; Hibernate en `ddl-auto: validate` ; entités et dépôts JPA (sauf le journal, écrit au lot 5, L5.5). `SchemaTest`.
- [x] L3.2 Contrat d'abord — 2026-12-17. `openapi-generator-maven-plugin` 7.28.0 (`interfaceOnly`, `useSpringBoot3`, `useTags`, paquets `sn.sentinelle.api` et `sn.sentinelle.api.modele`) ; préfixe `/api/v1` posé par `PrefixeApi` ; `GestionnaireErreurs` : `application/problem+json`, 404 / 409 / 422 (validation comprise).
- [x] L3.3 Établissements — 2026-12-17. `EtablissementService` + routes ; clé de pseudonymisation aléatoire de 32 octets, chiffrée en AES-256-GCM par `SENTINELLE_CLE_MAITRE` (IV de 12 octets, code de l'établissement en donnée authentifiée). `ChiffrementClesTest`, `EtablissementApiTest`.
- [x] L3.4 `IngestionService` — 2026-12-17. Copie en flux dans `{lots}/{etab}/{id}` avec SHA-256 ; doublon (même empreinte, même type) déjà importé ou en cours → 409 ; traitement `@Async` sur un pool d'un fil (ordre de dépôt) ; conversion FHIR ; rapport SHACL du lot (EF-ING-06) ; statuts et rejets (1 000 détaillés au plus). Répertoire surveillé `sentinelle.ingestion.depot` (`{depot}/{etab}/{fichier}`, type d'après le nom). `LotApiTest`.
- [x] L3.5 `CatalogueReglesInitializer` — 2026-12-17. Synchronise `regle_detection` au démarrage (code, volet, libellé, gravité, SHA-256). Routes `GET/PUT /regles` (EF-DET-05) : activation, gravité, `seuil`, `joursInactivite`. `CatalogueReglesTest`.
- [x] L3.6 `ExecutionService` — 2026-12-17. `pg_try_advisory_lock` tenu par une connexion dédiée jusqu'à la fin de l'exécution ; chaîne `docs/03` §4 sur un pool dédié ; rapport (durées par étape, triplets, nouvelles / existantes par code) ; `@Scheduled` sur `sentinelle.detection.cron` ; au redémarrage, exécutions et lots restés en cours passent en `ECHEC` (ENF-08). `ExecutionConcurrenceTest`.
- [x] L3.7 `AlerteService.rapprocher` — 2026-12-17. Clé `(établissement, code, sujet)` ; alerte ouverte : date de détection mise à jour ; alerte close : rouverte (événement `REDETECTION`) seulement si l'événement est postérieur à la dernière clôture ; enrichissement (nom, service, identifiant source, type du sujet) et preuve JSON (variables, libellés, code, fichier, version, paramètres). `AlerteRapprochementTest`.
- [x] L3.8 Lecture des alertes — 2026-12-17. Filtres (code, volet, gravité, statut, période, personne, service), tri (gravité, horodatage, statut), pagination, regroupement par sujet, en SQL (Criteria) ; détail avec preuve et historique ; export CSV (`;`, UTF-8).
- [x] L3.9 `ApplicationGoldenTest` — 2026-12-17. Établissement `demo`, dépôt par l'API des 12 fichiers de `data/samples/pivot` dans l'ordre, `seuil` = 5 par `PUT /regles/A06`, horloge fixée au 2026-12-01T00:00:00Z : alertes en base = attendus de l'oracle pour les 15 codes ; seconde exécution : 0 nouvelle, mêmes alertes.
- **CA du lot 3** : `ApplicationGoldenTest` vert ; idempotence prouvée (seconde exécution) ; exécution demandée pendant une exécution en cours → 409 (`ExecutionConcurrenceTest`) ; oracle conforme ; `./mvnw verify` vert (39 tests dans le module, couverture des lignes 93 % hors code généré).

## Lot 4 — Synthétique et performance
- [x] L4.1 `tools/generer_jeu_synthetique.py` — 2026-12-17. Paramètres du plan, plus `--reference` (défaut 2026-12-01T00:00:00Z ; les accès couvrent les `--jours` précédents), `--seuil` et `--jours-inactivite` (défauts des détections). Onze services (dont unité de crise rattachée à la psychiatrie, laboratoire, DSI) ; épisodes de soin : urgences et séjours (relations collectives), analyses (collective, laboratoire), consultations (individuelles) ; noms fictifs ; agents également patients (5 %) ; départs ; comptes à privilèges et sessions. Déterministe (mêmes octets pour une graine), 1,7 s pour 100 000 accès. Écrit aussi `generation.txt` (commande complète).
- [x] L4.2 Vérité terrain — 2026-12-17. `attendu.csv` (`code;sujet_id`, identifiant source). Taux par code dans l'en-tête du script (au moins un cas par code) ; chaque anomalie ne déclenche que son code, sauf A05 qui déclenche aussi A01 (cumul voulu, comme `A-0011`), inscrit dans `attendu.csv`. Accès normaux sans aucune détection (vérifié par L4.4).
- [x] L4.3 `BenchmarkPerformance` — 2026-12-17. Profil Maven `perf` (`./mvnw -pl sentinelle-application -am -Pperf test`) : génère le jeu dans `target/synthetique`, dépose les 12 fichiers par l'API, attend chaque lot, lance l'exécution ; TDB2 sur disque, PostgreSQL 16 (Testcontainers). Rapport `docs/perf/2026-12-17.md` : durée par fichier, par étape de l'exécution, environnement. Exclu de `./mvnw verify` (`@Tag("perf")`).
- [x] L4.4 Rappel / précision — 2026-12-17. Sur 100 000 accès : 2 062 alertes attendues, toutes détectées (rappel 100 % pour les 15 codes), 0 alerte hors vérité terrain (`BenchmarkPerformance` échoue si une anomalie manque et liste les alertes en plus). En CI : jeu réduit versionné `data/synthetique/mini` (150 agents, 1 000 accès, 64 alertes attendues) vérifié par l'oracle (jeu à jour + alertes = `attendu.csv`) et par `GoldenSyntheticTest` (ingestion Java, SHACL conforme, alertes = `attendu.csv`).
- [x] L4.5 Optimisations — 2026-12-17. Sans objet : ENF-01 atteint sans optimisation (83 s pour 5 min autorisées), requêtes du catalogue inchangées.
- **CA du lot 4** : rappel 100 % sur le jeu synthétique (15 codes, aucune alerte en plus) ; ENF-01 mesuré et atteint : 83,1 s (ingestion 56,6 s + exécution 26,5 s) sur 4 vCPU, 13,4 Gio de mémoire visible, JVM à 3,4 Gio de tas (défaut) ; oracle conforme ; `./mvnw verify` vert.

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
| 2026-12-16 | L2.4 | `personnes.csv` avec `patient_pseudo` écrit aussi `a hao:Patient` et `hao:identifiantPatient` sur la personne (Python et Java). | L'ingestion est fichier par fichier : sans ce triplet, `patients.csv` (déposé après) ne retrouve pas la personne, et le remplacement des personnes effacerait le lien A04. Graphe de l'échantillon inchangé (les deux agents ont une ligne dans `patients.csv`). |
| 2026-12-16 | L2.4 | Encodage des identifiants dans les IRI ajouté au script Python (`encoder()`), même règle en Java (`IriPivot`). | `docs/04` §3 l'exige, le script ne le faisait pas (une espace donnait une IRI invalide). Sans effet sur l'échantillon. |
| 2026-12-16 | L2.5 | Horodatages écrits avec le texte du pivot (`Z`) : `Literal(..., normalize=False)` dans le script. | rdflib réécrivait `Z` en `+00:00` ; même valeur XSD, mais l'isomorphisme compare les formes lexicales. Oracle toujours conforme. |
| 2026-12-16 | L2.5 | Turtle de référence versionné (et non généré en CI dans `target/`) ; l'oracle vérifie qu'il est à jour. | `./mvnw verify` reste possible sans Python ; un mapping Python modifié sans régénération fait échouer l'oracle. |
| 2026-12-16 | L2.1 | En-têtes : mêmes noms que la spécification, dans n'importe quel ordre ; un BOM UTF-8 est toléré. | « En-têtes exacts » lu comme « ni colonne en plus, ni en moins » ; l'ordre n'a pas d'effet sur le mapping. |
| 2026-12-16 | L2.2 | Le taux de rejet refuse le lot s'il est strictement supérieur au seuil (5 % accepté). | EF-ING-03 : « importé si le taux de rejet est ≤ 5 % ». |
| 2026-12-16 | L2.3 | Pseudonyme en hexadécimal minuscule ; identifiant débarrassé des blancs et normalisé NFC avant le HMAC. | Non précisé par ADR-004 ; fixé par les vecteurs partagés. |
| 2026-12-16 | L2.4 | `roles_incompatibles.csv` et `patients.csv` sont ajoutés, pas remplacés. | Leurs triplets portent sur des sujets décrits par d'autres fichiers (rôles, personnes) : un remplacement effacerait ces derniers. |
| 2026-12-16 | L2.6 | Action FHIR `D` (suppression) ou inconnue : événement écarté avec avertissement. | `docs/04` §5 ne donne pas d'équivalent pivot. |
| 2026-12-16 | L2.2 | La validation SHACL du lot (EF-ING-06) et l'historisation (EF-ING-08) sont laissées au lot 3 (`IngestionService`, L3.4). | Le lot 2 ne les demande pas ; `ValidateurQualite` (lot 1) est prêt, `GoldenSampleTest` l'exerce. |
| 2026-12-17 | L3.2 | `api/openapi.yaml` : les filtres de la liste des alertes deviennent des paramètres réutilisables, aussi déclarés sur `/alertes/export`. | L'export annonçait « mêmes filtres que la liste » sans les déclarer ; l'interface générée n'aurait reçu aucun filtre. Contrat revalidé (openapi-spec-validator). |
| 2026-12-17 | L3.2 | Routes non encore implémentées (transitions, « Mes alertes », consultations, tableau de bord, journal) : méthodes par défaut des interfaces générées, qui répondent 501. | Elles appartiennent aux lots 5 et 6 ; `actionsPossibles` est vide en attendant `AlerteWorkflow` (L5.3). |
| 2026-12-17 | L3.3 | Sans authentification (lot 5), `depose_par` et `declenchee_par` valent `anonyme`. | Spring Security et Keycloak arrivent en L5.1 ; `UtilisateurCourant` lira alors le jeton. |
| 2026-12-17 | L3.4 | Ligne `0` dans `rejets` = remarque sur le fichier entier (motif d'un refus en bloc, avertissement FHIR, erreur technique) ; `nbRejets` ne compte que les lignes. | Le contrat `Lot` n'a pas de champ « motif du refus ». |
| 2026-12-17 | L3.4 | Un fichier refusé ou en échec peut être redéposé : la même ligne `lot_ingestion` est remise à `RECU` et retraitée. | La contrainte `UNIQUE (etablissement_id, empreinte_sha256, type_fichier)` de `docs/04` interdit une seconde ligne ; `docs/03` ne refuse que le doublon d'un fichier importé avec succès. |
| 2026-12-17 | L3.4 | Rapport SHACL d'un lot : formes appliquées à TBox ∪ faits connus ∪ lot, après règles ; seules les violations dont le nœud est un sujet du lot sont gardées. | Décision L1.6 (les formes ont besoin des inférences) ; sans filtre, chaque lot répéterait les violations des lots précédents. |
| 2026-12-17 | L3.4 | Les fichiers reçus sont conservés en clair dans `SENTINELLE_LOTS_REPERTOIRE`. | `docs/07` §5 place le chiffrement au repos sur le volume (LUKS), pas dans l'application. |
| 2026-12-17 | L3.5 | Routes `GET/PUT /etablissements/{etab}/regles` réalisées au lot 3. | EF-DET-05 (M) n'est rattachée à aucun lot ; `ApplicationGoldenTest` a besoin de `seuil` = 5. Paramètres réglables déduits des variables de la requête : `seuil` si `?seuil`, `joursInactivite` si `?dateLimite`. |
| 2026-12-17 | L3.6 | `dateReference` = début de l'exécution, lu sur une `Clock` injectée ; les tests la fixent au 2026-12-01T00:00:00Z. | Rend le jeu doré déterministe (B01, B07) sans paramètre caché dans l'API. |
| 2026-12-17 | L3.7 | Une alerte rouverte par une nouvelle détection compte parmi les « nouvelles » du rapport ; une alerte close non rouverte compte parmi les « existantes ». | EF-DET-07 ne distingue que deux compteurs. |
| 2026-12-17 | L3.7 | Un sujet présent sur plusieurs lignes d'une détection (A06 : une ligne par jour) donne une seule alerte, avec la ligne la plus récente. | La clé d'alerte est `(établissement, code, sujet)`. |
| 2026-12-17 | L3.8 | Regroupement par sujet : la ligne gardée est la plus grave, puis celle de plus petit code ; `autresCodesMemeSujet` liste tous les autres codes du sujet, filtres ou non. | `docs/05` §4 : afficher les cumuls voulus (A-0008 → A07 avec A01). |
| 2026-12-17 | L3.8 | Filtre `service` = libellé du service de la personne (sans tenir compte de la casse). | `alerte.personne_service` stocke le libellé (dénormalisation, `docs/04` §6). |

| 2026-12-17 | L4.1 | Catégorie `donnees_genetiques` rattachée au laboratoire dans le jeu synthétique ; rôles `role_sage_femme` et `role_biologiste` ajoutés au référentiel synthétique. | Un service compétent par catégorie sensible exerce A03 sur les trois catégories ; l'échantillon et l'ontologie ne changent pas. |
| 2026-12-17 | L4.1 | Identifiants d'accès, de relations et de sessions attribués dans l'ordre chronologique. | Rien dans un identifiant ne révèle une anomalie. |
| 2026-12-17 | L4.2 | Taux d'anomalies : `t × acces / 8` par code d'accès, `t × agents / 4` personnes pour A06, `t × agents / 5` pour B01, B02, B03, B07, `t × sessions` pour B04–B06 (au moins 1). | Le plan dit « taux connus » sans les fixer ; ces formules donnent plusieurs centaines de cas par code d'accès sur 100 000 accès. |
| 2026-12-17 | L4.3 | Le benchmark passe par l'API et les services réels (dépôt, traitement des lots avec SHACL, exécution, rapprochement en base), pas par les moteurs seuls. Seul le rappel est une assertion ; la durée est rapportée, pas vérifiée. | ENF-01 porte sur « ingestion + exécution complète ». Une durée dépend de la machine : une assertion rendrait le test instable ; l'écart éventuel se documente (CA du lot). |
| 2026-12-17 | L4.4 | Jeu synthétique réduit versionné (`data/synthetique/mini`, exception dans `.gitignore`), contrôlé en CI. | Le benchmark est hors CI ; sans ce jeu, une régression du générateur ou d'une détection sur les cas synthétiques passerait inaperçue. Même principe que le Turtle de référence (L2.5). |

## Écarts et problèmes ouverts
- ENF-01 a été mesuré dans l'environnement de travail (conteneur Linux, 4 vCPU, 13,4 Gio visibles, disque non caractérisé), proche de la machine de référence mais pas identique. À refaire sur la machine cible du pilote (lot 8) avec `-Pperf`.
- Keycloak n'a pas été démarré lors de la vérification locale de `docker compose up` (image `quay.io` inaccessible depuis l'environnement de travail) ; l'application ne dépend pas encore de Keycloak.
- Réimporter `roles.csv` remplace les sujets « rôle » et efface donc les incompatibilités déjà chargées : il faut redéposer `roles_incompatibles.csv` ensuite (ordre de dépôt du lot 3). Une suppression d'incompatibilité n'est pas possible par dépôt (mode ajout).
- Licence : le README parle de code propriétaire alors que `LICENSE` est la GPL-3.0. Question ouverte avec le porteur du projet, non traitée ici.

## Idées pour plus tard
- Volume ENF-02 (3 millions d'accès) : à 100 000 accès, le traitement de `acces.csv` (copie du graphe, règles et SHACL sur tout le graphe) prend 31 s et le chargement de l'exécution 12 s ; les deux croissent avec le volume total. Pistes, dans l'ordre de `docs/03` §4 : fenêtre glissante, SHACL limité aux sujets du lot et à leur voisinage, graphe d'inférences persistant.
- Filtrer au chargement le bruit des avertissements Jena sur les IRI `urn:swrl#…` de l'ontologie (journaux de démarrage très verbeux).
- Décision d'accès en temps réel (point de décision ABAC) : hors MVP, risque clinique.
- Connecteur direct à l'API du DPI national quand son format sera connu.
- Score de risque par personne combinant plusieurs détections.
- Délai de grâce paramétrable après la fin d'une relation de soin (A01).
- Notifications SMS / WhatsApp pour les demandes de justification.
- Rapport PDF signé électroniquement pour la CDP.
