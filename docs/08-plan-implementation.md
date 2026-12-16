# 08 — Plan d'implémentation

Neuf lots, à réaliser **dans l'ordre**. Chaque tâche a un identifiant (`L1.3`) à citer dans les commits et dans `ETAT.md`. Un lot est terminé quand tous ses critères d'acceptation (CA) sont vérifiés par un test automatisé ou, à défaut, par une vérification décrite dans `ETAT.md`.

Durées indicatives pour une personne aidée de Claude Code : lots 0 à 3 ≈ 3 semaines, lots 4 à 6 ≈ 3 semaines, lots 7 et 8 ≈ 2 semaines.

---

## Lot 0 — Fondations du dépôt

| Tâche | Contenu |
|---|---|
| L0.1 | `pom.xml` parent (Java 21, Spring Boot 3.3+ en BOM, Jena 5.x, Testcontainers, JaCoCo, Spotless + google-java-format), Maven Wrapper, modules vides `sentinelle-semantique`, `sentinelle-ingestion`, `sentinelle-application`. |
| L0.2 | Copie de `ontology/**` dans les ressources de `sentinelle-semantique` à la compilation (`maven-resources-plugin`, cible `sentinelle/ontology/`). Ne pas dupliquer les fichiers dans Git. |
| L0.3 | `.gitignore`, `.editorconfig`, `.env.example` (déjà fourni), `deploy/docker-compose.yml` (déjà fourni) vérifié avec `docker compose config`. |
| L0.4 | CI GitHub Actions (`.github/workflows/ci.yml`, déjà fourni) : oracle Python, `mvn verify`, build frontend (sauté si `frontend/` absent). |
| L0.5 | Squelette Spring Boot qui démarre, `/actuator/health` = UP, connexion PostgreSQL via Testcontainers dans un test `@SpringBootTest`. |

**CA** : `./mvnw verify` vert en local et en CI ; l'oracle passe en CI ; l'application démarre avec `docker compose up` et répond `UP`.

---

## Lot 1 — Moteur sémantique (`sentinelle-semantique`)

| Tâche | Contenu |
|---|---|
| L1.1 | `ActifsSemantiques` : charge depuis le classpath la TBox (2 fichiers), les règles (tri alphabétique), les détections (métadonnées lues dans l'en-tête : code, libellé, gravité ; SHA-256 du fichier), les consultations, les formes SHACL. Échec au démarrage si un fichier est illisible ou si un code de détection est dupliqué. |
| L1.2 | `OntologyConsistencyTest` : charge la TBox avec OWL API + HermiT (dépendance **test uniquement**), vérifie cohérence et satisfiabilité de toutes les classes. |
| L1.3 | `MoteurRegles` : applique les `.ru` sur un `Model`, retourne les durées et le nombre de triplets ajoutés par fichier. |
| L1.4 | `MoteurDetection` : exécute une détection avec `ParameterizedSparqlString` et une `Map<String, RDFNode>` de paramètres ; produit des `ResultatDetection(code, sujet, personne, horodatage, details, variables)` ; refuse un résultat sans `?sujet` ou `?details`. |
| L1.5 | `MoteurConsultation` : exécute une consultation paramétrée, renvoie `Tableau(colonnes, lignes)`. |
| L1.6 | `ValidateurQualite` : validation SHACL (Jena SHACL) → liste de `ViolationQualite(noeud, chemin, message, severite)`. |
| L1.7 | `MagasinFaits` : TDB2 sur disque ; un graphe nommé `urn:sentinelle:etab:{code}:faits` par établissement ; ajout transactionnel d'un `Model`, remplacement des triplets d'un sujet (référentiels), copie vers un `Model` mémoire pour exécution, purge par établissement. |
| L1.8 | `GoldenDatasetTest` (jeu « cours ») : charge `data/reference`, enrichit les durées de session (utilise `DureeSessionEnricher`, à placer dans ce module), applique les règles, vérifie 7 `traite`, 7 `peutLire` et les sujets attendus de chaque détection (`docs/05`, §5). |

**CA** : couverture ≥ 80 % du module ; `GoldenDatasetTest` vert et identique à l'oracle ; HermiT confirme la cohérence de la TBox ; le module ne dépend pas de Spring.

---

## Lot 2 — Ingestion (`sentinelle-ingestion`)

| Tâche | Contenu |
|---|---|
| L2.1 | Lecteurs CSV pivot en flux (Jackson CSV ou Commons CSV), un enregistrement Java (`record`) par type de fichier, validation des en-têtes exacts. |
| L2.2 | Validation ligne à ligne (`docs/04`, §2.4) avec motifs de rejet en français ; seuil de rejet paramétrable (défaut 5 %). |
| L2.3 | `Pseudonymiseur` : HMAC-SHA256 tronqué, préfixe `HX-` ; identité si déjà `HX-…` ; rejet des colonnes de nom de patient. Script autonome `tools/pseudonymiser.py` (même algorithme, même vecteurs de test) pour l'établissement. |
| L2.4 | `PivotRdfMapper` : implémentation Java de `tools/pivot_vers_rdf.py` (IRI déterministes, encodage, référentiels en remplacement, événements en ajout). |
| L2.5 | `MappingIsomorphismTest` : le graphe Java de `data/samples/pivot` est isomorphe (`Model.isIsomorphicWith`) au Turtle produit par le script Python (fichier généré par la CI dans `target/` ou versionné dans `src/test/resources`, régénéré par une tâche Maven `exec`). |
| L2.6 | `FhirAuditEventAdapter` : `Bundle` JSON ou NDJSON → lignes `acces.csv` (`docs/04`, §5) avec HAPI FHIR `structures-r4` ou Jackson simple. Test : `data/samples/fhir/auditevent-A-0006.json` donne exactement la ligne `A-0006` du pivot. |
| L2.7 | `GoldenSampleTest` (jeu « échantillon ») : pivot → RDF → règles → détections, sujets attendus de `docs/05` §5 avec `seuil` = 5. |
| L2.8 | Vecteurs de test du pseudonymiseur partagés Java/Python (`tools/vecteurs_pseudonymisation.json`). |

**CA** : isomorphisme Java/Python ; FHIR → pivot exact ; `GoldenSampleTest` vert ; un fichier avec une colonne `nom_patient` est refusé ; couverture ≥ 80 %.

---

## Lot 3 — Application : lots, exécutions, alertes (`sentinelle-application`)

| Tâche | Contenu |
|---|---|
| L3.1 | Flyway `V1__schema.sql` d'après `docs/04` §6, trigger append-only sur `journal_audit_outil`. Entités JPA, dépôts. |
| L3.2 | Génération des interfaces depuis `api/openapi.yaml` ; `ProblemDetail` global. |
| L3.3 | `EtablissementService` + routes ; génération et chiffrement (AES-GCM, clé maître en variable d'environnement) de la clé de pseudonymisation. |
| L3.4 | `IngestionService` : dépôt, empreinte, refus des doublons, traitement asynchrone (`@Async` + pool dédié), rapport, statuts. Répertoire surveillé facultatif (`sentinelle.ingestion.depot`). |
| L3.5 | `CatalogueReglesInitializer` : au démarrage, synchronise `regle_detection` avec les fichiers (code, libellé, gravité, version). |
| L3.6 | `ExecutionService` : une exécution à la fois par établissement (verrou PostgreSQL `pg_try_advisory_lock`) ; chaîne `docs/03` §4 ; rapport ; planification `@Scheduled` (cron configurable). |
| L3.7 | `AlerteService.rapprocher` : création / redétection selon EF-DET-03 ; enrichissement (nom, service, identifiant source, type de sujet) ; preuve JSON. |
| L3.8 | Routes `GET` alertes (filtres, tri, pagination, regroupement par sujet), détail, export CSV. |
| L3.9 | `ApplicationGoldenTest` (Testcontainers) : création établissement `demo`, dépôt de tous les fichiers de `data/samples/pivot` dans l'ordre (référentiels, personnes, comptes, patients, relations, sessions, accès), exécution, vérification des alertes en base = attendus ; seconde exécution → aucune nouvelle alerte. |

**CA** : `ApplicationGoldenTest` vert ; idempotence prouvée ; deux exécutions simultanées → la seconde reçoit `409`.

Ordre de dépôt imposé par les références : `SERVICES, CATEGORIES, ROLES, ROLES_INCOMPATIBLES, POLITIQUES, SYSTEMES, PERSONNES, COMPTES, PATIENTS, RELATIONS_SOIN, SESSIONS, ACCES`. Un fichier qui référence une entité absente est rejeté ligne par ligne avec un motif explicite.

---

## Lot 4 — Données synthétiques et performance

| Tâche | Contenu |
|---|---|
| L4.1 | `tools/generer_jeu_synthetique.py` : génère un jeu pivot complet et cohérent. Paramètres : `--agents 1500 --patients 60000 --jours 30 --acces 100000 --graine 42 --taux-anomalies 0.02 --sortie DIR`. Services réalistes (urgences, médecine, chirurgie, pédiatrie, maternité, psychiatrie, infectiologie, laboratoire, DSI), relations collectives pour les urgences et les séjours, relations individuelles pour les consultations. Noms fictifs. |
| L4.2 | Le générateur injecte des anomalies **de chaque code** à des taux connus et écrit `attendu.csv` (`code;sujet_id`) : vérité terrain. Les accès normaux sont construits pour ne déclencher aucune détection. |
| L4.3 | `BenchmarkPerformance` (profil Maven `perf`, hors CI standard) : ingestion + exécution sur le jeu de 100 000 accès ; mesure par étape ; résultat écrit dans `docs/perf/AAAA-MM-JJ.md`. |
| L4.4 | Rappel/précision : chaque anomalie de `attendu.csv` est détectée (rappel = 100 %) ; les alertes hors vérité terrain sont listées et expliquées. |
| L4.5 | Si ENF-01 n'est pas atteint : appliquer les optimisations de `docs/03` §4 dans l'ordre, mesurer après chacune, consigner dans `docs/perf/`. Ne pas changer les requêtes du catalogue sans repasser les jeux dorés. |

**CA** : rappel 100 % sur le jeu synthétique ; ENF-01 mesuré et atteint, ou écart documenté avec un plan chiffré validé dans `ETAT.md`.

---

## Lot 5 — Sécurité, circuit de revue, journal d'audit

| Tâche | Contenu |
|---|---|
| L5.1 | Resource server JWT ; conversion des rôles Keycloak (`realm_access.roles`) ; attribut `etablissements` ; `EtablissementAccessGuard`. Realm d'exemple `deploy/keycloak/realm-sentinelle.json` (utilisateurs fictifs : un par rôle sur l'établissement `demo`). |
| L5.2 | Filtrage des alertes par rôle (`docs/07` §2) au niveau requête (Specification JPA), pas en mémoire. |
| L5.3 | `AlerteWorkflow` : machine à états (`docs/07` §3), `actionsPossibles`, verrou optimiste ; test paramétré sur toutes les combinaisons état × action × rôle. |
| L5.4 | Routes `transitions`, `moi/alertes`, `justification` ; affectation automatique DPO / RSSI (EF-REV-06). |
| L5.5 | `JournalAuditService` : écriture chaînée (sérialisée par un verrou), intercepteur pour les lectures, vérification de la chaîne. Test : modification directe d'une ligne en base (en contournant le trigger avec un rôle superutilisateur de test) → la vérification signale la rupture. |
| L5.6 | Tests de sécurité : chaque route renvoie 401 sans jeton, 403 avec un mauvais rôle ou un autre établissement ; un `PROFESSIONNEL` ne voit jamais la preuve. |

**CA** : matrice de transitions entièrement testée ; tests de sécurité verts ; journal intègre et rupture détectée.

---

## Lot 6 — Interface (`frontend/`)

| Tâche | Contenu |
|---|---|
| L6.1 | Vite + React + TypeScript strict, client API généré depuis `api/openapi.yaml`, connexion OIDC PKCE (`oidc-client-ts`), sélecteur d'établissement. |
| L6.2 | **Tableau de bord** : cartes par gravité et par volet, courbe 30 jours, délai médian, dernière exécution. |
| L6.3 | **Alertes** : tableau filtrable (code, volet, gravité, statut, période, personne, service), regroupement par sujet, export CSV ; la gravité est affichée par une couleur **et** un libellé. |
| L6.4 | **Détail d'alerte** : explication en tête, faits (personne, service, horodatage, dossier pseudonymisé), preuve repliable, historique chronologique, boutons limités à `actionsPossibles`, formulaire de clôture avec qualification. |
| L6.5 | **Mes alertes** (professionnel) : liste et formulaire de réponse, rédaction simple, aucune donnée technique. |
| L6.6 | **Consultations** : équipe de soin, piste d'audit d'un dossier, politiques (matrice rôle × catégorie), statistiques. |
| L6.7 | **Administration** : dépôt de lots (glisser-déposer, ordre recommandé affiché), suivi des lots et rapports de qualité, paramètres des détections, exécutions, journal d'audit. |
| L6.8 | Tests Vitest des composants clés ; test de bout en bout Playwright sur le parcours « DPO demande une justification → professionnel répond → DPO clôt ». |

**CA** : le parcours de bout en bout passe sur la pile Docker Compose ; interface entièrement en français ; contrôle d'accessibilité automatique (axe) sans erreur grave sur les 4 écrans principaux.

---

## Lot 7 — Fonctions de confort

| Tâche | Contenu |
|---|---|
| L7.1 | Notifications courriel (SMTP configurable) : demande de justification, relance, alerte CRITIQUE. |
| L7.2 | Rapport de conformité HTML imprimable (EF-CON-06). |
| L7.3 | Adaptateur d'export Keycloak → `personnes.csv` / `comptes.csv` (EF-ING-09). |
| L7.4 | Purge selon la durée de conservation (EF-ADM-04), journalisée. |

**CA** : chaque fonction couverte par un test d'intégration.

---

## Lot 8 — Mise en production pilote

| Tâche | Contenu |
|---|---|
| L8.1 | Images Docker multi-étapes, non root, versionnées ; `docker compose` de production avec nginx TLS, volumes persistants, sauvegardes (`pg_dump` + copie TDB2) planifiées. |
| L8.2 | Mode hors ligne (ENF-06) : toutes les images et dépendances embarquées, aucune requête sortante au démarrage. |
| L8.3 | Guide d'installation (`docs/exploitation/installation.md`), guide d'exploitation (sauvegarde, restauration testée, rotation des clés), guide utilisateur DPO / RSSI / professionnel. |
| L8.4 | Modèles juridiques à faire relire : analyse d'impact, note d'information au personnel, clauses de sous-traitance (`docs/conformite/`). |
| L8.5 | Script de démonstration : jeu synthétique de 10 000 accès chargé en une commande, scénario de démonstration de 10 minutes écrit. |

**CA** : installation sur une machine vierge en suivant uniquement le guide ; restauration d'une sauvegarde vérifiée ; démonstration jouée de bout en bout.
