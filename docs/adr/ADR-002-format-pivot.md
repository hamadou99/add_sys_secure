# ADR-002 — Un format pivot CSV entre les sources et le RDF

**Statut** : accepté.

**Contexte.** Le format des journaux du DPI national n'est pas encore connu ; chaque établissement et chaque outil IAM/PAM a ses exports.

**Décision.** Toute source est d'abord convertie en fichiers CSV normalisés (`docs/04` §2). Un seul mapping pivot → RDF, dont la référence exécutable est `tools/pivot_vers_rdf.py`. Un adaptateur par source vers le pivot (FHIR AuditEvent au MVP, Keycloak ensuite).

**Conséquences.** Un intégrateur ou un DSI peut produire le pivot avec un simple export SQL ; les tests portent sur un seul mapping ; ajouter une source ne touche pas au moteur. Coût : une étape de conversion supplémentaire.
