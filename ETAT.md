# ETAT.md — Avancement

Tenu à jour par Claude Code à la fin de chaque tâche (voir `CLAUDE.md` §7).

**Lot en cours** : Lot 0 — Fondations du dépôt
**Dernière mise à jour** : 2026-12-16 (dossier de spécification initial)

## Déjà fait avant le lot 0

- [x] Ontologie HealthAccessOnto 0.2 et extension Sentinelle (`ontology/`)
- [x] Règles SPARQL Update (inférences + R1–R4), 15 détections, 5 consultations, formes SHACL qualité
- [x] Format pivot spécifié, jeu d'exemple `data/samples/pivot`, exemple FHIR
- [x] Mapping de référence `tools/pivot_vers_rdf.py`
- [x] Oracle `tools/verifier_reference.py` : conforme sur les jeux « cours » et « échantillon »
- [x] Contrat d'API `api/openapi.yaml` (validé OpenAPI 3.1)

## Lot 0 — Fondations
- [ ] L0.1 POM parent et modules
- [ ] L0.2 Copie des actifs `ontology/` dans les ressources
- [ ] L0.3 Fichiers de dépôt, Docker Compose vérifié
- [ ] L0.4 CI verte
- [ ] L0.5 Squelette Spring Boot, santé UP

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

## Écarts et problèmes ouverts

## Idées pour plus tard
- Décision d'accès en temps réel (point de décision ABAC) : hors MVP, risque clinique.
- Connecteur direct à l'API du DPI national quand son format sera connu.
- Score de risque par personne combinant plusieurs détections.
- Délai de grâce paramétrable après la fin d'une relation de soin (A01).
- Notifications SMS / WhatsApp pour les demandes de justification.
- Rapport PDF signé électroniquement pour la CDP.
