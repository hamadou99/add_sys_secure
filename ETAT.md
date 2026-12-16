# ETAT.md — Avancement

Tenu à jour par Claude Code à la fin de chaque tâche (voir `CLAUDE.md` §7).

**Lot en cours** : Lot 0 — Fondations du dépôt
**Dernière mise à jour** : 2026-12-16 (lot 0 réalisé, en attente de la CI verte sur la PR)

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
- [ ] L1.1 · [ ] L1.2 · [ ] L1.3 · [ ] L1.4 · [ ] L1.5 · [ ] L1.6 · [ ] L1.7 · [ ] L1.8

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
