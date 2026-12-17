# Sentinelle

Outil d'audit et de gouvernance des accès aux données sensibles : chaque accès doit être **justifié, attribuable et vérifiable**.

Issu du projet académique **HealthAccessOnto** (cours Semantic Web Technologies, Université de Genève, automne 2026, Papa Hamadou Sall). L'ontologie, les règles R1 à R4, les formes SHACL et les questions de compétence QC1 à QC12 de ce projet sont repris tels quels et étendus pour un usage en production.

## Ce que fait l'outil

| Volet | Questions auxquelles il répond | Pour qui |
|---|---|---|
| **A. Accès aux dossiers patients** | Ce soignant avait-il une relation de soin ? Ce break-glass est-il justifié ? Qui a consulté des données psychiatriques hors du service ? | Ministère de la Santé, hôpitaux, cliniques |
| **B. Gouvernance IAM / PAM** | Quels comptes sont orphelins ? Qui cumule des rôles incompatibles ? Quelle session administrateur n'a pas été approuvée ? | Tout établissement : banques, opérateurs, administrations |

Il ne remplace ni le DPI, ni l'IAM, ni l'outil PAM : il lit leurs journaux et leurs référentiels, et contrôle.

## État du dépôt

Ce dépôt contient la **spécification complète et les actifs de référence**. Le code applicatif est à produire par lots en suivant `docs/08-plan-implementation.md`. L'avancement est suivi dans `ETAT.md`.

Déjà fourni et vérifié :

- `ontology/` : ontologie HealthAccessOnto 0.2, extension Sentinelle, règles (SPARQL Update), 15 détections, 5 consultations, formes SHACL ;
- `data/` : jeu de données du cours (référence) et jeu d'exemple au format pivot CSV ;
- `tools/pivot_vers_rdf.py` : mapping de référence pivot → RDF ;
- `tools/verifier_reference.py` : oracle qui vérifie règles, détections, consultations et formes SHACL sur les deux jeux.

```bash
pip install rdflib pyshacl
python tools/verifier_reference.py    # doit afficher « Résultat : conforme »
```

## Arborescence cible

```
sentinelle/
├── CLAUDE.md, ETAT.md, README.md
├── api/openapi.yaml               contrat de l'API REST
├── data/                          jeux de référence et d'exemple (fictifs)
├── deploy/                        Docker Compose, configuration Keycloak
├── docs/                          spécifications, ADR
├── ontology/                      actifs sémantiques chargés par le code
├── tools/                         oracle Python, mapping de référence, générateur
├── pom.xml                        (lot 0) parent Maven
├── sentinelle-semantique/         (lot 1) moteur : chargement, règles, détections
├── sentinelle-ingestion/          (lot 2) format pivot, adaptateurs, pseudonymisation
├── sentinelle-application/        (lots 3, 5, 7) API, alertes, circuit de revue, sécurité
└── frontend/                      (lot 6) interface React
```

## Licence et confidentialité

Logiciel propriétaire, tous droits réservés : voir [`LICENSE`](LICENSE). Aucune utilisation, copie ni distribution sans accord écrit du titulaire des droits. Les composants tiers restent soumis à leurs propres licences.

Aucune donnée réelle ne doit être versée dans ce dépôt.

## Démarrer avec Claude Code

1. Créer un dépôt Git avec ce dossier, puis l'ouvrir dans Claude Code à la racine.
2. Premier message à envoyer :

   > Lis CLAUDE.md, ETAT.md et docs/08-plan-implementation.md. Vérifie que `python tools/verifier_reference.py` est conforme, puis réalise le lot 0 tâche par tâche. Arrête-toi à la fin du lot pour que je valide.

3. Ensuite, pour chaque tâche : `/lot-suivant`. Pour un contrôle général : `/verifier`. Pour enrichir le catalogue : `/nouvelle-detection <description>`.
4. Relire et valider à la fin de chaque lot avant de passer au suivant : les critères d'acceptation sont listés dans `docs/08`.
