# CLAUDE.md — Instructions de travail pour Claude Code

Ce fichier est lu au début de chaque session. Il prime sur tes habitudes par défaut.

## 1. Le projet en trois phrases

**Sentinelle** (nom de code) est un outil d'**audit et de gouvernance des accès** : il prouve que chaque accès à une donnée sensible était **justifié, attribuable et vérifiable**.
Il lit des journaux d'accès (dossier patient informatisé) et des référentiels d'identités (IAM, PAM, RH), les convertit en RDF selon l'ontologie HealthAccessOnto, applique des règles, exécute des détections SPARQL et produit des **alertes expliquées** qu'un délégué à la protection des données ou un RSSI traite dans un circuit de revue.
Il ne décide **jamais** en temps réel si un accès est autorisé : il contrôle après coup.

Marché cible : établissements de santé et administrations au Sénégal (DPI national en déploiement), puis banques et opérateurs pour le volet IAM/PAM. Lis `docs/01-vision-produit.md` une fois.

## 2. Où trouver quoi

| Besoin | Fichier |
|---|---|
| Ce qu'il faut construire, lot par lot, avec critères d'acceptation | `docs/08-plan-implementation.md` |
| Avancement réel (à tenir à jour) | `ETAT.md` |
| Exigences fonctionnelles et non fonctionnelles | `docs/02-exigences.md` |
| Architecture, modules, flux | `docs/03-architecture.md` et `docs/adr/` |
| Format pivot CSV, IRI, mapping RDF, schéma PostgreSQL | `docs/04-modele-donnees.md` |
| Catalogue des détections A01–A08, B01–B07 | `docs/05-catalogue-detections.md` |
| API REST | `docs/06-api.md` et `api/openapi.yaml` (fait foi) |
| Sécurité, rôles, protection des données | `docs/07-securite-conformite.md` |
| Stratégie de test, jeux dorés | `docs/09-tests-et-qualite.md` |
| Installation, exploitation, guides utilisateurs, modèles juridiques, démonstration | `docs/exploitation/`, `docs/utilisateur/`, `docs/conformite/`, `docs/demo/` |
| Vocabulaire | `docs/00-glossaire.md` |

## 3. Règles non négociables

1. **Les actifs sémantiques sont la référence.** `ontology/` (ontologie, règles `.ru`, détections `.rq`, consultations, formes SHACL) est chargé tel quel par le code Java depuis le classpath. Ne réécris pas une requête en Java, ne duplique pas une règle dans le code.
2. **L'oracle fait foi.** `python tools/verifier_reference.py` doit afficher `Résultat : conforme`. Les tests Java des jeux dorés (`GoldenDatasetTest`) doivent produire exactement les mêmes sujets d'alerte. Toute modification de `ontology/` ou du mapping met à jour l'oracle **dans le même commit**.
3. **Le mapping pivot → RDF est spécifié par `tools/pivot_vers_rdf.py`.** L'implémentation Java doit produire un graphe isomorphe sur `data/samples/pivot` (test `MappingIsomorphismTest`). Si tu changes le mapping, change les deux.
4. **Aucune donnée réelle dans le dépôt.** Patients toujours pseudonymisés (`HX-…`), jamais de nom de patient, jamais de contenu clinique. Pas de secret dans le code : variables d'environnement, `.env` ignoré par git.
5. **Pas de raisonneur OWL DL à l'exécution.** HermiT sert uniquement au test de cohérence de la TBox en CI (`OntologyConsistencyTest`). Les inférences de données passent par `ontology/rules/*.ru` (profil OWL 2 RL). Voir ADR-001.
6. **Tout accès à l'outil est journalisé** dans `journal_audit_outil` (chaîné par hachage). Un outil d'audit qui n'est pas lui-même auditable ne se vend pas. Voir `docs/07`.
7. **Ne contourne pas la sécurité pour faire passer un test.** Si un test exige un rôle, utilise les utilitaires de test (`@WithMockJwt`), ne désactive pas Spring Security.

## 4. Pile technique (figée pour le MVP, voir ADR)

- Java 21, Spring Boot 3.3+, Maven multi-modules, Apache Jena 5 (ARQ, TDB2, SHACL), PostgreSQL 16 + Flyway, Keycloak 26 (OIDC, resource server JWT).
- Frontend : React 18 + TypeScript + Vite, TanStack Query, React Router, oidc-client-ts. Pas de bibliothèque UI lourde : CSS modules ou Tailwind.
- Tests : JUnit 5, AssertJ, Testcontainers (PostgreSQL, Keycloak), MockMvc ; Vitest + Testing Library côté frontend ; Python 3.11 + rdflib + pyshacl pour l'oracle.
- Déploiement : Docker Compose (`deploy/`). Hébergement souverain, aucun service cloud étranger requis.

## 5. Conventions de code

- **Vocabulaire du domaine en français**, aligné sur l'ontologie : `Alerte`, `LotIngestion`, `ExecutionDetection`, `RegleDetection`, `RelationDeSoin`. Vocabulaire technique Spring en anglais : `AlerteController`, `AlerteRepository`, `AlerteService`.
- Paquet racine `sn.sentinelle`. Un paquet par module fonctionnel, pas par couche technique.
- Messages utilisateur et libellés en français ; logs techniques en anglais ou français, mais **jamais** d'identifiant de patient dans un log de niveau INFO ou plus.
- Horodatages : `Instant` en UTC partout ; affichage en `Africa/Dakar` (UTC+0) côté interface.
- Erreurs API : `application/problem+json` (RFC 9457).
- Commits : Conventional Commits (`feat(ingestion): …`), un commit par tâche du plan quand c'est possible.

## 6. Commandes

```bash
python tools/verifier_reference.py               # oracle sémantique (rdflib, pyshacl)
./mvnw -pl sentinelle-ingestion -am -Pregenerer-reference generate-test-resources  # après un changement du mapping Python
./mvnw -q verify                                  # build + tests Java (Testcontainers : Docker requis)
./mvnw -pl sentinelle-semantique test             # tests du moteur seul
./mvnw -pl sentinelle-application -am -Pperf test  # mesure ENF-01 sur 100 000 accès synthétiques → docs/perf/
cd frontend && npm ci && npm test && npm run build
cd frontend && KEYCLOAK_ADMIN_PASSWORD=… SENTINELLE_URL=http://localhost:3000 npx playwright test  # e2e + axe (pile démarrée)
cp .env.example .env                              # puis remplacer les valeurs
docker compose --env-file .env -f deploy/docker-compose.yml up -d   # pile complète locale
python tools/realm_production.py                 # après un changement de deploy/keycloak/realm-sentinelle.json
cd deploy/production && docker compose up -d && ./verifier-installation.sh   # pile de production (docs/exploitation)
SENTINELLE_DEMO_SECRET=… python tools/charger_demo.py --url https://<hôte>     # démonstration en une commande
```

## 7. Façon de travailler

1. Au début d'une session : lis `ETAT.md`, puis le lot en cours dans `docs/08-plan-implementation.md`.
2. Travaille **un lot à la fois**, dans l'ordre. Ne commence pas un lot si le précédent n'a pas tous ses critères d'acceptation cochés.
3. Pour chaque tâche : écris d'abord le test qui matérialise le critère d'acceptation, puis le code.
4. À la fin d'une tâche : `./mvnw -q verify` et l'oracle passent ; mets à jour `ETAT.md` (case cochée, date, remarques, écarts).
5. Si une spécification est ambiguë ou contradictoire : choisis l'option la plus simple qui respecte les règles de la section 3, écris la décision dans `ETAT.md` (section « Décisions prises en cours de route ») et continue. Si la décision est structurante, ajoute un ADR.
6. N'ajoute pas de fonctionnalité hors du plan. Les idées vont dans `ETAT.md`, section « Idées pour plus tard ».
