# 03 — Architecture

## 1. Vue d'ensemble

```
 Sources de l'établissement                 Sentinelle (monolithe modulaire Spring Boot)                     Utilisateurs
 ──────────────────────────                 ────────────────────────────────────────────                     ────────────
 Journal DPI (FHIR AuditEvent / CSV) ─┐
 Admissions, venues (relations soin) ─┤    ┌──────────────────┐   ┌───────────────────────┐   ┌───────────┐
 IAM : Keycloak, LDAP, RH ────────────┼──▶ │ ingestion        │──▶│ semantique            │──▶│ alertes   │──▶ API REST ──▶ Interface React
 PAM : sessions administrateur ───────┤    │ pivot, FHIR,     │   │ TDB2 (faits)          │   │ revue     │             (DPO, RSSI,
 Référentiels (services, rôles…) ─────┘    │ pseudonymisation │   │ règles .ru            │   │ tableau   │              professionnels)
                                           │ SHACL qualité    │   │ détections .rq        │   │ de bord   │
                                           └──────────────────┘   └───────────────────────┘   └───────────┘
                                                  │                         │                       │
                                                  └──────────── PostgreSQL (lots, exécutions, alertes, journal d'audit) ─┘
                                                                Keycloak (identités des utilisateurs de Sentinelle)
```

Un seul processus Java (ADR-005), trois modules Maven métier, une base PostgreSQL, un magasin TDB2 sur disque, un Keycloak.

## 2. Modules Maven

| Module | Paquet | Responsabilité | Dépend de |
|---|---|---|---|
| `sentinelle-semantique` | `sn.sentinelle.semantique` | Charger les actifs `ontology/` depuis le classpath ; gérer le magasin TDB2 (un graphe nommé par établissement) ; exécuter règles, détections, consultations, validation SHACL. **Aucune dépendance Spring Web ni JPA** : bibliothèque pure, testable seule. | Jena |
| `sentinelle-ingestion` | `sn.sentinelle.ingestion` | Lecteurs pivot CSV et FHIR ; validation ligne à ligne ; pseudonymisation ; mapping vers RDF (`PivotRdfMapper`) ; enrichissements (`DureeSessionEnricher`). | semantique |
| `sentinelle-application` | `sn.sentinelle` | Application Spring Boot : API REST, sécurité, persistance JPA, planification, circuit de revue, tableau de bord, journal d'audit. | semantique, ingestion |
| `frontend` | — | Interface React servie par nginx (ou par Spring en statique en mode démo). | API |

Les fichiers `ontology/**` sont copiés dans les ressources de `sentinelle-semantique` par le `maven-resources-plugin` (pas de duplication dans Git).

## 3. Flux d'une ingestion

1. `POST /api/v1/etablissements/{code}/lots` reçoit `type` (ex. `ACCES`, `PERSONNES`, `FHIR_AUDITEVENT`) et le fichier.
2. Empreinte SHA-256 ; un fichier identique déjà importé avec succès est refusé (`409`).
3. Lecture en flux, validation ligne à ligne, pseudonymisation, rejet des lignes invalides avec motif.
4. Mapping vers un `Model` Jena du lot ; validation SHACL qualité ; rapport attaché au lot.
5. Écriture transactionnelle dans le graphe `urn:sentinelle:etab:{code}:faits` (TDB2, `Txn.executeWrite`).
6. Statut du lot : `IMPORTE`, `IMPORTE_AVEC_REJETS` ou `REFUSE`.

Les référentiels (`referentiel/*.csv`, `personnes.csv`, `comptes.csv`) remplacent l'état précédent de l'entité concernée (dernier état connu) ; les fichiers d'événements (`acces.csv`, `sessions_privilegiees.csv`, `relations_soin.csv`) s'ajoutent.

## 4. Flux d'une exécution de détection

1. Créer `execution_detection` (statut `EN_COURS`).
2. Construire un `Model` en mémoire : TBox (`healthaccessonto.ttl` + `sentinelle-ext.ttl`) ∪ copie du graphe de faits de l'établissement.
3. Appliquer `rules/00-inference.ru` puis `rules/10-regles-metier.ru` (`UpdateAction.execute`), mesurer chaque étape.
4. Pour chaque détection active : `ParameterizedSparqlString` avec les paramètres de l'établissement (`?seuil`, `?dateReference`, `?dateLimite`), exécution, transformation des lignes en `ResultatDetection(sujet, personne, horodatage, details, variables)`.
5. Rapprochement avec les alertes existantes (clé `etab + code + sujet_iri`), création des nouvelles, mise à jour de `derniere_detection_le` des existantes.
6. Rapport d'exécution, statut `TERMINEE` ou `ECHEC` (message).

Le graphe d'inférences n'est pas persisté : il est recalculé à chaque exécution (simple, sans incohérence possible). Si ENF-01 n'est pas atteint, le lot 4 prévoit les optimisations dans l'ordre : (a) filtrer les accès à une fenêtre glissante (`?depuis`), (b) persister le graphe d'inférences et ne recalculer que l'incrément, (c) passer à GraphDB avec règles OWL 2 RL natives (ADR-001 le permet : mêmes requêtes).

## 5. Cycle de vie d'une alerte

```
             ┌──────────────┐  prendre en charge   ┌────────────┐
 détection ─▶│   NOUVELLE   │─────────────────────▶│ EN_ANALYSE │
             └──────┬───────┘                      └─────┬──────┘
                    │ clore (qualification)              │ demander justification
                    │                                    ▼
                    │                       ┌──────────────────────────┐ répondre (professionnel)
                    │                       │ JUSTIFICATION_DEMANDEE    │──────────────┐
                    │                       └──────────────────────────┘              ▼
                    │                                    ▲               ┌──────────────────────┐
                    │                                    └── relancer ───│ JUSTIFICATION_RECUE  │
                    ▼                                                    └──────────┬───────────┘
             ┌──────────────┐  ◀─────────────────── clore (qualification) ─────────┘
             │   CLOTUREE   │  qualification ∈ {LEGITIME, FAUX_POSITIF, INCIDENT_CONFIRME}
             └──────┬───────┘
                    │ rouvrir (motif obligatoire, rôle DPO ou RSSI)
                    └──────────────────────▶ EN_ANALYSE
```

Transitions autorisées et rôles : `docs/07`, §3. Les transitions sont implémentées dans une machine à états explicite (`AlerteWorkflow`), testée exhaustivement (chaque couple état × action).

## 6. Données persistées

- **TDB2** (`/var/lib/sentinelle/tdb2`) : faits RDF, un graphe nommé par établissement.
- **PostgreSQL** : tout ce qui a un cycle de vie transactionnel (schéma `docs/04`, §6).
- **Système de fichiers** (`/var/lib/sentinelle/lots`) : fichiers reçus, conservés chiffrés au repos pendant la durée de conservation, pour pouvoir rejouer une ingestion.

## 7. Choix structurants

Voir `docs/adr/` : moteur sémantique (001), format pivot (002), double stockage (003), pseudonymisation (004), monolithe modulaire (005), hébergement souverain (006), frontend (007), détection par lots (008).
